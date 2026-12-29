<?php
declare(strict_types=1);

final class Aviso extends RuntimeException {}

function respuesta(array $datos, int $codigo = 200): void {
    http_response_code($codigo);
    header('Content-Type: application/json; charset=utf-8');
    echo json_encode($datos, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_THROW_ON_ERROR);
    exit;
}

function comprobar(bool $ok, string $mensaje, int $codigo = 422): void {
    if (!$ok) {
        throw new Aviso($mensaje, $codigo);
    }
}

function carpeta(string $ruta): string {
    if (!is_dir($ruta) && !@mkdir($ruta, 0700, true) && !is_dir($ruta)) {
        throw new Aviso('No se pudo crear la carpeta privada. Revisa el permiso de escritura o indica otra ruta en config.php.', 503);
    }
    comprobar(is_writable($ruta), 'La carpeta de WATITA no tiene permiso de escritura.', 503);
    return $ruta;
}

function almacen(array $config): string {
    $web = realpath($_SERVER['DOCUMENT_ROOT'] ?? '');
    comprobar($web !== false && $web !== '/', 'Revisa la raíz pública del hosting.', 503);
    // En dominios adicionales, también hay que salir de public_html.
    $base = preg_replace('~/public_html(?:/.*)?$~', '/public_html', $web);
    $destino = trim((string)$config['datos']);
    if ($destino === '') {
        $destino = dirname($base) . '/watita_datos';
    }
    $padre = realpath(dirname($destino));
    comprobar($padre !== false && str_starts_with($destino, '/') && !is_link($destino)
        && !in_array(basename($destino), ['', '.', '..'], true),
        'Configura en config.php una ruta privada cuyo directorio padre exista.', 503);
    $ruta = $padre . '/' . basename($destino);
    comprobar(!str_starts_with($ruta . '/', $base . '/'), 'Usa una carpeta de datos fuera del directorio público.', 503);
    return carpeta($ruta . '/' . substr(hash('sha256', dirname(__DIR__)), 0, 16));
}

function cookiePerfil(): string {
    return 'watita_' . substr(hash('sha256', dirname(__DIR__)), 0, 12);
}

function identidad(): ?string {
    $token = $_COOKIE[cookiePerfil()] ?? null;
    return is_string($token) && preg_match('/\A[a-f0-9]{64}\z/', $token) ? $token : null;
}

function iniciarNavegador(): void {
    $path = rtrim(dirname($_SERVER['SCRIPT_NAME']), '/') . '/';
    setcookie(cookiePerfil(), identidad() ?? bin2hex(random_bytes(32)), [
        'expires' => time() + 180 * 86400,
        'path' => $path,
        'secure' => !empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off',
        'httponly' => true,
        'samesite' => 'Lax'
    ]);
}

function leerPerfil(string $archivo): array {
    if (!is_file($archivo)) {
        return ['rev' => 0, 'name' => '', 'start' => time(), 'skip' => 0,
            'trips' => [], 'likes' => [], 'shared' => [], 'clips' => []];
    }
    $json = file_get_contents($archivo);
    $perfil = json_decode($json, true, 64, JSON_THROW_ON_ERROR);
    comprobar(is_array($perfil) && isset($perfil['rev'], $perfil['trips'], $perfil['name'], $perfil['clips']),
        'No se pudo abrir tu perfil. Se conservó el archivo original.', 500);
    return $perfil;
}

// El bloqueo abarca lectura, validación y sustitución. No se sobrescribe un perfil a medias.
function bloqueo(string $ruta) {
    $fp = fopen($ruta, 'c');
    comprobar($fp !== false && flock($fp, LOCK_EX), 'No se pudo reservar el almacenamiento. Vuelve a intentar.', 503);
    return $fp;
}

function guardarPerfil(string $archivo, array $perfil): void {
    $tmp = $archivo . '.tmp';
    $texto = json_encode($perfil, JSON_UNESCAPED_UNICODE | JSON_PRETTY_PRINT | JSON_THROW_ON_ERROR);
    if (file_put_contents($tmp, $texto) !== strlen($texto) || !rename($tmp, $archivo)) {
        @unlink($tmp);
        throw new Aviso('El hosting no pudo guardar los cambios. Revisa el espacio disponible.', 507);
    }
}

