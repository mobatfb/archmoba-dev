<?php
declare(strict_types=1);
require __DIR__ . '/php/base.php';

$data = checkPost('application/octet-stream', 320);
$url = $_SESSION['target'] ?? '';
if (!tunnel($url) || !isset($_SESSION['ticket'])
    || !hash_equals($_SESSION['ticket'], $_SERVER['HTTP_X_AM_TICKET'] ?? '')) {
    fail('Actualiza el enlace de AM Link.', 401);
}
// Liberar la sesión antes de esperar al túnel permite solapar los lotes.
session_write_close();
$route = $_GET['ruta'] ?? '';
$allowed = ['modo', 'mouse', 'teclado', 'mando', 'mouse/abrir', 'teclado/abrir', 'mando/abrir'];
if (!in_array($route, $allowed, true)) fail('Ruta inválida.', 404);
$signature = $_SERVER['HTTP_X_AM_FIRMA'] ?? '';
if (!preg_match('/^[a-f0-9]{64}$/D', $signature)) fail('Firma inválida.', 403);
$headers = ['Content-Type: application/octet-stream', 'Accept: application/octet-stream', "X-AM-Firma: $signature"];
if ($route === 'modo') {
    $order = $_SERVER['HTTP_X_AM_ORDEN'] ?? '';
    if (strlen($data) !== 1 || ord($data) > 4 || !preg_match('/^[a-f0-9]{24}\.[1-9a-f][a-f0-9]{0,15}$/D', $order)) {
        fail('Orden inválida.');
    }
    $headers[] = "X-AM-Orden: $order";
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
    fail('El anfitrión no aceptó la solicitud.', in_array($code, [400, 403, 409, 410, 429], true) ? $code : 502);
}
header('Content-Type: application/octet-stream');
echo $response;
