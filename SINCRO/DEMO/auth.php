<?php
declare(strict_types=1);
ini_set('session.use_strict_mode','1');
ini_set('session.use_only_cookies','1');
ini_set('session.cookie_httponly','1');
ini_set('session.cookie_samesite','Lax');
if(!empty($_SERVER['HTTPS']) && $_SERVER['HTTPS']!=='off')ini_set('session.cookie_secure','1');
if(session_status()!==PHP_SESSION_ACTIVE)session_start();
$_SESSION['csrf']??=bin2hex(random_bytes(32));
function sincro_user():?array{return $_SESSION['sincro_user']??null;}
