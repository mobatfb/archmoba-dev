<?php
declare(strict_types=1);

// El índice privado solo localiza los perfiles que participan en la comunidad.
// El único registro de cada publicación, favorito o seguimiento es perfil.json.
// Así se confirma en la misma escritura atómica que los cambios de la cuenta.
function registrarParticipante(string $raiz, string $dir, array &$p): void {
    if (isset($p['socialId'])) return;
    $id = 'u' . bin2hex(random_bytes(10));
    guardarPerfil(carpeta($raiz . '/comunidad') . '/' . $id . '.json', ['perfil' => basename($dir)]);
    $p['socialId'] = $id;
}

function participante(string $raiz, string $id): ?array {
    if (!preg_match('/\Au[a-f0-9]{20}\z/', $id)) return null;
    $entrada = $raiz . '/comunidad/' . $id . '.json';
    if (!is_file($entrada)) return null;
    $nombre = json_decode(file_get_contents($entrada), true)['perfil'] ?? null;
    if (!is_string($nombre) || !preg_match('/\A[a-f0-9]{64}\z/', $nombre)) return null;
    $dir = $raiz . '/' . $nombre;
    if (!is_file($dir . '/perfil.json')) return null;
    try {
        $perfil = leerPerfil($dir . '/perfil.json');
    } catch (JsonException | Aviso $e) {
        // Un archivo dañado no debe impedir que se abran los demás perfiles.
        error_log('WATITA: perfil de comunidad no disponible ' . $id);
        return null;
    }
    if (($perfil['socialId'] ?? null) !== $id || !is_array($perfil['likes'] ?? null)
        || !is_array($perfil['shared'] ?? null) || !is_string($perfil['name'])) return null;
    return [$dir, $perfil];
}

// «shared» de las versiones previas se mostraba solo al dueño. Requiere
// confirmación nueva antes de aparecer en otros navegadores o cuentas.
function publicarMezcla(array &$p, string $clave): void {
    comprobar(isset($p['socialId']) && str_starts_with($clave, 'm') &&
        in_array($clave, $p['shared'], true) && revelada($p, $clave),
        'Elige una mezcla tuya que esté disponible.', 409);
    if (isset($p['publicadas'][$clave])) return;
    $p['publicadas'][$clave] = [
        'id' => 'v' . substr($p['socialId'], 1) . '_' . bin2hex(random_bytes(10)),
        'fecha' => microtime(true),
    ];
    // La última publicación aporta la foto de perfil.
    $p['shared'] = array_values(array_diff($p['shared'], [$clave]));
    $p['shared'][] = $clave;
}

function esPublica(array $p, string $clave): bool {
    return isset($p['publicadas'][$clave]['id']) && str_starts_with($clave, 'm')
        && in_array($clave, $p['shared'], true) && revelada($p, $clave);
}

function servirPublicacion(string $raiz, string $id): void {
    comprobar((bool)preg_match('/\Av([a-f0-9]{20})_[a-f0-9]{20}\z/', $id, $partes),
        'Publicación no disponible.', 404);
    $datos = participante($raiz, 'u' . $partes[1]);
    comprobar($datos !== null, 'Publicación no disponible.', 404);
    [$dir, $autor] = $datos;
    foreach ($autor['publicadas'] ?? [] as $clave => $post) {
        if ($post['id'] === $id && esPublica($autor, $clave)) {
            servirVideo($dir, $autor, $clave);
        }
    }
    throw new Aviso('Publicación no disponible.', 404);
}

function comunidad(string $raiz, array $yo): array {
    $autores = $posts = $votos = $fans = [];
    foreach (glob($raiz . '/comunidad/u*.json') ?: [] as $archivo) {
        $id = basename($archivo, '.json');
        $datos = participante($raiz, $id);
        if ($datos === null) continue;
        [$dir, $p] = $datos;
        $mio = $id === ($yo['socialId'] ?? '');
        foreach ($p['following'] ?? [] as $seguido) {
            if (str_starts_with($seguido, 'u')) $fans[$seguido] = ($fans[$seguido] ?? 0) + 1;
        }
        foreach ($p['likes'] as $clave) {
            $voto = $p['publicadas'][$clave]['id'] ?? $clave;
            if (str_starts_with($voto, 'v')) $votos[$voto] = ($votos[$voto] ?? 0) + 1;
        }
        // Solo se proyectan alias, cifras públicas y datos de reproducción. El
        // correo, los viajes, las rutas y las listas privadas quedan en el servidor.
        $alias = preg_match('/\A[a-zA-Z0-9_ñÑ.]{1,32}\z/u', $p['name']) ? $p['name'] : 'viajero';
        foreach ($p['publicadas'] ?? [] as $clave => $post) {
            if (!esPublica($p, $clave)) continue;
            $camara = isset($p['clips'][$clave]);
            if ($camara && !is_file($dir . '/' . $clave . '.' . $p['clips'][$clave])) continue;
            $key = $mio ? $clave : $post['id'];
            $posts[$key] = [
                'author' => $id, 'owner' => $alias, 'fecha' => $post['fecha'],
                'v' => (int)substr($clave, 1) % 4, 'camara' => $camara,
                'likes' => 0, 'comunidad' => true,
            ];
            if (!$mio) $autores[$id] = ['alias' => $alias, 'comunidad' => true];
        }
    }
    uasort($posts, static fn($a, $b) => $b['fecha'] <=> $a['fecha']);
    $orden = [];
    foreach ($posts as $key => &$item) {
        $id = $item['author'];
        $voto = $yo['publicadas'][$key]['id'] ?? $key;
        $item['likes'] = $votos[$voto] ?? 0;
        if (isset($autores[$id]) && !isset($orden[$id])) {
            $orden[$id] = $autores[$id] + ['cover' => $key, 'fans' => $fans[$id] ?? 0];
        }
        unset($item['fecha']);
    }
    unset($item);
    return ['autores' => $orden, 'posts' => $posts, 'seguidores' => $fans[$yo['socialId'] ?? ''] ?? 0];
}
