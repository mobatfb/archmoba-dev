<?php
declare(strict_types=1);
require __DIR__.'/auth.php';
require __DIR__.'/users.php';
header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store, private');
function send_json(int $status,array $data):never{http_response_code($status);echo json_encode($data,JSON_UNESCAPED_UNICODE);exit;}
if($_SERVER['REQUEST_METHOD']!=='POST')send_json(405,['ok'=>false,'error'=>'Método no permitido']);
if(!isset($_POST['csrf'])||!hash_equals($_SESSION['csrf'],(string)$_POST['csrf']))send_json(403,['ok'=>false,'error'=>'Solicitud inválida']);
if(empty($_SESSION['sincro_user']['email']))send_json(401,['ok'=>false,'error'=>'Primero debes ingresar a tu cuenta']);
$email=(string)$_SESSION['sincro_user']['email'];
try{
 $username=sincro_username($email,(string)($_POST['username']??''));
 $_SESSION['sincro_user']['username']=$username;
 send_json(200,['ok'=>true,'username'=>$username]);
}catch(InvalidArgumentException $e){send_json(422,['ok'=>false,'error'=>$e->getMessage()]);}
catch(Throwable $e){send_json(503,['ok'=>false,'error'=>'No se pudo guardar el nombre']);}
