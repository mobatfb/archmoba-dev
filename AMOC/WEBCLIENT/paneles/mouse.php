<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="mouse" class="panel board" aria-label="Mouse" hidden>
  <?php headPanel('Panel táctil', orientation: true); ?>
  <div id="pad" aria-label="Panel táctil. Toca para hacer clic o mantén pulsado para el clic derecho." role="application">
    <i hidden></i>
  </div>
  <div class="mouse-speed" role="group" aria-label="Sensibilidad del mouse">
    <button type="button" class="clay" id="speed-down" aria-label="Reducir sensibilidad">−</button>
    <output id="speed-value" aria-live="polite" aria-atomic="true">Sensibilidad <strong>60 %</strong></output>
    <button type="button" class="clay" id="speed-up" aria-label="Aumentar sensibilidad">+</button>
  </div>
  <span class="scroll-title">Scroll</span>
  <?php
    padButton('silencio', 30, 17);
    padButton('subir', 30, 89);
    padButton('bajar', 30, 161);
    padButton('arriba', 682, 89);
    padButton('abajo', 682, 161);
    padButton('izquierdo', 20, 242);
    padButton('derecho', 672, 242);
  ?>
</section>
