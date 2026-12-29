<!doctype html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="theme-color" content="#101912">
<title>WATITA</title>
<link rel="icon" type="image/webp" href="assets/watita.webp">
<style>
*{box-sizing:border-box}html,body{margin:0;width:100%;height:100%;height:100dvh;background:#101912;color:#fff;font-family:system-ui,-apple-system,sans-serif}body{display:flex;justify-content:center;overflow:hidden}.player{position:relative;width:100%;max-width:580px;height:100%;overflow:hidden;background:#000}video{display:block;width:100%;height:100%;object-fit:contain;background:#000}.shade{position:absolute;inset:0;pointer-events:none;background:linear-gradient(180deg,rgba(0,0,0,.55),transparent 22%,transparent 72%,rgba(0,0,0,.6))}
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
button{border:1px solid #ffffff50;border-radius:50%;background:#171b19a8;color:white;width:44px;height:44px;font-size:1.2rem;cursor:pointer;backdrop-filter:blur(8px)}button:focus-visible{outline:3px solid #b6ff72;outline-offset:2px}.bottom{position:absolute;bottom:0;left:0;right:0}.progress{width:100%;height:4px;background:#ffffff55;overflow:hidden}.progress span{display:block;width:0;height:100%;background:#a7f773}.nav{display:flex;align-items:center;justify-content:center;gap:18px;margin-top:16px}.nav button{width:48px;height:48px}.message{position:absolute;top:50%;left:50%;transform:translate(-50%,-50%);text-align:center;width:min(80%,320px);padding:16px;border-radius:16px;background:#111d;color:#fff}.message button{width:auto;height:auto;padding:10px 16px;border-radius:20px;font-size:1rem;margin-top:10px}[hidden]{display:none!important}
</style>
</head>
<body>
<main class="player" aria-label="Videos de WATITA">
<video id="video" playsinline muted preload="auto"></video>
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
    requestAnimationFrame(() => logo.parentElement.classList.add('ready'));
  }
  if (logo.complete) revealLogo();
  else logo.addEventListener('load', revealLogo, { once: true });

  const clips = ['assets/cielo.mp4', 'assets/jaguar.mp4', 'assets/taxi.mp4'];
  const video = document.getElementById('video'), message = document.getElementById('message');
  const messageText = document.getElementById('messageText'), retry = document.getElementById('retry');
  const sound = document.getElementById('sound'), progress = document.getElementById('progress');
  let current = 0, failed = 0;
  function showMessage(text) { messageText.textContent = text; message.hidden = false; }
  function play() {
    const attempt = video.play();
    if (attempt && typeof attempt.catch === 'function') attempt.catch(() => showMessage('Toca para iniciar el video.'));
  }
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
