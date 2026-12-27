<?php
declare(strict_types=1);
require __DIR__ . '/php/base.php';
$csrf = $_SESSION['csrf'];
session_write_close();
define('AMOC_WEB',true);
require __DIR__ . '/paneles/ui.php';
?>
<!DOCTYPE html>
<html lang="es">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
  <meta name="theme-color" content="#e4e9ff">
  <meta name="am-csrf" content="<?= $csrf ?>">
  <title>ArchMoba OmniControl</title>
  <link rel="icon" href="data:image/png;base64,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">
  <script src="js/preferencias.js?v=006a"></script>
  <link rel="stylesheet" href="assets/arte-003b.css">
  <link rel="stylesheet" href="assets/cliente-003b.css?v=011a">
  <link rel="stylesheet" href="assets/remoto.css?v=012a">
  <link rel="stylesheet" href="assets/oscuro.css?v=006a">
  <link rel="stylesheet" href="assets/archivos.css?v=012a">
  <link rel="stylesheet" href="assets/camara.css?v=011a">
  <link rel="stylesheet" href="assets/omni-ia.css?v=022a">
  <script type="module" src="js/cliente.js?v=022a"></script>
</head>
<body>
<main id="app" aria-label="OmniControl">
  <?php foreach (['acceso','inicio','omni-ia','mouse','teclado','mando','remoto','archivos','camara','ajustes','perfiles'] as $page) {
      require __DIR__ . '/paneles/' . $page . '.php';
  } ?>
  <output id="screen-note" role="status" hidden></output>
</main>
<noscript>Activa JavaScript para conectar el cliente con AM Link.</noscript>
</body>
</html>
