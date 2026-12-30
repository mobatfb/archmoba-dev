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
        $s+=['profiles'=>[],'follow'=>[],'blocks'=>[],'likes'=>[],'notices'=>[],'reports'=>[],'hidden'=>[],'batches'=>[],'interests'=>[],'last'=>[]];
        $result=$fn($s);if($write)writeOtpState($path,$s);return $result;
    }finally{flock($lock,LOCK_UN);fclose($lock);}
}
function socialId($id):bool{return is_string($id)&&preg_match('/\A[a-f0-9]{32}\z/',$id)===1;}
function socialClip($clip):bool{
    return is_string($clip)&&(in_array($clip,DEMO_CLIPS,true)||preg_match('~\Auploads/[a-f0-9]{64}\.(mp4|webm)\z~',$clip))&&!is_link(dirname(__DIR__).'/'.$clip)&&is_file(dirname(__DIR__).'/'.$clip);
}
function socialBlocked(array $s,string $a,string $b):bool{return $a!==''&&$b!==''&&(isset($s['blocks'][$a][$b])||isset($s['blocks'][$b][$a]));}
function socialPermits(array $s,string $clip,string $actor):bool{return !isset($s['hidden'][$clip])&&!socialBlocked($s,$actor,detailsFor($clip)['authorId']??'');}
function socialNotify(array &$s,string $target,string $actor,string $kind,string $clip='',int $count=1):void{
    if(!socialId($target)||$target===$actor||socialBlocked($s,$actor,$target))return;
    $n=&$s['notices'][$target];if(!is_array($n))$n=[];
    if($kind==='like'&&isset($n[0])&&!$n[0]['read']&&$n[0]['actor']===$actor&&$n[0]['clip']===$clip&&$n[0]['kind']===$kind){$n[0]['count']+=$count;$n[0]['time']=time();}
    else array_unshift($n,['id'=>bin2hex(random_bytes(12)),'actor'=>$actor,'kind'=>$kind,'clip'=>$clip,'count'=>$count,'time'=>time(),'read'=>false]);
    $n=array_slice($n,0,100);
}
function socialCommentNotice(string $clip,string $actor,string $replyOwner):void{
    socialStore(static function(&$s)use($clip,$actor,$replyOwner){$owner=detailsFor($clip)['authorId']??'';socialNotify($s,$owner,$actor,'comment',$clip);if($replyOwner!==$owner)socialNotify($s,$replyOwner,$actor,'reply',$clip);},true);
}
function socialSnapshot(array $s,string $actor):array{
    $profiles=$s['profiles'];$hidden=array_keys($s['hidden']);
    foreach(listing() as $clip){$d=detailsFor($clip);$id=$d['authorId'];
        if(isset($s['hidden'][$clip])||socialBlocked($s,$actor,$id)){$hidden[]=$clip;continue;}
        if(socialId($id)&&!isset($profiles[$id]))$profiles[$id]=['name'=>$d['name'],'username'=>'','photo'=>$d['photo']];
    }
    $followers=[];foreach($s['follow'] as $id=>$list)if(isset($list[$actor]))$followers[]=(string)$id;
    $counts=[];foreach($profiles as $id=>$profile){if(socialBlocked($s,$actor,(string)$id)){unset($profiles[$id]);continue;}
        $n=0;foreach($s['follow'] as $list)if(isset($list[$id]))++$n;$counts[$id]=['following'=>count($s['follow'][$id]??[]),'followers'=>$n];}
    $likes=[];$favorites=[];foreach($s['likes'] as $clip=>$list){$likes[$clip]=array_sum($list);if(($list[$actor]??0)>0&&!in_array($clip,$hidden,true))$favorites[]=$clip;}
    $notices=array_values(array_filter($s['notices'][$actor]??[],static fn($n)=>!socialBlocked($s,$actor,$n['actor'])&&!in_array($n['clip'],$hidden,true)));
    return ['profiles'=>(object)$profiles,'counts'=>(object)$counts,'following'=>array_keys($s['follow'][$actor]??[]),'followers'=>$followers,'blocked'=>array_keys($s['blocks'][$actor]??[]),'hidden'=>array_values(array_unique($hidden)),'likes'=>(object)$likes,'favorites'=>$favorites,'notifications'=>$notices,'interests'=>(object)($s['interests'][$actor]??[]),'last'=>$s['last'][$actor]??''];
}
function socialRequest(string $token,string $action):never{
    if(!$token||!hash_equals($token,$_SERVER['HTTP_X_WATITA_TOKEN']??''))respond(403,['error'=>'Actualiza la página.']);
    $account=demoAccount();$actor=$account['id']??'';
    if($action==='social_snapshot')respond(200,['ok'=>true,'state'=>socialStore(static fn(&$s)=>socialSnapshot($s,$actor))]);
    if(!$account)respond(401,['error'=>'Inicia sesión para continuar.']);
    if(($_POST['actor']??'')!==$actor)respond(409,['error'=>'La cuenta cambió.']);
    $result=socialStore(static function(&$s)use($actor,$account,$action){
        $s['profiles'][$actor]??=['name'=>$account['name'],'username'=>$account['username'],'photo'=>''];
        $clip=$_POST['clip']??'';$target=$_POST['target']??'';
        if(in_array($action,['social_follow','social_block','social_unblock'],true)){
            if(!socialId($target)||$target===$actor)respond(400,['error'=>'Usuario inválido.']);
            $available=socialSnapshot($s,$actor)['profiles'];
            if(!isset($available->{$target})&&!isset($s['blocks'][$actor][$target]))respond(404,['error'=>'Usuario no disponible.']);
            if($action==='social_follow'){
                if(socialBlocked($s,$actor,$target))respond(403,['error'=>'Usuario bloqueado.']);
                if(isset($s['follow'][$actor][$target]))unset($s['follow'][$actor][$target]);else{$s['follow'][$actor][$target]=true;socialNotify($s,$target,$actor,'follow');}
            }elseif($action==='social_block'){$s['blocks'][$actor][$target]=true;unset($s['follow'][$actor][$target],$s['follow'][$target][$actor]);}
            else unset($s['blocks'][$actor][$target]);
        }elseif($action==='social_profile'){
            $name=$_POST['name']??'';$username=$_POST['username']??'';$photo=$_POST['photo']??'';
            if(!is_string($name)||trim($name)===''||strlen($name)>120||!preg_match('//u',$name)||!is_string($username)||!preg_match('/\A[A-Za-z0-9._-]{1,30}\z/',$username)||!is_string($photo)||strlen($photo)>30000)respond(400,['error'=>'Perfil inválido.']);
            if($photo!==''){$prefix='data:image/jpeg;base64,';$bytes=str_starts_with($photo,$prefix)?base64_decode(substr($photo,strlen($prefix)),true):false;$image=$bytes!==false?@getimagesizefromstring($bytes):false;if(!$image||$image[2]!==IMAGETYPE_JPEG||$image[0]>128||$image[1]>128)respond(400,['error'=>'Foto inválida.']);}
            $s['profiles'][$actor]=['name'=>trim($name),'username'=>$username,'photo'=>$photo];
        }elseif($action==='social_read'){foreach($s['notices'][$actor]??[] as $i=>$n)$s['notices'][$actor][$i]['read']=true;}
        elseif(in_array($action,['social_like','social_report','social_seen'],true)){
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
            }elseif($action==='social_seen'){$s['last'][$actor]=$clip;return [];}
            else{
                if(!str_starts_with($clip,'uploads/')||$d['authorId']===$actor)respond(400,['error'=>'Solo puedes denunciar publicaciones de otras cuentas.']);
                $reason=$_POST['reason']??'';if(!in_array($reason,['violencia','acoso','sexual','spam','otro'],true))respond(400,['error'=>'Selecciona un motivo.']);
                $id=hash('sha256',$actor.'|'.$clip);$s['reports'][$id]??=['clip'=>$clip,'reason'=>$reason,'by'=>$actor,'time'=>time(),'status'=>'pending'];
            }
        }else respond(400,['error'=>'Acción inválida.']);
        return ['state'=>socialSnapshot($s,$actor)];
    },true);
    session_write_close();respond(200,['ok'=>true]+$result);
}
