<?php
declare(strict_types=1);
// WATITA · Actualizador autónomo para WATITA (PHP 8.1+).
// No incluir la sesión del cliente. El administrador se crea una vez en cPanel.
const REPO = 'mobatfb/archmoba-dev';
const SETTINGS = 'https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/config/watita.json';
const API = 'https://api.github.com/repos/' . REPO;
const ROOT = __DIR__;

function check(bool $ok, string $why): void {
    if (!$ok) throw new RuntimeException($why);
}
function h(string $s): string {
    return htmlspecialchars($s, ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8');
}
function field(string $key): string {
    return is_string($_POST[$key] ?? null) ? $_POST[$key] : '';
}
function folder(string $path, int $mode = 0700): void {
    check(!is_link($path) && (is_dir($path) || @mkdir($path, $mode)), 'No se pudo preparar la carpeta de trabajo.');
}
function privateDir(): string {
    $doc = realpath($_SERVER['DOCUMENT_ROOT'] ?? '') ?: '';
    $public = strstr(ROOT.'/', '/public_html/', true);
    $home = $public !== false ? $public : (getenv('HOME') ?: dirname($doc));
    $home = realpath($home) ?: '';
    check(strlen($home)>1 && strlen($doc)>1 && !str_starts_with($home.'/', $doc.'/')
        && !str_starts_with($home.'/', ROOT.'/'), 'No se encontró una carpeta privada fuera del sitio.');
    $dir = $home.'/watita-privado-'.substr(hash('sha256', ROOT),0,12);
    folder($dir);
    check(realpath($dir) === $dir && is_writable($dir) && !($dir === $doc || str_starts_with($dir.'/', $doc.'/')),
        'Revisa los permisos de la carpeta privada de cPanel.');
    return $dir;
}
function saveFile(string $path, string $data, int $mode = 0600): void {
    $tmp = dirname($path).'/.tmp-'.bin2hex(random_bytes(12));
    try {
        check(@file_put_contents($tmp, $data) === strlen($data) && @chmod($tmp, $mode)
            && @rename($tmp, $path), 'No se pudo guardar un archivo. Revisa espacio y permisos.');
    } finally {
        if (file_exists($tmp)) @unlink($tmp);
    }
}
function readState(string $path): array {
    check(is_file($path) && !is_link($path), 'El archivo privado no es válido.');
    $data = json_decode((string)@file_get_contents($path),true);
    check(is_array($data), 'No se pudo leer la configuración privada.');
    return $data;
}
function redirectSelf(): never {
    header('Location: update.php', true, 303);
    exit;
}
function retryTime(int $until): string {
    return (new DateTimeImmutable('@'.$until))->setTimezone(new DateTimeZone('America/Guayaquil'))->format('d/m H:i:s').' (Ecuador)';
}
function gitFailure(string $url,int $code,array $headers,string $data): never {
    $api=str_starts_with($url,API.'/');
    $stage=match(true) {
        str_contains($url,'/git/trees/')=>'listado de archivos',
        str_contains($url,'/commits')=>'consulta de versión',
        str_contains($url,'/config/watita.json')=>'configuración',
        default=>'descarga de '.basename($url)
    };
    $reason=json_decode($data,true)['message']??'';
    $empty=($headers['x-ratelimit-remaining']??'')==='0';
    $wait=(int)($headers['retry-after']??0);
    if ($code===429 || ($code===403 && ($empty || $wait>0 ||
        (is_string($reason) && stripos($reason,'rate limit')!==false)))) {
        $now=time();
        $until=max($now+$wait,$empty?(int)($headers['x-ratelimit-reset']??0):0);
        if ($until<=$now) $until=$now+60;
        if ($api) {
            $path=privateDir().'/github-pause.json';
            saveFile($path,json_encode(['until'=>$until],JSON_THROW_ON_ERROR));
        }
        throw new RuntimeException("GitHub limitó las consultas (HTTP $code, $stage). Reintenta desde ".retryTime($until).'.');
    }
    $host=$api?'api.github.com':'raw.githubusercontent.com';
    if ($code===403) throw new RuntimeException("Acceso denegado en $host (HTTP 403, $stage). No se confirmó un límite de consultas. Revisa el acceso al repositorio y la conexión saliente del hosting.");
    throw new RuntimeException("Falló la respuesta de $host durante la $stage (HTTP $code).");
}
function requestGit(string $url, int $max, string $accept='application/vnd.github+json'): string {
    if (str_starts_with($url,API.'/')) {
        $pause=privateDir().'/github-pause.json';
        if (is_file($pause)) {
            $until=(int)(readState($pause)['until']??0);
            if ($until>time()) throw new RuntimeException('Límite de consultas de GitHub. Reintenta desde '.retryTime($until).'.');
        }
    }
    $headers=[];
    $c = curl_init($url);
    $data = '';
    curl_setopt_array($c, [
        CURLOPT_USERAGENT=>'WATITA-WebUpdater/1.1',
        CURLOPT_HEADERFUNCTION=>static function($ch,$line) use (&$headers) {
            if (str_starts_with($line,'HTTP/')) $headers=[];
            if (str_contains($line,':')) {
                [$name,$value]=explode(':',$line,2);
                $headers[strtolower(trim($name))]=trim($value);
            }
            return strlen($line);
        },
        CURLOPT_HTTPHEADER=>['Accept: '.$accept],
        CURLOPT_FOLLOWLOCATION=>false, CURLOPT_CONNECTTIMEOUT=>6, CURLOPT_TIMEOUT=>25,
        CURLOPT_SSL_VERIFYPEER=>true, CURLOPT_SSL_VERIFYHOST=>2,
        CURLOPT_WRITEFUNCTION=>static function($ch, $piece) use (&$data,$max) {
            if (strlen($data)+strlen($piece)>$max) return 0;
            $data .= $piece;
            return strlen($piece);
        }
    ]);
    $ok = curl_exec($c);
    $code = curl_getinfo($c, CURLINFO_RESPONSE_CODE);
    if (!$ok || $code!==200) gitFailure($url,$code,$headers,$data);
    return $data;
}
function allowed(string $name): bool {
    return preg_match('~\A(?:[A-Za-z0-9_-]+\.php|(?:php|paneles|src)/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+\.php|(?:assets|js|src)/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)*\.(?:js|mjs|css|webp|png|jpg|jpeg|ico|woff2?|svg|ttf|mp4|json))\z~D', $name)===1
        && !in_array(strtolower($name),['update.php','config.php'],true)
        && !preg_match('~(?:^|/)(?:config\.local|local|secrets?|credenciales|database|conexion)\.~i',$name)
        && !preg_match('~\.(?:php\d*|phtml|phar|cgi)\.~i',$name);
}
function targetPath(string $name, bool $create=false): string {
    check($name==='update.php' || allowed($name), 'Ruta excluida de la actualización.');
    $dir=ROOT;
    $parts=explode('/',$name);
    $leaf=array_pop($parts);
    foreach ($parts as $part) {
        $dir.='/'.$part;
        check(!is_link($dir) && (!file_exists($dir) || is_dir($dir)), 'Carpeta no válida: '.$name);
        if ($create) folder($dir,0755);
    }
    $path=$dir.'/'.$leaf;
    check(!is_link($path) && (!file_exists($path) || is_file($path)), 'Destino no válido: '.$name);
    return $path;
}
function blobId(string $data): string {
    return sha1('blob '.strlen($data)."\0".$data);
}
function oldId(string $path): ?string {
    if (!file_exists($path)) return null;
    check(filesize($path)<=16777216 && is_string($data=@file_get_contents($path)), 'No se pudo comparar el archivo local.');
    return blobId($data);
}
function updateSource(string $url): array {
    $prefix='https://raw.githubusercontent.com/'.REPO.'/';
    check(str_starts_with($url,$prefix), 'Origen de update_url no autorizado.');
    $tail=substr(preg_replace('~/$~','',$url),strlen($prefix));
    check(preg_match('~\A([A-Za-z0-9][A-Za-z0-9_.-]*)/([A-Za-z0-9_-]+(?:/[A-Za-z0-9_-]+)*)\z~D',$tail,$m)===1,
        'update_url debe indicar la rama y la carpeta raíz de la aplicación.');
    return [$m[1],$m[2].'/'];
}
function origin(): array {
    try {
        $json=requestGit(SETTINGS,65536);
    } catch (RuntimeException) {
        $json=requestGit(API.'/contents/config/watita.json?ref=main',65536,'application/vnd.github.raw+json');
    }
    $settings=json_decode($json,true);
    check(is_string($settings['update_url']??null), 'Falta update_url en config/watita.json.');
    return [...updateSource($settings['update_url']), (string)($settings['url_webview']??'')];
}
function commitInfo(string $ref,string $prefix): array {
    $url=API.'/commits?'.http_build_query(['sha'=>$ref,'path'=>rtrim($prefix,'/'),'per_page'=>1]);
    $result=json_decode(requestGit($url,1048576),true);
    $sha=$result[0]['sha']??'';
    $message=$result[0]['commit']['message']??null;
    check(is_string($sha) && preg_match('/^[a-f0-9]{40}$/D',$sha) && is_string($message),
        'No se pudo identificar el commit del cliente web.');
    return ['sha'=>$sha,'message'=>trim($message)?:'Sin comentario','timestamp'=>$result[0]['commit']['committer']['date']??''];
}
function readManifest(string $branch,string $prefix): array {
    $url='https://raw.githubusercontent.com/'.REPO.'/'.$branch.'/'.rtrim($prefix,'/').'/version.json';
    $m=json_decode(requestGit($url,2097152),true);
    $bad='Manifiesto de versión no válido.';
    check(is_array($m) && ($m['schema']??0)===1 && ($m['repository']??null)===REPO
        && ($m['branch']??null)===$branch && ($m['prefix']??null)===$prefix
        && is_string($m['sha']??null) && preg_match('/^[a-f0-9]{40}$/D',$m['sha'])
        && is_string($m['message']??null) && is_string($m['timestamp']??null)
        && strtotime($m['timestamp'])!==false && ($m['truncated']??true)===false
        && is_array($m['tree']??null) && array_is_list($m['tree']) && count($m['tree'])===($m['count']??0),$bad);
    $hashes=[];
    foreach ($m['tree'] as $entry) {
        $path=$entry['path']??null;
        check(is_string($path) && str_starts_with($path,$prefix) && ($entry['type']??null)==='blob'
            && in_array($entry['mode']??null,['100644','100755'],true)
            && is_string($entry['sha']??null) && preg_match('/^[a-f0-9]{40}$/D',$entry['sha'])
            && is_string($entry['sha256']??null) && preg_match('/^[a-f0-9]{64}$/D',$entry['sha256']),$bad);
        $name=substr($path,strlen($prefix));
        check($name!=='' && !isset($hashes[$name]) && !in_array('..',explode('/',$name),true),$bad);
        $hashes[$name]=$entry['sha256'];
    }
    foreach (['index.php','update.php'] as $name) {
        check(isset($hashes[$name]),$bad);
    }
    $info=['sha'=>$m['sha'],'message'=>trim($m['message'])?:'Sin comentario','timestamp'=>$m['timestamp']];
    return [$info,$m,$hashes];
}
function releaseData(string $dir,string $branch,string $prefix,bool $force=false): array {
    $state=$dir.'/github-last.json';
    $known=is_file($state)?readState($state):[];
    $source='GitHub Raw';
    if (!$force) {
        try {
            [$info,$tree,$hashes]=readManifest($branch,$prefix);
            if (($known['source']??null)===[$branch,$prefix] && $known['sha']!==$info['sha']) {
                check(strtotime($info['timestamp'])>strtotime($known['timestamp']),'Manifiesto anterior a la última comprobación.');
            }
        } catch (RuntimeException) {
            $force=true;
        }
    }
    if ($force) {
        $source='API de GitHub';
        $info=commitInfo($branch,$prefix);
        $tree=clientTree($dir,$info['sha'],$prefix);
        $hashes=[];
    }
    $stateData=['source'=>[$branch,$prefix],'sha'=>$info['sha'],'timestamp'=>$info['timestamp']??''];
    if ($known!==$stateData) saveFile($state,json_encode($stateData,JSON_THROW_ON_ERROR));
    return [$info,$tree,$hashes,$source];
}
function downloadClient(string $ref,string $path,string $sha,?string $digest): string {
    $url='https://raw.githubusercontent.com/'.REPO.'/'.$ref.'/'.$path;
    try {
        $data=requestGit($url,16777216);
    } catch (RuntimeException) {
        $data=requestGit(API.'/contents/'.$path.'?ref='.$ref,16777216,'application/vnd.github.raw+json');
    }
    check(hash_equals($sha,blobId($data)),'El archivo no coincide con el commit: '.$path);
    if ($digest!==null) check(hash_equals($digest,hash('sha256',$data)),'SHA-256 incorrecto: '.$path);
    return $data;
}
function description(array $info): string {
    return empty($info['sha']) ? 'Versión local · commit desconocido' :
        substr($info['sha'],0,10).' · '.$info['message'];
}
function versionText(array $meta): string {
    return description($meta['installed']??[])."\n".($meta['reason']??'');
}
function clientTree(string $dir,string $ref,string $prefix): array {
    // Una revisión Git es inmutable. Comparar siempre contra los archivos locales actuales.
    $cache=$dir.'/github-client-tree.json';
    if (is_file($cache) && !is_link($cache)) {
        $saved=json_decode((string)@file_get_contents($cache),true);
        if (($saved['ref']??null)===$ref && ($saved['prefix']??null)===$prefix && is_array($saved['tree']??null)) {
            $tree=$saved['tree'];
            if (hash('sha256',serialize($tree))===($saved['digest']??null)) return $tree;
        }
    }
    // Un SHA de commit y un SHA de árbol Git son objetos distintos.
    // Consultar únicamente la carpeta de WATITA, no todo archmoba-dev.
    $commit=json_decode(requestGit(API.'/git/commits/'.$ref,1048576),true);
    $root=$commit['tree']['sha']??'';
    check(($commit['sha']??null)===$ref && is_string($root) && preg_match('/^[a-f0-9]{40}$/D',$root),
        'No se encontró el árbol del commit.');
    foreach (explode('/',rtrim($prefix,'/')) as $folder) {
        $level=json_decode(requestGit(API.'/git/trees/'.$root,2097152),true);
        check(($level['sha']??null)===$root && ($level['truncated']??true)===false && is_array($level['tree']??null),
            'Listado de carpetas incompleto.');
        $next='';
        foreach ($level['tree'] as $entry) {
            if (($entry['path']??null)===$folder && ($entry['type']??null)==='tree') { $next=$entry['sha']??''; break; }
        }
        check(is_string($next) && preg_match('/^[a-f0-9]{40}$/D',$next),'No se encontró la carpeta del cliente.');
        $root=$next;
    }
    $tree=json_decode(requestGit(API.'/git/trees/'.$root.'?recursive=1',10000000),true);
    check(is_array($tree) && ($tree['sha']??null)===$root && ($tree['truncated']??true)===false &&
        is_array($tree['tree']??null),'Listado de GitHub incompleto o incorrecto.');
    foreach ($tree['tree'] as &$entry) $entry['path']=$prefix.$entry['path'];
    unset($entry);
    $digest=hash('sha256',serialize($tree));
    saveFile($cache,json_encode(compact('ref','prefix','tree','digest'),JSON_THROW_ON_ERROR));
    return $tree;
}
// Revisar únicamente el código y los recursos del cliente web. No seguir enlaces
// ni recorrer otras aplicaciones, directorios de datos o carpetas de respaldo.
function extras(array $remote, string $sub=''): array {
    $dir=ROOT.($sub===''?'':'/'.$sub);
    $items=@scandir($dir);
    check(is_array($items),'No se pudo revisar la carpeta '.$sub);
    $found=[];
    foreach ($items as $leaf) {
        if ($leaf[0]==='.' || is_link($dir.'/'.$leaf)) continue;
        $name=$sub==='' ? $leaf : $sub.'/'.$leaf;
        if (is_dir($dir.'/'.$leaf)) {
            if ($sub==='' && !in_array($leaf,['paneles','php','assets','js','src'],true)) continue;
            if (!preg_match('/^[A-Za-z0-9_-]+$/D',$leaf) ||
                in_array(strtolower($leaf),['versions','uploads','respaldo','backup','backups','datos','data','cache','storage','vendor','node_modules'],true)) continue;
            $found+=extras($remote,$name);
            continue;
        }
        if (isset($remote[$name]) || !allowed($name) || !is_file($dir.'/'.$leaf)) continue;
        if (in_array(strtolower($leaf),['config.php','update.php','wp-config.php'],true)) continue;
        $old=oldId(targetPath($name));
        if ($old!==null) $found[$name]=[$old,null];
    }
    return $found;
}
function managed(string $name): bool {
    return allowed($name)
        && !in_array(strtolower(basename($name)),['config.php','update.php','wp-config.php'],true)
        && !preg_match('~/(versions|uploads|respaldo|backup|backups|datos|data|cache|storage|vendor|node_modules)/~i',$name);
}
function versionMeta(string $dir,string $base): string {
    return $dir.'/version-'.basename($base).'.json';
}
function snapshot(string $dir,string $web,string $reason,array $installed,array $retired=[]): string {
    $inventory=extras([]);
    check((bool)$inventory && hash('sha256',serialize($inventory))===$installed['inventory'],
        'El cliente cambió antes de crear la versión.');
    $entries=$inventory;
    foreach ($retired as $name=>[$source,$old]) {
        check(managed($name) && !isset($inventory[$name]) && realpath($source)===$source,
            'Archivo retirado no válido.');
        $entries['removed/'.$name]=[$old,$source];
    }
    $lot=versionsFolder();
    $base=ROOT.'/versions/'.$lot;
    $files=[];
    try {
        $removed=[];
        foreach ($entries as $name=>$entry) {
            [$old,$source]=$entry;
            check($source!==null || managed($name),'Ruta no administrada.');
            $data=@file_get_contents($source??targetPath($name));
            check(is_string($data) && blobId($data)===$old,'El archivo cambió durante la copia: '.$name);
            $sub=$base;
            foreach (array_slice(explode('/',$name),0,-1) as $part) {
                $sub.='/'.$part;
                folder($sub);
            }
            saveFile($base.'/'.$name,$data);
            $digest=hash('sha256',$data);
            if ($source===null) $files[$name]=$digest;
            else $removed[$name]=$digest;
            check(hash_file('sha256',$base.'/'.$name)===$digest,'Copia incompleta: '.$name);
        }
        clearstatcache();
        check(extras([])===$inventory,'El sitio cambió durante la copia. Vuelve a intentarlo.');
        // Solo los lotes terminados tienen un índice privado.
        saveFile(versionMeta($dir,$base),json_encode(compact('web','reason','files','installed','removed'),JSON_THROW_ON_ERROR));
        return $lot;
    } catch (Throwable $error) {
        // Retirar únicamente los archivos del lote recién creado.
        foreach (array_keys($entries) as $name) {
            $path=$base.'/'.$name;
            if (is_file($path) && realpath($path)===$path) @unlink($path);
            for ($sub=dirname($path);$sub!==$base;$sub=dirname($sub)) @rmdir($sub);
        }
        @rmdir($base);
        throw $error;
    }
}
function activeVersion(string $dir): string {
    if (!is_file($dir.'/installed.json')) return '';
    $state=readState($dir.'/installed.json');
    $lot=$state['lot']??'';
    if (!preg_match('/^\d{4}-\d{2}-\d{2}_\d{2}-\d{2}-\d{2}(?:-\d+)?$/D',$lot)) return '';
    $base=ROOT.'/versions/'.$lot;
    if (!is_file(versionMeta($dir,$base)) || realpath($base)!==$base) return '';
    if (($state['inventory']??'')!==hash('sha256',serialize(extras([])))) return '';
    $meta=readState(versionMeta($dir,$base));
    foreach ($meta['files'] as $name=>$digest) {
        $path=$base.'/'.$name;
        if (!managed($name) || realpath($path)!==$path || !is_file($path) || hash_file('sha256',$path)!==$digest) return '';
    }
    return $lot;
}
function restorePlan(string $dir,array $row): array {
    [,,$files,$base]=$row;
    check(dirname($base)===ROOT.'/versions','Respaldo parcial.');
    $meta=readState(versionMeta($dir,$base));
    // Los retirados se descargan por separado y nunca se instalan.
    $files=array_filter($files,static fn($name)=>!str_starts_with($name,'removed/'),ARRAY_FILTER_USE_KEY);
    $expected=$meta['files']??[];
    check(is_array($expected) && $expected && count($files)===count($expected),'Versión incompleta.');
    $current=extras([]);
    $changes=[];
    foreach ($expected as $name=>$digest) {
        $source=$base.'/'.$name;
        check(managed($name) && isset($files[$name]) && realpath($source)===$source
            && hash_file('sha256',$source)===$digest,'Copia dañada o incompleta: '.$name);
        $old=oldId(targetPath($name));
        $next=oldId($source);
        check($next!==null,'Falta un archivo de la versión.');
        if ($next!==$old) $changes[$name]=[$old,$next];
        unset($current[$name]);
    }
    return [$changes+$current,$meta['web']];
}
function plan(array $tree,string $prefix): array {
    check(($tree['truncated']??true)===false && is_array($tree['tree']??null), 'Listado incompleto de GitHub.');
    $changes=[];
    $same=0;
    $remote=[];
    foreach ($tree['tree'] as $item) {
        if (!str_starts_with($item['path'],$prefix) || $item['type']!=='blob') continue;
        $name=substr($item['path'],strlen($prefix));
        $remote[$name]=true;
        if (!managed($name) && !in_array($name,['php/config.php','update.php'],true)) continue;
        check(in_array($item['mode'],['100644','100755'],true) && preg_match('/^[0-9a-f]{40}$/D',$item['sha'])===1,
            'Tipo de archivo o versión no admitidos.');
        $path=targetPath($name);
        if ($name==='php/config.php' && file_exists($path)) continue;
        $old=oldId($path);
        if ($old===$item['sha']) { ++$same; continue; }
        $changes[$name]=[$old,$item['sha']];
    }
    check(isset($remote['index.php']), 'No se encontró el cliente web en GitHub.');
    ksort($changes);
    if (isset($changes['index.php'])) {
        $last=$changes['index.php'];
        unset($changes['index.php']);
        $changes['index.php']=$last;
    }
    // Evitar una limpieza en una instalación vacía o ante un árbol remoto incompleto.
    if (is_file(ROOT.'/index.php')) {
        check(isset($remote['index.php'],$remote['update.php']),
            'Faltan archivos esenciales en GitHub. No se modificó el sitio.');
        $changes+=extras($remote);
    }
    return [$changes,$same];
}
// El acceso HTTP a el historial está prohibido incluso para el administrador.
// La pantalla del actualizador solo lee metadatos desde el sistema de archivos.
function versionsStatus(string $url): int {
    $ch=curl_init($url);
    curl_setopt_array($ch,[
        CURLOPT_PROTOCOLS=>CURLPROTO_HTTPS, CURLOPT_FOLLOWLOCATION=>false,
        CURLOPT_CONNECTTIMEOUT=>4, CURLOPT_TIMEOUT=>8,
        CURLOPT_SSL_VERIFYPEER=>true, CURLOPT_SSL_VERIFYHOST=>2,
        CURLOPT_USERAGENT=>'WATITA-VersionsCheck/1.0',
        CURLOPT_WRITEFUNCTION=>static fn($handle,$chunk)=>strlen($chunk)
    ]);
    return curl_exec($ch) ? (int)curl_getinfo($ch,CURLINFO_RESPONSE_CODE) : 0;
}
function protectVersions(string $web): void {
    $host=strtolower((string)($_SERVER['HTTP_HOST']??''));
    $host=preg_replace('/:443$/D','',$host);
    $script=$_SERVER['SCRIPT_NAME']??'';
    check(preg_match('~\Ahttps://([a-zA-Z0-9.-]+)(/[a-zA-Z0-9_./-]*)?\z~D',$web,$parts)===1
        && strtolower($parts[1])===$host && rtrim($parts[2]??'','/').'/update.php'===$script,
        'Para verificar la protección de versions, url_webview debe coincidir con la dirección HTTPS de este cliente.');
    $root=ROOT.'/versions';
    folder($root);
    $rules=$root.'/.htaccess';
    $deny="Require all denied\n";
    check(!is_link($rules),'No se permiten enlaces en la protección de versions.');
    if (!file_exists($rules)) saveFile($rules,$deny,0644);
    check(is_file($rules) && trim((string)@file_get_contents($rules))===trim($deny),
        'Verifica la regla Require all denied en versions/.htaccess.');
    // Comprobar archivos estáticos y PHP por si el hosting usa un proxy frontal.
    foreach (['css','php'] as $ext) {
        $name='check-'.bin2hex(random_bytes(12)).'.'.$ext;
        $probe=$root.'/'.$name;
        saveFile($probe,'/* WATITA */',0644);
        try {
            $status=versionsStatus(rtrim($web,'/').'/versions/'.$name);
            check($status===403,'No se pudo confirmar el bloqueo web de versions (HTTP '.$status.'). Se canceló la actualización.');
        } finally {
            @unlink($probe);
        }
    }
}
function versionsFolder(): string {
    $stamp=(new DateTimeImmutable('now',new DateTimeZone('America/Guayaquil')))->format('Y-m-d_H-i-s');
    $name=$stamp;
    for ($i=2;file_exists(ROOT.'/versions/'.$name) || is_link(ROOT.'/versions/'.$name);++$i) {
        $name=$stamp.'-'.$i;
    }
    check(@mkdir(ROOT.'/versions/'.$name,0700),'No se pudo crear la carpeta con fecha y hora.');
    return $name;
}
function latestUpdate(string $dir,array $batches): string {
    // El historial ya viene ordenado del más reciente al más antiguo.
    foreach ($batches as $row) {
        $index=versionMeta($dir,$row[3]);
        if (is_file($index) && (readState($index)['reason']??'')==='Versión instalada') {
            return basename($row[3]);
        }
    }
    return '';
}
function deleteVersion(string $dir,string $base): void {
    $lot=basename($base);
    check(dirname($base)===ROOT.'/versions' && realpath($base)===$base &&
        preg_match('/^\d{4}-\d{2}-\d{2}_\d{2}-\d{2}-\d{2}(?:-\d+)?$/D',$lot)===1,'Ruta no válida.');
    $index=versionMeta($dir,$base);
    $meta=readState($index);
    $installed=readState($dir.'/installed.json');
    check(!empty($installed['lot']) && $installed['lot']!==$lot,'No se puede eliminar la versión instalada.');
    check(empty($meta['locked']),'Desbloquea la versión antes de eliminarla.');
    $entries=$meta['files']+($meta['removed']??[]);
    $paths=[];
    $tree=new RecursiveDirectoryIterator($base,FilesystemIterator::SKIP_DOTS);
    foreach (new RecursiveIteratorIterator($tree,RecursiveIteratorIterator::CHILD_FIRST) as $entry) {
        $path=$entry->getPathname();
        $name=substr($path,strlen($base)+1);
        check(!$entry->isLink() && realpath($path)===$path && ($entry->isDir() ||
            ($entry->isFile() && isset($entries[$name]))),'Hay archivos ajenos a la versión. Se canceló el borrado.');
        $paths[$path]=$entry->isDir();
    }
    foreach ($paths as $path=>$folder) {
        check(realpath($path)===$path && ($folder ? @rmdir($path) : @unlink($path)),
            'No se pudo completar el borrado. Revisa los permisos.');
    }
    check(@rmdir($base) && @unlink($index),'Revisa los permisos de la versión.');
}
function versionList(): array {
    $batches=[];
    $base=ROOT.'/versions';
    if (is_link($base) || !is_dir($base)) return [];
    $dirs=@scandir($base);
    check(is_array($dirs),'No se pudo leer el historial.');
    foreach ($dirs as $batch) {
        $path=$base.'/'.$batch;
        if (is_link($path) || !is_dir($path)) continue;
        if (!preg_match('/^\d{4}-\d{2}-\d{2}_\d{2}-\d{2}-\d{2}(?:-\d+)?$/D',$batch)) continue;
        $stamp=substr($batch,0,19);
        $files=[];
        $it=new RecursiveDirectoryIterator($path,FilesystemIterator::SKIP_DOTS);
        foreach (new RecursiveIteratorIterator($it) as $entry) {
            if ($entry->isLink() || !$entry->isFile()) continue;
            $name=substr($entry->getPathname(),strlen($path)+1);
            if (allowed($name) || (str_starts_with($name,'removed/') && managed(substr($name,8)))) $files[$name]=$entry->getSize();
        }
        if (!$files) continue;
        ksort($files);
        $label=substr($stamp,0,10).' · '.str_replace('-',':',substr($stamp,11));
        $where='versions/'.$batch.'/';
        $batches[$stamp.'-'.$batch]=[$label,$where,$files,$path];
    }
    krsort($batches,SORT_NATURAL);
    return $batches;
}


// El cliente solo selecciona entradas del índice generado en el servidor.
function downloadVersions(array $batches,string $private): never {
    $row=$batches[field('batch')]??null;
    check($row!==null,'Lote no disponible.');
    [,,$files,$base]=$row;
    $file=field('file');
    $asFolder=array_key_exists('folder',$_POST);
    $folder=field('folder');
    if (str_starts_with($file,'removed/') || str_starts_with($folder,'removed/')) {
        $meta=readState(versionMeta($private,$base));
        foreach ($files as $relative=>$size) {
            if ($asFolder ? !str_starts_with($relative,$folder) : $relative!==$file) continue;
            $path=$base.'/'.$relative;
            check(isset($meta['removed'][$relative]) && realpath($path)===$path
                && hash_file('sha256',$path)===$meta['removed'][$relative],'Copia retirada dañada.');
        }
    }
    $zipPath=null;
    check($asFolder!==array_key_exists('file',$_POST),'Selecciona un archivo o una carpeta.');
    if ($asFolder) {
        check(is_string($_POST['folder']) && ($folder==='' || preg_match('~\A(?:[A-Za-z0-9_-]+/)+\z~D',$folder)),
            'Carpeta no válida.');
        check(class_exists('ZipArchive'),'Activa la extensión ZIP de PHP en cPanel para descargar carpetas.');
        $name=basename($folder===''?$base:$folder).'.zip';
        $zipPath=$private.'/download-'.bin2hex(random_bytes(16)).'.zip';
        register_shutdown_function(static function() use ($zipPath) { if (is_file($zipPath)) @unlink($zipPath); });
        $zip=new ZipArchive();
        check($zip->open($zipPath,ZipArchive::CREATE|ZipArchive::EXCL)===true,'No se pudo preparar el ZIP.');
        foreach ($files as $relative=>$size) {
            if ($folder==='' && str_starts_with($relative,'removed/')) continue;
            if (!str_starts_with($relative,$folder)) continue;
            $source=$base.'/'.$relative;
            check(realpath($source)===$source && is_file($source)
                && $zip->addFile($source,substr($relative,strlen($folder))), 'No se pudo incluir un archivo.');
        }
        if ($folder==='' && dirname($base)===ROOT.'/versions' && is_file(versionMeta($private,$base))) {
            $meta=readState(versionMeta($private,$base));
            check($zip->addFromString('VERSION.txt',basename($base)."\n".versionText($meta)."\n".($meta['installed']['sha']??'')),
                'No se pudo incluir la descripción.');
        }
        check($zip->numFiles>0 && $zip->close(),'Carpeta vacía o ZIP no disponible.');
        $path=$zipPath;
    } else {
        check(isset($files[$file]),'Archivo no disponible.');
        $path=$base.'/'.$file;
        $name=basename($file);
    }
    check(realpath($path)===$path && is_file($path) && ($stream=@fopen($path,'rb')), 'Descarga no disponible.');
    session_write_close();
    header('Content-Type: '.($asFolder?'application/zip':'application/octet-stream'));
    header('Content-Disposition: attachment; filename="'.$name.'"');
    header('Content-Length: '.fstat($stream)['size']);
    fpassthru($stream);
    fclose($stream);
    exit;
}
function validateUpdater(string $data): void {
    check(function_exists('token_get_all'),'Activa tokenizer en PHP para verificar update.php.');
    check(str_starts_with($data,'<?php') && str_contains($data,'function publish(')
        && str_contains($data,'function validateUpdater(') && str_contains($data,REPO),
        'El archivo recibido no corresponde al actualizador de WATITA.');
    try {
        token_get_all($data,TOKEN_PARSE);
    } catch (ParseError) {
        throw new RuntimeException('El nuevo update.php no es compatible con la sintaxis de este PHP.');
    }
}
function publish(string $dir, string $ref, string $prefix, array $changes, string $web='', ?string &$lot=null, ?string $source=null,array $target=[],array $hashes=[]): string {
    check(preg_match('/^[0-9a-f]{40}$/D',$ref)===1 && count($changes)>0, 'Revisa primero los cambios.');
    // El propio actualizador solo puede sustituirse desde el commit revisado.
    if (isset($changes['update.php'])) {
        check($source===null && isset($changes['update.php'][0],$changes['update.php'][1]),
            'No se puede retirar ni restaurar el actualizador desde el historial.');
    }
    $id=gmdate('Ymd-His').'-'.bin2hex(random_bytes(4));
    $backup=$dir.'/'.$id;
    folder($backup);
    saveFile($backup.'/manifest.json', json_encode(['commit'=>$ref,'files'=>$changes],JSON_THROW_ON_ERROR));
    if ($source!==null) $target=readState(versionMeta($dir,$source))['installed']??[];
    protectVersions($web);
    $lot='';
    if ($source!==null && !activeVersion($dir) && extras([])) {
        $previous=is_file($dir.'/installed.json')?readState($dir.'/installed.json'):[];
        $fingerprint=hash('sha256',serialize(extras([])));
        if (($previous['inventory']??'')!==$fingerprint) $previous=[];
        $previous['inventory']=$fingerprint;
        $lot=snapshot($dir,$web,'Copia local antes de restaurar',$previous);
    }
    // Conservar originales privados para revertir una instalación fallida.
    $removed=$backup.'/removed';
    folder($removed);
    $moves=[];
    $pending=[];
    $done=[];
    try {
        foreach ($changes as $name=>[$old,$sha]) {
            $path=targetPath($name);
            check(oldId($path)===$old, 'El archivo local cambió. Revisa de nuevo.');
            if ($old!==null) {
                $sub=$removed;
                foreach (array_slice(explode('/',$name),0,-1) as $part) {
                    $sub.='/'.$part;
                    folder($sub);
                }
            }
            if ($sha===null) {
                check($old!==null,'Archivo sobrante no válido.');
                check(stat(dirname($path))['dev']===stat($sub)['dev'], 'No se puede respaldar en otro volumen.');
                $moves[$name]=$removed.'/'.$name;
                continue;
            }
            if ($source===null) {
                $data=downloadClient($ref,$prefix.$name,$sha,$hashes[$name]??null);
            } else {
                $from=$source.'/'.$name;
                check(realpath($from)===$from && is_string($data=@file_get_contents($from)),'No se pudo leer la versión.');
            }
            check(hash_equals($sha,blobId($data)), 'La descarga no coincide con GitHub: '.$name);
            if ($name==='update.php') validateUpdater($data);
            if ($old!==null) {
                $copy=@file_get_contents($path);
                check(is_string($copy) && blobId($copy)===$old, 'No se pudo respaldar '.$name);
                $sub=$backup;
                foreach (array_slice(explode('/',$name),0,-1) as $part) {
                    $sub.='/'.$part;
                    folder($sub);
                }
                saveFile($backup.'/'.$name.'.bak',$copy);
            }
            $pending[$name]=$backup.'/'.hash('sha256',$name).'.new';
            saveFile($pending[$name],$data,0644);
        }
        $install=static function(string $name,string $tmp) use (&$done,$changes): void {
            clearstatcache();
            $path=targetPath($name,true);
            check(oldId($path)===$changes[$name][0] && stat(dirname($path))['dev']===stat($tmp)['dev']
                && @rename($tmp,$path), 'No se pudo sustituir '.$name);
            $done[$name]=$path;
            if (function_exists('opcache_invalidate')) @opcache_invalidate($path,true);
        };
        foreach ($pending as $name=>$tmp) {
            if ($name!=='update.php') $install($name,$tmp);
        }
        if ($moves) {
            // Solo se mueve lo mostrado en la revisión. Sin borrados ni purga automática.
            foreach ($moves as $name=>$dest) {
                clearstatcache();
                $path=targetPath($name);
                check(!file_exists($dest) && !is_link($dest) && oldId($path)===$changes[$name][0]
                    && @rename($path,$dest), 'No se pudo retirar: '.$name);
                $done[$name]=$path;
                if (function_exists('opcache_invalidate')) @opcache_invalidate($path,true);
            }
        }
        // El proceso actual termina con el código anterior. La redirección carga el nuevo.
        if (isset($pending['update.php'])) $install('update.php',$pending['update.php']);
        clearstatcache();
        foreach ($changes as $name=>[$old,$sha]) {
            check(oldId(targetPath($name))===$sha,'No se pudo verificar la instalación de '.$name);
        }
        $target['inventory']=hash('sha256',serialize(extras([])));
        if ($source===null) {
            $retired=[];
            foreach ($moves as $name=>$path) $retired[$name]=[$path,$changes[$name][0]];
            $lot=snapshot($dir,$web,'Versión instalada',$target,$retired);
            $target['lot']=$lot;
            $target['latestLot']=$lot;
        } else {
            $target['lot']=basename($source);
            $previousState=is_file($dir.'/installed.json')?readState($dir.'/installed.json'):[];
            $target['latestLot']=$previousState['latestLot']??latestUpdate($dir,versionList());
        }
        saveFile($dir.'/installed.json',json_encode($target,JSON_THROW_ON_ERROR));
        return $id;
    } catch (Throwable $e) {
        if ($source===null && $lot!=='') @unlink(versionMeta($dir,ROOT.'/versions/'.$lot));
        $failed=false;
        foreach (array_reverse($done,true) as $name=>$path) {
            try {
                if (isset($moves[$name])) {
                    clearstatcache();
                    check(!file_exists($path) && !is_link($path) && @rename($moves[$name],$path),
                        'Revisa los archivos retirados del respaldo privado.');
                } elseif ($changes[$name][0]===null) check(@unlink($path),'No se pudo retirar el archivo.');
                else {
                    $copy=@file_get_contents($backup.'/'.$name.'.bak');
                    check(is_string($copy) && blobId($copy)===$changes[$name][0], 'Copia dañada.');
                    saveFile($path,$copy,0644);
                }
                if (function_exists('opcache_invalidate')) @opcache_invalidate($path,true);
            } catch (Throwable) { $failed=true; }
        }
        check(!$failed,'Restauración incompleta. Revisa el respaldo privado del lote '.$id);
        throw $e;
    } finally {
        foreach ($pending as $tmp) if (is_file($tmp)) @unlink($tmp);
    }
}

// Autenticación local. Nunca se acepta un origen, ruta o versión desde el formulario.
ini_set('display_errors','0');
header('Cache-Control: no-store');
header('Referrer-Policy: no-referrer');
header('X-Content-Type-Options: nosniff');
$scriptNonce=base64_encode(random_bytes(18));
header("Content-Security-Policy: script-src 'nonce-$scriptNonce'; default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'");
$view='error';
$error=$notice='';
try {
    check((!empty($_SERVER['HTTPS']) && strtolower($_SERVER['HTTPS'])!=='off') || (int)($_SERVER['SERVER_PORT']??0)===443, 'Utiliza HTTPS para abrir update.php.');
    check(extension_loaded('curl'), 'Activa cURL en cPanel.');
    $dir=privateDir();
    $file=$dir.'/admin.json';
    $code=$dir.'/activacion.txt';
    $attempts=$dir.'/intentos.json';
    $lock=@fopen($dir.'/update.lock','c');
    check($lock && flock($lock,LOCK_EX|LOCK_NB),'Hay otra comprobación o actualización en curso. Intenta de nuevo en unos instantes.');
    clearstatcache();
    $setup=!file_exists($file);
    if ($setup && !is_file($code)) saveFile($code,bin2hex(random_bytes(12))."\n");
    $admin=$setup ? [] : readState($file);
    $id=substr(hash('sha256',ROOT),0,12);
    session_name('WATITUP'.$id);
    ini_set('session.use_strict_mode','1');
    ini_set('session.use_only_cookies','1');
    session_set_cookie_params(['secure'=>true,'httponly'=>true,'samesite'=>'Strict','path'=>$_SERVER['SCRIPT_NAME']]);
    check(session_start(), 'No se pudo abrir una sesión.');
    $_SESSION['token'] ??= bin2hex(random_bytes(32));
    $token=$_SESSION['token'];
    $post=$_SERVER['REQUEST_METHOD']==='POST';
    if ($post) check(hash_equals($token,field('csrf')),'Sesión no válida. Vuelve a abrir update.php.');
    $action=$post ? field('action') : '';
    if ($action==='exit') {
        $_SESSION=[];
        session_destroy();
        redirectSelf();
    }
    $auth=!$setup && ($_SESSION['until']??0)>time() && isset($admin['id']) && ($_SESSION['admin']??null)===$admin['id'];
    if (!$auth) {
        $view=$setup ? 'setup':'login';
        if ($post) {
            check($action===$view,'Vuelve a abrir la página para iniciar sesión.');
            $tries=is_file($attempts) ? readState($attempts) : [];
            $tries=array_filter($tries,static fn($t)=>$t>time()-300);
            check(count($tries)<3,'Tres intentos fallidos. Espera cinco minutos.');
            $user=trim(field('user'));
            $pass=field('pass');
            $valid=$user!=='' && strlen($user)<=72 && strlen($pass)>=10 && strlen($pass)<=72
                   && !str_contains($user.$pass,"\0");
            if ($setup) {
                $key=trim((string)@file_get_contents($code));
                $ok=strlen($key)===24 && hash_equals($key,trim(field('key')));
            } else {
                $ok=$valid && password_verify($user,$admin['user']) && password_verify($pass,$admin['pass']);
            }
            if (!$ok) {
                $tries[]=time();
                saveFile($attempts,json_encode(array_values($tries)));
                throw new RuntimeException(count($tries)>=3 ? 'Tres intentos fallidos. Espera cinco minutos.' : 'Verifica los datos de acceso.');
            }
            if ($setup) {
                check($valid && $pass===field('repeat'),'Revisa el usuario y las contraseñas. Usa entre 10 y 72 bytes de contraseña.');
                $admin=['id'=>bin2hex(random_bytes(16)), 'user'=>password_hash($user,PASSWORD_DEFAULT),
                        'pass'=>password_hash($pass,PASSWORD_DEFAULT)];
                saveFile($file,json_encode($admin,JSON_THROW_ON_ERROR));
                @unlink($code);
            }
            @unlink($attempts);
            check(session_regenerate_id(true),'No se pudo renovar la sesión.');
            $_SESSION=['admin'=>$admin['id'],'until'=>time()+900];
            redirectSelf();
        }
    } elseif ((!$post && ($_GET['view']??'')==='versions') || in_array($action,['download','preview','restore','lock','unlock','remove'],true)) {
        $view='versions';
        $notice=$_SESSION['notice']??'';
        unset($_SESSION['notice']);
        $active=activeVersion($dir);
        $state=is_file($dir.'/installed.json')?readState($dir.'/installed.json'):[];
        $installedLot=$state['lot']??'';
        $batches=versionList();
        $latestLot=$state['latestLot']??latestUpdate($dir,$batches);
        if (in_array($action,['lock','unlock','remove'],true)) {
            $selected=field('batch');
            check(isset($batches[$selected]),'Versión no disponible.');
            $base=$batches[$selected][3];
            $index=versionMeta($dir,$base);
            $meta=readState($index);
            check(hash_equals(hash_file('sha256',$index),field('revision')),'El estado cambió. Vuelve a revisar la versión.');
            if ($action==='remove') {
                check(field('confirm')===$selected,'Confirma la versión que deseas eliminar.');
                deleteVersion($dir,$base);
                $_SESSION['notice']='Versión eliminada · '.$batches[$selected][0];
            } else {
                $meta['locked']=$action==='lock';
                saveFile($index,json_encode($meta,JSON_THROW_ON_ERROR));
                $_SESSION['notice']=($meta['locked']?'Protegida':'Desbloqueada').' · '.$batches[$selected][0];
            }
            header('Location: update.php?view=versions',true,303);
            exit;
        }
        if ($action==='preview' || $action==='restore') {
            @set_time_limit(240);
            $selected=field('batch');
            check(isset($batches[$selected]),'Versión no disponible.');
            $row=$batches[$selected];
            [$diff,$web]=restorePlan($dir,$row);
            check((bool)$diff,'Esta versión ya coincide con el cliente actual.');
            $signature=hash('sha256',serialize([$selected,$diff,extras([])]));
            if ($action==='restore') {
                $review=$_SESSION['restore']??[];
                unset($_SESSION['restore'],$_SESSION['review']);
                check(($review['until']??0)>=time() && ($review['signature']??'')===$signature
                    && hash_equals($review['nonce'],field('nonce')),'Vuelve a revisar los cambios.');
                publish($dir,sha1($signature),'',$diff,$web,$lot,$row[3]);
                $_SESSION['notice']='Versión restaurada: '.basename($row[3]).'.'.($lot?' Estado anterior en versions/'.$lot:'');
                header('Location: update.php?view=versions',true,303);
                exit;
            }
            $nonce=bin2hex(random_bytes(20));
            $_SESSION['restore']=compact('nonce','signature')+['until'=>time()+600];
            $view='confirm';
        }
        if ($action==='download') downloadVersions($batches,$dir);
    } else {
        $view='review';
        $notice=$_SESSION['notice']??'';
        unset($_SESSION['notice']);
        [$branch,$prefix,$web]=origin();
        if ($action==='apply') {
            $review=$_SESSION['review']??null;
            unset($_SESSION['review']);
            check(isset($review['info']) && $review['source']===[$branch,$prefix] && $review['until']>=time()
                && hash_equals($review['nonce'],field('review')),'Revisa los cambios de nuevo antes de aplicar.');
            [$fresh,$tree,$hashes]=releaseData($dir,$branch,$prefix,($review['channel']??'')!=='GitHub Raw');
            [$verified]=plan($tree,$prefix);
            check($fresh['sha']===$review['ref'] && $verified===$review['changes'],
                'La versión o los archivos locales cambiaron. Vuelve a comprobar.');
            if (!empty($review['hashes'])) {
                check(!$hashes || $hashes===$review['hashes'],'El manifiesto cambió. Revisa la actualización.');
                $hashes=$review['hashes'];
            }
            session_write_close();
            @set_time_limit(240);
            $backup=publish($dir,$review['ref'],$prefix,$review['changes'],$web,$lot,null,$review['info'],$hashes);
            session_start();
            $_SESSION['notice']='Instalada: '.description($review['info']).($lot?' · Nueva versión en versions/'.$lot:'');
            header('Location: update.php?view=versions',true,303);
            exit;
        }
        unset($_SESSION['review']);
        [$info,$tree,$hashes,$channel]=releaseData($dir,$branch,$prefix,$action==='api');
        $ref=$info['sha'];
        [$changes,$same]=plan($tree,$prefix);
        if (!$changes && !activeVersion($dir)) {
            $info['inventory']=hash('sha256',serialize(extras([])));
            saveFile($dir.'/installed.json',json_encode($info,JSON_THROW_ON_ERROR));
        }
        if ($changes) {
            $nonce=bin2hex(random_bytes(20));
            $_SESSION['review']=['channel'=>$channel,'hashes'=>$hashes,'nonce'=>$nonce,'ref'=>$ref,'info'=>$info,'changes'=>$changes,'source'=>[$branch,$prefix],'until'=>time()+600];
        }
    }
} catch (Throwable $problem) {
    $error=$problem instanceof RuntimeException ? $problem->getMessage() : 'Error de procesamiento. Verifica la configuración de PHP.';
}
if (session_status()===PHP_SESSION_ACTIVE) session_write_close();
if (isset($lock) && is_resource($lock)) fclose($lock);
?>
<!doctype html>
<html lang="es">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Actualizaciones · WATITA</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#e7ecff;color:#232e56;font:16px/1.45 system-ui,sans-serif;padding:6vh 16px}
main{max-width:510px;margin:auto;padding:26px;border-radius:30px;background:#eef2ff;box-shadow:10px 12px 28px #a9b6db,-8px -8px 24px #fff}
header{color:#614ace;font-weight:750}h1{font-size:1.55rem;margin:12px 0}input,button,a{display:block;width:100%;font:inherit;border:0;border-radius:15px;padding:13px 16px}
input,ul{background:#e5ebff;box-shadow:inset 3px 4px 10px #bfcae6,inset -4px -4px 9px white;color:inherit}
label{display:block;margin-top:13px;font-weight:600}label input{margin-top:4px;font-weight:400}
button,a{cursor:pointer;margin-top:18px;text-align:center;font-weight:700;background:linear-gradient(#917bff,#6346d3);color:white;box-shadow:0 5px 0 #4535aa,0 8px 14px #b2bede}
a,button.light{background:#f7f9ff;color:#453da0;box-shadow:0 4px 0 #ccd6ef,0 7px 12px #c1cce4;text-decoration:none}
.description{white-space:pre-wrap;overflow-wrap:anywhere}.summary{display:block;font-size:.9rem;color:#453da0}p,li{overflow-wrap:anywhere}ul{list-style:none;max-height:36vh;overflow:auto;padding:10px 15px;border-radius:16px;font-size:.92rem}li{padding:6px 0}
.ok{color:#096352}.bad{color:#a81743}small{color:#455283}code{font-weight:bold}
details{margin:15px 0;padding:12px;border-radius:16px;background:#e3e9ff}
summary{cursor:pointer;font-weight:700}details small{display:block;overflow-wrap:anywhere;margin:6px 0}
main.history{max-width:660px}
.heading,.line,.actions,.doc{display:flex;align-items:center;gap:9px;justify-content:space-between}
.heading h1{font-size:clamp(1.1rem,5vw,1.55rem)}
.heading{margin-bottom:12px}
.version{background:#e3e9ff;padding:14px;border-radius:18px;margin:14px 0}
.stamp small,.doc small{display:block;font-variant-numeric:tabular-nums}
.line{flex-wrap:wrap}.actions{font-size:.87rem;font-weight:600;flex-wrap:wrap}
.ico,.restore{margin:0;width:auto;display:grid;place-items:center;padding:0 10px;height:40px;font-size:.84rem}
.ico{width:40px;flex:none;padding:0;font-size:1.28rem;color:#4939aa;background:#f8f9ff;border-radius:13px;box-shadow:0 3px 6px #adb9dd}
button:hover{filter:brightness(.96)}button:active{transform:translateY(1px)}
dialog{width:min(500px,94vw);max-height:84vh;max-height:84dvh;background:#eef2ff;color:inherit;border:0;border-radius:23px;padding:0 18px 20px;box-shadow:0 18px 60px #12184055;overscroll-behavior:contain}
dialog::backdrop{background:#16193980}body:has(dialog[open]){overflow:hidden}
dialog .heading{position:sticky;top:0;z-index:2;background:#eef2ff;padding:15px 0;margin:0}
h2{font-size:1.15rem;margin:0}#confirm{padding-top:20px}
.branch,.commit{padding:0;margin:0;background:none;border-radius:0;position:relative;overflow-wrap:anywhere}
.branch,.doc{border-top:1px solid #cdd5ed}
.branch summary{padding:16px 46px 16px 0}.zip{position:absolute;right:0;top:7px}
.children{margin-left:9px;padding-left:8px;border-left:2px solid #c8d0f4}
.doc{padding:7px 0;overflow-wrap:anywhere}.doc span{min-width:0}
.commit{margin-top:11px;font-size:.87rem;color:#49478c}
.commit summary{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.commit[open] summary{font-size:0}.commit[open] summary:after{content:'Ocultar comentario';font-size:.85rem}
@media(max-width:535px){body{padding:18px 9px}main.history{padding:15px}.version{padding:11px}.actions{gap:7px}.stamp{display:flex;align-items:center;gap:9px;flex-wrap:wrap}.line{gap:12px}.actions span{margin-right:auto}.actions{width:100%}}
body{font-size:14px;padding-top:3vh}main{padding:18px}h1,.heading h1{font-size:1.18rem}h2{font-size:1rem}
button,a{padding:10px;margin-top:12px;font-size:.88rem}
.history .heading{margin-bottom:5px}.heading h1{margin:6px 0}
.version{margin:9px 0;padding:10px 12px;border-radius:14px}.line{gap:6px}
.stamp .latest{color:#6040b6}.stamp{font-size:.81rem;flex-wrap:wrap}.stamp small,.actions,.commit,.commit[open] summary{font-size:.75rem}
.commit{margin-top:7px}.actions{gap:6px}.actions .ico,.restore{height:35px;border-radius:11px}
.actions .ico{width:35px;font-size:1rem}.restore{font-size:.75rem;padding:0 8px}
.erase{color:#ae2346}.erase:disabled{opacity:.35;cursor:not-allowed}
.lock[aria-pressed=true]{background:#fff0c2}
dialog[id^=delete]{padding-top:18px;font-size:.88rem}
button.danger{background:#af2548;box-shadow:0 3px 0 #801d3a}
@media(max-width:560px){main.history{padding:12px}.version{padding:9px}.stamp{display:flex;gap:8px;align-items:center}.actions{width:100%;justify-content:flex-end}.actions span{margin-right:auto}.line{gap:8px}}
@media(max-width:380px){.actions{gap:4px}.actions span{max-width:49px;line-height:1.1}.actions .ico{width:32px}.restore{padding:0 5px}}
.more-versions{padding:0;margin:12px 0;background:none}
.more-versions>summary{list-style:none;text-align:center;padding:9px;color:#5136a4;font-size:.84rem;background:#f7f9ff;border-radius:13px;box-shadow:0 3px 5px #ccd6ef}
.more-versions>summary::-webkit-details-marker{display:none}
.more-versions:not([open])>summary span:last-child,.more-versions[open]>summary span:first-child{display:none}
.more-versions small{margin:0}
</style>
<main class="<?=$view==='versions'?'history':''?>">
<header>WATITA · Actualizaciones</header>
<?php if ($notice): ?><p class="ok"><?=h($notice)?></p><?php endif ?>
<?php if ($error): ?><p class="bad" role="alert"><?=h($error)?></p><?php endif ?>
<?php if ($view==='setup' || $view==='login'): ?>
<h1><?=$setup?'Crea tu cuenta de administrador':'Inicia sesión'?></h1>
<form method="post" action="update.php">
<input type="hidden" name="csrf" value="<?=h($token)?>">
<input type="hidden" name="action" value="<?=$view?>">
<?php if ($setup): ?>
<p>En el administrador de archivos de cPanel, abre desde tu carpeta de inicio <code><?=h(basename($dir))?>/activacion.txt</code>. Copia el código para confirmar que administras el hosting.</p>
<label>Código de activación<input name="key" required autocomplete="off" spellcheck="false"></label>
<?php endif ?>
<label>Usuario<input name="user" maxlength="72" autocomplete="username" required></label>
<label>Contraseña<input type="password" name="pass" required minlength="10" maxlength="72" autocomplete="<?=$setup?'new':'current'?>-password"></label>
<?php if ($setup): ?>
<small>Usa al menos 10 caracteres.</small>
<label>Repite la contraseña<input type="password" name="repeat" required autocomplete="new-password"></label>
<?php endif ?>
<button><?=$setup?'Crear cuenta':'Continuar'?></button>
</form>
<?php elseif ($view==='confirm'): ?>
<dialog id="confirm" aria-labelledby="question">
<h2 id="question">¿Seguro que quieres restaurar esta versión?</h2>
<p class="description"><?=h(versionText(readState(versionMeta($dir,$row[3]))))?></p>
<p><?=h($row[1])?> · <?=count($diff)?> cambios</p>
<ul><?php foreach ($diff as $path=>[$old,$next]): ?>
<li><b><?=$next===null?'Retirar':($old===null?'Recuperar':'Reemplazar')?></b> <?=h($path)?></li>
<?php endforeach ?></ul>
<p>La versión actual seguirá disponible. Si hay cambios locales sin respaldo, se guardarán antes de restaurar.</p>
<form method="post" action="update.php">
<input type="hidden" name="csrf" value="<?=h($token)?>">
<input type="hidden" name="batch" value="<?=h($selected)?>">
<input type="hidden" name="nonce" value="<?=h($nonce)?>">
<button name="action" value="restore">Sí, restaurar</button></form>
<a href="update.php?view=versions">Cancelar</a></dialog><a href="update.php?view=versions">Volver al historial</a>
<?php elseif ($view==='versions'): ?>
<?php
function downloadIcon(): void { ?>
<svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3v12m-5-5 5 5 5-5M4 15v5h16v-5"/></svg>
<?php }
function showTree(array $nodes,string $prefix=''): void {
    uksort($nodes,static fn($a,$b)=>(is_array($nodes[$b])<=>is_array($nodes[$a]))?:strnatcasecmp((string)$a,(string)$b));
    foreach ($nodes as $leaf=>$entry):
        $path=$prefix.$leaf;
        if (is_array($entry)): ?>
<details class="branch">
<summary>📂 <?=h((string)$leaf)?></summary>
<button class="ico zip" name="folder" value="<?=h($path.'/')?>" aria-label="Descargar <?=h($path)?> en ZIP"><?php downloadIcon() ?></button>
<div class="children"><?php showTree($entry,$path.'/') ?></div>
</details>
<?php else: ?>
<div class="doc"><span><?=h((string)$leaf)?><small><?=number_format($entry,0,',','.')?> bytes</small></span>
<button class="ico" name="file" value="<?=h($path)?>" aria-label="Descargar <?=h($path)?>"><?php downloadIcon() ?></button></div>
<?php endif; endforeach;
}
?>
<div class="heading"><h1>Historial de versiones</h1>
<button type="button" class="ico" data-open="about" aria-label="Información del historial">ⓘ</button></div>
<dialog id="about" aria-labelledby="helpTitle">
<div class="heading"><h2 id="helpTitle">Sobre las versiones</h2><button class="ico" data-close aria-label="Cerrar">×</button></div>
<p><b>Activa</b> indica la versión en uso. <b>Actual</b> identifica la última actualización instalada desde GitHub.</p>
<p>Cada versión incluye todos los archivos administrados del cliente, incluso los que no cambiaron. La configuración local, los datos, las credenciales y el actualizador quedan fuera.</p>
<p>La carpeta <code>removed/</code> contiene los archivos retirados. Puedes descargarlos por separado. No se incluyen en el ZIP del cliente ni se reactivan al restaurar.</p>
<p>Usa 🔓 para proteger una versión y 🔒 para desbloquearla. La versión instalada nunca se puede eliminar.</p>
<small>Fecha y hora de Ecuador continental</small>
</dialog>
<?php if (!$error && !$batches): ?><p>Aún no hay versiones guardadas.</p><?php endif ?>
<?php $n=0; foreach (($batches??[]) as $key=>[$label,$where,$files,$base]):
$full=dirname($base)===ROOT.'/versions' && is_file(versionMeta($dir,$base));
$meta=$full?readState(versionMeta($dir,$base)):[];
$current=$full && basename($base)===$active;
$installed=$full && basename($base)===($installedLot??'');
$latest=$full && basename($base)===($latestLot??'');
$status=$current ? ($latest?'Activa · Actual':'Activa · No actual')
    : ($installed?'Instalada · Modificada':($latest?'Actual · No activa':($full?'Anterior':'Parcial')));
$locked=!empty($meta['locked']);
$revision=$full?hash_file('sha256',versionMeta($dir,$base)):'';
$n++;
$tree=[];
foreach ($files as $path=>$size) {
    $node=&$tree;
    foreach (explode('/',$path) as $part) $node=&$node[$part];
    $node=$size;
    unset($node);
}
?>
<?php if ($n===4): ?>
<details class="more-versions">
<summary><span>Ver más (<?=count($batches)-3?>)</span><span>Ver menos</span></summary>
<?php endif ?>
<section class="version">
<div class="line">
<div class="stamp"><b class="<?=$current?'ok':($latest?'latest':'')?>"><?=h($status)?></b><small><?=h($label)?></small></div>
<div class="actions"><span><?=count($files)?> archivos</span>
<button class="ico" type="button" data-open="files<?=$n?>" aria-label="Explorar versión <?=h($label)?>" title="Explorar archivos">📂</button>
<form method="post" action="update.php">
<input type="hidden" name="csrf" value="<?=h($token)?>">
<input type="hidden" name="batch" value="<?=h($key)?>">
<input type="hidden" name="action" value="download">
<button class="ico" name="folder" value="" title="Descargar ZIP" aria-label="Descargar ZIP de <?=h($label)?>"><?php downloadIcon() ?></button>
</form>
<?php if ($full && !$current): ?>
<form method="post" action="update.php">
<input type="hidden" name="csrf" value="<?=h($token)?>">
<input type="hidden" name="batch" value="<?=h($key)?>">
<button class="restore" name="action" value="preview">Restaurar</button>
</form>
<?php endif ?>
<?php if ($full): ?>
<form method="post" action="update.php">
<input type="hidden" name="csrf" value="<?=h($token)?>">
<input type="hidden" name="batch" value="<?=h($key)?>">
<input type="hidden" name="revision" value="<?=h($revision)?>">
<button class="ico lock" name="action" value="<?=$locked?'unlock':'lock'?>" aria-pressed="<?=$locked?'true':'false'?>" aria-label="<?=$locked?'Desbloquear versión':'Proteger versión'?>" title="<?=$locked?'Desbloquear versión':'Proteger versión'?>"><?=$locked?'🔒':'🔓'?></button>
</form>
<?php if (!$current && !$installed && !empty($installedLot)): ?>
<button type="button" class="ico erase" data-open="delete<?=$n?>" <?=$locked?'disabled':''?> aria-label="Eliminar versión <?=h($label)?>" title="<?=$locked?'Versión protegida':'Eliminar versión'?>">
<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15M10 10v7m4-7v7"/></svg></button>
<?php if (!$locked): ?>
<dialog id="delete<?=$n?>" aria-labelledby="deleteTitle<?=$n?>">
<h2 id="deleteTitle<?=$n?>">¿Eliminar esta versión?</h2>
<p><b><?=h($label)?></b></p><p class="description"><?=h(description($meta['installed']??[]))?></p>
<p>Se borrarán los <?=count($files)?> archivos de esta copia, incluidos los de <code>removed/</code>. Esta acción es irreversible.</p>
<form method="post" action="update.php">
<input type="hidden" name="csrf" value="<?=h($token)?>">
<input type="hidden" name="batch" value="<?=h($key)?>">
<input type="hidden" name="revision" value="<?=h($revision)?>">
<input type="hidden" name="action" value="remove">
<button type="button" class="light" data-close autofocus>Cancelar</button>
<button class="danger" name="confirm" value="<?=h($key)?>">Sí, eliminar</button>
</form></dialog>
<?php endif; endif; endif ?>
</div></div>
<?php if ($full): ?><details class="commit"><summary><?=h(explode("\n",description($meta['installed']??[]))[0])?></summary>
<div class="description"><?=h(versionText($meta))?></div></details><?php endif ?>
</section>
<dialog id="files<?=$n?>" aria-labelledby="label<?=$n?>">
<div class="heading"><div><h2 id="label<?=$n?>">Archivos de la versión</h2><small><?=h($label)?></small></div><button class="ico" data-close aria-label="Cerrar">×</button></div>
<form method="post" action="update.php">
<input type="hidden" name="csrf" value="<?=h($token)?>">
<input type="hidden" name="batch" value="<?=h($key)?>">
<input type="hidden" name="action" value="download">
<?php showTree($tree) ?>
</form></dialog>
<?php endforeach ?>
<?php if ($n>3): ?></details><?php endif ?>
<a href="update.php">Volver al actualizador</a>
<form method="post" action="update.php"><input type="hidden" name="csrf" value="<?=h($token)?>">
<button class="light" name="action" value="exit">Cerrar sesión</button></form>
<?php elseif ($view==='review'): ?>
<h1>Cliente web</h1>
<?php if (!$error): ?>
<p class="description"><b>Último commit del cliente</b><br><?=h(description($info))?></p>
<small><?=h($channel)?> · <?=h($branch.' · '.substr($ref,0,10))?> · <?=$same?> sin cambios</small>
<?php if ($changes): ?>
<p><?=count($changes)?> archivos pendientes</p>
<?php if (isset($changes['update.php'])): ?>
<p>Se actualizará también <code>update.php</code> al final de la instalación. Su copia anterior quedará en la carpeta privada.</p>
<?php endif ?>
<ul><?php foreach ($changes as $path=>[$previous,$next]): ?>
<li><strong class="<?=$next===null?'bad':''?>"><?=$next===null?'Guardar en removed/':($previous===null?'Nuevo':'Reemplazar')?></strong> <?=h($path)?></li>
<?php endforeach ?></ul>
<p>Después de instalar y verificar los cambios se guardará en versions una versión completa de los archivos administrados, incluidos los que no cambiaron. Se conservarán tus datos y configuración local.</p>
<form method="post" action="update.php">
<input type="hidden" name="csrf" value="<?=h($token)?>">
<input type="hidden" name="review" value="<?=h($nonce)?>">
<button name="action" value="apply">Actualizar y guardar nueva versión</button>
</form>
<?php else: ?><p class="ok">El cliente web está actualizado.</p><?php endif ?>
<?php endif ?>
<a href="update.php?view=versions">Historial de versiones</a>
<a href="update.php">Volver a comprobar</a>
<form method="post" action="update.php">
<input type="hidden" name="csrf" value="<?=h($token)?>">
<button class="light" name="action" value="api">Verificar con la API de GitHub</button>
</form>
<form method="post" action="update.php"><input type="hidden" name="csrf" value="<?=h($token)?>">
<button class="light" name="action" value="exit">Cerrar sesión</button></form>
<?php elseif ($error): ?><a href="update.php">Volver a abrir</a><?php endif ?>
</main>
<script nonce="<?=h($scriptNonce)?>">
document.querySelectorAll('[data-open]').forEach(button=>{
 button.onclick=()=>document.getElementById(button.dataset.open).showModal();
});
document.querySelectorAll('[data-close]').forEach(button=>{
 button.onclick=()=>button.closest('dialog').close();
});
const confirmation=document.getElementById('confirm');
if(confirmation){
 confirmation.oncancel=()=>location.replace('update.php?view=versions');
 confirmation.showModal();
 confirmation.querySelector('a').focus();
}
</script></html>
