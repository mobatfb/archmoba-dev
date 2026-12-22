<?php
declare(strict_types=1);
require __DIR__.'/auth.php';
require __DIR__.'/users.php';
header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store, private');
function output(int $code,array $data):never{http_response_code($code);echo json_encode($data,JSON_UNESCAPED_UNICODE);exit;}
if($_SERVER['REQUEST_METHOD']!=='POST')output(405,['ok'=>false,'error'=>'Metodo no permitido']);
if(!hash_equals($_SESSION['csrf'],(string)($_POST['csrf']??'')))output(403,['ok'=>false,'error'=>'Solicitud invalida']);
$action=(string)($_POST['action']??'');
$email=strtolower(trim((string)($_POST['email']??'')));
if(strlen($email)>254||!filter_var($email,FILTER_VALIDATE_EMAIL))output(400,['ok'=>false,'error'=>'Correo invalido']);
if(!in_array($action,['send','verify'],true))output(400,['ok'=>false,'error'=>'Accion invalida']);
$dir=__DIR__.'/data';
if(!is_dir($dir)&&!mkdir($dir,0700,true))output(503,['ok'=>false,'error'=>'No se pudo guardar la sesion de prueba']);
$file=$dir.'/'.hash('sha256',$email).'.json';
$fh=fopen($file,'c+');
if(!$fh||!flock($fh,LOCK_EX))output(503,['ok'=>false,'error'=>'Error de almacenamiento']);
$raw=stream_get_contents($fh);
$s=json_decode($raw?:'{}',true);
if(!is_array($s))$s=[];
$now=time();
if(($s['locked_until']??0)>$now)output(429,['ok'=>false,'error'=>'Bloqueado una hora por cinco errores','locked_until'=>$s['locked_until']]);
if($action==='send'){
 if(($s['last_sent']??0)+60>$now)output(429,['ok'=>false,'error'=>'Espera 60 segundos para solicitar otro codigo']);
 $code=(string)random_int(100000,999999);
 $s['hash']=password_hash($code,PASSWORD_DEFAULT);$s['expires']=$now+300;$s['last_sent']=$now;
 $result=['ok'=>true,'demo_code'=>$code,'expires_at'=>$s['expires']];
}else{
 $code=(string)($_POST['code']??'');
 if(!preg_match('/^[0-9]{6}$/',$code))output(400,['ok'=>false,'error'=>'Introduce seis digitos']);
 if(empty($s['hash'])||($s['expires']??0)<=$now)output(400,['ok'=>false,'error'=>'Codigo vencido']);
 if(!password_verify($code,$s['hash'])){
  $s['failures']=($s['failures']??0)+1;
  if($s['failures']>=5){$s['locked_until']=$now+3600;unset($s['hash']);}
  $result=['ok'=>false,'error'=>$s['failures']>=5?'Bloqueado una hora':'Codigo incorrecto','locked_until'=>$s['locked_until']??null];
 }else{
  $s['verified']=true;$s['created_at']??=$now;$s['last_login']=$now;$s['failures']=0;unset($s['hash'],$s['expires']);
  $result=['ok'=>true];
 }
}
rewind($fh);ftruncate($fh,0);fwrite($fh,json_encode($s));fflush($fh);flock($fh,LOCK_UN);fclose($fh);
if($action==='verify'&&$result['ok']){try{$username=sincro_username($email);}catch(Throwable $e){output(503,['ok'=>false,'error'=>'No se pudo asignar el nombre de usuario']);}session_regenerate_id(true);$_SESSION['sincro_user']=['email'=>$email,'username'=>$username];}
output($result['ok']?200:(isset($result['locked_until'])&&$result['locked_until']?429:401),$result);
