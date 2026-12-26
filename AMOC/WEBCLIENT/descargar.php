<?php
declare(strict_types=1);
require __DIR__ . '/php/base.php';
session_write_close();

if ($_SERVER['REQUEST_METHOD'] !== 'GET') {
    header('Allow: GET');
    fail('Se requiere GET.', 405);
}

$url = 'https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/AMOC/AMOC_Anfitrion.py';
[$code, $python] = requestHttps($url, ['Accept: application/octet-stream'], null, 8388608, 20);
if ($code !== 200 || $python === '') {
    fail('No se pudo descargar el anfitrión desde GitHub. Inténtalo de nuevo.', 502);
}

header('Content-Type: application/octet-stream');
header('Content-Disposition: attachment; filename="AMOC_Anfitrion.py"');
header('Content-Length: ' . strlen($python));
echo $python;
