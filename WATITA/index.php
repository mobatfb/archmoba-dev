<?php
declare(strict_types=1);
require_once __DIR__ . '/php/publicaciones.php';
[$publishToken, $published, $descriptions, $hashtags, $commentCounts, $demoAccount] = Watita\prepareFeed();
?>
<!doctype html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="theme-color" content="#101912">
<title>WATITA</title>
<link rel="icon" type="image/webp" href="assets/watita.webp">
<style>
*{box-sizing:border-box}html,body{margin:0;width:100%;height:100%;height:100dvh;background:#101912;color:#fff;font-family:system-ui,-apple-system,sans-serif}body{display:flex;justify-content:center;overflow:hidden}.player{position:relative;width:100%;max-width:580px;height:100%;overflow:hidden;background:#000}
.player.starting{background:radial-gradient(ellipse at center,#213226,#0b1110 75%)}
.feedClip:not(#video),.starting .feedClip{opacity:0;pointer-events:none}
#clipStill{pointer-events:none}
.feedClip,#clipStill{
  position:absolute;
  left:0;
  top:50%;
  transform:translateY(-50%);
  display:block;
  width:100%;
  height:auto;
  background:#000;
  touch-action:pinch-zoom;
  -webkit-touch-callout:none;
  -webkit-user-select:none;
  user-select:none;
}.shade{position:absolute;inset:0;pointer-events:none;background:linear-gradient(180deg,rgba(0,0,0,.55),transparent 22%,transparent 72%,rgba(0,0,0,.6))}
#vortex,#touchWave{position:absolute;pointer-events:none}
.top{
  position:absolute;
  top:calc(env(safe-area-inset-top, 0px) + 12px);
  left:max(12px, env(safe-area-inset-left, 0px));
  right:max(20px, env(safe-area-inset-right, 0px));
  display:flex;
  align-items:flex-start;
  justify-content:space-between;
  pointer-events:none;
}
.brand{
  position:relative;
  width:clamp(72px, 21vw, 96px);
  width:clamp(72px, min(21vw, 11dvh), 96px);
  aspect-ratio:1;
  visibility:hidden;
  opacity:0;
  transform-origin:50% 50%;
  user-select:none;
  filter:drop-shadow(0 2px 3px #000b) drop-shadow(0 0 9px #a6ff373d);
}
.brand.ready{visibility:visible;opacity:1}
.brand img{display:block;width:100%;height:auto}
.buttons{display:flex;align-items:center;gap:10px;margin-top:8px;pointer-events:auto}
#likeButton{
  display:inline-flex;align-items:center;justify-content:center;gap:7px;
  height:44px;width:auto;min-width:72px;padding:0 12px 0 14px;
  border-radius:24px;background:rgba(15,16,20,.53);border-color:#ffffff38;
  font:700 17px/1 system-ui,sans-serif;font-variant-numeric:tabular-nums;
  text-shadow:0 1px 4px #0008;touch-action:manipulation;
  user-select:none;-webkit-tap-highlight-color:transparent;
}
.heart{
  display:inline-block;font:normal 24px/1 system-ui,sans-serif;color:#ff4166;
  text-shadow:none;filter:drop-shadow(0 1px 4px #d7003860);
}
@supports (-webkit-background-clip:text){
  .heart{
    background:linear-gradient(150deg,#ff93ad 12%,#ff355f 52%,#ec003e 87%);
    -webkit-background-clip:text;background-clip:text;-webkit-text-fill-color:transparent;
  }
}
#hearts{position:absolute;inset:0;overflow:hidden;pointer-events:none}
#hearts .heart{
  position:absolute;font-size:clamp(48px,14vw,72px);
  filter:drop-shadow(0 3px 7px #71092f66);will-change:transform,opacity;
  animation:heart-rise .94s cubic-bezier(.22,.61,.36,1) forwards;
}
@keyframes heart-rise{
  0%{opacity:0;transform:translate(-50%,-50%) scale(.25) rotate(var(--tilt))}
  15%{opacity:1;transform:translate(-50%,calc(-50% - 14px)) scale(1.18) rotate(var(--tilt))}
  36%{opacity:1;transform:translate(calc(-50% - var(--drift) * .3),calc(-50% - var(--rise) * .38)) scale(.98)}
  100%{opacity:0;transform:translate(calc(-50% + var(--drift)),calc(-50% - var(--rise))) scale(.63) rotate(calc(-1 * var(--tilt)))}
}
@media (prefers-reduced-motion:reduce){
  #hearts .heart{transform:translate(-50%,-50%);animation:heart-fade .35s ease-out forwards}
  @keyframes heart-fade{from{opacity:1}to{opacity:0}}
}
@media (max-height:480px){
  .brand{width:clamp(52px, 16vh, 68px)}
}
@media (prefers-reduced-motion:no-preference){
  .brand.ready{animation:logo-in .9s cubic-bezier(.2,.65,.32,1) both}
  @keyframes logo-in{
    from{opacity:0;transform:rotate(-360deg) scale(.03)}
    18%{opacity:1}
    to{opacity:1;transform:rotate(0deg) scale(1)}
  }
  @supports (mask-image:url("assets/watita.webp")) or (-webkit-mask-image:url("assets/watita.webp")){
    .brand.ready::after{
      content:"";
      position:absolute;
      inset:0;
      -webkit-mask:url("assets/watita.webp") center/contain no-repeat;
      mask:url("assets/watita.webp") center/contain no-repeat;
      background:linear-gradient(112deg,transparent 41%,#fffff32e 47%,#fff9 50%,#fffff32e 53%,transparent 59%) 100% 50%/300% 100% no-repeat;
      animation:logo-glint .85s .9s ease-in-out both;
    }
    @keyframes logo-glint{to{background-position:0% 50%}}
  }
}
video.held ~ .top .brand.ready,
video.held ~ .top .brand.ready::after{animation-play-state:paused}
button{border:1px solid #ffffff50;border-radius:50%;background:#171b19a8;color:white;width:44px;height:44px;font-size:1.2rem;cursor:pointer;backdrop-filter:blur(8px)}button:focus-visible{outline:3px solid #b6ff72;outline-offset:2px}.bottom{position:absolute;bottom:0;left:0;right:0}.progress{width:100%;height:4px;background:#ffffff55;overflow:hidden}.progress span{display:block;width:0;height:100%;background:#a7f773}.nav{display:flex;align-items:center;justify-content:center;gap:18px;margin-top:16px}.nav button{width:48px;height:48px}.message{position:absolute;top:50%;left:50%;transform:translate(-50%,-50%);text-align:center;width:min(80%,320px);padding:16px;border-radius:16px;background:#111d;color:#fff}.message button{width:auto;height:auto;padding:10px 16px;border-radius:20px;font-size:1rem;margin-top:10px}[hidden]{display:none!important}
html,body{overscroll-behavior:none}
.player:not(.camera-open){
  touch-action:none;touch-action:pinch-zoom;
  -webkit-user-select:none;user-select:none;-webkit-touch-callout:none
}
.bottom{pointer-events:none}
#swipeCue{
  position:absolute;z-index:2;left:50%;top:50%;transform:translate(-50%,-50%);
  padding:10px 17px;border-radius:24px;white-space:nowrap;
  font:700 15px/1.3 system-ui,sans-serif;pointer-events:none;
  background:#111714ca;color:#fff;box-shadow:0 3px 18px #0003;
  border:1px solid #ffffff45
}
#swipeCue[data-state="ready"]{background:#b6ff72;color:#0f1b12;border-color:transparent}
#swipeCue[data-state="record"]{background:#c31135;color:white;border-color:#ffffff4d}
@media (prefers-reduced-motion:no-preference){
  #swipeCue{transition:background-color .12s,color .12s,scale .12s}
  #swipeCue[data-state="drag"]{scale:.92}
}
</style>
<style>
#feedInfo{position:absolute;z-index:2;bottom:calc(var(--shutter-bottom) + var(--shutter-size) + 16px);left:16px;right:16px;display:flex;align-items:flex-start;gap:10px;color:white;text-shadow:0 1px 4px #000;font:500 14px/1.35 system-ui;pointer-events:none}
.publisherAvatar{display:grid;place-items:center;flex:none;width:40px;height:40px;border-radius:50%;overflow:hidden;background:#a7ed85;color:#102218;text-shadow:none;font-weight:800}
.publisherAvatar img{width:100%;height:100%;object-fit:cover;pointer-events:none}
.publisherText{min-width:0}.publisherText .publisherName{display:block}
.publisherText span{display:block;white-space:pre-wrap;overflow-wrap:anywhere;max-height:10em;overflow:hidden}
.camera-open #feedInfo,.camera-open #filterBadge{display:none}
#feedInfo .hashtag,#clipPreview #previewInfo .hashtag{display:inline;padding:0;margin:0;border:0;border-radius:0;background:transparent;color:#54b7ff;font:inherit;font-weight:700;line-height:inherit;text-shadow:0 1px 4px #000;width:auto;height:auto;cursor:pointer;pointer-events:auto;backdrop-filter:none}
#filterBadge{position:absolute;z-index:3;top:calc(76px + env(safe-area-inset-top,0px));left:50%;transform:translateX(-50%);width:auto;height:auto;display:flex;align-items:center;gap:10px;border-radius:22px;padding:8px 12px;background:#111d;color:white;font:600 14px system-ui;white-space:nowrap}
#filterBadge b{font-size:20px;line-height:1}
</style>
<link rel="stylesheet" href="assets/camara.css?v=5">
<link rel="stylesheet" href="assets/perfil.css?v=25">
<link rel="stylesheet" href="assets/recorte.css?v=3">
</head>
<body>
<main class="player starting" aria-label="Videos de WATITA">
<video id="video" class="feedClip" playsinline muted preload="auto" poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"></video>
<video class="feedClip" aria-hidden="true" playsinline muted preload="metadata" poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"></video>
<canvas id="clipStill" hidden aria-hidden="true"></canvas>
<canvas id="touchWave" aria-hidden="true" hidden></canvas>
<canvas id="vortex" aria-hidden="true" hidden></canvas>
<div class="shade"></div>
<div id="hearts" aria-hidden="true"></div>
<button type="button" id="filterBadge" hidden><span></span><b aria-hidden="true">×</b></button>
<div id="feedInfo" hidden><button type="button" class="publisherAvatar"></button><div class="publisherText"><button type="button" class="publisherName"></button><span></span></div></div>
<div id="feedActions" aria-label="Acciones del video" hidden>
    <button id="likeButton" type="button" aria-label="Dar Me gusta">
      <span id="likeCount">0</span><span class="heart" aria-hidden="true">&#x2764;&#xFE0E;</span>
    </button>
  <button id="feedCommentClip" type="button" aria-label="Comentar" title="Comentar"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 11.5a8 8 0 0 1-8 8H4l1.8-4.6A8 8 0 1 1 20 11.5Z"/><path d="M8 11h8M8 14h5"/></svg><span id="commentCount">0</span></button>
    <button id="feedShareClip" type="button" aria-label="Compartir video" title="Compartir"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="m8.6 10.5 6.8-4m-6.8 7 6.8 4"/></svg></button>
    <button id="feedEditClip" hidden type="button" aria-label="Editar video" title="Editar"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L8 18l-4 1 1-4z"/></svg></button>
    <button id="feedDeleteClip" hidden type="button" aria-label="Eliminar video" title="Eliminar"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7h16M9 7V4h6v3m3 0-1 13H7L6 7m4 4v5m4-5v5"/></svg></button>
</div>
<div id="swipeCue" aria-hidden="true" hidden></div>
<div class="top">
  <span class="brand"><img src="assets/watita.webp" alt="WATITA" width="288" height="288" fetchpriority="high" draggable="false"></span>
  <div class="buttons">
    <button id="searchButton" type="button" aria-label="Buscar videos" title="Buscar" aria-haspopup="dialog" aria-controls="searchView"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 4.5 4.5"/></svg></button>
    <button id="account" aria-label="Iniciar sesión" aria-haspopup="dialog" aria-controls="profile"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="8" r="4"/><path d="M4 21v-2a8 6 0 0 1 16 0v2"/></svg><span hidden></span></button>

  </div>
</div>
<div id="message" class="message" hidden><span id="messageText"></span><br><button id="retry" type="button">Reproducir</button></div>
<div class="bottom"><div class="progress" aria-hidden="true"><span id="progress"></span></div></div>
<button id="sound" type="button" aria-label="Activar sonido" title="Activar sonido" aria-pressed="false"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 9h4l5-4v14l-5-4H3z"/><path class="silent" d="m16 10 5 5m0-5-5 5"/><path class="audible" d="M16 9q3 3 0 6m3-9q6 6 0 12"/></svg></button>
<input type="file" accept="video/*" id="localVideo" hidden>
<section id="trimPanel" aria-label="Editor de video" hidden>
  <header><button id="trimClose" aria-label="Cerrar editor">×</button><strong>Recortar video</strong><button id="trimChange">Cambiar</button></header>
  <div class="trimStage"><video id="trimVideo" poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7" playsinline preload="auto" disablepictureinpicture></video>
    <div id="trimStatus" role="status" hidden></div>
  </div>
  <div id="trimTools">
    <div class="trimTimes"><output id="trimFrom"></output><b id="trimLength"></b><output id="trimTo"></output></div>
    <div id="trimTrack"><div id="trimRegion"></div><i id="trimCursor"></i></div>
    <div class="trimRow"><label for="trimStart">Inicio</label><button data-delta="-1" aria-label="Retroceder una décima">−</button>
      <input id="trimStart" type="range" min="0" step="1" value="0"><button data-delta="1" aria-label="Avanzar una décima">+</button>
    </div>
    <div class="trimRow"><label for="trimDuration">Duración</label><span>5 s</span><input id="trimDuration" type="range" min="50" max="100" value="50" step="1"><span>10 s</span></div>
    <div class="trimActions"><button id="trimPlay">Ver recorte</button><button id="trimApply">Usar recorte</button></div>
  </div>
</section>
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
</main>
<dialog id="searchView" aria-label="Buscar videos">
  <header>
    <button id="closeSearch" type="button" aria-label="Volver"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m11 5-7 7 7 7M4 12h16"/></svg></button>
    <form id="searchForm" role="search">
      <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 4.5 4.5"/></svg>
      <input id="searchInput" type="search" autocomplete="off" maxlength="100" placeholder="Buscar videos o #hashtags" aria-label="Buscar videos o hashtags">
      <button id="clearSearch" type="button" aria-label="Limpiar búsqueda" hidden>×</button>
    </form>
  </header>
  <div id="searchTags" aria-label="Hashtags relacionados" hidden></div>
  <div id="searchGrid" aria-live="polite"></div>
  <button id="searchMore" type="button" hidden>Ver más</button>
</dialog>
<dialog id="authorProfile" aria-labelledby="authorName">
  <header><button type="button" id="closeAuthorProfile" aria-label="Volver"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m11 5-7 7 7 7M4 12h16"/></svg></button><strong>Perfil</strong></header>
  <div class="authorIdentity"><div id="authorAvatar"></div><div><h2 id="authorName"></h2><span id="authorCount"></span></div></div>
  <h3>Videos</h3><div id="authorVideos"></div>
</dialog>
<dialog id="clipPreview" aria-labelledby="clipTitle">
  <video playsinline loop muted disablepictureinpicture poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"></video>
  <canvas id="previewStill" hidden aria-hidden="true"></canvas>
  <header>
    <button id="backToProfile" aria-label="Volver al perfil" autofocus><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m11 5-7 7 7 7M4 12h16"/></svg></button>
    <strong id="clipTitle"></strong>
  </header>
  <div id="clipActions">
    <button id="previewLike" type="button" aria-label="Dar Me gusta" hidden><span class="heart" aria-hidden="true">&#x2764;&#xFE0E;</span><span id="previewLikeCount">0</span></button>
    <button id="previewComment" type="button" aria-label="Comentar" hidden><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 11.5a8 8 0 0 1-8 8H4l1.8-4.6A8 8 0 1 1 20 11.5Z"/><path d="M8 11h8M8 14h5"/></svg><span id="previewCommentCount">0</span></button>
    <button id="shareClip" type="button" aria-label="Compartir video" title="Compartir"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="m8.6 10.5 6.8-4m-6.8 7 6.8 4"/></svg></button>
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
      <textarea id="editClipDescription" maxlength="100" rows="3" aria-label="Descripción del video" hidden></textarea>
      <input id="shareClipLink" readonly aria-label="Enlace del video" hidden>
      <div><button id="cancelClipAction" type="button">Cancelar</button><button id="confirmClipAction" type="submit">Guardar</button></div>
    </form>
  </dialog>
<dialog id="feedComments" aria-labelledby="feedCommentsTitle">
  <header><strong id="feedCommentsTitle">Comentarios</strong><button id="closeComments" type="button" aria-label="Cerrar comentarios">×</button></header>
  <div id="commentList" aria-live="polite"></div>
  <p id="commentStatus" role="status" hidden></p>
  <form id="commentForm">
    <span id="commentComposerAvatar" class="commentAvatar" aria-hidden="true"></span>
    <textarea id="commentText" maxlength="200" rows="2" placeholder="Añade un comentario" aria-label="Comentario" required></textarea>
    <button id="sendComment" type="submit">Enviar</button>
  </form>
  <button id="commentLogin" type="button" hidden>Inicia sesión para comentar</button>
</dialog>
<dialog id="profile" aria-labelledby="profileTitle">
  <header><span>WATITA <small>DEMO</small></span><button id="closeProfile" aria-label="Cerrar"><span>×</span><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m11 5-7 7 7 7M4 12h16"/></svg></button>
    <strong id="profileHeading">Mi perfil</strong><button id="logout" title="Cerrar sesión" aria-label="Cerrar sesión"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M10 4H4v16h6M9 12h12m-5-5 5 5-5 5"/></svg></button></header>
  <h1 id="profileTitle" tabindex="-1"></h1>
  <section id="signIn" hidden>
    <img src="assets/watita.webp" alt="" width="90" height="90">
    <p id="loginReason"></p>
    <form id="otpEmailForm">
      <label for="otpEmail">Correo electrónico</label>
      <input id="otpEmail" type="email" autocomplete="email" placeholder="tu@correo.com" maxlength="254" required>
      <button type="submit" id="otpSend">Generar código</button>
    </form>
    <form id="otpCodeForm" hidden>
      <span id="otpAddress"></span>
      <div id="otpDemoCode" aria-live="polite"></div>
      <small>Código de demostración</small>
      <label for="otpCode">Código de 6 dígitos</label>
      <input id="otpCode" type="text" autocomplete="one-time-code" inputmode="numeric" pattern="[0-9]{6}" maxlength="6" placeholder="000000" required>
      <small id="otpRemaining"></small>
      <button type="submit" id="otpVerify">Ingresar</button>
      <button type="button" id="otpResend">Nuevo código</button>
      <button type="button" id="otpChangeEmail">Cambiar correo</button>
    </form>
    <p id="otpStatus" role="status" hidden></p>
    <p class="sub">Modo demo: el código se muestra aquí, no se envía por correo.</p>
  </section>
  <section id="accounts" hidden></section>
  <section id="myProfile" hidden>
    <div class="identity">
      <div class="details"><button id="profileName" title="Editar perfil"><span></span><svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L8 18l-4 1 1-4z"/></svg></button><span id="handle"></span>
        <div class="profileStats">
          <button id="following"><b></b>Siguiendo</button>
          <button id="followers"><b></b>Seguidores</button>
          <div><b id="postLikes">0</b>Me gusta</div>
        </div>
      </div>
      <button id="profilePhoto" aria-label="Cambiar foto de perfil"><b class="avatar"></b><span>+</span></button>
      <input id="selectPhoto" type="file" accept="image/jpeg,image/webp,image/png" hidden>
    </div>
    <nav aria-label="Mi perfil">
      <button><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 4h16v16H4zM4 9h16M4 15h16M9 4v16M15 4v16"/></svg>Mis videos</button>
      <button><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 4a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v17l-6-4-6 4z"/></svg>Favoritos</button>
      <button><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 10a7 7 0 0 1 14 0c0 4 2 5 2 7H3c0-2 2-3 2-7M9 20q3 3 6 0"/></svg>Actividad</button>
    </nav>
    <div id="profileItems"></div>
    <dialog id="profileSheet" aria-labelledby="sheetTitle">
      <button id="dismissSheet" aria-label="Cerrar">×</button><h2 id="sheetTitle"></h2>
      <form id="editForm" hidden>
        <button id="changeProfilePhoto" type="button"><span class="editAvatar"></span><span>Cambiar foto</span></button>
        <label>Nombre<input id="displayName" maxlength="30" required></label>
        <label>Nombre de usuario<input id="userName" maxlength="30" pattern="[A-Za-z0-9._]+" required autocomplete="off"></label>
        <small>Letras, números, puntos y guiones bajos.</small><button>Guardar</button>
      </form>
      <dialog id="photoCropDialog" aria-labelledby="photoCropTitle">
        <h2 id="photoCropTitle">Ajustar foto</h2>
        <p>Arrastra la imagen y ajusta el zoom.</p>
        <div id="photoCropFrame"><canvas id="photoCropCanvas" width="240" height="240" aria-label="Vista previa de la foto"></canvas></div>
        <label for="photoCropZoom">Zoom</label>
        <input id="photoCropZoom" type="range" min="1" max="4" step="0.01" value="1">
        <div class="cropActions"><button type="button" id="photoCropCancel">Cancelar</button><button type="button" id="photoCropApply">Usar foto</button></div>
      </dialog>
      <small id="photoError" role="status" hidden></small>
      <div id="contactList" hidden></div>
      <button id="findPeople">Buscar personas</button>
    </dialog>
  </section>
  <small id="storageWarning" hidden>Sin almacenamiento disponible. Este perfil solo durará hasta que recargues.</small>
</dialog>
<script src="js/perfil.js?v=24"></script>
<script>
(() => {
  const logo = document.querySelector('.brand img');
  async function revealLogo() {
    if (!logo.naturalWidth) return;
    if (typeof logo.decode === 'function') {
      try {
        await logo.decode();
      } catch {
        // Algunas WebViews rechazan decode() pese a haber completado la carga.
        if (!logo.complete || !logo.naturalWidth) return;
      }
    }
    requestAnimationFrame(() => {
      const brand = logo.parentElement;
      brand.classList.add('ready');
      startVortex(brand);
    });
  }
  if (logo.complete) revealLogo();
  else logo.addEventListener('load', revealLogo, { once: true });

  // Refractar solo el área del video que rodea al emblema.
  function startVortex(brand) {
    const canvas = document.getElementById('vortex');
    const motion = window.matchMedia('(prefers-reduced-motion: reduce)');
    if (motion.matches) return;
    const gl = canvas.getContext('webgl', {
      alpha: true, premultipliedAlpha: false, antialias: false, depth: false, stencil: false
    });
    if (!gl) return;
    const program = gl.createProgram();
    function shader(type, code) {
      const part = gl.createShader(type);
      gl.shaderSource(part, code);
      gl.compileShader(part);
      gl.attachShader(program, part);
      gl.deleteShader(part);
    }
    shader(gl.VERTEX_SHADER, `
      attribute vec2 position;
      varying mediump vec2 p;
      void main() {
        p = vec2(position.x, -position.y);
        gl_Position = vec4(position, 0.0, 1.0);
      }
    `);
    shader(gl.FRAGMENT_SHADER, `
      precision mediump float;
      varying mediump vec2 p;
      uniform sampler2D frame;
      uniform vec4 videoBounds;
      uniform float insetUV;
      uniform float t;
      void main() {
        float r = length(p);
        if (r >= 1.0) { gl_FragColor = vec4(0.0); return; }
        float opening = smoothstep(0.0, 0.65, t);
        float pulse = 1.0 - smoothstep(0.25, 1.35, t);
        float falloff = 1.0 - smoothstep(0.36, 1.0, r);
        float phase = 19.0*r - 2.0*atan(p.y,p.x + 0.0001) - 2.1*t;
        float wave = sin(phase);
        float twist = -falloff * (0.32 + 0.15*wave + 0.52*pulse);
        float s = sin(twist), c = cos(twist);
        vec2 bend = mat2(c,s,-s,c)*p * (1.0 + 0.105*falloff*cos(phase));
        // Reflejar las muestras que saldrían del video sin modificar el aro.
        vec2 original = 0.5 + 0.5*p;
        vec2 uv = 0.5 + 0.5*bend;
        vec2 lo = videoBounds.xy + insetUV;
        vec2 hi = videoBounds.zw - insetUV;
        uv = lo + abs(uv - lo);
        uv = hi - abs(hi - uv);
        vec2 inside = step(videoBounds.xy, original) * step(original, videoBounds.zw);
        vec3 color = texture2D(frame, clamp(uv, lo, hi)).rgb * inside.x * inside.y;
        float rim = pow(max(0.0, wave), 12.0);
        float arc = 0.5 + 0.5*cos(phase*0.5 + 1.9*r + 1.65*t);
        color += vec3(0.50,1.0,0.36) * falloff * (0.035 + rim*(0.08 + 0.23*arc));
        float alpha = opening * (1.0 - smoothstep(0.78,1.0,r));
        gl_FragColor = vec4(color, alpha);
      }
    `);
    gl.linkProgram(program);
    if (!gl.getProgramParameter(program, gl.LINK_STATUS)) return;
    gl.useProgram(program);
    gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1,-1, 3,-1, -1,3]), gl.STATIC_DRAW);
    const pos = gl.getAttribLocation(program, 'position');
    gl.enableVertexAttribArray(pos);
    gl.vertexAttribPointer(pos, 2, gl.FLOAT, false, 0, 0);
    gl.bindTexture(gl.TEXTURE_2D, gl.createTexture());
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    const time = gl.getUniformLocation(program, 't');
    const bounds = gl.getUniformLocation(program, 'videoBounds');
    const inset = gl.getUniformLocation(program, 'insetUV');
    const patch = document.createElement('canvas');
    const ctx = patch.getContext('2d', { alpha: false });
    if (!ctx) return;
    let crop;
    function layout() {
      crop = null;
      if (!video.videoWidth || !video.videoHeight) return;
      // El video ocupa el ancho del reproductor y se centra verticalmente.
      const size = brand.offsetWidth;
      const side = 2 * size;
      const x = brand.offsetParent.offsetLeft + brand.offsetLeft - size / 2;
      const y = brand.offsetParent.offsetTop + brand.offsetTop - size / 2;
      const player = video.parentElement.getBoundingClientRect();
      const rect = video.getBoundingClientRect();
      const scale = rect.width / video.videoWidth;
      if (!scale || !side || !rect.height) return;
      const left = rect.left - player.left;
      const top = rect.top - player.top;
      const pixels = Math.min(320, Math.round(side * devicePixelRatio));
      canvas.style.cssText = 'left:'+x+'px;top:'+y+'px;width:'+side+'px;height:'+side+'px';
      canvas.width = canvas.height = patch.width = patch.height = pixels;
      gl.viewport(0, 0, pixels, pixels);
      gl.uniform4f(bounds, (left-x)/side, (top-y)/side,
        (left+rect.width-x)/side, (top+rect.height-y)/side);
      gl.uniform1f(inset, 1.5 / pixels);
      crop = [(x-left)/scale, (y-top)/scale, side/scale, side/scale, 0, 0, pixels, pixels];
    }
    // El reloj del remolino avanza solo mientras se presentan fotogramas.
    let elapsed = 0, lastFrame = null;
    const useFrames = typeof video.requestVideoFrameCallback === 'function' &&
      typeof video.cancelVideoFrameCallback === 'function';
    let pending = null;
    function freezeVortex() {
      lastFrame = null;
      if (pending === null) return;
      if (useFrames) video.cancelVideoFrameCallback(pending);
      else cancelAnimationFrame(pending);
      pending = null;
    }
    function hide() {
      freezeVortex();
      canvas.hidden = true;
    }
    function schedule() {
      if (pending !== null || document.hidden || motion.matches || video.paused || video.ended) return;
      pending = useFrames ? video.requestVideoFrameCallback(draw) : requestAnimationFrame(draw);
    }
    function draw(now) {
      pending = null;
      if (document.hidden || motion.matches || video.paused || video.ended) return;
      if (crop && video.readyState >= 2) {
        ctx.clearRect(0, 0, patch.width, patch.height);
        ctx.drawImage(video, ...crop);
        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, patch);
        // Repetir la fase de ambas ondas sin perder precisión en sesiones largas.
        if (lastFrame !== null) elapsed += Math.max(0, now - lastFrame) / 1000;
        lastFrame = now;
        gl.uniform1f(time, elapsed < 2 ? elapsed : 2 + (elapsed - 2) % (20 * Math.PI / 3));
        gl.drawArrays(gl.TRIANGLES, 0, 3);
        canvas.hidden = false;
      }
      schedule();
    }
    function refresh() {
      hide();
      layout();
      schedule();
    }
    if (window.ResizeObserver) {
      const observer = new ResizeObserver(refresh);
      observer.observe(video.parentElement);
      for (const media of players) observer.observe(media);
      observer.observe(brand);
    }
    window.addEventListener('resize', refresh);
    document.addEventListener('visibilitychange', refresh);
    if (motion.addEventListener) motion.addEventListener('change', refresh);
    for (const media of players) {
      media.addEventListener('pause', () => { if (media === video) freezeVortex(); });
      media.addEventListener('playing', () => { if (media === video) schedule(); });
      media.addEventListener('resize', () => { if (media === video) refresh(); });
    }
    player.addEventListener('beforeclip', hide);
    player.addEventListener('afterclip', refresh);
    refresh();
  }

  const clips = [
    ...<?= json_encode($published, JSON_UNESCAPED_SLASHES | JSON_HEX_TAG) ?>,
    'assets/velero.mp4', 'assets/cielo.mp4', 'assets/jaguar.mp4', 'assets/taxi.mp4'
  ];
  const descriptions = <?= json_encode((object) $descriptions, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_HEX_TAG | JSON_HEX_AMP | JSON_HEX_APOS | JSON_HEX_QUOT) ?>;
  descriptions['assets/velero.mp4'] = {
    name: 'WATITA',
    photo: '',
    description: "Viaje al horizonte, guardando cada instante ¿A dónde irías? #WATITA #Viajes #Mar #Momentos #Aventura"
  };
  const rawHashtags = <?= json_encode((object) $hashtags, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_HEX_TAG | JSON_HEX_AMP | JSON_HEX_APOS | JSON_HEX_QUOT) ?>;
  const commentCounts = <?= json_encode((object) $commentCounts, JSON_UNESCAPED_SLASHES | JSON_HEX_TAG) ?>;
  const hashtagGuide = new Map();
  function tagKeys(text) {
    return [...new Set((text.match(/#[\p{L}\p{N}_]+/gu) || []).map(tag => tag.toLowerCase()))];
  }
  for (const [tag, entries] of Object.entries(rawHashtags)) {
    if (!Array.isArray(entries)) continue;
    const key = tag.toLowerCase();
    if (!hashtagGuide.has(key)) hashtagGuide.set(key, new Set());
    for (const clip of entries) if (typeof clip === 'string') hashtagGuide.get(key).add(clip);
  }
  function reindexClip(clip, details) {
    for (const [key, entries] of hashtagGuide) {
      entries.delete(clip);
      if (!entries.size) hashtagGuide.delete(key);
    }
    if (!details) return;
    for (const key of tagKeys(details.description || '')) {
      if (!hashtagGuide.has(key)) hashtagGuide.set(key, new Set());
      hashtagGuide.get(key).add(clip);
    }
  }
  reindexClip('assets/velero.mp4', descriptions['assets/velero.mp4']);
  function normalizeSearch(value) {
    return String(value || '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().trim();
  }
  function searchTags(query) {
    const term = normalizeSearch(query).replace(/^#/, '');
    return [...hashtagGuide.entries()].map(([tag, ids]) => {
      const key = normalizeSearch(tag).slice(1);
      const score = !term ? 1 : key === term ? 3 : key.startsWith(term) ? 2 : key.includes(term) ? 1 : 0;
      return { tag, count: ids.size, score };
    }).filter(item => item.score && item.count).sort((a,b) => b.score - a.score || b.count - a.count || a.tag.localeCompare(b.tag)).slice(0,6);
  }
  function searchClips(query) {
    const term = normalizeSearch(query), items = [...new Set(clips)];
    if (!term) {
      for (let i = items.length-1; i > 0; --i) {
        const j = Math.floor(Math.random() * (i+1));
        [items[i],items[j]] = [items[j],items[i]];
      }
      return items;
    }
    const tagTerm = term.replace(/^#/, ''), explicitTag = term.startsWith('#');
    if (!tagTerm) return items;
    const tagScores = new Map();
    for (const [tag, ids] of hashtagGuide) {
      const key = normalizeSearch(tag).slice(1);
      const score = key === tagTerm ? 300 : key.startsWith(tagTerm) ? 200 : key.includes(tagTerm) ? 100 : 0;
      if (score) for (const clip of ids) tagScores.set(clip, Math.max(score, tagScores.get(clip) || 0));
    }
    return items.map(clip => {
      const details = displayDetails(clip);
      let score = tagScores.get(clip) || 0;
      if (!explicitTag) {
        if (normalizeSearch(details?.description).includes(term)) score += 30;
        if (normalizeSearch(details?.name).includes(term)) score += 20;
      }
      return {clip, score};
    }).filter(item => item.score).sort((a,b) => b.score-a.score).map(item => item.clip);
  }
  function renderPublisher(container, details, onTag = filterTag, onAuthor) {
    container.hidden = !details;
    if (!details) return;
    const name = details.name || 'Usuario', avatar = container.querySelector('.publisherAvatar');
    avatar.textContent = name.trim().charAt(0).toUpperCase() || 'U';
    if (typeof details.photo === 'string' && details.photo.startsWith('data:image/jpeg;base64,')) {
      const img = document.createElement('img');
      img.alt = '';
      img.src = details.photo;
      avatar.replaceChildren(img);
    }
    const authorName = container.querySelector('.publisherName');
    authorName.textContent = name;
    for (const element of [avatar, authorName]) {
      element.setAttribute('aria-label', 'Ver perfil de ' + name);
      element.onclick = event => { event.stopPropagation(); onAuthor?.(); };
    }
    const description = container.querySelector('.publisherText span');
    description.replaceChildren();
    const value = details.description || '';
    const pattern = /#[\p{L}\p{N}_]+/gu;
    let start = 0;
    for (const match of value.matchAll(pattern)) {
      description.append(document.createTextNode(value.slice(start, match.index)));
      const tag = document.createElement('button');
      tag.type = 'button';
      tag.className = 'hashtag';
      tag.textContent = match[0];
      tag.setAttribute('aria-label', 'Ver videos con ' + match[0]);
      tag.addEventListener('click', event => { event.stopPropagation(); onTag(match[0]); });
      description.append(tag);
      start = match.index + match[0].length;
    }
    description.append(document.createTextNode(value.slice(start)));
  }
  function mediaUrl(clip) {
    const version = descriptions[clip]?.version;
    return /^[a-f0-9]{16}$/.test(version || '') ? clip + '?v=' + version : clip;
  }
  function displayDetails(clip) {
    const details = descriptions[clip];
    if (!details) return null;
    const local = profiles.publisherFor(clip);
    return local ? { ...details, ...local } : details;
  }
  function showDescription(clip) {
    renderPublisher(document.getElementById('feedInfo'), displayDetails(clip), tag => profiles.openSearch(tag), () => profiles.openAuthor(clip));
    refreshFeedActions(clip);
  }
  const players = [...document.querySelectorAll('.feedClip')];
  let [video, standby] = players;
  let pendingClip = null, muted = true, warmTimer;
  const message = document.getElementById('message');
  const messageText = document.getElementById('messageText'), retry = document.getElementById('retry');
  const sound = document.getElementById('sound'), progress = document.getElementById('progress');
  let current = 0, failed = 0, cameraActive = false;
  let heldBy = null, resumeOnReturn = false;
  let profileOpen = false, resumeFeed = false;
  const profiles = setupProfiles(clips, {
    initialAccount: <?= json_encode($demoAccount, JSON_UNESCAPED_UNICODE | JSON_HEX_TAG | JSON_HEX_AMP | JSON_HEX_APOS | JSON_HEX_QUOT) ?>,
    refreshActions: () => refreshFeedActions(clips[current]),
    updateCommentCount(clip, count) {
      commentCounts[clip] = count;
      if (clips[current] === clip) renderCommentCount(clip);
      profiles.updatePreviewComments(clip, count);
    },
    commentCount: clip => Number(commentCounts[clip]) || 0,
    likeDisplay: clip => {
      const state = likes.get(clip);
      const count = state?.total || 0;
      return {count, label:state?.timer != null ? String(count) : compactLikes(count)};
    },
    likeClip: clip => addLike(clip, 0, 0, false),
    toast(text) {
      const status = document.getElementById('publishStatus');
      status.textContent = text;
      status.hidden = false;
      setTimeout(() => { if (status.textContent === text) status.hidden = true; }, 1800);
    },
    async countLikes(ids) {
      await likesReady;
      return ids.reduce((sum, id) => sum + (likes.get(id)?.total || 0), 0);
    },
    pause() {
      if (profileOpen) return;
      profileOpen = true;
      resumeFeed = !!pendingClip || !video.paused || heldBy !== null || resumeOnReturn;
      releaseHold();
      pauseFeed();
      clearWave();
    },
    token: <?= json_encode($publishToken, JSON_HEX_TAG) ?>,
    isMuted: () => muted,
    mediaUrl,
    editExisting: (clip, blob, done) => cameraReady.then(camera => camera.editExisting(clip, blob, done)),
    refreshPublisher: () => showDescription(clips[current]),
    details: clip => descriptions[clip],
    publicDetails: clip => displayDetails(clip),
    searchClips,
    searchTags,
    authorClips(clip) {
      const details = displayDetails(clip), local = profiles.localClipsFor(clip);
      const authorId = details?.authorId;
      return clips.filter(item => local.includes(item) ||
        (authorId && displayDetails(item)?.authorId === authorId) || item === clip);
    },
    updateClip(clip, details) {
      const oldTags = tagKeys(descriptions[clip]?.description || '').sort().join('|');
      const wasVersion = descriptions[clip]?.version || '';
      descriptions[clip] = details;
      reindexClip(clip, details);
      if ((details.version || '') !== wasVersion && clips[current] === clip) startAt(clip);
      if (clips[current] === clip) showDescription(clip);
      if (activeTag && oldTags !== tagKeys(details.description || '').sort().join('|')) {
        const matches = matchingClips();
        if (!matches.length) clearFilter();
        else startAt(matches.includes(clips[current]) ? clips[current] : matches[0]);
      }
    },
    removeClip(clip) {
      const at = clips.indexOf(clip);
      if (at < 0) return;
      const playing = clips[current];
      clips.splice(at, 1);
      delete descriptions[clip];
      delete commentCounts[clip];
      reindexClip(clip, null);
      clearFilter(false);
      current = Math.max(0, clips.indexOf(playing));
      startAt(clips[0]);
    },
    showPublisher: (container, clip, onTag, onAuthor) => renderPublisher(container, displayDetails(clip), onTag || (tag => profiles.openSearch(tag)), onAuthor || (() => profiles.openAuthor(clip))),
    filterTag,
    resume() {
      profileOpen = false;
      if (resumeFeed && (pendingClip || (!video.ended && !video.error))) {
        if (document.hidden) resumeOnReturn = true;
        else play();
      }
    }
  });
  const feedActions = document.getElementById('feedActions');
  function renderCommentCount(clip) {
    const count = Number(commentCounts[clip]) || 0;
    document.getElementById('commentCount').textContent = compactLikes(count);
    const button = document.getElementById('feedCommentClip');
    button.title = count + ' comentarios';
    button.setAttribute('aria-label', 'Comentar. Total: ' + count);
  }
  function refreshFeedActions(clip) {
    renderCommentCount(clip);
    const own = profiles.canManage(clip);
    document.getElementById('feedEditClip').hidden = !own;
    document.getElementById('feedDeleteClip').hidden = !own;
  }
  for (const [id, mode] of [['feedCommentClip','comments'],['feedShareClip','share'],['feedEditClip','edit'],['feedDeleteClip','delete']]) {
    document.getElementById(id).onclick = () => {
      if (pendingClip || cameraActive || profileOpen || !clips[current]) return;
      profiles.openFeedAction(mode, clips[current]);
    };
  }
  function showMessage(text) { messageText.textContent = text; message.hidden = false; }
  function pauseFeed() {
    clearTimeout(warmTimer);
    for (const media of players) media.pause();
  }
  function play() {
    if (profileOpen || cameraActive || heldBy !== null || resumeOnReturn || document.hidden) return;
    const request = pendingClip;
    const media = request ? request.media : video;
    if (request) watchFrame(request);
    media.muted = muted;
    media.play()?.catch(error => {
      if (request !== pendingClip || error.name === 'AbortError' || !media.paused || media.error ||
          profileOpen || cameraActive || heldBy !== null || document.hidden) return;
      if (error.name === 'NotAllowedError' && !media.muted) {
        setMuted(true);
        play();
      } else showMessage('Toca para iniciar el video.');
    });
  }
  // Una onda breve en la parte visible del video, por debajo del aro y los controles.
  const wave = document.getElementById('touchWave');
  let waveFrame = null;
  function clearWave() {
    if (waveFrame !== null) cancelAnimationFrame(waveFrame);
    waveFrame = null;
    wave.hidden = true;
  }
  function rippleAt(event) {
    clearWave();
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    const ctx = wave.getContext('2d');
    if (!ctx) return;
    const box = video.getBoundingClientRect();
    const player = video.parentElement.getBoundingClientRect();
    const top = Math.max(box.top, player.top);
    const width = box.width, height = Math.min(box.bottom, player.bottom) - top;
    if (width <= 0 || height <= 0) return;
    const x = event.clientX - box.left, y = event.clientY - top;
    const ratio = Math.min(window.devicePixelRatio || 1, 1.5);
    wave.width = Math.ceil(width * ratio);
    wave.height = Math.ceil(height * ratio);
    wave.style.cssText = 'left:0;top:' + (top - player.top) + 'px;width:' + width + 'px;height:' + height + 'px';
    ctx.setTransform(wave.width / width, 0, 0, wave.height / height, 0, 0);
    const reach = Math.min(440, width * 0.95,
      Math.hypot(Math.max(x, width-x), Math.max(y, height-y)));
    const start = performance.now();
    function drawWave(now) {
      const t = Math.max(0, (now - start) / 720);
      if (t >= 1 || document.hidden) { clearWave(); return; }
      const r = 8 + reach * (1 - Math.pow(1 - t, 1.65));
      const inner = Math.max(0, r - 15), outer = r + 9;
      ctx.clearRect(0, 0, width, height);
      ctx.save();
      ctx.globalAlpha = (1 - t) * (1 - t * t);
      ctx.beginPath();
      ctx.arc(x, y, outer, 0, Math.PI * 2);
      if (inner > 0) {
        ctx.moveTo(x + inner, y);
        ctx.arc(x, y, inner, 0, Math.PI * 2, true);
      }
      ctx.clip('evenodd');
      // Refractar una franja del fotograma detenido sin mover el resto.
      if (video.paused && video.readyState >= 2) {
        const zoom = 1 + 3.5 / (r + 12);
        ctx.drawImage(video, x * (1 - zoom), y + (box.top - top - y) * zoom,
          width * zoom, box.height * zoom);
      }
      const light = ctx.createRadialGradient(x, y, inner, x, y, outer);
      light.addColorStop(0, 'rgba(165,255,82,0)');
      light.addColorStop(0.38, 'rgba(156,255,74,.16)');
      light.addColorStop(0.54, 'rgba(15,53,28,.32)');
      light.addColorStop(0.62, 'rgba(244,255,229,.95)');
      light.addColorStop(0.69, 'rgba(177,255,94,.56)');
      light.addColorStop(1, 'rgba(177,255,94,0)');
      ctx.fillStyle = light;
      ctx.fillRect(x-outer, y-outer, outer*2, outer*2);
      ctx.restore();
      wave.hidden = false;
      waveFrame = requestAnimationFrame(drawWave);
    }
    waveFrame = requestAnimationFrame(drawWave);
  }
  for (const media of players) media.addEventListener('emptied', () => { if (media === video) clearWave(); });
  window.addEventListener('resize', clearWave);
  document.addEventListener('visibilitychange', clearWave);

  // Cada video conserva su propia cola aunque el reproductor ya haya pasado al siguiente.
  const likeButton = document.getElementById('likeButton');
  const likeCount = document.getElementById('likeCount');
  const hearts = document.getElementById('hearts');
  const heartIcon = likeButton.querySelector('.heart');
  const likes = new Map(clips.map(id => [id, { total: 0, pending: 0, timer: null }]));
  const saveDelay = 2000;
  let likesDB, likePulse;
  function compactLikes(n) {
    if (n < 1000) return String(n);
    const unit = n >= 1000000 ? 1000000 : 1000;
    return String(Math.floor(n * 10 / unit) / 10) + (unit === 1000 ? 'k' : 'M');
  }
  function renderLikes(id = clips[current]) {
    const state = likes.get(id);
    if (!state) return;
    const n = state.total, label = state.timer !== null ? String(n) : compactLikes(n);
    if (id === clips[current]) {
      likeCount.textContent = label;
      likeButton.title = n + ' Me gusta';
      likeButton.setAttribute('aria-label', 'Dar Me gusta. Total: ' + n);
    }
    profiles.updatePreviewLikes(id, n, label);
  }
  function validCount(value) {
    return Number.isSafeInteger(value) && value >= 0 ? value : 0;
  }
  function saveLikes(id) {
    const state = likes.get(id);
    clearTimeout(state.timer);
    state.timer = null;
    renderLikes(id);
    if (!state.pending || likesDB === undefined) return;
    const amount = state.pending;
    if (!likesDB) {
      try {
        localStorage.setItem('watita.likes.' + id, String(state.total));
        state.pending = 0;
      } catch { /* El contador sigue disponible en memoria si el navegador bloquea el almacenamiento. */ }
      return;
    }
    // Lectura y suma en una transacción asíncrona para conservar los toques de otras pestañas.
    let tx;
    try {
      tx = likesDB.transaction('likes', 'readwrite');
    } catch { return; }
    state.pending = 0;
    const store = tx.objectStore('likes');
    const read = store.get(id);
    let saved;
    read.onsuccess = () => {
      saved = validCount(read.result) + amount;
      store.put(saved, id);
    };
    tx.oncomplete = () => {
      state.total = Math.max(state.total, saved + state.pending);
      renderLikes(id);
    };
    tx.onabort = () => { state.pending += amount; };
  }
  function initLikes(ready) {
    function restore(id, value) {
      const state = likes.get(id);
      state.total = validCount(value) + state.pending;
      renderLikes(id);
    }
    function finish(db) {
      likesDB = db;
      for (const [id, state] of likes) {
        if (state.pending && state.timer === null) saveLikes(id);
      }
      ready();
    }
    function fallback() {
      for (const id of likes.keys()) {
        try { restore(id, Number(localStorage.getItem('watita.likes.' + id))); }
        catch { break; }
      }
      finish(null);
    }
    let request;
    try { request = indexedDB.open('watita-local-likes', 1); }
    catch { fallback(); return; }
    request.onupgradeneeded = () => request.result.createObjectStore('likes');
    request.onerror = fallback;
    request.onsuccess = () => {
      const db = request.result;
      const tx = db.transaction('likes', 'readonly');
      const store = tx.objectStore('likes');
      for (const id of likes.keys()) {
        const read = store.get(id);
        read.onsuccess = () => restore(id, read.result);
      }
      tx.oncomplete = () => finish(db);
      tx.onabort = fallback;
    };
  }
  function flushLikes() {
    for (const [id, state] of likes) if (state.pending) saveLikes(id);
  }
  window.addEventListener('pagehide', flushLikes);
  document.addEventListener('visibilitychange', () => { if (document.hidden) flushLikes(); });
  const likesReady = new Promise(initLikes);

  function addLike(id, clientX, clientY, animateFeed = true) {
    const state = likes.get(id);
    if (!state) return;
    profiles.like(id);
    state.total++;
    state.pending++;
    clearTimeout(state.timer);
    state.timer = setTimeout(() => saveLikes(id), saveDelay);
    renderLikes(id);
    if (!animateFeed || id !== clips[current]) return;
    const box = hearts.getBoundingClientRect();
    const x = clientX - box.left, y = clientY - box.top;
    const heart = heartIcon.cloneNode(true);
    heart.style.left = x + 'px';
    heart.style.top = y + 'px';
    const direction = x < 60 ? 1 : x > box.width - 60 ? -1 : Math.random() < .5 ? -1 : 1;
    heart.style.setProperty('--drift', direction * (18 + Math.random() * 32) + 'px');
    heart.style.setProperty('--rise', Math.min(160 + Math.random() * 65, Math.max(68, y + 18)) + 'px');
    heart.style.setProperty('--tilt', direction * (8 + Math.random() * 13) + 'deg');
    heart.addEventListener('animationend', () => heart.remove(), { once: true });
    heart.addEventListener('animationcancel', () => heart.remove(), { once: true });
    hearts.appendChild(heart);
    if (heartIcon.animate && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      if (likePulse) likePulse.cancel();
      likePulse = heartIcon.animate([
        { transform: 'scale(1)' }, { transform: 'scale(1.32)' }, { transform: 'scale(1)' }
      ], { duration: 230, easing: 'ease-out' });
    }
  }
  likeButton.addEventListener('click', event => {
    if (pendingClip || video.readyState < 2 || video.error || !message.hidden) return;
    const box = heartIcon.getBoundingClientRect();
    addLike(clips[current], event.detail ? event.clientX : box.left + box.width/2,
      event.detail ? event.clientY : box.top + box.height/2);
  });

  // Los gestos funcionan también en las franjas libres de los videos horizontales.
  // Solo los toques sobre el video pueden dar un Me gusta o congelar el fotograma.
  const player = video.parentElement;
  const cue = document.getElementById('swipeCue');
  const holdDelay = 250, tapTolerance = 14;
  const swipeLabels = { left: '← Siguiente', right: 'Anterior →', up: '↑ Grabar', down: '↓ Actualizar' };
  let press = null, refreshing = false;
  function cancelPress() {
    if (press) clearTimeout(press.timer);
    press = null;
    if (!refreshing) cue.hidden = true;
  }
  function readSwipe(point, event) {
    const dx = event.clientX - point.clientX, dy = event.clientY - point.clientY;
    const x = Math.abs(dx), y = Math.abs(dy);
    if (Math.hypot(x, y) <= tapTolerance) return null;
    if (!point.dragged) {
      point.dragged = true;
      clearTimeout(point.timer);
    }
    // Una diagonal ambigua no debe recargar la página ni encender la cámara.
    if (x >= y * 1.35) return { dir: dx < 0 ? 'left' : 'right', ready: x >= point.minX };
    if (y >= x * 1.35) return { dir: dy < 0 ? 'up' : 'down', ready: y >= point.minY };
    return null;
  }
  function refreshPage() {
    refreshing = true;
    cue.textContent = '↓ Actualizando…';
    cue.dataset.state = 'ready';
    cue.hidden = false;
    // Antes de recargar, dejar que IndexedDB confirme los Me gusta pendientes.
    const saved = likesReady.then(() => {
      flushLikes();
      if (!likesDB) return;
      return new Promise(resolve => {
        const afterWrites = likesDB.transaction('likes', 'readonly');
        afterWrites.oncomplete = afterWrites.onabort = resolve;
        afterWrites.objectStore('likes').get(clips[current]);
      });
    });
    const reload = () => window.location.reload();
    Promise.race([saved, new Promise(resolve => setTimeout(resolve, 700))]).then(reload, reload);
  }
  function runSwipe(dir, index) {
    if (dir === 'down') {
      refreshPage();
    } else if (dir === 'up') {
      cameraReady.then(camera => {
        if (camera) camera.recordFromSwipe();
        else showMessage('No se pudo cargar la cámara. Desliza hacia abajo para actualizar.');
      });
    } else {
      // Partir del clip bajo el dedo incluso si terminó durante el gesto.
      const target = index + (dir === 'left' ? 1 : -1);
      if (target === position && !video.error) return;
      failed = 0;
      clearWave();
      load(target);
    }
  }
  player.addEventListener('pointerdown', event => {
    if (profileOpen || cameraActive || refreshing) return;
    if (!event.isPrimary) {
      releaseHold();
      return;
    }
    if (event.button !== 0 || press || heldBy !== null ||
        (event.target !== video && event.target !== player)) return;
    player.setPointerCapture(event.pointerId);
    const point = press = {
      pointerId: event.pointerId, clientX: event.clientX, clientY: event.clientY,
      clip: clips[current], index: position, start: event.timeStamp, dragged: false,
      minX: Math.max(48, Math.min(76, player.clientWidth * .15)),
      minY: Math.max(68, Math.min(108, player.clientHeight * .13)),
      canReact: !pendingClip && event.target === video && !video.paused && !video.ended && !video.error && video.readyState >= 2
    };
    if (!point.canReact) return;
    point.timer = setTimeout(() => {
      if (press !== point || point.dragged || point.clip !== clips[current] ||
          video.paused || video.ended || video.error) return;
      press = null;
      heldBy = point.pointerId;
      video.classList.add('held');
      video.pause();
      rippleAt(point);
    }, holdDelay);
  });
  player.addEventListener('pointermove', event => {
    if (!press || press.pointerId !== event.pointerId) return;
    const swipe = readSwipe(press, event);
    cue.hidden = !swipe;
    if (!swipe) return;
    let label = swipeLabels[swipe.dir];
    if (swipe.ready && swipe.dir === 'up') label = '↑ Suelta para grabar';
    if (swipe.ready && swipe.dir === 'down') label = '↓ Suelta para actualizar';
    if (cue.textContent !== label) cue.textContent = label;
    cue.dataset.state = swipe.ready ? (swipe.dir === 'up' ? 'record' : 'ready') : 'drag';
  });
  function releaseHold() {
    cancelPress();
    if (heldBy === null) return;
    heldBy = null;
    video.classList.remove('held');
    if (video.error || video.ended) return;
    if (document.hidden) resumeOnReturn = true;
    else play();
  }
  for (const name of ['pointerup', 'pointercancel', 'lostpointercapture']) {
    player.addEventListener(name, event => {
      if (name === 'lostpointercapture' && event.target !== player) return;
      if (event.pointerId === heldBy) { releaseHold(); return; }
      if (!press || event.pointerId !== press.pointerId) return;
      const point = press;
      cancelPress();
      if (name !== 'pointerup' || cameraActive || document.hidden) return;
      const swipe = readSwipe(point, event);
      if (swipe?.ready) runSwipe(swipe.dir, point.index);
      else if (point.canReact && !point.dragged && event.timeStamp - point.start < holdDelay) {
        addLike(point.clip, point.clientX, point.clientY);
      }
    });
  }
  player.addEventListener('contextmenu', event => {
    if (press || heldBy !== null || (event.target === video && event.pointerType === 'touch')) event.preventDefault();
  });
  window.addEventListener('blur', releaseHold);
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) {
      releaseHold();
      if (pendingClip || !video.paused) {
        resumeOnReturn = true;
        pauseFeed();
      }
    } else if (resumeOnReturn) {
      resumeOnReturn = false;
      if (pendingClip || (!video.error && !video.ended)) play();
    }
  });

  // El catálogo es estable. El historial guarda la ruta real de cada gesto.
  let order = [], position = 0, activeTag = '', filterReturn = '', sharedLoopClip = '';
  function exitSharedLoop() {
    if (!sharedLoopClip) return;
    sharedLoopClip = '';
    for (const media of players) media.loop = false;
    // Al navegar al feed normal, el enlace deja de fijar el video compartido.
    try {
      const url = new URL(location.href);
      url.searchParams.delete('clip');
      history.replaceState(history.state, '', url.href);
    } catch {}
  }
  const filterBadge = document.getElementById('filterBadge');
  function matchingClips() {
    if (!activeTag) return clips;
    const wanted = activeTag.toLowerCase();
    const entries = hashtagGuide.get(wanted);
    return entries ? clips.filter(id => entries.has(id)) : [];
  }
  function filterTag(tag) {
    const wanted = tag.toLowerCase();
    const entries = hashtagGuide.get(wanted);
    const matches = entries ? clips.filter(id => entries.has(id)) : [];
    if (!matches.length) return;
    exitSharedLoop();
    if (!activeTag) filterReturn = clips[current] || '';
    activeTag = tag;
    filterBadge.querySelector('span').textContent = tag;
    filterBadge.setAttribute('aria-label', 'Salir del filtro ' + tag);
    filterBadge.hidden = false;
    failed = 0;
    startAt(matches[0]);
  }
  function clearFilter(restart = true) {
    if (!activeTag) return;
    const previous = filterReturn;
    activeTag = filterReturn = '';
    filterBadge.hidden = true;
    if (restart) {
      failed = 0;
      startAt(clips.includes(previous) ? previous : clips[current]);
    }
  }
  filterBadge.addEventListener('click', () => clearFilter());
  function appendRound() {
    const batch = matchingClips().slice();
    for (let i = batch.length-1; i>0; --i) {
      const j = Math.floor(Math.random()*(i+1));
      [batch[i],batch[j]] = [batch[j],batch[i]];
    }
    let last = order[order.length-1];
    if (!last) try { last = sessionStorage.getItem('watita.last'); } catch {}
    if (batch.length>1 && batch[0] === last) {
      const j = 1 + Math.floor(Math.random()*(batch.length-1));
      [batch[0],batch[j]] = [batch[j],batch[0]];
    }
    // Si hay suficientes clips, tampoco repetir dentro de la siguiente ventana.
    for (let n=0; batch.length >= 11 && n<10 && order.length; n++) {
      const span = Math.min(10-n,batch.length-1-n);
      if (!span) break;
      const recent = order.slice(-span);
      if (!recent.includes(batch[n])) continue;
      const j = batch.findIndex((id,k)=>k>n && !recent.includes(id));
      if (j>n) [batch[n],batch[j]]=[batch[j],batch[n]];
    }
    order.push(...batch);
  }
  function startAt(clip) {
    order = [];
    appendRound();
    const i = order.indexOf(clip);
    if (i>0) [order[0],order[i]] = [order[i],order[0]];
    load(0);
  }
  function preload() {
    if (pendingClip || !('serviceWorker' in navigator) || document.hidden || cameraActive || profileOpen ||
        !navigator.serviceWorker.controller) return;
    const next = [...new Set(order.slice(position+1,position+11))]
      .filter(id=>id!==clips[current] && !descriptions[id]?.version).slice(0,10);
    navigator.serviceWorker.controller.postMessage({type:'watita-next', now:clips[current], next});
  }
  if ('serviceWorker' in navigator && window.isSecureContext) {
    navigator.serviceWorker.addEventListener('controllerchange',preload);
    navigator.serviceWorker.register('./precarga.php',{type:'module',scope:'./'})
      .catch(()=>{}); // La reproducción directa funciona también sin caché.
    document.addEventListener('visibilitychange',preload);
  }
  // El elemento visible conserva su imagen. Solo se cambia la fuente del otro.
  const still = document.getElementById('clipStill');
  function keepPicture() {
    if (!still.hidden || player.classList.contains('starting') || video.readyState < 2 || !video.videoWidth) return;
    // Si Android recicla la superficie de video, la última imagen sigue en el lienzo.
    try {
      const scale = Math.min(1, 1600 / Math.max(video.videoWidth, video.videoHeight));
      still.width = Math.round(video.videoWidth * scale);
      still.height = Math.round(video.videoHeight * scale);
      still.getContext('2d').drawImage(video, 0, 0, still.width, still.height);
      still.hidden = false;
    } catch { still.hidden = true; }
  }
  function prepare(media, clip, priority) {
    media.preload = priority;
    const source = mediaUrl(clip);
    if (media.getAttribute('src') === source && !media.error && !media.ended) {
      if (priority === 'auto' && media.currentTime > 0) media.currentTime = 0;
      return;
    }
    media.pause();
    media.muted = true;
    media.src = source;
    media.load();
  }
  function warmNext() {
    clearTimeout(warmTimer);
    if (position + 1 >= order.length || pendingClip || cameraActive || profileOpen || document.hidden) return;
    // Dar prioridad al video en reproducción y reutilizar la precarga por rangos.
    warmTimer = setTimeout(() => {
      if (pendingClip || cameraActive || profileOpen || document.hidden || video.paused) return;
      prepare(standby, order[position + 1], 'metadata');
    }, 450);
  }
  function cancelPending() {
    const request = pendingClip;
    if (!request) return;
    pendingClip = null;
    clearTimeout(request.timer);
    if (request.frame != null) request.media.cancelVideoFrameCallback?.(request.frame);
    request.media.pause();
    request.media.muted = true;
  }
  function watchFrame(request) {
    const media = request.media;
    if (request.frame != null || !media.requestVideoFrameCallback) return;
    request.frame = media.requestVideoFrameCallback(() => {
      request.frame = null;
      if (pendingClip === request) present(request);
    });
  }
  function present(request) {
    const media = request.media;
    if (pendingClip !== request || media.paused || media.error || media.seeking ||
        media.readyState < 2 || !media.videoWidth || document.hidden || profileOpen || cameraActive) return;
    clearTimeout(request.timer);
    if (request.frame != null) media.cancelVideoFrameCallback?.(request.frame);
    pendingClip = null;
    player.dispatchEvent(new Event('beforeclip'));
    video.removeAttribute('id');
    video.setAttribute('aria-hidden', 'true');
    video.muted = true;
    standby = video;
    standby.loop = false;
    video = media;
    video.id = 'video';
    video.removeAttribute('aria-hidden');
    player.classList.remove('starting');
    feedActions.hidden = false;
    still.hidden = true;
    current = clips.indexOf(request.clip);
    showDescription(request.clip);
    failed = 0;
    try { sessionStorage.setItem('watita.last', request.clip); } catch {}
    clearWave();
    hearts.textContent = '';
    if (likePulse) likePulse.cancel();
    renderLikes();
    progress.style.width = '0%';
    message.hidden = true;
    player.dispatchEvent(new Event('afterclip'));
    profiles.view(request.clip);
    preload();
    warmNext();
  }
  function load(index) {
    if (index < 0) { if (!activeTag) refreshPage(); return; }
    if (index + Math.min(10,matchingClips().length-1) >= order.length) appendRound();
    clearTimeout(warmTimer);
    cancelPending();
    position = index;
    const clip = order[index];
    if (sharedLoopClip && clip !== sharedLoopClip) exitSharedLoop();
    keepPicture();
    video.pause();
    message.hidden = true;
    prepare(standby, clip, 'auto');
    standby.loop = !!sharedLoopClip && clip === sharedLoopClip;
    pendingClip = { media: standby, clip };
    if (document.hidden) resumeOnReturn = true;
    play();
  }
  for (const media of players) {
    media.addEventListener('playing', () => {
      if (media.paused) return;
      if (media === video && !pendingClip) {
        message.hidden = true;
        warmNext();
        return;
      }
      const request = pendingClip;
      if (!request || request.media !== media) return;
      // Algunos WebView omiten el aviso de fotograma para un video oculto.
      // En ese caso esperar reproducción efectiva y dos ciclos de pintura.
      clearTimeout(request.timer);
      request.timer = setTimeout(() => {
        if (pendingClip !== request) return;
        requestAnimationFrame(() => requestAnimationFrame(() => present(request)));
      }, media.requestVideoFrameCallback ? 180 : 0);
    });
    media.addEventListener('ended', () => {
      if (!media.ended) return;
      if (media === video && !pendingClip) {
        if (sharedLoopClip && clips[current] === sharedLoopClip) {
          media.currentTime = 0;
          play();
        } else load(position + 1);
      }
      else if (pendingClip?.media === media) skipFailed();
    });
    media.addEventListener('timeupdate', () => {
      if (media !== video || pendingClip) return;
      progress.style.width = (Number.isFinite(media.duration) && media.duration > 0 ?
        media.currentTime / media.duration * 100 : 0) + '%';
    });
    media.addEventListener('error', () => {
      if (media.error && (pendingClip ? media === pendingClip.media : media === video)) skipFailed();
    });
  }
  function skipFailed() {
    if (sharedLoopClip && (pendingClip?.clip === sharedLoopClip || clips[current] === sharedLoopClip)) {
      cancelPending();
      failed = matchingClips().length;
      showMessage('No se pudo reproducir el video compartido.');
      return;
    }
    if (++failed < matchingClips().length) load(position + 1);
    else {
      cancelPending();
      showMessage('No se pudieron cargar los videos.');
    }
  }
  retry.addEventListener('click', () => {
    const restart = failed >= matchingClips().length || video.error;
    failed = 0;
    if (restart) load(position); else play();
  });
  function setMuted(value) {
    muted = value;
    (pendingClip?.media || video).muted = value;
    sound.setAttribute('aria-pressed', String(!value));
    const label = value ? 'Activar sonido' : 'Silenciar';
    sound.setAttribute('aria-label', label);
    sound.title = label;
  }
  sound.addEventListener('click', () => setMuted(!muted));
  const modalStack = [];
  function updateModalStack(records) {
    for (const record of records) {
      const dialog = record.target;
      if (!(dialog instanceof HTMLDialogElement)) continue;
      const old = modalStack.indexOf(dialog);
      if (old !== -1) modalStack.splice(old,1);
      if (dialog.open) modalStack.push(dialog);
    }
  }
  const modalObserver = new MutationObserver(updateModalStack);
  modalObserver.observe(document.body,{subtree:true,attributes:true,attributeFilter:['open']});
  window.watitaBack = () => {
    // Leer también las aperturas que todavía no llegaron al observador.
    updateModalStack(modalObserver.takeRecords());
    const top = modalStack.slice().reverse().find(dialog => dialog.open);
    if (top) {
      if (top.dispatchEvent(new Event('cancel',{cancelable:true})) && top.open) top.close();
      return true;
    }
    const trim = document.getElementById('trimPanel');
    if (!trim.hidden) { document.getElementById('trimClose').click(); return true; }
    if (cameraActive) { document.getElementById('exitCamera').click(); return true; }
    return false;
  };
  const sharedClip = new URLSearchParams(location.search).get('clip');
  if (sharedClip && clips.includes(sharedClip)) {
    sharedLoopClip = sharedClip;
    startAt(sharedClip);
  } else load(0);

  // La cámara mantiene el mismo video y la posición de lectura del reproductor.
  const cameraReady = import('./js/camara.js?v=14').then(({ setupCamera }) => {
    const status = document.getElementById('publishStatus');
    let wasPlaying = false, toastTimer;
    return setupCamera({
      profiles,
      token: <?= json_encode($publishToken, JSON_HEX_TAG) ?>,
      onOpen() {
        clearTimeout(toastTimer);
        status.hidden = true;
        wasPlaying = !!pendingClip || !video.paused || heldBy !== null || resumeOnReturn;
        cameraActive = true;
        releaseHold();
        clearWave();
        pauseFeed();
      },
      onClose(publishedClip, details) {
        cameraActive = false;
        if (publishedClip) {
          clearFilter(false);
          descriptions[publishedClip] = details;
          reindexClip(publishedClip, details);
          const previous = clips.indexOf(publishedClip);
          if (previous !== -1) clips.splice(previous, 1);
          clips.unshift(publishedClip);
          if (!likes.has(publishedClip)) {
            likes.set(publishedClip, { total: 0, pending: 0, timer: null });
          }
          failed = 0;
          resumeOnReturn = document.hidden;
          startAt(publishedClip);
          status.textContent = 'Video publicado';
          status.hidden = false;
          toastTimer = setTimeout(() => { status.hidden = true; }, 2100);
          return;
        }
        if (!wasPlaying || (!pendingClip && video.error)) return;
        if (document.hidden) resumeOnReturn = true;
        else if (pendingClip || !video.ended) play();
      }
    });
  }).catch(error => console.error('No se pudo cargar la cámara de WATITA.', error));
})();
</script>
</body>
</html>
