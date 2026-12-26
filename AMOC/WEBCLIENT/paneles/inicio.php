<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="inicio" class="panel board portrait" aria-label="Inicio">
  <header class="bar">
    <h1 tabindex="-1">OmniControl</h1>
    <button class="status" data-go="ajustes">Conectar AM Link</button>
    <button class="refresh lift" id="refrescar" title="Actualizar enlace (F5)" aria-label="Actualizar enlace"></button>
    <button id="expand" class="clay" type="button" aria-pressed="false" title="Pantalla completa (F11)" aria-label="Pantalla completa">
      <svg viewBox="0 0 28 28" width="28" height="28" aria-hidden="true">
        <path d="M5 11V5h6M17 5h6v6M5 17v6h6M17 23h6v-6"/>
      </svg>
    </button>
    <button class="gear lift" data-go="ajustes" title="Configuración" aria-label="Configuración"></button>
  </header>
  <nav aria-label="Paneles">
    <?php foreach (['mouse'=>'Mouse','teclado'=>'Teclado','mando'=>'Gamepad','remoto'=>'Control remoto'] as $id => $label): ?>
      <button class="tile lift" data-go="<?= $id ?>" aria-label="<?= $label ?>" title="<?= $label ?>">
        <i class="art <?= $id ?>"></i><span><?= $label ?></span>
      </button>
    <?php endforeach ?>
  </nav>
  <a class="download-host" href="descargar.php" download="AMOC_Anfitrion.py">Descargar anfitrión</a>
</section>
