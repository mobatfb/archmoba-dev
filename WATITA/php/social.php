<?php
declare(strict_types=1);
namespace Watita;

function socialStore(callable $fn,bool $write=false): mixed {
    $dir=otpDirectory();$path=$dir.'/social.json';$lockPath=$dir.'/social.lock';
    $lock=is_link($lockPath)?false:@fopen($lockPath,'c');
    if(!$lock||!flock($lock,$write?LOCK_EX:LOCK_SH)||is_link($path))respond(503,['error'=>'Servicio social no disponible.']);
    try{
        $s=is_file($path)?json_decode((string)file_get_contents($path),true):[];
        if(!is_array($s))respond(503,['error'=>'Datos sociales no disponibles.']);
        $s+=['profiles'=>[],'follow'=>[],'likes'=>[],'notices'=>[],'reports'=>[],'hidden'=>[],'private'=>[],'batches'=>[],'interests'=>[],'last'=>[]];
        if ($write) $s['revision'] = ($s['revision'] ?? 0) + 1;
        $result = $fn($s);
        if ($write) writeOtpState($path, $s);
        return $result;
    }finally{flock($lock,LOCK_UN);fclose($lock);}
}
function socialId($id):bool{return is_string($id)&&preg_match('/\A[a-f0-9]{32}\z/',$id)===1;}
function socialClip($clip):bool{
    return is_string($clip)&&(in_array($clip,DEMO_CLIPS,true)||preg_match('~\Auploads/[a-f0-9]{64}\.(mp4|webm)\z~',$clip))&&!is_link(dirname(__DIR__).'/'.$clip)&&is_file(dirname(__DIR__).'/'.$clip);
}
function socialPermits(array $s,string $clip,string $actor):bool{
    if(isset($s['hidden'][$clip]))return false;
    if($actor!==''&&isset($s['reports'][hash('sha256',$actor.'|'.$clip)]))return false;
    return true;
}
function socialQuarantineDirectory():string{
    $directory=otpDirectory().'/quarantine';
    if(is_link($directory)||(!is_dir($directory)&&!@mkdir($directory,0700)&&!is_dir($directory))||realpath($directory)!==$directory)respond(503,['error'=>'Cuarentena no disponible.']);
    return $directory;
}
function socialQuarantine(string $clip):void{
    $directory=socialQuarantineDirectory();$base=basename($clip);
    $file=MEDIA_DIR.'/'.$base;$private=$directory.'/'.$base;
    $cover=substr($base,0,64).'.jpg';$from=MEDIA_DIR.'/'.$cover;$to=$directory.'/'.$cover;
    if(is_link($file)||is_link($private)||is_link($from)||is_link($to)||!is_file($file)||is_file($private)||is_file($to))respond(503,['error'=>'No se pudo proteger el video.']);
    if(is_file($from)&&!@rename($from,$to))respond(503,['error'=>'No se pudo proteger la miniatura.']);
    if(!@rename($file,$private)){if(is_file($to))@rename($to,$from);respond(503,['error'=>'No se pudo proteger el video.']);}
}
function socialPrivateDetails(array $s,string $actor):array{
    $result=[];if(!socialId($actor))return $result;
    foreach($s['private'] as $clip=>$owner){
        if($owner!==$actor||!isset($s['hidden'][$clip])||!preg_match('~\Auploads/[a-f0-9]{64}\.(mp4|webm)\z~',$clip))continue;
        $d=detailsFor($clip);$d['private']=true;
        $cover=otpDirectory().'/quarantine/'.substr(basename($clip),0,64).'.jpg';
        $d['thumbnail']=is_file($cover)&&!is_link($cover)?'private.php?clip='.rawurlencode($clip).'&cover=1':'';
        $result[$clip]=$d;
    }return $result;
}
function socialNotify(array &$s,string $target,string $actor,string $kind,string $clip='',int $count=1):void{
    if(!socialId($target)||$target===$actor)return;
    $n=&$s['notices'][$target];if(!is_array($n))$n=[];
    if($kind==='like'&&isset($n[0])&&!$n[0]['read']&&$n[0]['actor']===$actor&&$n[0]['clip']===$clip&&$n[0]['kind']===$kind){$n[0]['count']+=$count;$n[0]['time']=time();}
    else array_unshift($n,['id'=>bin2hex(random_bytes(12)),'actor'=>$actor,'kind'=>$kind,'clip'=>$clip,'count'=>$count,'time'=>time(),'read'=>false]);
    $n=array_slice($n,0,100);
}
function socialCommentNotice(string $clip,string $actor,string $replyOwner):void{
    socialStore(static function(&$s)use($clip,$actor,$replyOwner){$owner=detailsFor($clip)['authorId']??'';socialNotify($s,$owner,$actor,'comment',$clip);if($replyOwner!==$owner)socialNotify($s,$replyOwner,$actor,'reply',$clip);},true);
}
// El progreso de reproducción es personal. No reescribe ni invalida toda la red.
function socialLast(string $actor, string $legacy = ''): string {
    if (!socialId($actor)) return '';
    $file = otpDirectory() . '/last-' . $actor . '.json';
    if (is_link($file) || !is_file($file)) return $legacy;
    $last = json_decode((string) @file_get_contents($file), true);
    return is_string($last['clip'] ?? null) ? $last['clip'] : '';
}

