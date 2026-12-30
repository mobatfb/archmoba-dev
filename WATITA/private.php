<?php
declare(strict_types=1);
namespace Watita;
require_once __DIR__.'/php/publicaciones.php';
header('Cache-Control: private, no-store, max-age=0');
header('X-Content-Type-Options: nosniff');
$clip=$_GET['clip']??'';
if(!is_string($clip)||!preg_match('~\Auploads/[a-f0-9]{64}\.(mp4|webm)\z~',$clip,$m)){http_response_code(404);exit;}
$admin=($_GET['admin']??'')==='1';
session_name($admin?'WATITAADMIN':'WATITACLIPS');
session_start(['cookie_httponly'=>true,'cookie_samesite'=>$admin?'Strict':'Lax','cookie_secure'=>!empty($_SERVER['HTTPS'])&&$_SERVER['HTTPS']!=='off','use_strict_mode'=>true,'use_only_cookies'=>true]);
$actor=demoAccount()['id']??'';
$config=getenv('WATITA_ADMIN_PASSWORD_HASH')?:'';
$isAdmin=$admin&&$config!==''&&!empty($_SERVER['HTTPS'])&&$_SERVER['HTTPS']!=='off'&&($_SESSION['admin_until']??0)>time()&&hash_equals(hash('sha256',$config),(string)($_SESSION['config_digest']??''));
session_write_close();
$allowed=socialStore(static fn(&$s)=>isset($s['hidden'][$clip])&&($isAdmin||($actor!==''&&($s['private'][$clip]??'')===$actor)));
if(!$allowed){http_response_code(404);exit;}
$cover=($_GET['cover']??'')==='1';
$name=$cover?substr(basename($clip),0,64).'.jpg':basename($clip);
$file=socialQuarantineDirectory().'/'.$name;
if(is_link($file)||!is_file($file)||!($fp=@fopen($file,'rb'))){http_response_code(404);exit;}
$size=fstat($fp)['size'];$start=0;$end=$size-1;
header('Content-Type: '.($cover?'image/jpeg':($m[1]==='mp4'?'video/mp4':'video/webm')));
header('Accept-Ranges: bytes');
$range=$_SERVER['HTTP_RANGE']??'';
if($range!==''){
    if(!preg_match('/\Abytes=(\d*)-(\d*)\z/',$range,$a)||($a[1]===''&&$a[2]==='')){http_response_code(416);header('Content-Range: bytes */'.$size);exit;}
    if($a[1]==='')$start=max(0,$size-(int)$a[2]);else{$start=(int)$a[1];if($a[2]!=='')$end=min($end,(int)$a[2]);}
    if($start>$end||$start>=$size){http_response_code(416);header('Content-Range: bytes */'.$size);exit;}
    http_response_code(206);header('Content-Range: bytes '.$start.'-'.$end.'/'.$size);
}
$remaining=$end-$start+1;header('Content-Length: '.$remaining);
if(($_SERVER['REQUEST_METHOD']??'GET')==='HEAD'){fclose($fp);exit;}
fseek($fp,$start);
while($remaining>0&&!feof($fp)&&!connection_aborted()){$chunk=fread($fp,min(65536,$remaining));if($chunk===false||$chunk==='')break;echo $chunk;$remaining-=strlen($chunk);}
fclose($fp);
