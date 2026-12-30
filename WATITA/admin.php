<?php
declare(strict_types=1);
namespace Watita;
require_once __DIR__.'/php/publicaciones.php';
header('Cache-Control: no-store');header('X-Content-Type-Options: nosniff');header('X-Frame-Options: DENY');
header("Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'");
if(empty($_SERVER['HTTPS'])||$_SERVER['HTTPS']==='off'){http_response_code(403);exit('El panel requiere HTTPS.');}
session_name('WATITAADMIN');session_start(['cookie_httponly'=>true,'cookie_samesite'=>'Strict','cookie_secure'=>true,'use_strict_mode'=>true,'use_only_cookies'=>true]);
$config=getenv('WATITA_ADMIN_PASSWORD_HASH')?:'';
if($config===''||(password_get_info($config)['algoName']??'unknown')==='unknown'){http_response_code(503);exit('Panel deshabilitado. Configura WATITA_ADMIN_PASSWORD_HASH en el entorno privado del hosting.');}
$token=$_SESSION['csrf']??=bin2hex(random_bytes(32));
$authenticated=static fn()=>isset($_SESSION['admin_until'],$_SESSION['config_digest'])&&$_SESSION['admin_until']>time()&&hash_equals($_SESSION['config_digest'],hash('sha256',$config));
$error='';
if(($_SERVER['REQUEST_METHOD']??'')==='POST'){
    if(!is_string($_POST['token']??null)||!hash_equals($token,$_POST['token'])){http_response_code(403);exit('Solicitud inválida.');}
    $action=$_POST['action']??'';
    if($action==='login'&&!$authenticated()){
        $password=$_POST['password']??'';$ip=hash('sha256',$_SERVER['REMOTE_ADDR']??'unknown');
        $allowed=socialStore(static function(&$s)use($ip){
            $now=time();$s['admin_attempts']??=[];
            foreach($s['admin_attempts'] as $key=>$attempts){$s['admin_attempts'][$key]=array_values(array_filter($attempts,static fn($at)=>$at>$now-900));if(!$s['admin_attempts'][$key])unset($s['admin_attempts'][$key]);}
            if(count($s['admin_attempts'][$ip]??[])>=5)return false;$s['admin_attempts'][$ip][]=$now;return true;
        },true);
        if($allowed&&is_string($password)&&strlen($password)<=1024&&password_verify($password,$config)){
            session_regenerate_id(true);$_SESSION['admin_until']=time()+1800;$_SESSION['config_digest']=hash('sha256',$config);header('Location: admin.php',true,303);exit;
        }$error=$allowed?'Contraseña incorrecta.':'Demasiados intentos. Espera 15 minutos.';
    }elseif($authenticated()){
        if($action==='logout'){$_SESSION=[];session_destroy();header('Location: admin.php',true,303);exit;}
        if(!in_array($action,['hide','restore','dismiss'],true)){http_response_code(400);exit('Acción inválida.');}
        $clip=$_POST['clip']??'';if(!is_string($clip)||!preg_match('~\Auploads/[a-f0-9]{64}\.(mp4|webm)\z~',$clip)){http_response_code(400);exit('Video inválido.');}
        $index=MEDIA_DIR.'/index.html';$lock=!is_link($index)&&is_dir(MEDIA_DIR)?@fopen($index,'c'):false;
        if(!$lock||!flock($lock,LOCK_EX)){http_response_code(503);exit('Almacenamiento ocupado.');}
        try{
            socialStore(static function(&$s)use($clip,$action){
                $directory = socialQuarantineDirectory();
                $media=MEDIA_DIR.'/'.basename($clip);$private=$directory.'/'.basename($clip);
                if(is_link($media)||is_link($private))respond(403,['error'=>'Ruta no válida.']);
                if($action==='hide'){
                    if (is_file($media) && !is_file($private)) socialQuarantine($clip);
                    elseif(!is_file($private)||is_file($media))respond(409,['error'=>'El video no se puede retirar.']);
                    $s['hidden'][$clip] = time();
                    $owner = detailsFor($clip)['authorId'];
                    if (socialId($owner)) $s['private'][$clip] = $owner;
                }elseif($action==='restore'){
                    if (!is_file($private) || is_file($media)) respond(409, ['error'=>'El video no se puede restaurar.']);
                    $cover = substr(basename($clip), 0, 64) . '.jpg';
                    $privateCover = $directory . '/' . $cover;
                    $publicCover = MEDIA_DIR . '/' . $cover;
                    $hasCover = is_file($privateCover);
                    if (is_link($privateCover) || is_link($publicCover) ||
                        ($hasCover && (is_file($publicCover) || !@rename($privateCover, $publicCover))))
                        respond(503, ['error'=>'No se pudo restaurar la miniatura.']);
                    if (!@rename($private, $media)) {
                        if ($hasCover) @rename($publicCover, $privateCover);
                        respond(503, ['error'=>'No se pudo restaurar el video.']);
                    }
                    unset($s['hidden'][$clip],$s['private'][$clip]);
                }
                foreach($s['reports'] as $id=>$report)if($report['clip']===$clip)$s['reports'][$id]['status']=$action==='hide'?'hidden':($action==='restore'?'restored':'dismissed');
            },true);
            markHashtagsDirty();rebuildHashtagIndex();
        }finally{flock($lock,LOCK_UN);fclose($lock);}
        header('Location: admin.php',true,303);exit;
    }else{http_response_code(403);exit('Acceso no autorizado.');}
}
function e(string $v):string{return htmlspecialchars($v,ENT_QUOTES|ENT_SUBSTITUTE,'UTF-8');}
$logged=$authenticated();$state=$logged?socialStore(static fn(&$s)=>$s):[];
?>
<!doctype html><html lang="es"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>WATITA · Moderación</title><style>
*{box-sizing:border-box}body{margin:0;background:#101912;color:#f3f9ef;font:15px system-ui}main{max-width:900px;margin:auto;padding:24px}h1{font-size:25px}h2{font-size:19px}section{border:1px solid #354438;border-radius:14px;padding:16px;margin:15px 0}button,input{font:inherit;border:1px solid #596d58;border-radius:9px;padding:10px;background:#1e3021;color:inherit}button{cursor:pointer}button.primary{background:#b4f672;color:#111;border:0}a{color:#b4f672;overflow-wrap:anywhere}small{opacity:.7}article{border-bottom:1px solid #354438;padding:14px 0}article:last-child{border-bottom:0}.row{display:flex;gap:8px;flex-wrap:wrap;margin-top:10px}header{display:flex;justify-content:space-between;align-items:center}.error{color:#ffc2bd}input{width:100%;max-width:350px}
</style></head><body><main><header><h1>WATITA · Moderación</h1><?php if($logged): ?><form method="post"><input type="hidden" name="token" value="<?=e($token)?>"><button name="action" value="logout">Cerrar sesión</button></form><?php endif; ?></header>
<?php if(!$logged): ?><section><h2>Acceso administrativo</h2><?php if($error): ?><p class="error"><?=e($error)?></p><?php endif; ?><form method="post"><input type="hidden" name="token" value="<?=e($token)?>"><label>Contraseña<br><input type="password" name="password" autocomplete="current-password" required></label><div class="row"><button class="primary" name="action" value="login">Ingresar</button></div></form></section>
<?php else:$reports=$state['reports'];$pending=array_filter($reports,static fn($r)=>$r['status']==='pending');$clips=array_unique(array_merge(array_column($reports,'clip'),array_keys($state['hidden']),listing()));?>
<section><h2>Denuncias pendientes (<?=count($pending)?>)</h2><?php if(!$pending): ?><p>No hay denuncias pendientes.</p><?php endif; ?><?php foreach($pending as $r): ?><article><strong><?=e($r['reason'])?></strong> · <?=e(date('Y-m-d H:i',$r['time']))?><br><small><?=e($r['clip'])?></small></article><?php endforeach; ?></section>
<section><h2>Contenido publicado y denunciado</h2><?php foreach($clips as $clip):if(!preg_match('~\Auploads/[a-f0-9]{64}\.(mp4|webm)\z~',$clip))continue;$hidden=isset($state['hidden'][$clip]);$d=detailsFor($clip);$count=count(array_filter($pending,static fn($r)=>$r['clip']===$clip));?><article><strong><?=e($d['name'])?></strong> · <?=$hidden?(isset($state['private'][$clip])?'Privado por denuncias':'Retirado'):($count.' denuncias pendientes')?><p><?=e($d['description'])?></p><?php if(!$hidden&&socialClip($clip)):?><a href="<?=e($clip)?>" target="_blank" rel="noopener noreferrer">Ver video</a><?php elseif($hidden):?><a href="private.php?admin=1&amp;clip=<?=e(rawurlencode($clip))?>" target="_blank" rel="noopener noreferrer">Revisar video privado</a><?php endif;?><form class="row" method="post"><input type="hidden" name="token" value="<?=e($token)?>"><input type="hidden" name="clip" value="<?=e($clip)?>"><?php if($hidden):?><button name="action" value="restore">Restaurar</button><?php else:?><button name="action" value="hide">Retirar video</button><?php if($count):?><button name="action" value="dismiss">Descartar denuncias</button><?php endif;endif;?></form></article><?php endforeach;?></section>
<?php endif;?></main></body></html>