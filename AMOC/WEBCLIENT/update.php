<?php
declare(strict_types=1);
// OmniControl · Actualizador autónomo para AMOC/WEBCLIENT (PHP 8.1+).
// No incluir la sesión del cliente. El administrador se crea una vez en cPanel.
const REPO = 'mobatfb/archmoba-dev';
const SETTINGS = 'https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/config/amoc.json';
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
    $dir = $home.'/amoc-privado-'.substr(hash('sha256', ROOT),0,12);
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
function requestGit(string $url, int $max, string $accept='application/vnd.github+json'): string {
    $c = curl_init($url);
    $data = '';
    curl_setopt_array($c, [
        CURLOPT_USERAGENT=>'OmniControl-WebUpdater/1.0',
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
    check($ok && $code===200, "GitHub no respondió correctamente (HTTP $code). Revisa la conexión o el límite de consultas.");
    return $data;
}
function allowed(string $name): bool {
    return preg_match('~\A(?:[A-Za-z0-9_-]+\.php|(?:php|paneles)/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+\.php|(?:assets|js)/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)*\.(?:js|mjs|css|webp|png|jpg|jpeg|ico|woff2?|svg))\z~D', $name)===1
        && !in_array(strtolower($name),['update.php','config.php'],true)
        && !preg_match('~(?:^|/)(?:config\.local|local|secrets?|credenciales|database|conexion)\.~i',$name)
        && !preg_match('~\.(?:php\d*|phtml|phar|cgi)\.~i',$name);
}
function targetPath(string $name, bool $create=false): string {
    check(allowed($name), 'Ruta excluida de la actualización.');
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
    return [$m[1],$m[2].'/WEBCLIENT/'];
}
function origin(): array {
    try {
        $json=requestGit(SETTINGS,65536);
    } catch (RuntimeException) {
        $json=requestGit(API.'/contents/config/amoc.json?ref=main',65536,'application/vnd.github.raw+json');
    }
    $settings=json_decode($json,true);
    check(is_string($settings['update_url']??null), 'Falta update_url en config/amoc.json.');
    return updateSource($settings['update_url']);
}
function revision(string $branch): string {
    $ref=trim(requestGit(API.'/commits/'.$branch,128,'application/vnd.github.sha'));
    check(preg_match('/^[a-f0-9]{40}$/D',$ref)===1, 'Versión de GitHub no válida.');
    return $ref;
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
            if ($sub==='' && !in_array($leaf,['paneles','php','assets','js'],true)) continue;
            if (!preg_match('/^[A-Za-z0-9_-]+$/D',$leaf) ||
                in_array(strtolower($leaf),['trash','uploads','backup','backups','datos','data','cache','storage','vendor','node_modules'],true)) continue;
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
function trashCount(array $changes): int {
    return count(array_filter($changes,static fn($pair)=>$pair[1]===null));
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
        if (!allowed($name)) continue;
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
    if (is_file(ROOT.'/index.php') && is_file(ROOT.'/php/base.php')) {
        check(isset($remote['php/base.php'],$remote['paneles/inicio.php'],$remote['js/cliente.js']),
            'Faltan archivos esenciales en GitHub. No se modificó el sitio.');
        $changes+=extras($remote);
    }
    return [$changes,$same];
}
function publish(string $dir, string $ref, string $prefix, array $changes): string {
    check(preg_match('/^[0-9a-f]{40}$/D',$ref)===1 && count($changes)>0, 'Revisa primero los cambios.');
    $id=gmdate('Ymd-His').'-'.bin2hex(random_bytes(4));
    $backup=$dir.'/'.$id;
    folder($backup);
    saveFile($backup.'/manifest.json', json_encode(['commit'=>$ref,'files'=>$changes],JSON_THROW_ON_ERROR));
    $trash=$dir.'/trash/'.$id;
    $moves=[];
    $pending=[];
    $done=[];
    try {
        foreach ($changes as $name=>[$old,$sha]) {
            $path=targetPath($name);
            check(oldId($path)===$old, 'El archivo local cambió. Revisa de nuevo.');
            if ($sha===null) {
                check($old!==null,'Archivo sobrante no válido.');
                folder($dir.'/trash');
                folder($trash);
                $sub=$trash;
                foreach (array_slice(explode('/',$name),0,-1) as $part) {
                    $sub.='/'.$part;
                    folder($sub);
                }
                check(stat(dirname($path))['dev']===stat($sub)['dev'], 'No se puede mover a trash en otro volumen.');
                $moves[$name]=$trash.'/'.$name;
                continue;
            }
            $data=requestGit('https://raw.githubusercontent.com/'.REPO.'/'.$ref.'/'.$prefix.$name,16777216);
            check(hash_equals($sha,blobId($data)), 'La descarga no coincide con GitHub: '.$name);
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
        foreach ($pending as $name=>$tmp) {
            clearstatcache();
            $path=targetPath($name,true);
            check(oldId($path)===$changes[$name][0] && stat(dirname($path))['dev']===stat($tmp)['dev']
                && @rename($tmp,$path), 'No se pudo sustituir '.$name);
            $done[$name]=$path;
            if (function_exists('opcache_invalidate')) @opcache_invalidate($path,true);
        }
        if ($moves) {
            // Solo se mueve lo mostrado en la revisión. Sin borrados ni purga automática.
            foreach ($moves as $name=>$dest) {
                clearstatcache();
                $path=targetPath($name);
                check(!file_exists($dest) && !is_link($dest) && oldId($path)===$changes[$name][0]
                    && @rename($path,$dest), 'No se pudo mover a trash: '.$name);
                $done[$name]=$path;
                if (function_exists('opcache_invalidate')) @opcache_invalidate($path,true);
            }
        }
        return $id;
    } catch (Throwable $e) {
        $failed=false;
        foreach (array_reverse($done,true) as $name=>$path) {
            try {
                if (isset($moves[$name])) {
                    clearstatcache();
                    check(!file_exists($path) && !is_link($path) && @rename($moves[$name],$path),
                        'Revisa la carpeta trash.');
                } elseif ($changes[$name][0]===null) check(@unlink($path),'No se pudo retirar el archivo.');
                else {
                    $copy=@file_get_contents($backup.'/'.$name.'.bak');
                    check(is_string($copy) && blobId($copy)===$changes[$name][0], 'Copia dañada.');
                    saveFile($path,$copy,0644);
                }
                if (function_exists('opcache_invalidate')) @opcache_invalidate($path,true);
            } catch (Throwable) { $failed=true; }
        }
        check(!$failed,'Restauración incompleta. Revisa el respaldo y trash del lote '.$id);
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
header("Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'");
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
    session_name('AMOCUP'.$id);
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
    } else {
        $view='review';
        $notice=$_SESSION['notice']??'';
        unset($_SESSION['notice']);
        [$branch,$prefix]=origin();
        if ($action==='apply') {
            $review=$_SESSION['review']??null;
            unset($_SESSION['review']);
            check($review && $review['source']===[$branch,$prefix] && $review['until']>=time()
                && hash_equals($review['nonce'],field('review')),'Revisa los cambios de nuevo antes de aplicar.');
            check(revision($branch)===$review['ref'],'GitHub cambió desde la última revisión. Vuelve a comprobar.');
            session_write_close();
            @set_time_limit(240);
            $backup=publish($dir,$review['ref'],$prefix,$review['changes']);
            session_start();
            $moved=trashCount($review['changes']);
            $_SESSION['notice']=(count($review['changes'])-$moved).' archivos actualizados. Respaldo en '.basename($dir).'/'.$backup.
                ($moved ? ' · '.$moved.' trasladados a '.basename($dir).'/trash/'.$backup : '');
            redirectSelf();
        }
        unset($_SESSION['review']);
        $ref=revision($branch);
        $tree=json_decode(requestGit(API.'/git/trees/'.$ref.'?recursive=1',10000000),true);
        check(is_array($tree),'GitHub devolvió un listado no válido.');
        [$changes,$same]=plan($tree,$prefix);
        if ($changes) {
            $nonce=bin2hex(random_bytes(20));
            $_SESSION['review']=['nonce'=>$nonce,'ref'=>$ref,'changes'=>$changes,'source'=>[$branch,$prefix],'until'=>time()+600];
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
<title>Actualizaciones · OmniControl</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#e7ecff;color:#232e56;font:16px/1.45 system-ui,sans-serif;padding:6vh 16px}
main{max-width:510px;margin:auto;padding:26px;border-radius:30px;background:#eef2ff;box-shadow:10px 12px 28px #a9b6db,-8px -8px 24px #fff}
header{color:#614ace;font-weight:750}h1{font-size:1.55rem;margin:12px 0}input,button,a{display:block;width:100%;font:inherit;border:0;border-radius:15px;padding:13px 16px}
input,ul{background:#e5ebff;box-shadow:inset 3px 4px 10px #bfcae6,inset -4px -4px 9px white;color:inherit}
label{display:block;margin-top:13px;font-weight:600}label input{margin-top:4px;font-weight:400}
button,a{cursor:pointer;margin-top:18px;text-align:center;font-weight:700;background:linear-gradient(#917bff,#6346d3);color:white;box-shadow:0 5px 0 #4535aa,0 8px 14px #b2bede}
a,button.light{background:#f7f9ff;color:#453da0;box-shadow:0 4px 0 #ccd6ef,0 7px 12px #c1cce4;text-decoration:none}
p,li{overflow-wrap:anywhere}ul{list-style:none;max-height:36vh;overflow:auto;padding:10px 15px;border-radius:16px;font-size:.92rem}li{padding:6px 0}
.ok{color:#096352}.bad{color:#a81743}small{color:#455283}code{font-weight:bold}
</style>
<main>
<header>OmniControl · Actualizaciones</header>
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
<?php elseif ($view==='review'): ?>
<h1>Cliente web</h1>
<?php if (!$error): ?>
<small><?=h($branch.' · '.substr($ref,0,10))?> · <?=$same?> sin cambios</small>
<?php if ($changes): $moved=trashCount($changes); ?>
<p><?=count($changes)?> archivos pendientes</p>
<ul><?php foreach ($changes as $path=>[$previous,$next]): ?>
<li><strong class="<?=$next===null?'bad':''?>"><?=$next===null?'Mover a trash':($previous===null?'Nuevo':'Cambio')?></strong> <?=h($path)?></li>
<?php endforeach ?></ul>
<p>Se respaldan los archivos reemplazados y se conserva la configuración local.</p>
<?php if ($moved): ?>
<p>Se moverán <?=$moved?> archivos a <code><?=h(basename($dir))?>/trash/</code> fuera del sitio. Podrás recuperarlos desde cPanel.</p>
<?php endif ?>
<form method="post" action="update.php">
<input type="hidden" name="csrf" value="<?=h($token)?>">
<input type="hidden" name="review" value="<?=h($nonce)?>">
<button name="action" value="apply"><?=$moved?'Actualizar y mover a trash':'Respaldar y actualizar'?></button>
</form>
<?php else: ?><p class="ok">El cliente web está actualizado.</p><?php endif ?>
<?php endif ?>
<a href="update.php">Volver a comprobar</a>
<form method="post" action="update.php"><input type="hidden" name="csrf" value="<?=h($token)?>">
<button class="light" name="action" value="exit">Cerrar sesión</button></form>
<?php elseif ($error): ?><a href="update.php">Volver a abrir</a><?php endif ?>
</main></html>
