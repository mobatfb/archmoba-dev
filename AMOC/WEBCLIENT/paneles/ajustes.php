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
        <label class="check"><input type="checkbox" id="names">Mostrar nombres en el menú</label>
        <p>Inicia el anfitrión en tu PC y consulta el enlace con la misma cuenta.</p>
      </article>
      <form id="login" method="post" autocomplete="on">
        <h2 id="brand">ArchMoba OmniControl</h2>
        <label>Usuario<input id="user" name="username" required maxlength="90" autocomplete="username" autocapitalize="none" spellcheck="false"></label>
        <label>Contraseña de AM Link<input type="password" id="pass" name="password" autocomplete="current-password" maxlength="72"></label>
        <label class="check"><input id="remember" type="checkbox">Recordar cuenta y consultar al iniciar</label>
        <div class="row">
          <button type="submit" id="login-button" class="clay primary">Consultar enlace</button>
          <button type="button" id="copy" class="clay" disabled>Copiar URL</button>
        </div>
      </form>
    </div>
    <div class="result">
      <output id="message" role="status">Conecta tu cuenta de AM Link.</output>
      <input id="url" aria-label="Enlace publicado" readonly hidden>
    </div>
  </div>
</section>
