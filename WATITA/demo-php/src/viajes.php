<?php
declare(strict_types=1);

// El reloj de demostración empieza a las 21 h. Adelantarlo afecta solo al perfil actual.
function ahora(array $p): int {
    return 75600 + $p['skip'] + max(0, time() - $p['start']);
}

function actualizar(array &$p): void {
    $idx = array_key_last($p['trips']);
    if ($idx === null) return;
    $t = &$p['trips'][$idx];
    if ($t['closed']) return;
    $hora = ahora($p);
    while (isset($t['times'][$t['turn']]) && $hora >= $t['times'][$t['turn']] + 180) {
        $t['turn']++;
    }
    if ($hora >= $t['end']) {
        $t['closed'] = true;
        $t['closedAt'] = $t['end'];
    }
}

function revelada(array $p, string $key): bool {
    if (isset(MUESTRAS[$key])) return true;
    if (!preg_match('/\Am(0|[1-9][0-9]{0,8})\z/', $key)) return false;
    $n = (int)substr($key, 1);
    foreach ($p['trips'] as $t) {
        $ultimo = $t['first'] + $t['count'] - ($t['closed'] ? 0 : 1);
        if ($n >= $t['first'] && $n < $ultimo) return true;
    }
    return false;
}

function modificar(array &$p, string $accion, array $entrada, array $red = []): void {
    $hora = ahora($p);
    comprobar($p['name'] !== '', 'Selecciona una cuenta de prueba.', 409);
    if ($accion === 'seguir') {
        $id = $entrada['id'] ?? '';
        $seguir = $entrada['seguir'] ?? '';
        comprobar(is_string($id) && (isset(CREADORES[$id]) || isset($red['autores'][$id])),
            'Elige un perfil disponible.');
        comprobar(in_array($seguir, ['0', '1'], true), 'Elige si quieres seguir el perfil.');
        $lista = $p['following'] ?? [];
        if ($seguir === '1') {
            if (!in_array($id, $lista, true)) $lista[] = $id;
        } else {
            $lista = array_values(array_diff($lista, [$id]));
        }
        $p['following'] = $lista;
        return;
    }
    if ($accion === 'favorita' || $accion === 'compartir') {
        $key = $entrada['id'] ?? '';
        comprobar(is_string($key) && (revelada($p, $key)
            || ($accion === 'favorita' && isset($red['posts'][$key]))),
            'La mezcla aún no está disponible.', 409);
        $favorita = in_array($key, $p['likes'], true);
        if ($accion === 'favorita') {
            if ($favorita) {
                $p['likes'] = array_values(array_diff($p['likes'], [$key]));
            } else {
                $p['likes'][] = $key;
            }
        } else {
            comprobar(($favorita || in_array($key, $p['shared'], true)) && str_starts_with($key, 'm'),
                'Primero dale Me gusta a una mezcla tuya.');
            if (!in_array($key, $p['shared'], true)) $p['shared'][] = $key;
        }
        return;
    }
    $idx = array_key_last($p['trips']);
    if ($accion === 'viaje') {
        $horas = $entrada['horas'] ?? '';
        comprobar(in_array($horas, ['1','3','6'], true), 'Elige 1, 3 o 6 horas.');
        // actualizar() cierra los viajes vencidos antes de procesar la acción.
        comprobar($idx === null || $p['trips'][$idx]['closed'],
            'Ya hay un viaje activo. Termínalo antes de iniciar otro.', 409);
        $len = (int)$horas * 3600;
        $cantidad = $horas === '1' ? 3 : 4;
        $avisos = [$hora];
        for ($j = 1; $j < $cantidad; $j++) {
            $avisos[] = $hora + (int)round(($j + random_int(-23, 22) / 100) * $len / $cantidad);
        }
        $p['trips'][] = ['start' => $hora, 'end' => $hora + $len, 'times' => $avisos,
            'first' => array_sum(array_column($p['trips'], 'count')),
            'turn' => 0, 'count' => 0, 'closed' => false];
        return;
    }
    comprobar($idx !== null, 'No hay ningún viaje.', 409);
    $t = &$p['trips'][$idx];
    comprobar(!$t['closed'], 'Este viaje ya terminó.', 409);
    if ($accion === 'cerrar') {
        $t['closed'] = true;
        $t['closedAt'] = $hora;
        return;
    }
    $aviso = $t['times'][$t['turn']] ?? null;
    if ($accion === 'adelantar') {
        $p['skip'] += max(0, ($aviso ?? $t['end']) - $hora);
        actualizar($p);
        return;
    }
    comprobar($aviso !== null && $aviso <= $hora && $hora < $aviso + 180,
        'El aviso no está activo. Vuelve a tu perfil para ver el siguiente.', 409);
    if ($accion === 'omitir') {
        $p['skip'] += $aviso + 180 - $hora;
        $t['turn']++;
        return;
    }
    comprobar($accion === 'toma', 'Acción desconocida.', 400);
    comprobar(($entrada['turno'] ?? '') === (string)$t['turn'], 'El turno cambió. Actualiza tu viaje.', 409);
    comprobar(in_array($entrada['modo'] ?? null, ['escena', 'camara'], true), 'Elige el tipo de toma.');
    $t['count']++;
    $t['turn']++;
}
