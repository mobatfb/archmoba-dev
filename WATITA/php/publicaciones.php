<?php
declare(strict_types=1);

namespace Watita;

require_once __DIR__ . '/auth.php';
require_once __DIR__ . '/visualizaciones.php';
require_once __DIR__ . '/social.php';

// Esta carpeta de datos queda fuera del código administrado por update.php.
const MEDIA_DIR = __DIR__ . '/../uploads';
const CLIP_LIMIT = 16 * 1024 * 1024;
const STORAGE_LIMIT = 512 * 1024 * 1024;
const DEFAULT_DESCRIPTION = 'Mira mi nuevo video! #wtt';
const DEMO_CLIPS = ['assets/velero.mp4', 'assets/cielo.mp4', 'assets/jaguar.mp4', 'assets/taxi.mp4'];

function respond(int $status, array $data): never {
    http_response_code($status);
    header('Content-Type: application/json; charset=utf-8');
    echo json_encode($data, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    exit;
}

// Mantener los videos y miniaturas accesibles, pero no sus metadatos internos.
// No sustituye reglas de hosting que ya existan.
function protectMediaMetadata(): bool {
    if (!is_dir(MEDIA_DIR) || is_link(MEDIA_DIR)) return false;
    $rules = MEDIA_DIR . '/.htaccess';
    if (is_link($rules)) return false;
    if (is_file($rules)) return true;
    $data = "<FilesMatch \"^\\.\">\n    Require all denied\n</FilesMatch>\n";
    $part = MEDIA_DIR . '/.' . bin2hex(random_bytes(16)) . '.part';
    if (@file_put_contents($part, $data) !== strlen($data) || !@chmod($part, 0644) || !@rename($part, $rules)) {
        @unlink($part);
        return false;
    }
    return true;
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

function detailsFor(string $clip): array {
    $details = ['description' => DEFAULT_DESCRIPTION, 'name' => 'Usuario', 'photo' => '', 'thumbnail' => '', 'authorId' => '', 'version' => ''];
    $name = basename($clip);
    if (!preg_match('/\\A([a-f0-9]{64})\\.(?:mp4|webm)\\z/', $name, $matches)) return $details;
    $path = MEDIA_DIR . '/.' . $matches[1] . '.json';
    if (!is_link($path) && is_file($path)) {
        $meta = json_decode((string) @file_get_contents($path), true);
        if (is_array($meta)) {
            foreach (['description', 'name', 'photo', 'authorId', 'version'] as $key)
                if (is_string($meta[$key] ?? null)) $details[$key] = $meta[$key];
        }
    }
    $cover = MEDIA_DIR . '/' . $matches[1] . '.jpg';
    if (!is_link($cover) && is_file($cover)) $details['thumbnail'] = 'uploads/' . $matches[1] . '.jpg';
    return $details;
}

function uploadedThumbnail(): ?string {
    $file = $_FILES['thumbnail'] ?? null;
    if ($file === null || (is_array($file) && ($file['error'] ?? null) === UPLOAD_ERR_NO_FILE)) return null;
    if (!is_array($file) || ($file['error'] ?? null) !== UPLOAD_ERR_OK || !is_string($file['tmp_name'] ?? null)
        || !is_uploaded_file($file['tmp_name']) || ($file['size'] ?? 0) < 1 || $file['size'] > 250000)
        respond(400, ['error' => 'No se pudo recibir la miniatura.']);
    $size = @getimagesize($file['tmp_name']);
    if (!$size || $size[0] !== 270 || $size[1] !== 360 || $size[2] !== IMAGETYPE_JPEG)
        respond(400, ['error' => 'La miniatura no tiene un formato válido.']);
    return $file['tmp_name'];
}

// Se invoca con el bloqueo de uploads ya adquirido.
function storeThumbnail(string $digest, ?string $tmp): bool {
    if ($tmp === null) return false;
    $dest = MEDIA_DIR . '/' . $digest . '.jpg';
    if (is_link($dest)) return false;
    if (is_file($dest)) return true;
    $part = MEDIA_DIR . '/.' . bin2hex(random_bytes(16)) . '.part';
    if (!@move_uploaded_file($tmp, $part) || !@chmod($part, 0644) || !@rename($part, $dest)) {
        @unlink($part);
        return false;
    }
    return true;
}

// La guía conserva los hashtags tal como se escribieron; la búsqueda ignora mayúsculas.
function buildHashtagIndex(array $clips, array $details = []): array {
    $index = [];
    foreach ($clips as $clip) {
        $description = $details[$clip]['description'] ?? detailsFor($clip)['description'];
        preg_match_all('/#[\\p{L}\\p{N}_]+/u', $description, $matches);
        foreach (array_unique($matches[0] ?? []) as $tag) $index[$tag][] = $clip;
    }
    return $index;
}

// El llamador mantiene bloqueado uploads/index.html durante cada cambio.
function markHashtagsDirty(): void {
    $path = MEDIA_DIR . '/.hashtags.json';
    if (is_file($path) || is_link($path)) @unlink($path);
}

function saveHashtagIndex(array $index): void {
    $path = MEDIA_DIR . '/.hashtags.json';
    if (is_link($path)) return;
    $part = MEDIA_DIR . '/.' . bin2hex(random_bytes(16)) . '.part';
    $json = json_encode((object) $index, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    if ($json === false || @file_put_contents($part, $json, LOCK_EX) === false
        || !@chmod($part, 0644) || !@rename($part, $path)) @unlink($part);
}

function rebuildHashtagIndex(): array {
    $index = buildHashtagIndex(listing());
    saveHashtagIndex($index);
    return $index;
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

function manage(string $token): never {
    $account = demoAccount();
    if (!$account) respond(401, ['error' => 'Ingresa con tu correo y código.']);
    if ($token === '' || !hash_equals($token, $_SERVER['HTTP_X_WATITA_TOKEN'] ?? '')) respond(403, ['error' => 'La sesión caducó.']);
    if (is_link(MEDIA_DIR) || !is_dir(MEDIA_DIR)) respond(404, ['error' => 'El video ya no existe.']);
    $clip = $_POST['clip'] ?? '';
    $key = $_POST['owner_key'] ?? '';
    $action = $_POST['action'] ?? '';
    if (!is_string($clip) || !preg_match('~\\Auploads/([a-f0-9]{64})\\.(mp4|webm)\\z~', $clip, $m)
        || !is_string($key) || !preg_match('/\\A[a-f0-9]{64}\\z/', $key)
        || !in_array($action, ['edit', 'delete', 'profile', 'thumbnail'], true)) respond(400, ['error' => 'Solicitud inválida.']);
    $index = MEDIA_DIR . '/index.html';
    $lock = is_link($index) ? false : @fopen($index, 'c');
    if (!$lock || !flock($lock, LOCK_EX)) respond(503, ['error' => 'El almacenamiento está ocupado.']);
    $path = MEDIA_DIR . '/' . $m[1] . '.' . $m[2];
    $metaPath = MEDIA_DIR . '/.' . $m[1] . '.json';
    $meta = !is_link($metaPath) && is_file($metaPath) ? json_decode((string) @file_get_contents($metaPath), true) : null;
    if (is_link($path) || !is_file($path) || !is_array($meta)
        || !is_string($meta['owner_hash'] ?? null)
        || !hash_equals($meta['owner_hash'], hash('sha256', $key))) {
        respond(403, ['error' => 'No tienes la clave para gestionar este video.']);
    }
    $owner = $meta['accountId'] ?? $meta['authorId'] ?? '';
    // Perfiles anteriores al OTP usaban un identificador local y una clave por video.
    $legacy = $action === 'profile' && !isset($meta['accountId']) && $owner !== $account['id']
        && !socialStore(static fn(&$s) => isset($s['profiles'][$owner]));
    if ($owner !== $account['id'] && !$legacy)
        respond(403, ['error' => 'Esta publicación pertenece a otra cuenta.']);
    $meta['accountId'] = $account['id'];
    if ($action === 'delete') {
        markHashtagsDirty();
        if (!@unlink($path)) respond(503, ['error' => 'No se pudo eliminar el video.']);
        socialForgetClip($clip);
        @unlink($metaPath);
        $commentsPath = commentPath($clip);
        if (!is_link($commentsPath)) @unlink($commentsPath);
        $viewsPath = viewPath($clip);
        if (!is_link($viewsPath)) @unlink($viewsPath);
        $cover = MEDIA_DIR . '/' . $m[1] . '.jpg';
        if (!is_link($cover)) @unlink($cover);
        rebuildHashtagIndex();
        respond(200, ['ok' => true]);
    }
    if ($action === 'thumbnail') {
        $cover = uploadedThumbnail();
        if ($cover === null || !storeThumbnail($m[1], $cover)) respond(503, ['error' => 'No se pudo guardar la miniatura.']);
        respond(200, ['ok' => true, 'details' => detailsFor($clip)]);
    }
    if ($action === 'profile') {
        $name = $_POST['author_name'] ?? '';
        $photo = $_POST['author_photo'] ?? '';
        if (!is_string($name) || strlen($name) > 240 || !preg_match('//u', $name)
            || !is_string($photo) || strlen($photo) > 30000)
            respond(400, ['error' => 'No se pudo guardar el perfil.']);
        if ($photo !== '') {
            $prefix = 'data:image/jpeg;base64,';
            $bytes = str_starts_with($photo, $prefix) ? base64_decode(substr($photo, strlen($prefix)), true) : false;
            $image = $bytes !== false ? @getimagesizefromstring($bytes) : false;
            if (!$image || $image[2] !== IMAGETYPE_JPEG || $image[0] > 128 || $image[1] > 128)
                respond(400, ['error' => 'No se pudo guardar la foto.']);
        }
        $authorId = $_POST['author_id'] ?? '';
        if (!is_string($authorId) || ($authorId !== '' && !preg_match('/\\A[a-f0-9]{32}\\z/', $authorId)))
            respond(400, ['error' => 'No se pudo guardar el perfil.']);
        $meta['authorId'] = $account['id'];
        $meta['name'] = trim($name) ?: 'Usuario';
        $meta['photo'] = $photo;
    } else {
        $description = $_POST['description'] ?? '';
        if (!is_string($description) || strlen($description) > 400 || !preg_match('//u', $description)
            || preg_match_all('/./us', $description) > 100 || preg_match_all('/#[\\p{L}\\p{N}_]+/u', $description) > 5)
            respond(400, ['error' => 'Usa hasta 100 caracteres y 5 hashtags.']);
        $meta['description'] = trim($description) ?: DEFAULT_DESCRIPTION;
    }
    $replacementPart = null;
    $backup = null;
    $newThumbnail = null;
    if ($action === 'edit' && isset($_FILES['video'])) {
        $video = $_FILES['video'];
        if (!is_array($video) || ($video['error'] ?? null) !== UPLOAD_ERR_OK
            || !is_string($video['tmp_name'] ?? null) || !is_uploaded_file($video['tmp_name']))
            respond(400, ['error' => 'No se recibió el recorte.']);
        $size = @filesize($video['tmp_name']);
        if (!$size || $size > CLIP_LIMIT) respond(413, ['error' => 'El video supera los 16 MB.']);
        if (videoFormat($video['tmp_name']) !== $m[2])
            respond(415, ['error' => 'El recorte no tiene el formato del video original.']);
        $used = 0;
        foreach (listing() as $relative) $used += (int) @filesize(MEDIA_DIR . '/' . basename($relative));
        if ($used - (int) @filesize($path) + $size > STORAGE_LIMIT)
            respond(507, ['error' => 'No hay suficiente espacio para guardar el recorte.']);
        $newThumbnail = uploadedThumbnail();
        $replacementPart = MEDIA_DIR . '/.' . bin2hex(random_bytes(16)) . '.part';
        $backup = MEDIA_DIR . '/.' . bin2hex(random_bytes(16)) . '.part';
        if (!@move_uploaded_file($video['tmp_name'], $replacementPart) || !@chmod($replacementPart, 0644)
            || !@copy($path, $backup)) {
            @unlink($replacementPart);
            @unlink($backup);
            respond(503, ['error' => 'No se pudo preparar el recorte.']);
        }
        $meta['version'] = bin2hex(random_bytes(8));
    }
    if ($action === 'edit') markHashtagsDirty();
    $part = MEDIA_DIR . '/.' . bin2hex(random_bytes(16)) . '.part';
    $json = json_encode($meta, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    if ($json === false || @file_put_contents($part, $json, LOCK_EX) === false || !@chmod($part, 0644)) {
        @unlink($part);
        if ($replacementPart) @unlink($replacementPart);
        if ($backup) @unlink($backup);
        respond(503, ['error' => 'No se pudo guardar la descripción.']);
    }
    if ($replacementPart && !@rename($replacementPart, $path)) {
        @unlink($part);
        @unlink($replacementPart);
        @unlink($backup);
        respond(503, ['error' => 'No se pudo guardar el recorte.']);
    }
    if (!@rename($part, $metaPath)) {
        @unlink($part);
        if ($backup) @rename($backup, $path);
        respond(503, ['error' => 'No se pudo guardar la descripción.']);
    }
    if ($backup) {
        @unlink($backup);
        $cover = MEDIA_DIR . '/' . $m[1] . '.jpg';
        if (!is_link($cover)) {
            @unlink($cover);
            storeThumbnail($m[1], $newThumbnail);
        }
    }
    if ($action === 'edit') rebuildHashtagIndex();
    respond(200, ['ok' => true, 'details' => detailsFor($clip)]);
}

function publish(string $token): never {
    if ($token === '' || !hash_equals($token, $_SERVER['HTTP_X_WATITA_TOKEN'] ?? '')) {
        respond(403, ['error' => 'La sesión caducó. Guarda tu toma antes de recargar la página.']);
    }
    $description = $_POST['description'] ?? '';
    if (!is_string($description) || strlen($description) > 400
        || !preg_match('//u', $description) || preg_match_all('/./us', $description) > 100) {
        respond(400, ['error' => 'La descripción puede tener hasta 100 caracteres.']);
    }
    if (preg_match_all('/#[\\p{L}\\p{N}_]+/u', $description) > 5) {
        respond(400, ['error' => 'Puedes añadir hasta 5 hashtags.']);
    }
    $description = trim($description);
    if ($description === '') $description = DEFAULT_DESCRIPTION;
    $author = $_POST['author_name'] ?? '';
    if (!is_string($author) || strlen($author) > 240 || !preg_match('//u', $author)) {
        respond(400, ['error' => 'No se pudo guardar el nombre del perfil.']);
    }
    $author = trim($author) ?: 'Usuario';
    $photo = $_POST['author_photo'] ?? '';
    if (!is_string($photo) || strlen($photo) > 30000) {
        respond(400, ['error' => 'No se pudo guardar la foto del perfil.']);
    }
    if ($photo !== '') {
        $prefix = 'data:image/jpeg;base64,';
        $decoded = str_starts_with($photo, $prefix) ? base64_decode(substr($photo, strlen($prefix)), true) : false;
        $image = $decoded !== false ? @getimagesizefromstring($decoded) : false;
        if (!$image || $image[2] !== IMAGETYPE_JPEG || $image[0] > 128 || $image[1] > 128) {
            respond(400, ['error' => 'No se pudo guardar la foto del perfil.']);
        }
    }
    $authorId = $_POST['author_id'] ?? '';
    if (!is_string($authorId) || ($authorId !== '' && !preg_match('/\\A[a-f0-9]{32}\\z/', $authorId)))
        respond(400, ['error' => 'No se pudo guardar el perfil.']);
    if ($authorId !== '' && $authorId !== demoAccount()['id'])
        respond(409, ['error'=>'La cuenta cambió. Actualiza la página.']);
    $authorId = demoAccount()['id'];
    $ownerKey = $_POST['owner_key'] ?? '';
    if (!is_string($ownerKey) || !preg_match('/\\A[a-f0-9]{64}\\z/', $ownerKey))
        respond(400, ['error' => 'No se pudo guardar la clave del video.']);
    $thumbnail = uploadedThumbnail();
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
    if (!protectMediaMetadata()) respond(503, ['error' => 'No se pudo proteger el almacenamiento de publicaciones.']);
    // Reintentar una misma toma y clave conserva la URL; otro dueño recibe un ID separado.
    $contentDigest = $digest;
    $ownerHash = hash('sha256', $ownerKey);
    $existingOwner = static function (string $id) use ($ownerHash, $authorId): bool {
        $file = MEDIA_DIR . '/.' . $id . '.json';
        $meta = !is_link($file) && is_file($file) ? json_decode((string) @file_get_contents($file), true) : null;
        return is_array($meta) && is_string($meta['owner_hash'] ?? null)
            && ($meta['accountId'] ?? $meta['authorId'] ?? '') === $authorId
            && hash_equals($meta['owner_hash'], $ownerHash);
    };
    if (is_link($dest)) respond(409, ['error' => 'No se pudo guardar la toma.']);
    if (is_file($dest) && (!$existingOwner($digest) || hash_file('sha256', $dest) !== $contentDigest)) {
        $digest = hash('sha256', 'watita-clip:' . $contentDigest . ':' . $ownerHash);
        $name = $digest . '.' . $ext;
        $dest = MEDIA_DIR . '/' . $name;
        $url = 'uploads/' . $name;
    }
    if (is_link($dest)) respond(409, ['error' => 'No se pudo guardar la toma.']);
    $profile = socialStore(static function (&$s) use ($url, $authorId) {
        if (isset($s['hidden'][$url])) respond(403, ['error'=>'El video fue retirado por moderación.']);
        return $s['profiles'][$authorId] ?? null;
    });
    $author = $profile['name'] ?? $author;
    $photo = $profile['photo'] ?? $photo;
    if (is_file($dest)) {
        if (!$existingOwner($digest) || hash_file('sha256', $dest) !== $contentDigest)
            respond(409, ['error' => 'La toma ya existe con otra versión. Vuelve a grabarla o seleccionarla.']);
        storeThumbnail($digest, $thumbnail);
        respond(200, ['clip' => $url, 'details' => detailsFor($url), 'canManage' => true]);
    }
    $used = 0;
    $files = listing();
    foreach ($files as $relative) $used += (int) @filesize(MEDIA_DIR . '/' . basename($relative));
    if ($used + $size > STORAGE_LIMIT || count($files) >= 1000) {
        respond(507, ['error' => 'Se alcanzó el límite de almacenamiento de la prueba. Guarda tu toma en el dispositivo.']);
    }
    $meta = MEDIA_DIR . '/.' . $digest . '.json';
    $metaPart = MEDIA_DIR . '/.' . bin2hex(random_bytes(16)) . '.part';
    $json = json_encode(['description' => $description, 'name' => $author, 'photo' => $photo, 'authorId' => $authorId, 'accountId' => $authorId, 'owner_hash' => hash('sha256', $ownerKey)], JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    if (is_link($meta) || $json === false || @file_put_contents($metaPart, $json, LOCK_EX) === false
        || !@chmod($metaPart, 0644) || !@rename($metaPart, $meta)) {
        @unlink($metaPart);
        respond(503, ['error' => 'No se pudo guardar la descripción. Vuelve a intentarlo.']);
    }
    // El reproductor solo ve archivos terminados y con nombres generados aquí.
    markHashtagsDirty();
    $part = MEDIA_DIR . '/.' . bin2hex(random_bytes(16)) . '.part';
    if (!@move_uploaded_file($tmp, $part) || !@chmod($part, 0644) || !@rename($part, $dest)) {
        @unlink($part);
        @unlink($meta);
        respond(503, ['error' => 'No se pudo guardar la toma en el hosting. Revisa el espacio y los permisos.']);
    }
    storeThumbnail($digest, $thumbnail);
    rebuildHashtagIndex();
    socialStore(static function (&$s) use ($authorId, $author, $photo) {
        $s['profiles'][$authorId] ??= ['name'=>$author, 'username'=>demoAccount()['username'], 'photo'=>$photo];
    }, true);
    flock($lock, LOCK_UN);
    fclose($lock);
    $recent[] = $now;
    $_SESSION['posts'] = $recent;
    session_write_close();
    respond(201, ['clip' => $url, 'details' => detailsFor($url), 'canManage' => true]);
}

function commentPath(string $clip): string {
    return MEDIA_DIR . '/.comments-' . hash('sha256', $clip) . '.json';
}

function comments(string $token, bool $write): never {
    if ($token === '' || !hash_equals($token, $_SERVER['HTTP_X_WATITA_TOKEN'] ?? ''))
        respond(403, ['error' => 'La sesión caducó. Actualiza la página.']);
    $clip = $_POST['clip'] ?? '';
    $demo = DEMO_CLIPS;
    if (!is_string($clip) || (!in_array($clip, $demo, true) && !preg_match('~\Auploads/[a-f0-9]{64}\.(mp4|webm)\z~', $clip)))
        respond(400, ['error' => 'Video inválido.']);
    $actor = demoAccount()['id'] ?? '';
    $profile = socialStore(static function (&$s) use ($clip, $actor) {
        if (!socialPermits($s, $clip, $actor)) respond(404, ['error'=>'Video no disponible.']);
        return $s['profiles'][$actor] ?? null;
    });
    $reply = $_POST['reply'] ?? ''; $replyOwner='';
    if ($write) {
        $text = $_POST['text'] ?? '';
        if (isset($_POST['author_id']) && $_POST['author_id'] !== $actor)
            respond(409, ['error'=>'La cuenta cambió. Actualiza la página.']);
        if (!is_string($text) || strlen($text) > 800 || !preg_match('//u', $text)
            || preg_match_all('/./us', $text) > 200 || trim($text) === '')
            respond(400, ['error' => 'Escribe un comentario de hasta 200 caracteres.']);
        $now = time();
        $recent = array_values(array_filter($_SESSION['comments'] ?? [], static fn($at) => $at > $now - 60));
        if (count($recent) >= 15) respond(429, ['error' => 'Espera un momento antes de comentar de nuevo.']);
    }
    if (is_link(MEDIA_DIR)) respond(503, ['error' => 'El almacenamiento no está disponible.']);
    if (!is_dir(MEDIA_DIR) && !$write) {
        if (!in_array($clip, $demo, true)) respond(404, ['error' => 'El video ya no existe.']);
        respond(200, ['ok' => true, 'comments' => []]);
    }
    if ((!is_dir(MEDIA_DIR) && !@mkdir(MEDIA_DIR, 0755) && !is_dir(MEDIA_DIR)) || !is_writable(MEDIA_DIR))
        respond(503, ['error' => 'No se puede acceder a los comentarios.']);
    $index = MEDIA_DIR . '/index.html';
    $lock = is_link($index) ? false : @fopen($index, 'c');
    if (!$lock || !flock($lock, $write ? LOCK_EX : LOCK_SH)) respond(503, ['error' => 'El almacenamiento está ocupado.']);
    if ($write && !protectMediaMetadata()) respond(503, ['error' => 'No se pudo proteger el almacenamiento de comentarios.']);
    $video = __DIR__ . '/../' . $clip;
    if (is_link($video) || !is_file($video)) respond(404, ['error' => 'El video ya no existe.']);
    $path = commentPath($clip);
    if (is_link($path)) respond(503, ['error' => 'No se puede acceder a los comentarios.']);
    $items = is_file($path) ? json_decode((string) @file_get_contents($path), true) : [];
    if (!is_array($items)) respond(503, ['error' => 'No se pudieron leer los comentarios.']);
    if ($write) {
        if (count($items) >= 500) respond(507, ['error' => 'Se alcanzó el límite de comentarios de la prueba.']);
        if (!is_string($reply)) respond(400,['error'=>'Respuesta inválida.']);
        if ($reply !== '') {
            $found=false;
            foreach ($items as $i=>$parent) if (($parent['id']??'legacy-'.$i)===$reply) {
                $found=true;$replyOwner=$parent['authorId']??'';break;
            }
            if(!$found)respond(404,['error'=>'Comentario no disponible.']);
        }
        $name = $profile['name'] ?? demoAccount()['name'];
        $photo = $profile['photo'] ?? '';
        $items[] = ['id'=>bin2hex(random_bytes(12)),'reply'=>$reply,'authorId'=>$actor,'name'=>trim($name),'photo'=>$photo,'text'=>trim($text),'time'=>$now];
        $part = MEDIA_DIR . '/.' . bin2hex(random_bytes(16)) . '.part';
        $json = json_encode($items, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
        if ($json === false || @file_put_contents($part, $json, LOCK_EX) === false
            || !@chmod($part, 0644) || !@rename($part, $path)) {
            @unlink($part);
            respond(503, ['error' => 'No se pudo guardar el comentario.']);
        }
        $recent[] = $now;
        $_SESSION['comments'] = $recent;
    }
    flock($lock, LOCK_UN);
    fclose($lock);
    session_write_close();
    if($write)socialCommentNotice($clip,$actor,$replyOwner);
    $visible=[];foreach($items as $i=>$item){$item['id']??='legacy-'.$i;$visible[]=$item;}
    respond($write ? 201 : 200, ['ok' => true, 'comments' => $visible]);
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
        if (in_array($_POST['action'] ?? '', ['otp_send','otp_verify','otp_logout'], true)) otpRequest($token, $_POST['action']);
        if (is_string($_POST['action']??null)&&str_starts_with($_POST['action'],'social_')) socialRequest($token,$_POST['action']);
        if (($_POST['action'] ?? '') === 'view') registerView($token);
        if (($_POST['action'] ?? '') === 'comments') comments($token, false);
        if (($_POST['action'] ?? '') === 'comment') {
            if (!demoAccount()) respond(401, ['error' => 'Ingresa con tu correo y código.']);
            comments($token, true);
        }
        if (isset($_POST['action'])) manage($token);
        if (!demoAccount()) respond(401, ['error' => 'Ingresa con tu correo y código.']);
        publish($token);
    }
    $account = $token ? demoAccount() : null;
    if ($token) session_write_close();
    $lockPath = MEDIA_DIR . '/index.html';
    $lock = is_dir(MEDIA_DIR) && !is_link(MEDIA_DIR) && !is_link($lockPath) ? @fopen($lockPath, 'c') : false;
    $locked = $lock && @flock($lock, LOCK_SH);
    if ($lock && !$locked) respond(503, ['error'=>'Almacenamiento ocupado.']);
    if ($locked && !protectMediaMetadata()) respond(503, ['error'=>'No se pudo proteger el almacenamiento.']);
    $descriptions = [];
    $social = socialStore(static function (&$s) use ($account, &$descriptions) {
        return socialSnapshot($s, $account['id'] ?? '', $descriptions);
    });
    $clips = $social['publicClips'];
    unset($social['publicClips']); // Ya se entrega en published.
    $hashtags = buildHashtagIndex($clips, $descriptions);
    $viewCounts = [];
    foreach (array_merge($clips, DEMO_CLIPS) as $clip) $viewCounts[$clip] = readViewCount($clip);
    $commentCounts = [];
    if (!is_link(MEDIA_DIR) && is_dir(MEDIA_DIR)) {
        foreach (array_merge($clips, DEMO_CLIPS) as $clip) {
            $path = commentPath($clip);
            if (is_link($path) || !is_file($path)) continue;
            $items = json_decode((string) @file_get_contents($path), true);
            if (is_array($items)) $commentCounts[$clip] = count($items);
        }
    }
    if ($locked) flock($lock, LOCK_UN);
    if ($lock) fclose($lock);
    return [$token, $clips, $descriptions, $hashtags, $commentCounts, $account, $viewCounts, $social];
}