function socialForgetClip(string $clip): void {
    socialStore(static function (&$s) use ($clip) {
        unset($s['likes'][$clip], $s['hidden'][$clip], $s['private'][$clip]);
        foreach ($s['reports'] as $key => $report)
            if ($report['clip'] === $clip) unset($s['reports'][$key]);
        foreach ($s['notices'] as $id => $items)
            $s['notices'][$id] = array_values(array_filter($items, static fn($n) => $n['clip'] !== $clip));
        foreach ($s['last'] as $id => $last)
            if ($last === $clip) unset($s['last'][$id]);
    }, true);
}

function socialRevision(array $s, string $actor): string {
    return hash('sha256', $actor . '|' . ($s['revision'] ?? 0));
}

// Un único catálogo visible alimenta inicio, hashtags, favoritos y notificaciones.
// No se envían rutas de la cuarentena a quienes no pueden acceder a ellas.
function socialSnapshot(array $s, string $actor, array &$details = []): array {
    $profiles = $s['profiles'];
    $visible = array_fill_keys(DEMO_CLIPS, true);
    $hidden = [];
    foreach (listing() as $clip) {
        if (!socialPermits($s, $clip, $actor)) {
            if (!isset($s['hidden'][$clip])) $hidden[] = $clip;
            continue;
        }
        $visible[$clip] = true;
        $d = $details[$clip] = detailsFor($clip);
        $id = $d['authorId'];
        if (socialId($id)) $profiles[$id] ??= ['name'=>$d['name'], 'username'=>'', 'photo'=>$d['photo']];
    }
    $followers = $totals = $counts = [];
    foreach ($s['follow'] as $id => $list) {
        if (isset($list[$actor])) $followers[] = (string) $id;
        foreach ($list as $target => $_) $totals[$target] = ($totals[$target] ?? 0) + 1;
    }
    foreach ($profiles as $id => $_) {
        $counts[$id] = ['following'=>count($s['follow'][$id] ?? []), 'followers'=>$totals[$id] ?? 0];
    }
    $likes = $favorites = [];
    foreach ($s['likes'] as $clip => $list) {
        if (!isset($visible[$clip])) continue;
        $likes[$clip] = array_sum($list);
        if (($list[$actor] ?? 0) > 0) $favorites[] = $clip;
    }
    $notices = array_filter($s['notices'][$actor] ?? [], static fn($n) => $n['clip'] === '' || isset($visible[$n['clip']]));
    $last = socialLast($actor, $s['last'][$actor] ?? '');
    return [
        'revision'=>socialRevision($s, $actor), 'publicClips'=>array_keys($details),
        'profiles'=>(object) $profiles, 'counts'=>(object) $counts,
        'following'=>array_keys($s['follow'][$actor] ?? []), 'followers'=>$followers,
        'hidden'=>$hidden, 'privateClips'=>(object) socialPrivateDetails($s, $actor),
        'likes'=>(object) $likes, 'favorites'=>$favorites, 'notifications'=>array_values($notices),
        'interests'=>(object) ($s['interests'][$actor] ?? []), 'last'=>isset($visible[$last]) ? $last : ''
    ];
}

