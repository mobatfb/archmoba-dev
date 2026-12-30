<?php defined('WATITA_VIEW') || exit; ?>
<dialog id="clipPreview" aria-labelledby="clipTitle">
  <video playsinline muted preload="auto" autoplay disablepictureinpicture poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"></video>
  <canvas id="previewStill" hidden aria-hidden="true"></canvas>
  <div id="previewWaves" aria-hidden="true"></div>
  <div id="previewHearts" aria-hidden="true"></div>
  <header>
    <button id="backToProfile" aria-label="Volver al perfil" autofocus><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m11 5-7 7 7 7M4 12h16"/></svg></button>
    <strong id="clipTitle"></strong>
  </header>
  <div id="clipActions">
    <div class="watchCount"><svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.8" aria-hidden="true"><path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z"/><circle cx="12" cy="12" r="3"/></svg><span id="previewViews">0</span></div>
    <button id="previewLike" type="button" aria-label="Dar Me gusta" hidden><span class="heart" aria-hidden="true">&#x2764;&#xFE0E;</span><span id="previewLikeCount">0</span></button>
    <button id="previewComment" type="button" aria-label="Comentar" hidden><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 11.5a8 8 0 0 1-8 8H4l1.8-4.6A8 8 0 1 1 20 11.5Z"/><path d="M8 11h8M8 14h5"/></svg><span id="previewCommentCount">0</span></button>
    <button id="shareClip" type="button" aria-label="Compartir video" title="Compartir"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="m8.6 10.5 6.8-4m-6.8 7 6.8 4"/></svg></button>
    <button id="previewReport" type="button" aria-label="Denunciar video" title="Denunciar"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 21V4m0 1h13l-3 5 3 5H5"/></svg></button>
    <button id="editClip" type="button" aria-label="Editar video" title="Editar"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L8 18l-4 1 1-4z"/></svg></button>
    <button id="deleteClip" type="button" aria-label="Eliminar video" title="Eliminar"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7h16M9 7V4h6v3m3 0-1 13H7L6 7m4 4v5m4-5v5"/></svg></button>
  </div>

  <div id="previewInfo" hidden><button type="button" class="publisherAvatar"></button><div class="publisherText"><button type="button" class="publisherName"></button><span></span></div></div>
  <p role="status"></p>
</dialog>
  <dialog id="profileTrimDialog" aria-label="Recortar video publicado"></dialog>
  <dialog id="clipActionDialog" aria-labelledby="clipActionTitle">
    <form id="clipActionForm">
      <strong id="clipActionTitle"></strong><p id="clipActionMessage"></p>
      <button type="button" id="trimExisting" hidden>Recortar video</button>
      <textarea id="editClipDescription" maxlength="100" rows="3" aria-label="Descripción del video" aria-describedby="editClipCount" hidden></textarea>
      <small id="editClipCount" hidden>0/100</small>
      <input id="shareClipLink" readonly aria-label="Enlace del video" hidden>
      <div><button id="cancelClipAction" type="button">Cancelar</button><button id="confirmClipAction" type="submit">Guardar</button></div>
    </form>
  </dialog>
