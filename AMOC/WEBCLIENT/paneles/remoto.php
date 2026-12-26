<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="remoto" class="panel board" aria-label="Control remoto" hidden>
  <?php headPanel('Control remoto'); ?>
  <div class="remote-body">
    <i class="art remoto"></i>
    <h2>Control remoto</h2>
    <div class="row">
      <button class="clay" data-go="mouse">Mouse</button>
      <button class="clay" data-go="teclado">Teclado</button>
      <button class="clay" data-go="mando">Mando</button>
    </div>
  </div>
</section>
