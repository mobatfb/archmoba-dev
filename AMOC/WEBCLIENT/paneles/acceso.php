<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<div id="cargando" role="status" aria-label="Cargando"></div>
<section id="acceso" class="panel form-panel" aria-labelledby="brand" hidden>
  <h1 id="brand" tabindex="-1">OmniControl</h1>
  <form id="login" class="form-body" method="post" autocomplete="on">
    <label>Usuario<input id="user" name="username" required maxlength="90" autocomplete="username" autocapitalize="none" spellcheck="false"></label>
    <label>Contraseña<input type="password" id="pass" name="password" required maxlength="72" autocomplete="current-password"></label>
    <label class="check"><input id="remember" type="checkbox">Recordar cuenta</label>
    <p id="login-error" role="alert"></p>
    <button type="submit" id="login-button" class="clay primary">Continuar</button>
  </form>
</section>
