<?php defined('WATITA_VIEW') || exit; ?>
<section id="cameraPanel" aria-label="Cámara de WATITA" hidden>
  <button type="button" id="pickVideo" title="Subir video" aria-label="Subir video del dispositivo" hidden>
  <svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <rect x="3" y="3" width="18" height="18" rx="4"/><path d="m3 16 5-5 4 4 3-3 6 6"/><circle cx="15.5" cy="8" r="1.5"/>
  </svg>
</button>
  <video id="viewfinder" poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7" muted playsinline autoplay aria-label="Visor de cámara"></video>
  <video id="takePreview" poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7" muted playsinline loop aria-label="Vista previa de la toma" hidden></video>
  <button id="exitCamera" type="button" aria-label="Cerrar cámara" title="Cerrar cámara">×</button>
  <span id="recordTime" hidden>0,0 s</span>
  <span id="lastSeconds" aria-hidden="true" hidden></span>
  <div id="cameraNotice" role="status" hidden></div>
  <button id="cameraRetry" type="button" hidden>Reintentar</button>
  <textarea id="takeDescription" maxlength="100" rows="2" aria-label="Descripción opcional" aria-describedby="descriptionCount" placeholder="Añade descripción"></textarea>
  <span id="descriptionCount" aria-label="Caracteres usados" hidden>0/100</span>
  <div id="takeActions" hidden>
    <button id="newTake" type="button">Repetir</button>
    <a id="saveTake" download>Guardar</a>
    <button id="publishTake" type="button">Publicar</button>
  </div>
</section>
<div id="publishStatus" role="status" hidden></div>
<button id="shutter" type="button" aria-label="Abrir cámara" aria-controls="cameraPanel" aria-expanded="false" hidden></button>
