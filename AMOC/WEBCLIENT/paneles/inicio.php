<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="inicio" class="panel board portrait" aria-label="Inicio" hidden>
  <header class="bar">
    <h1 tabindex="-1">OmniControl</h1>
    <button class="status" data-go="ajustes">Conectar AM Link</button>
    <button class="refresh lift" id="refrescar" title="Actualizar enlace (F5)" aria-label="Actualizar enlace"></button>
    <button class="clay orientation" type="button" title="Cambiar orientación" aria-label="Cambiar orientación">
      <svg width="24" height="24" viewBox="0 0 24 24" aria-hidden="true"><rect x="7" y="4" width="10" height="16" rx="2" transform="rotate(-40 12 12)"/><path d="M14 2a9 9 0 0 1 8 8l-3-2m-9 14a9 9 0 0 1-8-8l3 2"/></svg>
    </button>
    <button id="menu-button" class="clay" type="button" aria-label="Opciones" aria-haspopup="dialog" aria-controls="options" aria-expanded="false">
      <svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true"><path d="M4 6h16M4 12h16M4 18h16"/></svg>
    </button>
  </header>
  <nav aria-label="Paneles">
    <?php foreach (['mouse'=>'Mouse','teclado'=>'Teclado','mando'=>'Gamepad','remoto'=>'Control remoto','archivos'=>'Archivos','camara'=>'Cámara y Voz'] as $id => $label): ?>
      <button class="tile lift" data-go="<?= $id ?>" aria-label="<?= $label ?>" title="<?= $label ?>">
        <i class="art <?= $id ?>"></i><span><?= $label ?></span>
      </button>
    <?php endforeach ?>
  </nav>
</section>
<dialog id="options" aria-labelledby="options-title">
  <div class="options-card panel">
    <header>
      <h2 id="options-title">Opciones</h2>
      <button id="options-close" class="clay" type="button" aria-label="Cerrar opciones" autofocus>
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6 6 18"/></svg>
      </button>
    </header>
    <div class="options-list">
      <button id="expand" aria-describedby="expand-hint" class="clay" type="button" aria-pressed="false">
        <svg viewBox="0 0 28 28" aria-hidden="true"><path d="M5 11V5h6M17 5h6v6M5 17v6h6M17 23h6v-6"/></svg>
        <span>Pantalla completa</span>
        <small id="expand-hint">
          <span>Usa toda la pantalla para los controles.</span>
          <span>Vuelve a la vista normal.</span>
        </small>
      </button>
      <button id="names" class="clay preference" type="button" aria-pressed="false">
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 7V4h14v3M12 4v16M8 20h8"/></svg>
        <span>Mostrar nombres</span>
      </button>
      <button class="clay preference" type="button" id="dark-mode" aria-pressed="false">
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M21 13A9 9 0 0 1 11 3a9 9 0 1 0 10 10Z"/></svg>
        <span>Tema oscuro</span>
        <small>Cambia la apariencia de la aplicación.</small>
      </button>
      <button class="clay preference" type="button" id="haptics" aria-pressed="false">
        <svg viewBox="0 0 24 24" aria-hidden="true"><rect x="7.5" y="3" width="9" height="18" rx="2"/><path d="M4 7v10M1 10v4M20 7v10M23 10v4"/></svg>
        <span>Vibración</span>
        <small>Siente una respuesta al pulsar los botones.</small>
      </button>
      <a class="clay" href="descargar.php/OmniControl.apk" download="OmniControl.apk">
        <svg viewBox="0 0 24 24" aria-hidden="true"><rect x="5" y="2" width="14" height="20" rx="3"/><path d="M12 6v9m-4-4 4 4 4-4M11 19h2"/></svg>
        <span>Descargar para Android</span>
        <small>Instala la app en tu celular.</small>
      </a>
      <a class="clay" href="descargar.php/AMOC_Anfitrion.py" download="AMOC_Anfitrion.py">
        <svg viewBox="0 0 24 24" aria-hidden="true"><rect x="2" y="3" width="20" height="14" rx="3"/><path d="M12 6v8m-3-3 3 3 3-3M12 17v4m-5 0h10"/></svg>
        <span>Descargar para PC</span>
        <small>Controla tu computadora desde el celular.</small>
      </a>
      <button class="clay" type="button" id="logout">
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M10 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h5M9 12h12m-5-5 5 5-5 5"/></svg>
        <span>Cerrar sesión</span>
        <small>Desconecta tu cuenta de este dispositivo.</small>
      </button>
    </div>
  </div>
</dialog>