// La foto del perfil se guarda a 128 px con calidad alta, separada de la copia ligera.
function storeProfilePortrait(string $actor, array $file): string {
    $tmp = $file['tmp_name'] ?? null;
    if (!socialId($actor) || ($file['error'] ?? null) !== UPLOAD_ERR_OK || !is_string($tmp)
        || !is_uploaded_file($tmp) || filesize($tmp) > 96 * 1024)
        respond(400, ['error'=>'No se pudo recibir la foto de perfil.']);
    $size = @getimagesize($tmp);
    if (!$size || $size[2] !== IMAGETYPE_JPEG || $size[0] !== 128 || $size[1] !== 128)
        respond(400, ['error'=>'La foto de perfil debe medir 128 × 128 píxeles. Actualiza la página e inténtalo de nuevo.']);

    if (is_link(MEDIA_DIR) || (!is_dir(MEDIA_DIR) && !@mkdir(MEDIA_DIR, 0755) && !is_dir(MEDIA_DIR))
        || !protectMediaMetadata())
        respond(503, ['error'=>'No se pudo preparar el almacenamiento de fotos.']);
    $index = MEDIA_DIR . '/index.html';
    if (is_link($index) || (!is_file($index) && !@touch($index)))
        respond(503, ['error'=>'Almacenamiento de fotos no disponible.']);
    $version = bin2hex(random_bytes(8));
    $dest = MEDIA_DIR . '/avatar-' . $actor . '.jpg';
    $part = MEDIA_DIR . '/.' . $version . '.part';
    if (is_link($dest) || !@move_uploaded_file($tmp, $part) || !@chmod($part, 0644) || !@rename($part, $dest)) {
        @unlink($part);
        respond(503, ['error'=>'No se pudo guardar la foto. Inténtalo otra vez.']);
    }
    return $version;
}

