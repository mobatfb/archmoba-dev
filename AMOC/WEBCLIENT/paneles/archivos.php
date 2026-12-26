<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="archivos" class="panel" aria-label="Archivos remotos" hidden>
  <div class="files-shell">
    <header class="bar">
      <button class="back lift" data-go="inicio" aria-label="Volver al inicio"><i class="symbol volver"></i></button>
      <h1 tabindex="-1">Archivos</h1>
      <button class="status" data-connect>Conectar AM Link</button>
    <button class="clay orientation" type="button" title="Cambiar orientación" aria-label="Cambiar orientación">
      <svg width="24" height="24" viewBox="0 0 24 24" aria-hidden="true"><rect x="7" y="4" width="10" height="16" rx="2" transform="rotate(-40 12 12)"/><path d="M14 2a9 9 0 0 1 8 8l-3-2m-9 14a9 9 0 0 1-8-8l3 2"/></svg>
    </button>
    </header>
    <div class="files-tools">
      <button class="clay" id="files-back" aria-label="Atrás" title="Atrás" disabled>←</button>
      <button class="clay" id="files-forward" aria-label="Adelante" title="Adelante" disabled>→</button>
      <button class="clay" id="files-up" aria-label="Carpeta superior" title="Carpeta superior" disabled>↑</button>
      <select id="files-quick" aria-label="Ubicaciones"></select>
      <nav id="files-path" aria-label="Ruta actual"></nav>
      <button class="clay" id="files-reload" title="Actualizar" aria-label="Actualizar archivos">↻</button>
      <input id="files-search" autocomplete="off" type="search" placeholder="Buscar en esta carpeta" aria-label="Buscar en esta carpeta">
    </div>
    <div class="files-work">
      <aside id="files-side" aria-label="Ubicaciones"></aside>
      <div class="files-main">
        <div class="files-cols">
          <button data-sort="name">Nombre</button>
          <button data-sort="modified">Modificación</button>
          <button data-sort="type">Tipo</button>
          <button data-sort="size">Tamaño</button>
        </div>
        <div id="files-list" aria-label="Contenido de la carpeta"></div>
      </div>
    </div>
    <footer><output id="files-count" role="status"></output><button id="files-more" class="clay" hidden>Ver más</button></footer>
  </div>
  <div id="files-shade" hidden>
    <section role="dialog" aria-modal="true" aria-labelledby="files-title" class="panel">
      <header><h2 id="files-title"></h2><button id="files-close" class="clay" aria-label="Cerrar">×</button></header>
      <div id="files-content"></div>
    </section>
  </div>
</section>
