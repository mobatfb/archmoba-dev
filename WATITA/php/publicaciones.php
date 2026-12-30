<?php
declare(strict_types=1);

namespace Watita;

// Esta carpeta de datos queda fuera del código administrado por update.php.
const MEDIA_DIR = __DIR__ . '/../uploads';
const CLIP_LIMIT = 16 * 1024 * 1024;
const STORAGE_LIMIT = 512 * 1024 * 1024;
const DEFAULT_DESCRIPTION = 'Mira mi nuevo video! #wtt';

function respond(int $status, array $data): never {
    http_response_code($status);
    header('Content-Type: application/json; charset=utf-8');
    echo json_encode($data, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    exit;
}

function listing(): array {
    $files = [];
    if (!is_dir(MEDIA_DIR) || is_link(MEDIA_DIR)) return $files;
    foreach (@scandir(MEDIA_DIR) ?: [] as $name) {
        if (!preg_match('/\A[a-f0-9]{64}\.(mp4|webm)\z/', $name)) continue;
        $path = MEDIA_DIR . '/' . $name;
        if (!is_link($path) && is_file($path)) {
            $files['uploads/' . $name] = (int) @filemtime($path);
        }
    }
    arsort($files, SORT_NUMERIC);
    return array_keys($files);
}

function descriptionFor(string $clip): string {
    $name = basename($clip);
    if (!preg_match('/\\A([a-f0-9]{64})\\.(?:mp4|webm)\\z/', $name, $matches)) return '';
    $path = MEDIA_DIR . '/.' . $matches[1] . '.json';
    if (is_link($path) || !is_file($path)) return DEFAULT_DESCRIPTION;
    $meta = json_decode((string) @file_get_contents($path), true);
    return is_string($meta['description'] ?? null) ? $meta['description'] : DEFAULT_DESCRIPTION;
}

function videoFormat(string $file): string {
    // No confiar en el nombre, la extensión ni el MIME enviado por el cliente.
    $head = @file_get_contents($file, false, null, 0, 65536);
    if (!$head) return '';
    $type = class_exists(\finfo::class) ? (new \finfo(FILEINFO_MIME_TYPE))->file($file) : '';
    if (substr($head, 4, 4) === 'ftyp'
        && in_array($type, ['', 'video/mp4', 'application/mp4', 'video/quicktime', 'application/octet-stream'], true)) {
        // MediaRecorder puede escribir el índice moov al final del MP4.
        if (str_contains($head, 'vide')) return 'mp4';
        $tail = @file_get_contents($file, false, null, max(0, filesize($file) - 262144));
        if (is_string($tail) && str_contains($tail, 'vide')) return 'mp4';
    }
    if (str_starts_with($head, "\x1A\x45\xDF\xA3")
        && str_contains(substr($head, 0, 512), 'webm')
        && in_array($type, ['', 'video/webm', 'video/x-matroska', 'application/octet-stream'], true)
        && preg_match('~V_(?:VP8|VP9|AV1|MPEG4/ISO/AVC)~', $head)) return 'webm';
    return '';
}

function publish(string $token): never {
    if ($token === '' || !hash_equals($token, $_SERVER['HTTP_X_WATITA_TOKEN'] ?? '')) {
        respond(403, ['error' => 'La sesión caducó. Guarda tu toma antes de recargar la página.']);
    }
    $description = $_POST['description'] ?? '';
    if (!is_string($description) || strlen($description) > 1200
        || !preg_match('//u', $description) || preg_match_all('/./us', $description) > 300) {
        respond(400, ['error' => 'La descripción puede tener hasta 300 caracteres.']);
    }
    $description = trim($description);
    if ($description === '') $description = DEFAULT_DESCRIPTION;
    $video = $_FILES['video'] ?? null;
    if (!is_array($video) || !isset($video['error'])) {
        respond(413, ['error' => 'El hosting no recibió el video. Revisa el límite de subida de PHP.']);
    }
    $error = $video['error'];
    if (in_array($error, [UPLOAD_ERR_INI_SIZE, UPLOAD_ERR_FORM_SIZE], true)) {
        respond(413, ['error' => 'La toma supera el tamaño permitido por el hosting.']);
    }
    if ($error !== UPLOAD_ERR_OK || !is_string($video['tmp_name'] ?? null) || !is_uploaded_file($video['tmp_name'])) {
        respond(400, ['error' => 'La carga quedó incompleta. Vuelve a intentarlo.']);
    }
    $tmp = $video['tmp_name'];
    $size = filesize($tmp);
    if (!$size || $size > CLIP_LIMIT) respond(413, ['error' => 'El video está vacío o supera los 16 MB.']);
    $now = time();
    $recent = array_values(array_filter($_SESSION['posts'] ?? [], static fn($at) => $at > $now - 60));
    if (count($recent) >= 12) respond(429, ['error' => 'Espera un minuto antes de publicar otra toma.']);
    $ext = videoFormat($tmp);
    if ($ext === '') respond(415, ['error' => 'La toma no se reconoce como video MP4 o WebM.']);
    $digest = hash_file('sha256', $tmp);
    if (!$digest) respond(500, ['error' => 'No se pudo leer el video.']);
    $name = $digest . '.' . $ext;
    $dest = MEDIA_DIR . '/' . $name;
    $url = 'uploads/' . $name;
    if (is_link(MEDIA_DIR) || (!is_dir(MEDIA_DIR) && !@mkdir(MEDIA_DIR, 0755) && !is_dir(MEDIA_DIR))
        || !is_writable(MEDIA_DIR)) {
        respond(503, ['error' => 'El hosting no permite escribir en la carpeta uploads de WATITA.']);
    }
    // Un índice vacío evita listar la carpeta. El archivo también serializa las escrituras.
    $index = MEDIA_DIR . '/index.html';
    $lock = is_link($index) ? false : @fopen($index, 'c');
    if (!$lock || !flock($lock, LOCK_EX)) respond(503, ['error' => 'El almacenamiento está ocupado. Reintenta.']);
    // Repetir una petición tras perder la conexión no duplica el clip.
    if (is_link($dest)) respond(409, ['error' => 'No se pudo guardar la toma.']);
    if (is_file($dest)) respond(200, ['clip' => $url, 'description' => descriptionFor($url)]);
    $used = 0;
    $files = listing();
    foreach ($files as $relative) $used += (int) @filesize(MEDIA_DIR . '/' . basename($relative));
    if ($used + $size > STORAGE_LIMIT || count($files) >= 1000) {
        respond(507, ['error' => 'Se alcanzó el límite de almacenamiento de la prueba. Guarda tu toma en el dispositivo.']);
    }
    $meta = MEDIA_DIR . '/.' . $digest . '.json';
    $metaPart = MEDIA_DIR . '/.' . bin2hex(random_bytes(16)) . '.part';
    $json = json_encode(['description' => $description], JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    if (is_link($meta) || $json === false || @file_put_contents($metaPart, $json, LOCK_EX) === false
        || !@chmod($metaPart, 0644) || !@rename($metaPart, $meta)) {
        @unlink($metaPart);
        respond(503, ['error' => 'No se pudo guardar la descripción. Vuelve a intentarlo.']);
    }
    // El reproductor solo ve archivos terminados y con nombres generados aquí.
    $part = MEDIA_DIR . '/.' . bin2hex(random_bytes(16)) . '.part';
    if (!@move_uploaded_file($tmp, $part) || !@chmod($part, 0644) || !@rename($part, $dest)) {
        @unlink($part);
        @unlink($meta);
        respond(503, ['error' => 'No se pudo guardar la toma en el hosting. Revisa el espacio y los permisos.']);
    }
    flock($lock, LOCK_UN);
    fclose($lock);
    $recent[] = $now;
    $_SESSION['posts'] = $recent;
    session_write_close();
    respond(201, ['clip' => $url, 'description' => $description]);
}

function prepareFeed(): array {
    header('Cache-Control: no-store');
    header('X-Content-Type-Options: nosniff');
    session_name('WATITACLIPS');
    $token = '';
    if (@session_start([
        'cookie_httponly' => true, 'cookie_samesite' => 'Lax',
        'cookie_secure' => !empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off',
        'use_strict_mode' => true, 'use_only_cookies' => true
    ])) {
        $token = $_SESSION['publish_token'] ??= bin2hex(random_bytes(24));
    }
    if (($_SERVER['REQUEST_METHOD'] ?? 'GET') === 'POST') {
        if (!$token) respond(503, ['error' => 'No se pudo abrir la sesión de publicación en el hosting.']);
        publish($token);
    }
    if ($token) session_write_close();
    $clips = listing();
    $descriptions = [];
    foreach ($clips as $clip) $descriptions[$clip] = descriptionFor($clip);
    return [$token, $clips, $descriptions];
}
