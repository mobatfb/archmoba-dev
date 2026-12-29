<?php
declare(strict_types=1);
header('Cache-Control: private, no-store');
header('X-Content-Type-Options: nosniff');
header("Content-Security-Policy: default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; media-src 'self' blob:; frame-ancestors 'none'; object-src 'none'; base-uri 'none'");
header('Referrer-Policy: same-origin');
header('Permissions-Policy: camera=(self), microphone=(), geolocation=()');
require __DIR__ . '/src/almacen.php';
iniciarNavegador();
?>
<!doctype html>
<html lang="es">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
  <meta name="theme-color" content="#080e15">
  <title>WATITA · Tu viaje</title>
  <link rel="icon" href="assets/watita.png">
  <link rel="stylesheet" href="src/estilos.css?v=6">
  <script defer src="assets/iconos.js"></script>
  <script defer src="src/escenas.js?v=3"></script>
  <script defer src="src/camara.js?v=2"></script>
  <script defer src="src/avisos.js?v=6"></script>
  <script defer src="src/app.js?v=6"></script>
</head>
<body>
  <main id="watita-viaje" aria-label="WATITA">
    <div class="wt">
      <img id="wt-emblem" alt="" hidden src="assets/watita.png">
      <div class="screen" id="wt-page">
        <div class="loading">Abriendo WATITA…</div>
      </div>
      <div id="wt-announce" role="status" aria-live="polite" class="sr"></div>
      <div id="wt-status" role="status" hidden></div>
      <button type="button" id="wt-social" hidden></button>
    </div>
  </main>
  <noscript>Activa JavaScript para probar WATITA.</noscript>
</body>
</html>
