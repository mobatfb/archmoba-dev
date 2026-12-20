<?php
declare(strict_types=1);

// La bandeja privada usa su propio bloqueo. Una reacción de otra cuenta no
// cambia la revisión del viaje, incluso durante una grabación.
function leerBandeja(string $dir): array {
    $ruta = $dir . '/notificaciones.json';
    if (!is_file($ruta)) return ['version' => 0, 'lista' => []];
    $b = json_decode(file_get_contents($ruta), true, 12, JSON_THROW_ON_ERROR);
    comprobar(isset($b['version']) && is_array($b['lista'] ?? null), 'No se pudo abrir Actividad.', 503);
    return $b;
}

function cambiarBandeja(string $dir, callable $cambio): array {
    $lock = bloqueo($dir . '/notificaciones.lock');
    try {
        $b = leerBandeja($dir);
        $lista = $cambio($b['lista'], $b['version'] + 1);
        if ($lista !== $b['lista']) {
            $b['lista'] = array_slice(array_values($lista), 0, 100);
            ++$b['version'];
            guardarPerfil($dir . '/notificaciones.json', $b);
        }
        return $b;
    } finally {
        fclose($lock);
    }
}

function marcarLeidas(string $dir, int $hasta): array {
    // Una reacción que llegó después de abrir la pantalla queda pendiente.
    return cambiarBandeja($dir, static function ($lista) use ($hasta) {
        foreach ($lista as &$n) {
            if ($n['id'] <= $hasta) $n['leida'] = true;
        }
        return $lista;
    });
}

// Solo se invoca tras confirmar la reacción sobre un perfil o video público.
function notificarReaccion(string $raiz, array $antes, array $p, string $accion, string $id): void {
    $gusta = $accion === 'favorita';
    $campo = $gusta ? 'likes' : 'following';
    $activa = in_array($id, $p[$campo] ?? [], true);
    if ($activa === in_array($id, $antes[$campo] ?? [], true)) return;
    $autor = $gusta ? 'u' . substr($id, 1, 20) : $id;
    if ($autor === $p['socialId']) return;
    $datos = participante($raiz, $autor);
    if (!$datos) return;
    [$dir, $perfil] = $datos;
    $video = null;
    if ($gusta) {
        foreach ($perfil['publicadas'] ?? [] as $clave => $post) {
            if ($post['id'] === $id && esPublica($perfil, $clave)) {
                $video = $clave;
                break;
            }
        }
        if ($video === null) return;
    }
    $actor = $p['socialId'];
    $alias = preg_match('/\A[a-zA-Z0-9_ñÑ.]{1,32}\z/u', $p['name']) ? $p['name'] : 'viajero';
    cambiarBandeja($dir, static function ($lista, $numero) use ($activa, $actor, $alias, $video) {
        foreach ($lista as $k => $n) {
            if ($n['actor'] === $actor && $n['video'] === $video) {
                if ($activa) return $lista;
                unset($lista[$k]);
            }
        }
        if ($activa) array_unshift($lista, [
            'id' => $numero, 'actor' => $actor, 'alias' => $alias, 'video' => $video,
            'fecha' => time(), 'leida' => false,
        ]);
        return $lista;
    });
}
