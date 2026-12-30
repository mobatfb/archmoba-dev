<?php
declare(strict_types=1);
namespace Watita;

// Acceso de demostración: el OTP se devuelve a la interfaz, no verifica un buzón.
function demoAccount(): ?array {
    $account = $_SESSION['watita_demo_account'] ?? null;
    return is_array($account) && is_string($account['id'] ?? null)
        && preg_match('/\A[a-f0-9]{32}\z/', $account['id']) ? $account : null;
}

function otpDirectory(): string {
    $root = dirname(__DIR__);
    $doc = realpath($_SERVER['DOCUMENT_ROOT'] ?? '') ?: '';
    if ($doc === '') respond(503, ['error' => 'No se encontró el directorio público.']);
    $home = strstr($root . '/', '/public_html/', true);
    $home = realpath($home !== false ? $home : dirname($doc)) ?: '';
    if (strlen($doc) < 2 || strlen($home) < 2 || str_starts_with($home . '/', $doc . '/'))
        respond(503, ['error' => 'No se encontró almacenamiento privado para el acceso.']);
    $directory = $home . '/watita-auth-' . substr(hash('sha256', $root), 0, 12);
    if (is_link($directory) || (!is_dir($directory) && !@mkdir($directory, 0700) && !is_dir($directory))
        || realpath($directory) !== $directory || !is_writable($directory))
        respond(503, ['error' => 'No se pudo preparar el almacenamiento privado.']);
    return $directory;
}

function writeOtpState(string $path, array $state): void {
    $part = dirname($path) . '/.tmp-' . bin2hex(random_bytes(12));
    $json = json_encode($state, JSON_THROW_ON_ERROR);
    if (@file_put_contents($part, $json) !== strlen($json) || !@chmod($part, 0600) || !@rename($part, $path)) {
        @unlink($part);
        respond(503, ['error' => 'No se pudo guardar el acceso.']);
    }
}

function otpRequest(string $token, string $action): never {
    if ($token === '' || !hash_equals($token, $_SERVER['HTTP_X_WATITA_TOKEN'] ?? ''))
        respond(403, ['error' => 'La sesión caducó. Actualiza la página.']);
    if ($action === 'otp_logout') {
        unset($_SESSION['watita_demo_account'], $_SESSION['otp_email']);
        if (!session_regenerate_id(true)) respond(503, ['error' => 'No se pudo renovar la sesión.']);
        session_write_close();
        respond(200, ['ok' => true]);
    }
    $input = $_POST['email'] ?? '';
    $email = is_string($input) ? strtolower(trim($input)) : '';
    if (strlen($email) > 254 || !filter_var($email, FILTER_VALIDATE_EMAIL))
        respond(400, ['error' => 'Introduce un correo válido.']);
    $now = time();
    if ($action === 'otp_verify' && ($_SESSION['otp_email'] ?? '') !== $email)
        respond(400, ['error' => 'Solicita primero un código para este correo.']);
    $recent = array_values(array_filter($_SESSION['otp_requests'] ?? [], static fn($t) => $t > $now - 3600));
    if ($action === 'otp_send' && count($recent) >= 12)
        respond(429, ['error' => 'Demasiadas solicitudes. Inténtalo más tarde.']);
    $directory = otpDirectory();
    $lockPath = $directory . '/otp.lock';
    $lock = is_link($lockPath) ? false : @fopen($lockPath, 'c');
    if (!$lock || !flock($lock, LOCK_EX))
        respond(503, ['error' => 'El acceso está ocupado. Inténtalo de nuevo.']);
    $path = $directory . '/' . hash('sha256', $email) . '.json';
    if (is_link($path)) respond(503, ['error' => 'No se pudo leer el acceso.']);
    $state = is_file($path) ? json_decode((string) @file_get_contents($path), true) : [];
    if (!is_array($state)) respond(503, ['error' => 'No se pudo leer el acceso.']);
    $locked = (int) ($state['locked_until'] ?? 0);
    if ($locked > $now)
        respond(429, ['error' => 'Bloqueado durante una hora por cinco intentos incorrectos.', 'locked_until' => $locked]);
    if ($locked) {
        unset($state['locked_until']);
        $state['failures'] = 0;
    }
    if ($action === 'otp_send') {
        $next = (int) ($state['last_sent'] ?? 0) + 60;
        if ($next > $now) respond(429, ['error' => 'Espera antes de solicitar otro código.', 'resend_at' => $next]);
        $code = (string) random_int(100000, 999999);
        $state['hash'] = password_hash($code, PASSWORD_DEFAULT);
        $state['session'] = hash('sha256', $token);
        $state['expires'] = $now + 300;
        $state['last_sent'] = $now;
        writeOtpState($path, $state);
        $_SESSION['otp_email'] = $email;
        $recent[] = $now;
        $_SESSION['otp_requests'] = $recent;
        session_write_close();
        respond(200, ['ok' => true, 'demo_code' => $code, 'expires_at' => $state['expires'], 'resend_at' => $now + 60]);
    }
    $code = $_POST['code'] ?? '';
    if (!is_string($code) || !preg_match('/\A[0-9]{6}\z/', $code))
        respond(400, ['error' => 'Introduce los seis dígitos.']);
    if (empty($state['hash']) || ($state['expires'] ?? 0) <= $now || ($state['session'] ?? '') !== hash('sha256', $token))
        respond(400, ['error' => 'Código vencido o sustituido. Solicita otro código.']);
    if (!password_verify($code, $state['hash'])) {
        $state['failures'] = (int) ($state['failures'] ?? 0) + 1;
        if ($state['failures'] >= 5) {
            $state['locked_until'] = $now + 3600;
            unset($state['hash'], $state['expires'], $state['session']);
        }
        writeOtpState($path, $state);
        respond($state['failures'] >= 5 ? 429 : 401, [
            'error' => $state['failures'] >= 5 ? 'Bloqueado durante una hora.' : 'Código incorrecto.',
            'locked_until' => $state['locked_until'] ?? 0
        ]);
    }
    $state['id'] ??= bin2hex(random_bytes(16));
    $state['failures'] = 0;
    unset($state['hash'], $state['expires'], $state['session'], $state['locked_until']);
    writeOtpState($path, $state);
    $base = preg_replace('/[^a-z0-9._-]/', '', explode('@', $email, 2)[0]) ?: 'usuario';
    $base = substr($base, 0, 24);
    $name = trim(preg_replace('/[._-]+/', ' ', $base)) ?: 'Usuario';
    $account = ['id' => $state['id'], 'email' => $email, 'username' => $base, 'name' => $name];
    if (!session_regenerate_id(true)) respond(503, ['error' => 'No se pudo renovar la sesión.']);
    $_SESSION['watita_demo_account'] = $account;
    unset($_SESSION['otp_email']);
    session_write_close();
    respond(200, ['ok' => true, 'account' => $account]);
}
