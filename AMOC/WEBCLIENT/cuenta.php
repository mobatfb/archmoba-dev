<?php
declare(strict_types=1);
require __DIR__ . '/php/base.php';
require __DIR__ . '/php/config.php';

$data = json_decode(checkPost('application/json', 8192), true, 8);
if (!is_array($data)) fail('Solicitud inválida.');
$action = $data['op'] ?? '';
if ($action === 'salir') {
    unset($_SESSION['target'], $_SESSION['ticket']);
    reply(['ok' => true]);
}
if ($action === 'config') reply(configuration(true));
if ($action !== 'consultar') fail('Operación desconocida.');
$user = $data['username'] ?? '';
$pass = $data['password'] ?? '';
if (!is_string($user) || !is_string($pass) || trim($user) === '' || $pass === ''
    || !preg_match('/^.{1,90}$/uD', trim($user)) || trim($pass) === '' || strlen($pass) > 72) fail('Ingresa tu usuario y contraseña de AM Link.');
unset($_SESSION['target'], $_SESSION['ticket']);
$config = configuration();
if (($data['app'] ?? '') !== $config['app']) fail('La configuración cambió. Recarga la API.', 409);
$payload = json_encode(['app_name' => $config['app'], 'username' => trim($user), 'password' => $pass]);
[$code, $body] = requestHttps($config['api'], ['Content-Type: application/json', 'Accept: application/json'], $payload);
if (in_array($code, [401, 403, 422], true)) reply(['error' => 'Revisa el usuario y la contraseña de AM Link.', 'code' => 'invalid_credentials'], 403);
if ($code === 429) fail('Demasiados intentos. Espera un momento.', 429);
if ($code !== 200) fail('No se obtuvo conexión con AM Link.', 502);
$answer = json_decode($body, true, 16, JSON_BIGINT_AS_STRING);
if (!is_array($answer) || ($answer['status'] ?? null) !== 'success'
    || ($answer['action'] ?? 'read') !== 'read' || !array_key_exists('url_remote', $answer)) {
    fail('AM Link no autorizó la consulta. Revisa tu cuenta.', 403);
}
$remote = $answer['url_remote'] ?? '';
if (!is_string($remote) || strlen($remote) > 512) fail('Enlace no válido.', 502);
$url = strtolower(rtrim(trim($remote), '/'));
if ($url !== '' && !tunnel($url)) fail('AM Link devolvió un túnel no compatible.', 502);
$_SESSION['target'] = $url;
$_SESSION['ticket'] = bin2hex(random_bytes(16));
// Vincula la apertura del historial a la identidad devuelta por AM Link.
$accountId = $answer['user_id'] ?? $answer['id'] ?? null;
$accountName = ($answer['username'] ?? '') !== '' ? $answer['username'] : trim($user);
$identity = null;
if ($accountId !== null) {
    if ((is_string($accountId) || is_int($accountId)) && trim((string)$accountId) !== '') {
        $identity = 'id:' . trim((string)$accountId);
    }
} elseif (is_string($accountName) && trim($accountName) !== '') {
    $identity = 'usuario:' . trim($accountName);
}
reply(['url' => $url, 'ticket' => $_SESSION['ticket'], 'app' => $config['app'], 'cuentaIA' => $identity]);
