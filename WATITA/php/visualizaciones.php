<?php
declare(strict_types=1);

namespace Watita;

function viewPath(string $clip): string {
    return MEDIA_DIR . '/.views-' . hash('sha256', $clip) . '.json';
}

function readViewCount(string $clip): int {
    $path = viewPath($clip);
    if (is_link(MEDIA_DIR) || is_link($path) || !is_file($path)) return 0;
    $count = json_decode((string) @file_get_contents($path), true);
    return is_int($count) && $count >= 0 ? $count : 0;
}

function registerView(string $token): never {
    if ($token === '' || !hash_equals($token, $_SERVER['HTTP_X_WATITA_TOKEN'] ?? ''))
        respond(403, ['error' => 'Sesión no válida.']);
    $clip = $_POST['clip'] ?? '';
    if (!is_string($clip) || (!in_array($clip, DEMO_CLIPS, true) && !preg_match('~\Auploads/[a-f0-9]{64}\.(mp4|webm)\z~', $clip)))
        respond(400, ['error' => 'Video inválido.']);
    if (!socialStore(static fn(&$s)=>socialPermits($s,$clip,demoAccount()['id']??''))) respond(404,['error'=>'Video no disponible.']);
    if (is_link(MEDIA_DIR) || (!is_dir(MEDIA_DIR) && !@mkdir(MEDIA_DIR, 0755) && !is_dir(MEDIA_DIR)))
        respond(503, ['error' => 'Almacenamiento no disponible.']);
    $lockPath = MEDIA_DIR . '/index.html';
    $lock = is_link($lockPath) ? false : @fopen($lockPath, 'c');
    if (!$lock || !flock($lock, LOCK_EX) || !protectMediaMetadata())
        respond(503, ['error' => 'Almacenamiento no disponible.']);
    $video = __DIR__ . '/../' . $clip;
    $path = viewPath($clip);
    if (is_link($video) || !is_file($video)) respond(404, ['error' => 'Video no disponible.']);
    if (is_link($path)) respond(503, ['error' => 'Contador no disponible.']);
    $count = readViewCount($clip) + 1;
    $part = MEDIA_DIR . '/.' . bin2hex(random_bytes(16)) . '.part';
    $value = (string) $count;
    if (@file_put_contents($part, $value) !== strlen($value) || !@chmod($part, 0644) || !@rename($part, $path)) {
        @unlink($part);
        respond(503, ['error' => 'No se pudo guardar la visualización.']);
    }
    flock($lock, LOCK_UN);
    fclose($lock);
    session_write_close();
    respond(200, ['ok' => true, 'count' => $count]);
}