function socialRequest(string $token,string $action):never{
    if(!$token||!hash_equals($token,$_SERVER['HTTP_X_WATITA_TOKEN']??''))respond(403,['error'=>'Actualiza la página.']);
    $account=demoAccount();$actor=$account['id']??'';
    if ($action === 'social_snapshot') {
        if (isset($_POST['actor']) && $_POST['actor'] !== $actor) respond(409, ['error'=>'La cuenta cambió.']);
        session_write_close();
        $result = socialStore(static function (&$s) use ($actor) {
            if (($_POST['revision'] ?? '') === socialRevision($s, $actor)) return ['unchanged'=>true];
            return ['state'=>socialSnapshot($s, $actor)];
        });
        respond(200, ['ok'=>true] + $result);
    }
    if(!$account)respond(401,['error'=>'Inicia sesión para continuar.']);
    if(($_POST['actor']??'')!==$actor)respond(409,['error'=>'La cuenta cambió.']);
    if ($action === 'social_seen') {
        $clip = $_POST['clip'] ?? '';
        if (!socialClip($clip) || !socialStore(static fn(&$s) => socialPermits($s, $clip, $actor)))
            respond(404, ['error'=>'Video no disponible.']);
        if (socialLast($actor) !== $clip)
            writeOtpState(otpDirectory() . '/last-' . $actor . '.json', ['clip'=>$clip]);
        respond(200, ['ok'=>true]);
    }
    // El mismo orden de bloqueos que publicación y moderación evita carreras.
    $mediaLock=null;
    if($action==='social_report'){
        $path=MEDIA_DIR.'/index.html';$mediaLock=!is_link($path)&&is_dir(MEDIA_DIR)?@fopen($path,'c'):false;
        if(!$mediaLock||!flock($mediaLock,LOCK_EX))respond(503,['error'=>'Almacenamiento ocupado.']);
    }
    $result=socialStore(static function(&$s)use($actor,$account,$action){
        $s['profiles'][$actor]??=['name'=>$account['name'],'username'=>$account['username'],'photo'=>''];
        $clip=$_POST['clip']??'';$target=$_POST['target']??'';
        if($action==='social_follow'){
            if(!socialId($target)||$target===$actor)respond(400,['error'=>'Usuario inválido.']);
            if (!isset($s['profiles'][$target]) && !isset(socialSnapshot($s,$actor)['profiles']->{$target}))respond(404,['error'=>'Usuario no disponible.']);
            if(isset($s['follow'][$actor][$target]))unset($s['follow'][$actor][$target]);else{$s['follow'][$actor][$target]=true;socialNotify($s,$target,$actor,'follow');}
        }elseif($action==='social_profile'){
            $name=$_POST['name']??'';$username=$_POST['username']??'';$photo=$_POST['photo']??'';
            if(!is_string($name)||trim($name)===''||strlen($name)>120||!preg_match('//u',$name)||!is_string($username)||!preg_match('/\A[A-Za-z0-9._-]{1,30}\z/',$username)||!is_string($photo)||strlen($photo)>30000)respond(400,['error'=>'Perfil inválido.']);
            if($photo!==''){$prefix='data:image/jpeg;base64,';$bytes=str_starts_with($photo,$prefix)?base64_decode(substr($photo,strlen($prefix)),true):false;$image=$bytes!==false?@getimagesizefromstring($bytes):false;if(!$image||$image[2]!==IMAGETYPE_JPEG||$image[0]>128||$image[1]>128)respond(400,['error'=>'Foto inválida.']);}
            $profile = ['name'=>trim($name), 'username'=>$username, 'photo'=>$photo];
            if (isset($_FILES['portrait'])) {
                if ($photo === '') respond(400, ['error'=>'Falta la miniatura de la foto.']);
                $profile['portraitVersion'] = storeProfilePortrait($actor, $_FILES['portrait']);
            } elseif (isset($s['profiles'][$actor]['portraitVersion']) && $photo === $s['profiles'][$actor]['photo']) {
                $profile['portraitVersion'] = $s['profiles'][$actor]['portraitVersion'];
            }
            $s['profiles'][$actor] = $profile;
        }elseif($action==='social_read'){foreach($s['notices'][$actor]??[] as $i=>$n)$s['notices'][$actor][$i]['read']=true;}
        elseif(in_array($action,['social_like','social_report'],true)){
            if(!socialClip($clip)||!socialPermits($s,$clip,$actor))respond(404,['error'=>'Video no disponible.']);$d=detailsFor($clip);
            if($action==='social_like'){
                $amount=filter_var($_POST['amount']??'',FILTER_VALIDATE_INT,['options'=>['min_range'=>1,'max_range'=>100]]);$batch=$_POST['batch']??'';
                if(!$amount||!socialId($batch))respond(400,['error'=>'Me gusta inválido.']);
                if(!isset($s['batches'][$actor][$batch])){
                    $s['batches'][$actor][$batch]=time();if(count($s['batches'][$actor])>500)$s['batches'][$actor]=array_slice($s['batches'][$actor],-500,null,true);
                    $s['likes'][$clip][$actor]=($s['likes'][$clip][$actor]??0)+$amount;socialNotify($s,$d['authorId'],$actor,'like',$clip,$amount);
                    preg_match_all('/#[\p{L}\p{N}_]+/u',strtolower($d['description']),$tags);
                    foreach(array_unique($tags[0]) as $tag)$s['interests'][$actor][$tag]=min(1000,($s['interests'][$actor][$tag]??0)+$amount);
                    if(count($s['interests'][$actor]??[])>100){arsort($s['interests'][$actor]);$s['interests'][$actor]=array_slice($s['interests'][$actor],0,100,true);}
                }return ['total'=>array_sum($s['likes'][$clip]??[])];
            } else {
                if(!str_starts_with($clip,'uploads/')||$d['authorId']===$actor)respond(400,['error'=>'Solo puedes denunciar publicaciones de otras cuentas.']);
                $reason=$_POST['reason']??'';if(!in_array($reason,['violencia','acoso','sexual','spam','otro'],true))respond(400,['error'=>'Selecciona un motivo.']);
                $id=hash('sha256',$actor.'|'.$clip);$s['reports'][$id]??=['clip'=>$clip,'reason'=>$reason,'by'=>$actor,'time'=>time(),'status'=>'pending'];
                $unique=[];
                foreach($s['reports'] as $report)if($report['clip']===$clip&&$report['status']==='pending')$unique[$report['by']]=true;
                if(count($unique)>=2){
                    socialQuarantine($clip);$s['hidden'][$clip]=time();$s['private'][$clip]=$d['authorId'];
                    markHashtagsDirty();rebuildHashtagIndex();
                    // La denuncia no borra ni modifica el video original.
                }
            }
        }else respond(400,['error'=>'Acción inválida.']);
        return ['state'=>socialSnapshot($s,$actor)];
    },true);
    if($mediaLock){flock($mediaLock,LOCK_UN);fclose($mediaLock);}
    session_write_close();respond(200,['ok'=>true]+$result);
}
