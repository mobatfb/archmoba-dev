<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="inicio" class="panel board" aria-label="Inicio">
  <header class="bar">
    <h1 tabindex="-1">OmniControl</h1>
    <button class="status" data-go="ajustes">Conectar AM Link</button>
    <button class="refresh lift" id="refrescar" title="Actualizar enlace (F5)" aria-label="Actualizar enlace"></button>
    <?php fullscreenButton(true); ?>
    <button class="gear lift" data-go="ajustes" title="Configuración" aria-label="Configuración"></button>
  </header>
  <nav aria-label="Paneles">
    <?php foreach (['mouse'=>'Mouse','teclado'=>'Teclado','mando'=>'Gamepad','remoto'=>'Control remoto'] as $id => $label): ?>
      <button class="tile lift" data-go="<?= $id ?>" aria-label="<?= $label ?>" title="<?= $label ?>">
        <i class="art <?= $id ?>"></i><span><?= $label ?></span>
      </button>
    <?php endforeach ?>
  </nav>
</section>