function recibirVideo(string $clave, string $dir, string $raiz, int $limite): string {
    $file = $_FILES['clip'] ?? [];
    comprobar(($file['error'] ?? null) === UPLOAD_ERR_OK && is_uploaded_file($file['tmp_name']),
        'El hosting no recibió el video. Comprueba el límite de archivos y vuelve a probar.', 413);
    $bytes = (int)$file['size'];
    comprobar($bytes > 256 && $bytes <= 2097152, 'La toma debe ocupar menos de 2 MB. Prueba con una escena local.', 413);
    $inicio = file_get_contents($file['tmp_name'], false, null, 0, 128);
    if (str_starts_with($inicio, "\x1a\x45\xdf\xa3") && str_contains($inicio, 'webm')) {
        $ext = 'webm';
    } elseif (substr($inicio, 4, 4) === 'ftyp' && preg_match('/^(isom|mp4[12]|M4V |iso[2568]|avc1)/', substr($inicio, 8, 4))) {
        $ext = 'mp4';
    } else {
        throw new Aviso('Tu navegador no generó un video WebM o MP4 compatible.', 415);
    }
    $candado = bloqueo($raiz . '/espacio.lock');
    try {
        $usado = 0;
        foreach (['webm', 'mp4'] as $tipo) {
            foreach (glob($raiz . '/*/m*.' . $tipo) ?: [] as $archivo) {
                $usado += filesize($archivo);
            }
        }
        comprobar($usado + $bytes <= $limite * 1048576,
            'Se agotó el espacio de video de la demo. Aún puedes usar una escena de prueba.', 507);
        $destino = $dir . '/' . $clave . '.' . $ext;
        comprobar(move_uploaded_file($file['tmp_name'], $destino), 'No se pudo guardar el video.', 507);
        return $ext;
    } finally {
        fclose($candado);
    }
}

// Solo el navegador propietario accede a una mezcla ya revelada. Se admiten rangos para móviles.
function servirVideo(string $dir, array $p, string $key): void {
    $ext = $p['clips'][$key] ?? '';
    comprobar(preg_match('/\Am[0-9]+\z/', $key) && in_array($ext, ['mp4', 'webm'], true)
        && revelada($p, $key), 'Video no disponible.', 404);
    servirFragmento($dir . '/' . $key . '.' . $ext, $ext);
}

// Se usa también para poder reanudar muestras en servidores sin rangos estáticos.
function servirFragmento(string $file, string $ext): void {
    comprobar(is_file($file), 'No se encontró el video.', 404);
    $size = filesize($file);
    $desde = 0;
    $hasta = $size - 1;
    header('Accept-Ranges: bytes');
    if (isset($_SERVER['HTTP_RANGE'])) {
        if (!preg_match('/\Abytes=(\d*)-(\d*)\z/', $_SERVER['HTTP_RANGE'], $m)
            || ($m[1] === '' && $m[2] === '')) {
            header("Content-Range: bytes */$size");
            http_response_code(416);
            exit;
        }
        if ($m[1] === '') {
            $desde = max(0, $size - (int)$m[2]);
        } else {
            $desde = (int)$m[1];
            if ($m[2] !== '') $hasta = min($hasta, (int)$m[2]);
        }
        if ($desde > $hasta) {
            header("Content-Range: bytes */$size");
            http_response_code(416);
            exit;
        }
        header("Content-Range: bytes $desde-$hasta/$size");
        http_response_code(206);
    }
    header('Content-Type: video/' . $ext);
    header('Content-Length: ' . ($hasta - $desde + 1));
    if ($_SERVER['REQUEST_METHOD'] !== 'HEAD') {
        readfileRange($file, $desde, $hasta - $desde + 1);
    }
    exit;
}

function readfileRange(string $file, int $desde, int $bytes): void {
    $fp = fopen($file, 'rb');
    fseek($fp, $desde);
    while ($bytes > 0 && !feof($fp)) {
        $chunk = fread($fp, min($bytes, 65536));
        if ($chunk === false || $chunk === '') break;
        $bytes -= strlen($chunk);
        echo $chunk;
    }
    fclose($fp);
}
