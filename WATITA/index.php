<!doctype html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="theme-color" content="#101912">
<title>WATITA</title>
<link rel="icon" type="image/webp" href="assets/watita.webp">
<style>
*{box-sizing:border-box}html,body{margin:0;width:100%;height:100%;height:100dvh;background:#101912;color:#fff;font-family:system-ui,-apple-system,sans-serif}body{display:flex;justify-content:center;overflow:hidden}.player{position:relative;width:100%;max-width:580px;height:100%;overflow:hidden;background:#000}video{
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
.buttons{display:flex;gap:8px;margin-top:8px;pointer-events:auto}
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
</style>
</head>
<body>
<main class="player" aria-label="Videos de WATITA">
<video id="video" playsinline muted preload="auto"></video>
<canvas id="touchWave" aria-hidden="true" hidden></canvas>
<canvas id="vortex" aria-hidden="true" hidden></canvas>
<div class="shade"></div>
<div class="top"><span class="brand"><img src="assets/watita.webp" alt="WATITA" width="288" height="288" fetchpriority="high" draggable="false"></span><div class="buttons"><button id="sound" type="button" aria-label="Activar sonido" title="Activar sonido">♪</button></div></div>
<div id="message" class="message" hidden><span id="messageText"></span><br><button id="retry" type="button">Reproducir</button></div>
<div class="bottom"><div class="progress" aria-hidden="true"><span id="progress"></span></div></div>
</main>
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

  const clips = ['assets/velero.mp4', 'assets/cielo.mp4', 'assets/jaguar.mp4', 'assets/taxi.mp4'];
  const video = document.getElementById('video'), message = document.getElementById('message');
  const messageText = document.getElementById('messageText'), retry = document.getElementById('retry');
  const sound = document.getElementById('sound'), progress = document.getElementById('progress');
  let current = 0, failed = 0;
  let heldBy = null, resumeOnReturn = false;
  function showMessage(text) { messageText.textContent = text; message.hidden = false; }
  function play() {
    if (heldBy !== null || resumeOnReturn) return;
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

  // Capturar el gesto sobre el video permite soltar fuera del cuadro.
  video.addEventListener('pointerdown', event => {
    if (!event.isPrimary || event.button !== 0 || heldBy !== null ||
        video.paused || video.ended || video.error) return;
    video.setPointerCapture(event.pointerId);
    heldBy = event.pointerId;
    video.classList.add('held');
    video.pause();
    rippleAt(event);
  });
  function releaseHold() {
    if (heldBy === null) return;
    heldBy = null;
    video.classList.remove('held');
    if (video.error || video.ended) return;
    if (document.hidden) resumeOnReturn = true;
    else play();
  }
  for (const name of ['pointerup', 'pointercancel', 'lostpointercapture']) {
    video.addEventListener(name, event => {
      if (event.pointerId === heldBy) releaseHold();
    });
  }
  video.addEventListener('contextmenu', event => {
    if (heldBy !== null || event.pointerType === 'touch') event.preventDefault();
  });
  window.addEventListener('blur', releaseHold);
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) releaseHold();
    else if (resumeOnReturn) {
      resumeOnReturn = false;
      if (!video.error && !video.ended) play();
    }
  });

  function load(index) {
    current = (index + clips.length) % clips.length;
    progress.style.width = '0%';
    message.hidden = true;
    video.src = clips[current];
    video.load();
    play();
  }
  video.addEventListener('playing', () => { failed = 0; message.hidden = true; });
  video.addEventListener('ended', () => load(current + 1));
  video.addEventListener('timeupdate', () => { progress.style.width = (Number.isFinite(video.duration) && video.duration > 0 ? video.currentTime / video.duration * 100 : 0) + '%'; });
  video.addEventListener('error', () => { if (++failed < clips.length) load(current + 1); else showMessage('No se pudieron cargar los videos.'); });
  retry.addEventListener('click', () => { failed = 0; if (video.error) load(current); else play(); });
  sound.addEventListener('click', () => { video.muted = !video.muted; sound.textContent = video.muted ? '♪' : '♫'; const label = video.muted ? 'Activar sonido' : 'Silenciar'; sound.setAttribute('aria-label', label); sound.title = label; });
  load(0);
})();
</script>
</body>
</html>
