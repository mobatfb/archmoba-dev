<?php
declare(strict_types=1);
require_once __DIR__ . '/php/publicaciones.php';
[$publishToken, $published] = Watita\prepareFeed();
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
*{box-sizing:border-box}html,body{margin:0;width:100%;height:100%;height:100dvh;background:#101912;color:#fff;font-family:system-ui,-apple-system,sans-serif}body{display:flex;justify-content:center;overflow:hidden}.player{position:relative;width:100%;max-width:580px;height:100%;overflow:hidden;background:#000}#video{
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
<link rel="stylesheet" href="assets/camara.css?v=2">
<link rel="stylesheet" href="assets/perfil.css?v=4">
<link rel="stylesheet" href="assets/recorte.css">
</head>
<body>
<main class="player" aria-label="Videos de WATITA">
<video id="video" playsinline muted preload="auto"></video>
<canvas id="touchWave" aria-hidden="true" hidden></canvas>
<canvas id="vortex" aria-hidden="true" hidden></canvas>
<div class="shade"></div>
<div id="hearts" aria-hidden="true"></div>
<div id="swipeCue" aria-hidden="true" hidden></div>
<div class="top">
  <span class="brand"><img src="assets/watita.webp" alt="WATITA" width="288" height="288" fetchpriority="high" draggable="false"></span>
  <div class="buttons">
    <button id="account" aria-label="Iniciar sesión" aria-haspopup="dialog" aria-controls="profile"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="8" r="4"/><path d="M4 21v-2a8 6 0 0 1 16 0v2"/></svg><span hidden></span></button>
    <button id="likeButton" type="button" aria-label="Dar Me gusta">
      <span id="likeCount">0</span><span class="heart" aria-hidden="true">&#x2764;&#xFE0E;</span>
    </button>
  </div>
</div>
<div id="message" class="message" hidden><span id="messageText"></span><br><button id="retry" type="button">Reproducir</button></div>
<div class="bottom"><div class="progress" aria-hidden="true"><span id="progress"></span></div></div>
<button id="sound" type="button" aria-label="Activar sonido" title="Activar sonido" aria-pressed="false"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 9h4l5-4v14l-5-4H3z"/><path class="silent" d="m16 10 5 5m0-5-5 5"/><path class="audible" d="M16 9q3 3 0 6m3-9q6 6 0 12"/></svg></button>
<button type="button" id="pickVideo" title="Subir video" aria-label="Subir video del dispositivo" hidden>
  <svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <rect x="3" y="3" width="18" height="18" rx="4"/><path d="m3 16 5-5 4 4 3-3 6 6"/><circle cx="15.5" cy="8" r="1.5"/>
  </svg>
</button>
<input type="file" accept="video/*" id="localVideo" hidden>
<section id="trimPanel" aria-label="Editor de video" hidden>
  <header><button id="trimClose" aria-label="Cerrar editor">×</button><strong>Recortar video</strong><button id="trimChange">Cambiar</button></header>
  <div class="trimStage"><video id="trimVideo" playsinline preload="auto" disablepictureinpicture></video>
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
  <video id="viewfinder" muted playsinline autoplay aria-label="Visor de cámara"></video>
  <video id="takePreview" muted playsinline loop controls aria-label="Vista previa de la toma" hidden></video>
  <button id="exitCamera" type="button" aria-label="Cerrar cámara" title="Cerrar cámara">×</button>
  <span id="recordTime" hidden>0,0 s</span>
  <span id="lastSeconds" aria-hidden="true" hidden></span>
  <div id="cameraNotice" role="status" hidden></div>
  <button id="cameraRetry" type="button" hidden>Reintentar</button>
  <div id="takeActions" hidden>
    <button id="newTake" type="button">Repetir</button>
    <a id="saveTake" download>Guardar</a>
    <button id="publishTake" type="button">Publicar</button>
  </div>
</section>
<div id="publishStatus" role="status" hidden></div>
<button id="shutter" type="button" aria-label="Abrir cámara" aria-controls="cameraPanel" aria-expanded="false" hidden></button>
</main>
<dialog id="profile" aria-labelledby="profileTitle">
  <header><span>WATITA <small>DEMO</small></span><button id="closeProfile" aria-label="Cerrar"><span>×</span><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m11 5-7 7 7 7M4 12h16"/></svg></button>
    <div class="profileActions"><button id="editProfile" aria-label="Editar perfil" title="Editar perfil"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 16 17 3q2-2 4 2L8 19l-5 1zM15 5l4 4M3 23h17"/></svg></button><button id="findPeople" aria-label="Personas" title="Personas"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0M1 21v-2c0-7 14-7 14 0v2zM15 5a4 4 0 0 1 0 7m2 3q6 0 6 6h-5"/></svg></button><button id="openMenu" aria-label="Menú" title="Menú"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 5h18M3 12h18M3 19h18"/></svg></button></div></header>
  <h1 id="profileTitle" tabindex="-1"></h1>
  <section id="signIn" hidden>
    <img src="assets/watita.webp" alt="" width="90" height="90">
    <p id="loginReason"></p>
    <button id="chooseAccount"><img src="assets/google.png" width="21" height="21" alt="">Continuar con Google</button>
    <p class="sub">Acceso simulado con cuentas de prueba.<br>No se utiliza tu cuenta real de Google.</p>
  </section>
  <section id="accounts" hidden></section>
  <section id="myProfile" hidden>
    <div class="identity">
      <div class="details"><strong id="profileName"></strong><span id="handle"></span>
        <div class="profileStats">
          <button id="following"><b></b>Siguiendo</button>
          <button id="followers"><b></b>Seguidores</button>
          <div><b id="postLikes">0</b>Me gusta</div>
        </div>
      </div>
      <button id="profilePhoto" aria-label="Cambiar foto de perfil"><b class="avatar"></b><span>+</span></button>
      <input id="selectPhoto" type="file" accept="image/jpeg,image/webp,image/png" hidden>
    </div>
    <button id="profileBio" aria-label="Editar biografía"></button>
    <nav aria-label="Mi perfil">
      <button id="mine" aria-label="Mis videos" title="Mis videos"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 3v7m7-7v7m7-7v7M5 14v7m7-7v7m7-7v7"/></svg></button><button id="recent" aria-label="Actividad reciente" title="Actividad reciente"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 6v6l4 2"/></svg></button><button id="saved" aria-label="Favoritos" title="Favoritos"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 3h12v18l-6-4-6 4z"/></svg></button><button id="liked" aria-label="Me gusta" title="Me gusta"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 21C9 18 2 14 2 8a5 5 0 0 1 10-1A5 5 0 0 1 22 8c0 6-7 10-10 13z"/></svg></button>
    </nav>
    <div id="profileItems"></div>
    <footer><button id="goHome" aria-label="Inicio" title="Inicio"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m3 10 9-8 9 8v11h-6v-7H9v7H3z"/></svg>Inicio</button><button id="friends" aria-label="Amigos" title="Amigos"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0M1 21v-2c0-7 14-7 14 0v2zM15 5a4 4 0 0 1 0 7m2 3q6 0 6 6h-5"/></svg>Amigos</button><button id="create" aria-label="Crear" title="Crear"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 4v16M4 12h16"/></svg></button><button id="inbox" aria-label="Actividad" title="Actividad"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 4h18v14h-7l-5 4v-4H3zM8 11h8"/></svg>Actividad</button><button id="me" aria-label="Perfil" title="Perfil"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M17 7a5 5 0 1 1-10 0 5 5 0 1 1 10 0M3 22v-2c0-9 18-9 18 0v2z"/></svg>Perfil</button></footer>
    <dialog id="profileSheet" aria-labelledby="sheetTitle">
      <button id="dismissSheet" aria-label="Cerrar">×</button><h2 id="sheetTitle"></h2>
      <form id="editForm" hidden><label>Nombre<input id="displayName" maxlength="30" required></label>
        <label>Biografía<textarea id="bio" maxlength="140" rows="3"></textarea></label>
        <button>Guardar cambios</button></form>
      <div id="contactList" hidden></div>
      <div id="userOptions" hidden><button id="changeDetails">Editar perfil</button><button id="changeAccount">Cambiar de cuenta</button><button id="logout">Cerrar sesión</button></div>
    </dialog>
  </section>
  <small id="storageWarning" hidden>Sin almacenamiento disponible. Este perfil solo durará hasta que recargues.</small>
</dialog>
<script src="js/perfil.js?v=4"></script>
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
      startVortex(video, brand);
    });
  }
  if (logo.complete) revealLogo();
  else logo.addEventListener('load', revealLogo, { once: true });

  // Refractar solo el área del video que rodea al emblema.
  function startVortex(video, brand) {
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
      observer.observe(video);
      observer.observe(brand);
    }
    window.addEventListener('resize', refresh);
    document.addEventListener('visibilitychange', refresh);
    if (motion.addEventListener) motion.addEventListener('change', refresh);
    video.addEventListener('pause', freezeVortex);
    video.addEventListener('playing', () => crop ? schedule() : refresh());
    for (const event of ['loadedmetadata', 'resize']) video.addEventListener(event, refresh);
    for (const event of ['emptied', 'error', 'ended']) video.addEventListener(event, hide);
    refresh();
  }

  const clips = [
    ...<?= json_encode($published, JSON_UNESCAPED_SLASHES | JSON_HEX_TAG) ?>,
    'assets/velero.mp4', 'assets/cielo.mp4', 'assets/jaguar.mp4', 'assets/taxi.mp4'
  ];
  const video = document.getElementById('video'), message = document.getElementById('message');
  const messageText = document.getElementById('messageText'), retry = document.getElementById('retry');
  const sound = document.getElementById('sound'), progress = document.getElementById('progress');
  let current = 0, failed = 0, cameraActive = false;
  let heldBy = null, resumeOnReturn = false;
  let profileOpen = false, resumeFeed = false;
  const profiles = setupProfiles(clips, {
    async countLikes(ids) {
      await likesReady;
      return ids.reduce((sum, id) => sum + (likes.get(id)?.total || 0), 0);
    },
    pause() {
      profileOpen = true;
      resumeFeed = !video.paused || heldBy !== null || resumeOnReturn;
      releaseHold();
      video.pause();
      clearWave();
    },
    resume(clip) {
      profileOpen = false;
      if (clip && clips.includes(clip)) {
        failed = 0;
        startAt(clip);
      } else if (resumeFeed && !video.ended && !video.error) play();
    }
  });
  function showMessage(text) { messageText.textContent = text; message.hidden = false; }
  function play() {
    if (profileOpen || cameraActive || heldBy !== null || resumeOnReturn) return;
    const attempt = video.play();
    if (attempt) attempt.catch(error => {
      if (error.name !== 'AbortError' && video.paused && !video.error && heldBy === null)
        showMessage('Toca para iniciar el video.');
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
  video.addEventListener('emptied', clearWave);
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
  function renderLikes() {
    const state = likes.get(clips[current]);
    const n = state.total;
    // Mostrar cada incremento durante una ráfaga y luego abreviar los miles.
    likeCount.textContent = state.timer !== null ? String(n) : compactLikes(n);
    likeButton.title = n + ' Me gusta';
    likeButton.setAttribute('aria-label', 'Dar Me gusta. Total: ' + n);
  }
  function validCount(value) {
    return Number.isSafeInteger(value) && value >= 0 ? value : 0;
  }
  function saveLikes(id) {
    const state = likes.get(id);
    clearTimeout(state.timer);
    state.timer = null;
    if (id === clips[current]) renderLikes();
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
      if (id === clips[current]) renderLikes();
    };
    tx.onabort = () => { state.pending += amount; };
  }
  function initLikes(ready) {
    function restore(id, value) {
      const state = likes.get(id);
      state.total = validCount(value) + state.pending;
      if (id === clips[current]) renderLikes();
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

  function addLike(id, clientX, clientY) {
    const state = likes.get(id);
    profiles.like(id);
    state.total++;
    state.pending++;
    clearTimeout(state.timer);
    state.timer = setTimeout(() => saveLikes(id), saveDelay);
    if (id !== clips[current]) return;
    renderLikes();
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
    if (video.readyState < 2 || video.error || !message.hidden) return;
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
      canReact: event.target === video && !video.paused && !video.ended && !video.error && video.readyState >= 2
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
    if (document.hidden) releaseHold();
    else if (resumeOnReturn) {
      resumeOnReturn = false;
      if (!video.error && !video.ended) play();
    }
  });

  // El catálogo es estable. El historial guarda la ruta real de cada gesto.
  let order = [], position = 0, counted = false;
  function appendRound() {
    const batch = clips.slice();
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
    if (!('serviceWorker' in navigator) || document.hidden || cameraActive || profileOpen ||
        !navigator.serviceWorker.controller) return;
    const next = [...new Set(order.slice(position+1,position+11))]
      .filter(id=>id!==clips[current]).slice(0,10);
    navigator.serviceWorker.controller.postMessage({type:'watita-next', now:clips[current], next});
  }
  if ('serviceWorker' in navigator && window.isSecureContext) {
    navigator.serviceWorker.addEventListener('controllerchange',preload);
    navigator.serviceWorker.register('./precarga.php',{type:'module',scope:'./'})
      .catch(()=>{}); // La reproducción directa funciona también sin caché.
    document.addEventListener('visibilitychange',preload);
  }
  function load(index) {
    if (index < 0) { refreshPage(); return; }
    if (index + Math.min(10,clips.length-1) >= order.length) appendRound();
    position = index;
    counted = false;
    current = clips.indexOf(order[position]);
    try { sessionStorage.setItem('watita.last', clips[current]); } catch {}
    hearts.textContent = '';
    if (likePulse) likePulse.cancel();
    renderLikes();
    progress.style.width = '0%';
    message.hidden = true;
    video.src = clips[current];
    video.load();
    play();
  }
  video.addEventListener('playing', () => {
    failed = 0;
    message.hidden = true;
    if (!counted && !video.paused && video.readyState >= 2) {
      counted = true;
      profiles.view(clips[current]);
      preload();
    }
  });
  video.addEventListener('ended', () => load(position + 1));
  video.addEventListener('timeupdate', () => { progress.style.width = (Number.isFinite(video.duration) && video.duration > 0 ? video.currentTime / video.duration * 100 : 0) + '%'; });
  video.addEventListener('error', () => { if (++failed < clips.length) load(position + 1); else showMessage('No se pudieron cargar los videos.'); });
  retry.addEventListener('click', () => { failed = 0; if (video.error) load(position); else play(); });
  sound.addEventListener('click', () => { video.muted = !video.muted; sound.setAttribute('aria-pressed', String(!video.muted)); const label = video.muted ? 'Activar sonido' : 'Silenciar'; sound.setAttribute('aria-label', label); sound.title = label; });
  load(0);

  // La cámara mantiene el mismo video y la posición de lectura del reproductor.
  const cameraReady = import('./js/camara.js?v=5').then(({ setupCamera }) => {
    const status = document.getElementById('publishStatus');
    let wasPlaying = false, toastTimer;
    return setupCamera({
      profiles,
      token: <?= json_encode($publishToken, JSON_HEX_TAG) ?>,
      onOpen() {
        clearTimeout(toastTimer);
        status.hidden = true;
        wasPlaying = !video.paused || heldBy !== null || resumeOnReturn;
        cameraActive = true;
        releaseHold();
        clearWave();
        video.pause();
      },
      onClose(publishedClip) {
        cameraActive = false;
        if (publishedClip) {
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
        if (!wasPlaying || video.error) return;
        if (document.hidden) resumeOnReturn = true;
        else if (!video.ended) play();
      }
    });
  }).catch(error => console.error('No se pudo cargar la cámara de WATITA.', error));
})();
</script>
</body>
</html>
