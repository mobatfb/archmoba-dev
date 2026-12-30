<?php defined('WATITA_VIEW') || exit; ?>
<main class="player starting" aria-label="Videos de WATITA">
<video id="video" class="feedClip" playsinline muted preload="auto" poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"></video>
<video class="feedClip" aria-hidden="true" playsinline muted preload="metadata" poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"></video>
<canvas id="clipStill" hidden aria-hidden="true"></canvas>
<canvas id="touchWave" aria-hidden="true" hidden></canvas>
<canvas id="vortex" aria-hidden="true" hidden></canvas>
<div class="shade"></div>
<div id="hearts" aria-hidden="true"></div>
<div id="feedInfo" hidden><button type="button" class="publisherAvatar"></button><div class="publisherText"><button type="button" class="publisherName"></button><span></span></div></div>
<div id="feedActions" aria-label="Acciones del video" hidden>
  <div class="watchCount"><svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.8" aria-hidden="true"><path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z"/><circle cx="12" cy="12" r="3"/></svg><span id="feedViews">0</span></div>
    <button id="likeButton" type="button" aria-label="Dar Me gusta">
      <span id="likeCount">0</span><span class="heart" aria-hidden="true">&#x2764;&#xFE0E;</span>
    </button>
  <button id="feedCommentClip" type="button" aria-label="Comentar" title="Comentar"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 11.5a8 8 0 0 1-8 8H4l1.8-4.6A8 8 0 1 1 20 11.5Z"/><path d="M8 11h8M8 14h5"/></svg><span id="commentCount">0</span></button>
    <button id="feedShareClip" type="button" aria-label="Compartir video" title="Compartir"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="m8.6 10.5 6.8-4m-6.8 7 6.8 4"/></svg></button>
    <button id="feedReportClip" type="button" aria-label="Denunciar video" title="Denunciar"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 21V4m0 1h13l-3 5 3 5H5"/></svg></button>
    <button id="feedEditClip" hidden type="button" aria-label="Editar video" title="Editar"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L8 18l-4 1 1-4z"/></svg></button>
    <button id="feedDeleteClip" hidden type="button" aria-label="Eliminar video" title="Eliminar"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7h16M9 7V4h6v3m3 0-1 13H7L6 7m4 4v5m4-5v5"/></svg></button>
</div>
<div id="swipeCue" aria-hidden="true" hidden></div>
<div class="top">
  <span class="brand"><img src="assets/watita.webp" alt="WATITA" width="288" height="288" fetchpriority="high" draggable="false"></span>
  <div class="buttons">
    <button id="notificationButton" type="button" aria-label="Notificaciones"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 10a7 7 0 0 1 14 0c0 4 2 5 2 7H3c0-2 2-3 2-7M9 20q3 3 6 0"/></svg><span id="notificationBadge" hidden></span></button>
    <button id="searchButton" type="button" aria-label="Buscar videos" title="Buscar" aria-haspopup="dialog" aria-controls="searchView"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 4.5 4.5"/></svg></button>
    <button id="account" aria-label="Iniciar sesión" aria-haspopup="dialog" aria-controls="profile"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="8" r="4"/><path d="M4 21v-2a8 6 0 0 1 16 0v2"/></svg><span hidden></span></button>

  </div>
</div>
<div id="message" class="message" hidden><span id="messageText"></span><br><button id="retry" type="button">Reproducir</button></div>
<div class="bottom"><div class="progress" aria-hidden="true"><span id="progress"></span></div></div>
<button id="sound" type="button" aria-label="Activar sonido" title="Activar sonido" aria-pressed="false"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 9h4l5-4v14l-5-4H3z"/><path class="silent" d="m16 10 5 5m0-5-5 5"/><path class="audible" d="M16 9q3 3 0 6m3-9q6 6 0 12"/></svg></button>
<?php require __DIR__.'/recorte.php'; ?>
<?php require __DIR__.'/camara.php'; ?>
</main>
