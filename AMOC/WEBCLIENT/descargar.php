<?php
declare(strict_types=1);
require __DIR__ . '/php/base.php';
session_write_close();
require_once __DIR__ . '/php/config.php';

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
    '/AMOC_Anfitrion.py', '/AMOC_Anfitrion_Windows.py' => 'anfitrion',
    '/AMOC_Anfitrion_PC_zip.zip', '/AMOC_Anfitrion_PC.zip' => 'paquete',
    '' => $_GET['archivo'] ?? 'anfitrion',
    default => null,
};
if ($archivo === 'apk') {
    $nombre = 'OmniControl.apk';
    $tipo = 'application/vnd.android.package-archive';
} elseif ($archivo === 'paquete') {
    $nombre = 'AMOC_Anfitrion_PC.zip';
    $tipo = 'application/zip';
} elseif ($archivo === 'anfitrion') {
    $nombre = 'AMOC_Anfitrion_Windows.py';
    $tipo = 'application/octet-stream';
} else {
    fail('Archivo no disponible.', 404);
}

// El APK está en AMOC y los archivos del anfitrión en ANFITRIONPC.
$base = readConfig('amoc.json')['update_url'] ?? null;
if (!is_string($base) || !preg_match('~\Ahttps://raw\.githubusercontent\.com/mobatfb/archmoba-dev/[A-Za-z0-9][A-Za-z0-9_.-]*(?:/[A-Za-z0-9_-]+)+/?\z~D', $base)) {
    fail('Origen de descargas no válido en config/amoc.json.', 503);
}
if ($archivo === 'paquete') {
    if (!preg_match('~\\Ahttps://raw\\.githubusercontent\\.com/mobatfb/archmoba-dev/([A-Za-z0-9][A-Za-z0-9_.-]*)/([A-Za-z0-9_/-]+)/?\\z~D', $base, $match)) {
        fail('Origen del anfitrión no válido.', 503);
    }
    $branch = $match[1];
    $prefix = rtrim($match[2], '/') . '/ANFITRIONPC/';
    if (str_contains($prefix, '..') || str_contains($prefix, '//')) fail('Ruta no válida.', 503);
    $api = 'https://api.github.com/repos/mobatfb/archmoba-dev';
    [$code, $commit] = requestHttps($api . '/commits/' . $branch,
        ['Accept: application/vnd.github.sha'], null, 128, 12);
    $commit = trim($commit);
    if ($code !== 200 || !preg_match('/^[a-f0-9]{40}$/D', $commit)) {
        fail('No se pudo consultar la versión del anfitrión en GitHub. Inténtalo más tarde.', 502);
    }
    [$code, $listing] = requestHttps($api . '/git/trees/' . $commit . '?recursive=1',
        ['Accept: application/vnd.github+json'], null, 12000000, 20);
    $tree = json_decode($listing, true);
    if ($code !== 200 || !is_array($tree) || ($tree['truncated'] ?? true) !== false
        || !preg_match('/^[a-f0-9]{40}$/D', $tree['sha'] ?? '') || !is_array($tree['tree'] ?? null)) {
        fail('No se pudo obtener la lista completa de archivos del anfitrión.', 502);
    }
    $files = [];
    foreach ($tree['tree'] as $entry) {
        $path = $entry['path'] ?? '';
        if (!is_string($path) || !str_starts_with($path, $prefix)) continue;
        $relative = substr($path, strlen($prefix));
        if (!in_array($relative, ['AMOC_Anfitrion_Windows.py', 'AMOC_Anfitrion_Linux.py', 'Instalador_Omni_AI.py', 'OmniIA_Modo_Ahorro_Ethernet.py'], true)
            && !preg_match('~\\Aherramientas/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+\\.py\\z~D', $relative)) continue;
        if (($entry['type'] ?? '') !== 'blob' || !in_array($entry['mode'] ?? '', ['100644','100755'], true)
            || !preg_match('/^[a-f0-9]{40}$/D', $entry['sha'] ?? '') || isset($files[$relative])) {
            fail('Archivo de anfitrión no válido.', 502);
        }
        $files[$relative] = $entry['sha'];
    }
    foreach (['AMOC_Anfitrion_Windows.py','AMOC_Anfitrion_Linux.py','Instalador_Omni_AI.py','OmniIA_Modo_Ahorro_Ethernet.py','herramientas/__init__.py','herramientas/registro.py',
              'herramientas/reloj.py','herramientas/buscador.py','herramientas/calculo.py',
              'herramientas/lector_web.py','herramientas/python_limitado.py'] as $required) {
        if (!isset($files[$required])) fail('Falta un archivo necesario para el anfitrión.', 502);
    }
    if (count($files) > 200) fail('Demasiados archivos para el paquete.', 502);
    ksort($files);
    $local = '';
    $central = '';
    foreach ($files as $relative => $sha) {
        $url = 'https://raw.githubusercontent.com/mobatfb/archmoba-dev/' . $commit . '/' . $prefix . $relative;
        [$code, $data] = requestHttps($url, ['Accept: application/octet-stream'], null, 8388608, 20);
        if ($code !== 200 || sha1('blob ' . strlen($data) . "\0" . $data) !== $sha) {
            fail('No se pudo verificar un archivo del anfitrión. Inténtalo de nuevo.', 502);
        }
        $size = strlen($data);
        $crc = crc32($data);
        $length = strlen($relative);
        $offset = strlen($local);
        // ZIP sin compresión, con el índice al final. No necesita ZipArchive.
        $local .= pack('VvvvvvVVVvv', 0x04034b50, 20, 0, 0, 0, 33, $crc, $size, $size, $length, 0) . $relative . $data;
        $central .= pack('VvvvvvvVVVvvvvvVV', 0x02014b50, 20, 20, 0, 0, 0, 33, $crc, $size, $size,
            $length, 0, 0, 0, 0, 0, $offset) . $relative;
        if (strlen($local) > 33554432) fail('El paquete supera el tamaño permitido.', 502);
    }
    $contenido = $local . $central . pack('VvvvvVVv', 0x06054b50, 0, 0, count($files), count($files),
        strlen($central), strlen($local), 0);
} else {
    $url = rtrim($base, '/') . ($archivo === 'anfitrion' ? '/ANFITRIONPC/' : '/') . $nombre;
    [$code, $contenido] = requestHttps($url, ['Accept: application/octet-stream'], null,
        $archivo === 'apk' ? 32 * 1024 * 1024 : 8388608, $archivo === 'apk' ? 45 : 20);
    if ($code !== 200 || $contenido === '') {
        fail('No se pudo descargar el archivo desde GitHub. Inténtalo de nuevo.', 502);
    }
}
header('Content-Type: ' . $tipo);
header('Content-Disposition: attachment; filename="' . $nombre . '"');
header('Content-Length: ' . strlen($contenido));
echo $contenido;
