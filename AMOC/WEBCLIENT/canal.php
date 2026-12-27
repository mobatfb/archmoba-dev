<?php
declare(strict_types=1);
require __DIR__ . '/php/base.php';

$route = $_GET['ruta'] ?? '';
$data = checkPost('application/octet-stream', in_array($route, ['camara/datos', 'omni-ia/datos'], true) ? 32768 : (in_array($route, ['remoto', 'archivos/datos'], true) ? 8192 : 320));
$url = $_SESSION['target'] ?? '';
if (!tunnel($url) || !isset($_SESSION['ticket'])
    || !hash_equals($_SESSION['ticket'], $_SERVER['HTTP_X_AM_TICKET'] ?? '')) {
    fail('Actualiza el enlace de AM Link.', 401);
}
// Liberar la sesión antes de esperar al túnel permite solapar los lotes.
session_write_close();
$allowed = ['latido', 'omni-ia', 'omni-ia/abrir', 'omni-ia/datos', 'camara', 'camara/abrir', 'camara/datos', 'archivos', 'archivos/abrir', 'archivos/datos', 'remoto', 'remoto/abrir', 'remoto/pantalla', 'modo', 'mouse', 'teclado', 'mando', 'mouse/abrir', 'teclado/abrir', 'mando/abrir'];
if (!in_array($route, $allowed, true)) fail('Ruta inválida.', 404);
$signature = $_SERVER['HTTP_X_AM_FIRMA'] ?? '';
if (!preg_match('/^[a-f0-9]{64}$/D', $signature)) fail('Firma inválida.', 403);
$headers = ['Content-Type: application/octet-stream', 'Accept: application/octet-stream', "X-AM-Firma: $signature"];
if ($route === 'modo') {
    $order = $_SERVER['HTTP_X_AM_ORDEN'] ?? '';
    if (strlen($data) !== 1 || ord($data) > 7 || !preg_match('/^[a-f0-9]{24}\.[1-9a-f][a-f0-9]{0,15}$/D', $order)) {
        fail('Orden inválida.');
    }
    $headers[] = "X-AM-Orden: $order";
} elseif ($route === 'latido') {
    if (strlen($data) !== 16) fail('Señal inválida.');
    [$code, $response] = requestHttps("$url/$route", $headers, $data, 32, 5);
    if ($code !== 200 || strlen($response) !== 32) fail('Anfitrión no disponible.', in_array($code, [403,410,429], true) ? $code : 502);
    header('Content-Type: application/octet-stream');
    echo $response;
    exit;
} elseif ($route === 'omni-ia/datos') {
    // El cuerpo y la respuesta son bloques cifrados. La sesión PHP ya está cerrada.
    if (strlen($data) < 30) fail('Solicitud de Omni IA inválida.');
    header('Cache-Control: private, no-store, no-transform');
    [$code, $response] = requestHttps("$url/$route", $headers, $data, 1024 * 1024, 8);
    if ($code !== 200 || strlen($response) < 20) {
        fail('Omni IA no disponible.', in_array($code, [400,403,404,409,410,424,429], true) ? $code : 502);
    }
    header('Content-Type: application/octet-stream');
    echo $response;
    exit;
} elseif ($route === 'camara/datos') {
    if (strlen($data) < 30) fail('Solicitud de cámara inválida.');
    [$code, $response] = requestHttps("$url/$route", $headers, $data, 512 * 1024, 6);
    if ($code !== 200 || strlen($response) < 20) {
        fail('Cámara no disponible.', in_array($code, [400,403,409,410,429], true) ? $code : 502);
    }
    header('Content-Type: application/octet-stream');
    header('Cache-Control: private, no-store');
    echo $response;
    exit;
} elseif ($route === 'archivos/datos') {
    if (strlen($data) < 28) fail('Solicitud de archivo inválida.');
    // Un bloque cifrado por petición, sin almacenar archivos en cPanel.
    [$code, $response] = requestHttps("$url/$route", $headers, $data, 2 * 1024 * 1024, 25);
    if ($code !== 200 || strlen($response) < 20) {
        fail('No se pudo leer el archivo.', in_array($code, [400,403,409,410,429], true) ? $code : 502);
    }
    header('Content-Type: application/octet-stream');
    echo $response;
    exit;
} elseif ($route === 'remoto/pantalla') {
    // La solicitud FSS añade cuatro bytes para identificar la base.
    if (!in_array(strlen($data), [13,17], true) || ord($data[12]) > 1) fail('Petición de pantalla inválida.');
    // La sesión ya está liberada. Los eventos no esperan a que termine la ráfaga.
    @ini_set('zlib.output_compression', '0');
    while (ob_get_level() && @ob_end_clean()) {}
    $started = false;
    $stream = static function (string $chunk) use (&$started): int {
        if (connection_aborted()) return 0;
        if (!$started) {
            header('Content-Type: application/octet-stream');
            header('Cache-Control: private, no-store, no-transform');
            header('X-Accel-Buffering: no');
            $started = true;
        }
        echo $chunk;
        flush();
        return strlen($chunk);
    };
    // Una ráfaga SMART de 3 s a 15 FPS. Por paquete se incluyen longitud,
    // etiqueta AES-GCM, cabecera FS30, paleta y JPEG máximo.
    $maxBytes = strlen($data) === 17
        ? 45 * (4 + 16 + 32 + 2 + 256 * 3 + 180000)
        : 24 * (524288 + 4);
    [$code] = requestHttps("$url/$route", $headers, $data, $maxBytes, 8, $stream);
    if (!$started) {
        fail('No se pudo recibir la pantalla.', in_array($code, [400,403,409,410,429,503], true) ? $code : 502);
    }
    exit;
} elseif (str_ends_with($route, '/abrir')) {
    if (strlen($data) !== 36) fail('Apertura inválida.');
} else {
    $batch = $_SERVER['HTTP_X_AM_LOTE'] ?? '';
    if (!preg_match('/^[a-f0-9]{1,16}\.[a-f0-9]{1,8}\.[a-f0-9]{1,16}$/D', $batch)) {
        fail('Lote inválido.');
    }
    $headers[] = "X-AM-Lote: $batch";
}
[$code, $response] = requestHttps("$url/$route", $headers, $data, 65536, 5);
if ($route === 'modo' && $code === 204) {
    http_response_code(204);
    exit;
}
if ($code !== 200 || strlen($response) !== (str_ends_with($route, '/abrir') ? 56 : 45)) {
    fail('El anfitrión no aceptó la solicitud.', in_array($code, [400, 403, 409, 410, 424, 429], true) ? $code : 502);
}
header('Content-Type: application/octet-stream');
echo $response;
