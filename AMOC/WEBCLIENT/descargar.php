<?php
declare(strict_types=1);
require __DIR__ . '/php/base.php';
session_write_close();

if ($_SERVER['REQUEST_METHOD'] !== 'GET') {
    header('Allow: GET');
    fail('Se requiere GET.', 405);
}

// Algunos WebView toman el nombre del último segmento de la URL.
// Admitir también los enlaces antiguos sin permitir rutas arbitrarias.
$ruta = $_SERVER['PATH_INFO'] ?? '';
if ($ruta === '') {
    $path = explode('?', $_SERVER['REQUEST_URI'] ?? '', 2)[0];
    $partes = explode('/descargar.php/', $path, 2);
    $ruta = isset($partes[1]) ? '/' . $partes[1] : '';
}
$archivo = match ($ruta) {
    '/OmniControl.apk' => 'apk',
    '/AMOC_Anfitrion.py' => 'anfitrion',
    '' => $_GET['archivo'] ?? 'anfitrion',
    default => null,
};
if ($archivo === 'apk') {
    $nombre = 'OmniControl.apk';
    $tipo = 'application/vnd.android.package-archive';
} elseif ($archivo === 'anfitrion') {
    $nombre = 'AMOC_Anfitrion.py';
    $tipo = 'application/octet-stream';
} else {
    fail('Archivo no disponible.', 404);
}

$url = 'https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/AMOC/' . $nombre;
[$code, $contenido] = requestHttps($url, ['Accept: application/octet-stream'], null,
    $archivo === 'apk' ? 32 * 1024 * 1024 : 8388608, $archivo === 'apk' ? 45 : 20);
if ($code !== 200 || $contenido === '') {
    fail('No se pudo descargar el archivo desde GitHub. Inténtalo de nuevo.', 502);
}

header('Content-Type: ' . $tipo);
header('Content-Disposition: attachment; filename="' . $nombre . '"');
header('Content-Length: ' . strlen($contenido));
echo $contenido;
