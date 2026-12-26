<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="camara" class="panel" aria-label="Cámara y Voz" hidden>
  <header>
    <button type="button" class="clay" data-go="inicio" aria-label="Volver al inicio">
      <svg viewBox="0 0 24 24"><path d="m15 6-6 6 6 6"/></svg>
    </button>
    <div><h1 tabindex="-1">Cámara y Voz</h1><small>OmniControl</small></div>
    <span id="cam-state" role="status">Vista previa</span>
    <button type="button" class="clay" id="cam-switch" disabled aria-label="Cambiar de cámara" title="Cambiar de cámara">
      <svg viewBox="0 0 24 24"><path d="M8 5l2-3h4l2 3h4q2 0 2 2v12q0 2-2 2H4q-2 0-2-2V7q0-2 2-2Z"/><path d="M7 12a5 5 0 0 1 9-2l1 1m0-3v3h-3m3 3a5 5 0 0 1-9 2l-1-1m0 3v-3h3"/></svg>
      <small>—</small>
    </button>
    <?php orientationButton(); ?>
  </header>
  <div class="cam-view">
    <img id="cam-image" alt="Cámara del anfitrión" hidden>
    <div id="cam-empty">
      <i><svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="5" fill="currentColor"/></svg></i>
      <strong>Cámara del anfitrión</strong>
      <span id="cam-detail" role="status">La imagen aparecerá aquí</span>
    </div>
    <span id="cam-caption" hidden></span>
  </div>
  <div class="cam-controls">
    <button type="button" class="clay" id="cam-connect">
      <svg viewBox="0 0 24 24"><rect x="2" y="5" width="14" height="14" rx="3"/><path d="m16 10 6-4v12l-6-4z"/></svg>
      <b>Conectar</b><small>Iniciar cámara</small>
    </button>
    <button type="button" class="clay" id="cam-listen" aria-pressed="false" disabled>
      <svg viewBox="0 0 24 24"><path d="M3 9h4l5-4v14l-5-4H3zM16 9a4 4 0 0 1 0 6m3-9a8 8 0 0 1 0 12"/></svg>
      <b>Escuchar</b><small>Apagado</small>
    </button>
    <button type="button" class="clay" id="cam-mic" aria-pressed="false" disabled>
      <svg viewBox="0 0 24 24"><rect x="9" y="2" width="6" height="13" rx="3"/><path d="M5 11a7 7 0 0 0 14 0m-7 7v4m-3 0h6"/></svg>
      <b>Micrófono</b><small>Apagado</small>
    </button>
  </div>
  <div class="cam-volume">
    <label for="cam-level">Volumen</label><output for="cam-level">70%</output>
    <input type="range" id="cam-level" min="0" max="100" value="70">
  </div>
  <p id="cam-info" aria-live="polite">Conecta para solicitar acceso en la PC</p>
</section>
