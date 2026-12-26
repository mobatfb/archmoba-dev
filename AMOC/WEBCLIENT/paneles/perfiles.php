<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="perfiles" class="panel form-panel" aria-label="Perfiles del mando" hidden>
  <?php headPanel('Perfiles del mando', 'mando', false); ?>
  <div class="form-body">
    <div class="row toolbar">
      <select id="profile" aria-label="Perfil activo"></select>
      <button class="clay" id="create">Nuevo</button>
      <button class="clay" id="remove">Eliminar</button>
      <button class="clay" id="reset">Restablecer</button>
    </div>
    <label class="row deadzone">Zona muerta
      <input id="zone" type="range" min="0" max="60" step="1"><output for="zone" id="percent"></output>
    </label>
    <div id="mapping"></div>
    <footer class="row">
      <output id="profile-message" role="status"></output>
      <button id="save" class="clay primary">Guardar y usar</button>
    </footer>
  </div>
</section>
