<?php
declare(strict_types=1);

// Ejecutar desde la raíz del repositorio con php WATITA/tests/viajes-php.php.
// Solo utiliza un perfil en memoria y el reloj de la demo.
if (PHP_SAPI !== 'cli') exit;
require dirname(__DIR__) . '/demo-php/src/almacen.php';
require dirname(__DIR__) . '/demo-php/src/creadores.php';
require dirname(__DIR__) . '/demo-php/src/viajes.php';

function verificar(bool $ok, string $mensaje): void {
    if (!$ok) throw new RuntimeException($mensaje);
}
function ejecutar(array &$p, string $accion, array $datos = []): void {
    actualizar($p);
    modificar($p, $accion, $datos);
}
function debeRechazar(array $p, string $accion, array $datos = []): void {
    try {
        ejecutar($p, $accion, $datos);
    } catch (Aviso $e) {
        verificar($e->getCode() === 409, 'Respuesta inesperada');
        return;
    }
    throw new RuntimeException('Se aceptó la acción fuera de turno ' . $accion);
}

$p = ['start' => time(), 'name' => 'ejemplo', 'skip' => 0, 'trips' => [],
    'likes' => [], 'shared' => []];
foreach (['1', '3', '6'] as $n => $horas) {
    ejecutar($p, 'viaje', ['horas' => $horas]);
    $t = $p['trips'][$n];
    verificar($t['end'] - $t['start'] === (int)$horas * 3600, 'Duración incorrecta');
    verificar($t['times'][0] === $t['start'], 'El primer aviso debe ser inmediato');
    verificar(count($t['times']) === ($horas === '1' ? 3 : 4), 'Cantidad de avisos');
    $previo = $t['start'] - 180;
    foreach ($t['times'] as $aviso) {
        verificar($aviso >= $previo + 180 && $aviso + 180 <= $t['end'], 'Avisos fuera de tiempo');
        $previo = $aviso;
    }
    debeRechazar($p, 'viaje', ['horas' => '1']);
    if ($n === 0) {
        ejecutar($p, 'toma', ['turno' => '0', 'modo' => 'escena']);
        debeRechazar($p, 'toma', ['turno' => '0', 'modo' => 'escena']);
        ejecutar($p, 'cerrar');
        verificar(revelada($p, 'm0'), 'Se perdió la mezcla');
        ejecutar($p, 'favorita', ['id' => 'm0']);
    } elseif ($n === 1) {
        verificar($t['start'] < $p['trips'][0]['end'] && $p['skip'] === 0, 'Espera tras cierre manual');
        // Forzar el instante de vencimiento sin cerrar mediante la interfaz.
        $p['skip'] += $t['end'] - ahora($p);
    } else {
        verificar($p['trips'][1]['closed'] && $t['start'] >= $p['trips'][1]['end'],
            'Debió cerrarse el segundo viaje');
        verificar($t['start'] - $p['trips'][1]['end'] < 10, 'Espera tras vencimiento');
        ejecutar($p, 'omitir');
        ejecutar($p, 'adelantar');
        ejecutar($p, 'toma', ['turno' => '1', 'modo' => 'escena']);
        ejecutar($p, 'cerrar');
        debeRechazar($p, 'adelantar');
    }
}
ejecutar($p, 'viaje', ['horas' => '1']);
verificar($p['trips'][3]['first'] === 2 && $p['likes'] === ['m0'] && revelada($p, 'm1'),
    'Las tomas y favoritas deben conservarse');
echo "OK · Cuatro viajes seguidos, avisos, cierres y mezclas.\n";
