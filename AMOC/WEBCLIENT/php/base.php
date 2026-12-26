<?php
declare(strict_types=1);

header('X-Content-Type-Options: nosniff');
header('Referrer-Policy: no-referrer');
header('X-Frame-Options: DENY');
header("Content-Security-Policy: default-src 'self'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'; object-src 'none'; img-src 'self' data: blob:; media-src 'self' blob:; frame-src blob:; style-src 'self' 'unsafe-inline'; script-src 'self'; connect-src 'self'");
header('Permissions-Policy: camera=(), microphone=(self), geolocation=()');

$secure = (!empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off')
       || (int)($_SERVER['SERVER_PORT'] ?? 0) === 443;
if (!$secure) {
    http_response_code(403);
    exit('Abre OmniControl con HTTPS. Activa el certificado SSL en cPanel.');
}
ini_set('display_errors', '0');
ini_set('session.use_strict_mode', '1');
ini_set('session.use_only_cookies', '1');
$folder = rtrim(dirname($_SERVER['SCRIPT_NAME']), '/') . '/';
session_name('AMOC' . substr(hash('sha256', $folder), 0, 12));
session_set_cookie_params(['path' => $folder, 'secure' => true, 'httponly' => true, 'samesite' => 'Strict']);
session_start();
header('Cache-Control: no-store, private');
$_SESSION['csrf'] ??= bin2hex(random_bytes(24));

function reply(array $result, int $code = 200): never
{
    http_response_code($code);
    header('Content-Type: application/json; charset=utf-8');
    echo json_encode($result, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    exit;
}

function fail(string $message, int $code = 400): never
{
    reply(['error' => $message], $code);
}

function checkPost(string $type, int $limit): string
{
    if ($_SERVER['REQUEST_METHOD'] !== 'POST') {
        header('Allow: POST');
        fail('Se requiere POST.', 405);
    }
    if (!hash_equals($_SESSION['csrf'], $_SERVER['HTTP_X_AM_CSRF'] ?? '')
        || ($_SERVER['HTTP_SEC_FETCH_SITE'] ?? 'same-origin') !== 'same-origin') {
        fail('Sesión vencida. Recarga la página.', 401);
    }
    if (strtolower(trim(explode(';', $_SERVER['CONTENT_TYPE'] ?? '')[0])) !== $type) {
        fail('Tipo de contenido incorrecto.', 415);
    }
    $body = file_get_contents('php://input', false, null, 0, $limit + 1);
    if ($body === false || $body === '' || strlen($body) > $limit) {
        fail('Tamaño de solicitud incorrecto.', 413);
    }
    return $body;
}

function tunnel(string $url): bool
{
    return preg_match('~\Ahttps://(?!api\.|www\.)[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.trycloudflare\.com\z~D', $url) === 1;
}

// El destino procede exclusivamente de la configuración permitida o de AM Link.
function requestHttps(string $url, array $headers, ?string $body = null, int $limit = 65536, int $timeout = 8,
                      ?callable $onChunk = null): array
{
    if (!function_exists('curl_init')) {
        fail('Activa la extensión cURL de PHP en cPanel.', 503);
    }
    $buffer = '';
    $received = 0;
    $curl = curl_init($url);
    curl_setopt_array($curl, [
        CURLOPT_PROTOCOLS => CURLPROTO_HTTPS,
        CURLOPT_SSL_VERIFYPEER => true, CURLOPT_SSL_VERIFYHOST => 2,
        CURLOPT_FOLLOWLOCATION => false, CURLOPT_MAXREDIRS => 0,
        CURLOPT_CONNECTTIMEOUT => 3, CURLOPT_TIMEOUT => $timeout,
        CURLOPT_USERAGENT => 'ArchMoba-OmniControl/Web',
        CURLOPT_HTTPHEADER => array_merge(['Cache-Control: no-store', 'Expect:'], $headers),
        CURLOPT_WRITEFUNCTION => static function ($handle, string $chunk) use (&$buffer, &$received, $limit, $onChunk): int {
            $received += strlen($chunk);
            if ($received > $limit) return 0;
            if ($onChunk && curl_getinfo($handle, CURLINFO_HTTP_CODE) === 200) {
                return $onChunk($chunk);
            }
            $buffer .= $chunk;
            return strlen($chunk);
        },
    ]);
    if ($body !== null) {
        curl_setopt($curl, CURLOPT_POST, true);
        curl_setopt($curl, CURLOPT_POSTFIELDS, $body);
    }
    $ok = curl_exec($curl);
    $status = (int)curl_getinfo($curl, CURLINFO_HTTP_CODE);
    return [$ok === false ? 0 : $status, $buffer];
}
