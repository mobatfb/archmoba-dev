<?php
declare(strict_types=1);

// php WATITA/tests/notificaciones-php.php. Todos los datos son temporales.
if (PHP_SAPI !== 'cli') exit;
foreach (['almacen', 'creadores', 'viajes', 'comunidad', 'notificaciones'] as $modulo) {
    require dirname(__DIR__) . '/demo-php/src/' . $modulo . '.php';
}
function verificar(bool $ok, string $mensaje): void {
    if (!$ok) throw new RuntimeException($mensaje);
}
function reaccion(string $raiz, array &$actor, string $accion, string $id, string $seguir = '1'): void {
    $antes = $actor;
    modificar($actor, $accion, compact('id', 'seguir'), comunidad($raiz, $actor));
    notificarReaccion($raiz, $antes, $actor, $accion, $id);
}

$raiz = carpeta(sys_get_temp_dir() . '/watita-avisos-' . bin2hex(random_bytes(10)));
try {
    $dir = carpeta($raiz . '/' . hash('sha256', 'autor'));
    $otro = carpeta($raiz . '/' . hash('sha256', 'actor'));
    $a = leerPerfil($dir . '/perfil.json');
    $b = $a;
    $a['name'] = 'autor';
    $b['name'] = 'actor';
    registrarParticipante($raiz, $dir, $a);
    registrarParticipante($raiz, $otro, $b);
    modificar($a, 'viaje', ['horas' => '1']);
    modificar($a, 'toma', ['turno' => '0', 'modo' => 'escena']);
    modificar($a, 'cerrar', []);
    modificar($a, 'favorita', ['id' => 'm0']);
    modificar($a, 'compartir', ['id' => 'm0']);
    publicarMezcla($a, 'm0');
    guardarPerfil($dir . '/perfil.json', $a);
    $video = $a['publicadas']['m0']['id'];
    $autor = $a['socialId'];
    reaccion($raiz, $b, 'favorita', $video);
    $primera = leerBandeja($dir);
    verificar(count($primera['lista']) === 1 && $primera['lista'][0]['video'] === 'm0', 'Video incorrecto');
    reaccion($raiz, $b, 'seguir', $autor);
    reaccion($raiz, $b, 'seguir', $autor);
    $bandeja = marcarLeidas($dir, $primera['version']);
    verificar(array_column($bandeja['lista'], 'leida') === [false, true], 'Duplicado o lectura de un aviso nuevo');
    verificar($bandeja['lista'][0]['alias'] === 'actor', 'Alias incorrecto');
    verificar(leerBandeja($otro)['lista'] === [], 'Destinatario incorrecto');
    reaccion($raiz, $b, 'favorita', $video);
    reaccion($raiz, $b, 'seguir', $autor, '0');
    verificar(leerBandeja($dir)['lista'] === [], 'Reacciones retiradas');
    verificar(leerPerfil($dir . '/perfil.json') === $a, 'Se alteró el perfil del autor');
    echo "OK · Avisos privados, lectura simultánea, duplicados y cancelación.\n";
} finally {
    foreach (glob($raiz . '/*/*') ?: [] as $ruta) unlink($ruta);
    foreach (glob($raiz . '/*', GLOB_ONLYDIR) ?: [] as $sub) rmdir($sub);
    rmdir($raiz);
}
