<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="ajustes" class="panel form-panel" aria-label="Configuración" hidden>
  <?php headPanel('Configuración', 'inicio', false); ?>
  <div class="form-body">
    <div class="columns">
      <article>
        <h2>Servidor de AM Link</h2>
        <p id="server">Cargando configuración…</p>
        <div class="row">
          <button id="reload" class="clay">Recargar API</button>
          <button id="forget" class="clay">Olvidar cuenta</button>
        </div>
        <p>Inicia el anfitrión en tu PC y consulta el enlace con la misma cuenta.</p>
      </article>
      <article>
        <h2>Enlace publicado</h2>
        <input id="url" aria-label="Enlace publicado" readonly hidden>
        <button type="button" id="copy" class="clay" disabled>Copiar URL</button>
      </article>
    </div>
    <div class="result">
      <output id="message" role="status">Conecta tu cuenta de AM Link.</output>
    </div>
  </div>
</section>
