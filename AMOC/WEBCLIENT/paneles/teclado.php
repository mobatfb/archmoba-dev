<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="teclado" class="panel board" aria-label="Teclado" hidden>
  <?php headPanel('Teclado', orientation: true); ?>
  <div id="keys" role="group" aria-label="Teclado en pantalla"></div>
  <template id="keycap"><button class="key"><span class="cap"><span></span></span></button></template>
  <svg class="defs" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
    <symbol id="windows" viewBox="0 0 32 28">
      <path fill="currentColor" stroke="none" d="M5 3h10v10H5zM17 3h10v10H17zM5 15h10v10H5zM17 15h10v10H17z"/>
    </symbol>
    <symbol id="enter" viewBox="0 0 32 28"><path d="M28 5v13H4m7-7-7 7 7 7" stroke-width="3"/></symbol>
    <symbol id="delete" viewBox="0 0 32 28"><path d="M2 14 10 5H29V23H10ZM15 10l8 8m0-8-8 8"/></symbol>
    <symbol id="shift" viewBox="0 0 32 28"><path d="M16 3 5 14h6v10h10V14h6Z"/></symbol>
    <symbol id="arrow" viewBox="0 0 32 28"><path d="M6 14h20m-6-6 6 6-6 6"/></symbol>
  </svg>
</section>
