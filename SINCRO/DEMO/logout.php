<?php
require __DIR__.'/auth.php';
if($_SERVER['REQUEST_METHOD']!=='POST'||!hash_equals($_SESSION['csrf'],(string)($_POST['csrf']??''))){http_response_code(403);exit('Acceso denegado');}
$_SESSION=[];session_destroy();header('Location: index.php');exit;
