<?php
declare(strict_types=1);
require_once __DIR__ . '/php/publicaciones.php';
[$publishToken, $published, $descriptions, $hashtags, $commentCounts, $demoAccount, $viewCounts, $social] = Watita\prepareFeed();
define('WATITA_VIEW', true);
?>
<!doctype html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="theme-color" content="#101912">
<title>WATITA</title>
<link rel="icon" type="image/webp" href="assets/watita.webp">
<link rel="stylesheet" href="assets/inicio.css?v=3">
<link rel="stylesheet" href="assets/camara.css?v=5">
<link rel="stylesheet" href="assets/perfil.css?v=30">
<link rel="stylesheet" href="assets/recorte.css?v=3">
<link rel="stylesheet" href="assets/social.css?v=5">
</head>
<body>
<?php
require __DIR__ . '/paneles/inicio.php';
require __DIR__ . '/paneles/busqueda.php';
require __DIR__ . '/paneles/autor.php';
require __DIR__ . '/paneles/visor.php';
require __DIR__ . '/paneles/comentarios.php';
require __DIR__ . '/paneles/perfil.php';
require __DIR__ . '/paneles/social.php';
require __DIR__ . '/paneles/datos.php';
?>
<script src="js/visualizaciones.js?v=1"></script>
<script src="js/transiciones.js?v=4"></script>
<script src="js/social.js?v=4"></script>
<script src="js/perfil.js?v=38"></script>
<script src="js/inicio.js?v=10"></script>
</body>
</html>
