<?php
declare(strict_types=1);

// php WATITA/tests/comunidad-php.php. Solo usa perfiles en un directorio temporal.
if (PHP_SAPI !== 'cli') exit;
foreach (['almacen', 'creadores', 'viajes', 'comunidad'] as $modulo) {
    require dirname(__DIR__) . '/demo-php/src/' . $modulo . '.php';
}

function verificar(bool $ok, string $mensaje): void {
    if (!$ok) throw new RuntimeException($mensaje);
}
function mezclaDePrueba(string $nombre): array {
    $perfil = ['name' => $nombre, 'rev' => 1, 'start' => time(), 'skip' => 0,
        'trips' => [], 'clips' => [], 'likes' => [], 'shared' => []];
    modificar($perfil, 'viaje', ['horas' => '1']);
    modificar($perfil, 'toma', ['turno' => '0', 'modo' => 'escena']);
    modificar($perfil, 'cerrar', []);
    modificar($perfil, 'favorita', ['id' => 'm0']);
    modificar($perfil, 'compartir', ['id' => 'm0']);
    return $perfil;
}

$raiz = carpeta(sys_get_temp_dir() . '/watita-prueba-' . bin2hex(random_bytes(12)));
try {
    $a = mezclaDePrueba('verde');
    $b = mezclaDePrueba('azul');
    $dirA = carpeta($raiz . '/' . hash('sha256', 'a'));
    $dirB = carpeta($raiz . '/' . hash('sha256', 'b'));
    registrarParticipante($raiz, $dirA, $a);
    guardarPerfil($dirA . '/perfil.json', $a);
    verificar(comunidad($raiz, $b)['posts'] === [], 'La publicación anterior requiere confirmación');

    publicarMezcla($a, 'm0');
    $primera = $a['publicadas']['m0'];
    publicarMezcla($a, 'm0');
    verificar($primera === $a['publicadas']['m0'], 'Se duplicó o reordenó la mezcla');
    guardarPerfil($dirA . '/perfil.json', $a);
    $red = comunidad($raiz, $b);
    $id = $primera['id'];
    verificar(array_keys($red['posts']) === [$id], 'La segunda cuenta no ve la mezcla');
    verificar($red['posts'][$id]['owner'] === 'verde', 'Autor incorrecto');
    verificar(array_diff(array_keys($red['posts'][$id]),
        ['owner', 'author', 'v', 'camara', 'likes', 'comunidad']) === [], 'Datos privados en el feed');
    verificar(array_keys(comunidad($raiz, $a)['posts']) === ['m0'], 'Se duplicó la mezcla propia');

    registrarParticipante($raiz, $dirB, $b);
    modificar($b, 'favorita', ['id' => $id], $red);
    modificar($b, 'seguir', ['id' => $a['socialId'], 'seguir' => '1'], $red);
    guardarPerfil($dirB . '/perfil.json', $b);
    $vista = comunidad($raiz, $a);
    verificar($vista['seguidores'] === 1 && $vista['posts']['m0']['likes'] === 2, 'Faltan reacciones');
    verificar(count($vista['posts']) === 1 && !$vista['autores'], 'Interactuar no debe publicar');
    usleep(2000);
    publicarMezcla($b, 'm0');
    guardarPerfil($dirB . '/perfil.json', $b);
    $idB = $b['publicadas']['m0']['id'];
    verificar($idB !== $id, 'Dos cuentas comparten un identificador');
    verificar(array_keys(comunidad($raiz, [])['posts']) === [$idB, $id], 'Orden de publicación incorrecto');
    verificar(array_keys(comunidad($raiz, $b)['posts']) === ['m0', $id], 'Colisión de mezclas');
    modificar($b, 'favorita', ['id' => $id], $red);
    modificar($b, 'seguir', ['id' => $a['socialId'], 'seguir' => '0'], $red);
    guardarPerfil($dirB . '/perfil.json', $b);
    $vista = comunidad($raiz, $a);
    verificar($vista['seguidores'] === 0 && $vista['posts']['m0']['likes'] === 1, 'Reacciones sin actualizar');
    echo "OK · Privacidad, confirmación, perfiles distintos, orden y reacciones compartidas.\n";
} finally {
    foreach (glob($raiz . '/*/*.json') ?: [] as $archivo) unlink($archivo);
    foreach (glob($raiz . '/*', GLOB_ONLYDIR) ?: [] as $carpeta) rmdir($carpeta);
    rmdir($raiz);
}
