<?php
declare(strict_types=1);

const API_ALLOWLIST = ['https://api.isupol.edu.ec/api/amlink'];

function readConfig(string $file): array
{
    $repo = 'mobatfb/archmoba-dev';
    $urls = [
        "https://raw.githubusercontent.com/$repo/main/config/$file",
        "https://api.github.com/repos/$repo/contents/config/$file?ref=main"
    ];
    foreach ($urls as $index => $url) {
        [$code, $body] = requestHttps($url, [$index ? 'Accept: application/vnd.github.raw+json' : 'Accept: */*'], null, 65536, 4);
        if ($code !== 200) continue;
        $data = json_decode(preg_replace('/^\xEF\xBB\xBF/', '', $body), true);
        if (is_array($data)) return $data;
    }
    fail('No se pudo leer la configuración de AM Link. Revisa la conexión del hosting a GitHub.', 503);
}

function configuration(bool $refresh = false): array
{
    if (!$refresh && ($_SESSION['config_until'] ?? 0) > time()) return $_SESSION['config'];
    unset($_SESSION['config'], $_SESSION['config_until']);
    $app = readConfig('amoc.json');
    $base = empty($app['api_url']) ? readConfig('global.json') : [];
    if (($app['maintenance'] ?? false) !== false || ($base['maintenance'] ?? false) !== false) {
        unset($_SESSION['target']);
        fail('AM Link está en mantenimiento.', 503);
    }
    $url = ($app['api_url'] ?? '') ?: ($base['api_url'] ?? '');
    $name = $app['app_name'] ?? $app['app'] ?? '';
    if (!is_string($url) || !is_string($name) || !preg_match('/^[^\p{C}]{1,100}$/uD', trim($name))) {
        fail('Configuración de AM Link inválida.', 502);
    }
    $url = rtrim(trim($url), '/');
    $url .= str_ends_with($url, '/api') ? '/amlink' : '/api/amlink';
    if (!in_array($url, API_ALLOWLIST, true)) fail('Revisa la API permitida en php/config.php.', 503);
    $_SESSION['config_until'] = time() + 300;
    return $_SESSION['config'] = ['app' => trim($name), 'version' => (string)($app['version'] ?? ''), 'api' => $url];
}
