<?php
declare(strict_types=1);
// Global username registry for the no-MySQL demo. Atomic flock prevents collisions.
function sincro_username(string $email, ?string $requested=null):string {
 $email=strtolower(trim($email));$id=hash('sha256',$email);
 $dir=__DIR__.'/data';
 if(!is_dir($dir)&&!mkdir($dir,0700,true))throw new RuntimeException('No se pudo crear el almacenamiento');
 $path=$dir.'/usernames.json';
 $f=fopen($path,'c+');if(!$f||!flock($f,LOCK_EX))throw new RuntimeException('No se pudo bloquear el registro');
 try{
  rewind($f);$registry=json_decode(stream_get_contents($f)?:'{}',true);
  if(!is_array($registry))$registry=[];
  $accounts=$registry['accounts']??[];$reserved=$registry['reserved']??[];
  $current=$accounts[$id]??null;
  if($requested===null){
    if(is_string($current)&&$current!=='')return $current;
    $base=strtolower(explode('@',$email,2)[0]);
    $base=preg_replace('/[^a-z0-9._-]/','',$base)?:'usuario';
    $base=substr($base,0,22);
    $candidate=$base;$suffix=2;
    while(isset($reserved[$candidate])){$postfix=(string)$suffix++;$candidate=substr($base,0,24-strlen($postfix)).$postfix;}
  }else{
    $candidate=strtolower(trim($requested));
    if(!preg_match('/^[a-z0-9][a-z0-9._-]{2,23}$/D',$candidate))throw new InvalidArgumentException('Usa de 3 a 24 caracteres: letras, numeros, punto, guion o guion bajo.');
    if(isset($reserved[$candidate])&&$reserved[$candidate]!==$id)throw new InvalidArgumentException('Ese nombre de usuario ya esta ocupado.');
    if($current===$candidate)return $current;
  }
  $accounts[$id]=$candidate;$reserved[$candidate]=$id;
  $registry=['accounts'=>$accounts,'reserved'=>$reserved];
  rewind($f);ftruncate($f,0);fwrite($f,json_encode($registry,JSON_UNESCAPED_UNICODE|JSON_PRETTY_PRINT));fflush($f);
  return $candidate;
 }finally{flock($f,LOCK_UN);fclose($f);}
}
