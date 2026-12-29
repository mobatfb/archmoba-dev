<!doctype html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="theme-color" content="#101912">
<title>WATITA</title>
<style>
*{box-sizing:border-box}html,body{margin:0;width:100%;height:100%;height:100dvh;background:#101912;color:#fff;font-family:system-ui,-apple-system,sans-serif}body{display:flex;justify-content:center;overflow:hidden}.player{position:relative;width:100%;max-width:580px;height:100%;overflow:hidden;background:#000}video{display:block;width:100%;height:100%;object-fit:contain;background:#000}.shade{position:absolute;inset:0;pointer-events:none;background:linear-gradient(180deg,rgba(0,0,0,.55),transparent 22%,transparent 72%,rgba(0,0,0,.6))}.top{position:absolute;top:calc(env(safe-area-inset-top) + 20px);left:20px;right:20px;display:flex;align-items:center;justify-content:space-between;gap:12px}.brand{font-size:1.25rem;font-weight:900;letter-spacing:.04em;color:#b6ff72;text-shadow:0 2px 12px #000}.buttons{display:flex;gap:8px}button{border:1px solid #ffffff50;border-radius:50%;background:#171b19a8;color:white;width:44px;height:44px;font-size:1.2rem;cursor:pointer;backdrop-filter:blur(8px)}button:focus-visible{outline:3px solid #b6ff72;outline-offset:2px}.bottom{position:absolute;bottom:calc(env(safe-area-inset-bottom) + 20px);left:20px;right:20px}.progress{width:100%;height:4px;background:#ffffff55;border-radius:4px;overflow:hidden}.progress span{display:block;width:0;height:100%;background:#a7f773}.nav{display:flex;align-items:center;justify-content:center;gap:18px;margin-top:16px}.nav button{width:48px;height:48px}.message{position:absolute;top:50%;left:50%;transform:translate(-50%,-50%);text-align:center;width:min(80%,320px);padding:16px;border-radius:16px;background:#111d;color:#fff}.message button{width:auto;height:auto;padding:10px 16px;border-radius:20px;font-size:1rem;margin-top:10px}[hidden]{display:none!important}
</style>
</head>
<body>
<main class="player" aria-label="Videos de WATITA">
<video id="video" playsinline muted preload="auto"></video>
<div class="shade"></div>
<div class="top"><span class="brand">WATITA</span><div class="buttons"><button id="sound" type="button" aria-label="Activar sonido" title="Activar sonido">♪</button></div></div>
<div id="message" class="message" hidden><span id="messageText"></span><br><button id="retry" type="button">Reproducir</button></div>
<div class="bottom"><div class="progress" aria-hidden="true"><span id="progress"></span></div><div class="nav"><button id="previous" type="button" aria-label="Video anterior">‹</button><button id="toggle" type="button" aria-label="Pausar video">Ⅱ</button><button id="next" type="button" aria-label="Siguiente video">›</button></div></div>
</main>
<script>
(() => {
  const clips = ['assets/cielo.mp4', 'assets/jaguar.mp4', 'assets/taxi.mp4'];
  const video = document.getElementById('video'), message = document.getElementById('message');
  const messageText = document.getElementById('messageText'), retry = document.getElementById('retry');
  const sound = document.getElementById('sound'), toggle = document.getElementById('toggle'), progress = document.getElementById('progress');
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
  video.addEventListener('playing', () => { failed = 0; message.hidden = true; toggle.textContent = 'Ⅱ'; toggle.setAttribute('aria-label', 'Pausar video'); });
  video.addEventListener('pause', () => { toggle.textContent = '▶'; toggle.setAttribute('aria-label', 'Reproducir video'); });
  video.addEventListener('ended', () => load(current + 1));
  video.addEventListener('timeupdate', () => { progress.style.width = (Number.isFinite(video.duration) && video.duration > 0 ? video.currentTime / video.duration * 100 : 0) + '%'; });
  video.addEventListener('error', () => { if (++failed < clips.length) load(current + 1); else showMessage('No se pudieron cargar los videos.'); });
  document.getElementById('previous').addEventListener('click', () => { failed = 0; load(current - 1); });
  document.getElementById('next').addEventListener('click', () => { failed = 0; load(current + 1); });
  toggle.addEventListener('click', () => video.paused ? play() : video.pause());
  retry.addEventListener('click', () => { failed = 0; if (video.error) load(current); else play(); });
  sound.addEventListener('click', () => { video.muted = !video.muted; sound.textContent = video.muted ? '♪' : '♫'; const label = video.muted ? 'Activar sonido' : 'Silenciar'; sound.setAttribute('aria-label', label); sound.title = label; });
  load(0);
})();
</script>
</body>
</html>
