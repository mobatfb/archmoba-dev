export function setupTrim({open, cancel, accept}) {
  const get = id => document.getElementById(id);
  const panel = get('trimPanel'), picker = get('localVideo'), video = get('trimVideo');
  const start = get('trimStart'), length = get('trimDuration'), status = get('trimStatus');
  const tools = get('trimTools'), play = get('trimPlay'), change = get('trimChange');
  const track = get('trimTrack'), region = get('trimRegion'), cursor = get('trimCursor');
  const controls = tools.querySelectorAll('button,input');
  let file, url, job, total = 0, frame, timeout, dragging = null, requiredFormat = '';
  const from = () => Number(start.value) / 10;
  const seconds = () => Number(length.value) / 10;
  const time = value => Math.floor(value/60) + ':' + (value%60).toFixed(1).padStart(4,'0').replace('.',',');
  function say(message = '') {
    status.textContent = message;
    status.hidden = !message;
  }
  function enable(enabled) {
    for (const control of controls) control.disabled = !enabled;
    if (enabled) {
      start.disabled = Number(start.max) === 0;
      length.disabled = Number(length.max) === Number(length.min);
    }
    change.disabled = !!job;
  }
  function stop() {
    cancelAnimationFrame(frame);
    video.pause();
    play.textContent = 'Ver recorte';
  }
  // Cada miniatura se decodifica desde el archivo local. Nunca se sube el original.
  const film = document.createElement('canvas');
  film.width = 800;
  film.height = 80;
  track.prepend(film);
  let sampler;
  function stopSampling() {
    if (!sampler) return;
    sampler.onloadedmetadata = sampler.onseeked = sampler.onerror = null;
    sampler.removeAttribute('src');
    sampler.load();
    sampler = null;
  }
  function thumbnails() {
    const ctx = film.getContext('2d');
    if (!ctx) return;
    ctx.clearRect(0, 0, 800, 80);
    const source = sampler = document.createElement('video');
    source.muted = source.playsInline = true;
    let i = 0;
    const seek = () => { source.currentTime = total * (i + .5) / 10; };
    source.onloadedmetadata = seek;
    source.onerror = stopSampling;
    source.onseeked = () => {
      const w = source.videoWidth, h = source.videoHeight, edge = Math.min(w, h);
      if (!edge) return stopSampling();
      ctx.drawImage(source, (w-edge)/2, (h-edge)/2, edge, edge, i*80, 0, 80, 80);
      if (++i < 10) seek();
      else stopSampling();
    };
    source.src = url;
  }
  function reset() {
    stopSampling();
    job?.abort();
    job = null;
    clearTimeout(timeout);
    dragging = null;
    stop();
    panel.hidden = true;
    total = 0;
    file = null;
    video.onloadedmetadata = video.onloadeddata = video.onerror = video.ondurationchange = null;
    if (url) {
      video.removeAttribute('src');
      video.load();
      URL.revokeObjectURL(url);
      url = null;
    }
    picker.value = '';
    requiredFormat = '';
    change.hidden = false;
    enable(false);
  }
  function update() {
    stop();
    start.max = String(Math.max(0, Math.floor(total * 10) - Number(length.value)));
    const a = from(), b = a + seconds();
    get('trimFrom').textContent = time(a);
    get('trimTo').textContent = time(b);
    get('trimLength').textContent = seconds().toFixed(1).replace('.',',') + ' s';
    start.setAttribute('aria-valuetext', time(a));
    length.setAttribute('aria-valuetext', seconds() + ' segundos');
    region.style.left = cursor.style.left = (100 * a / total) + '%';
    region.style.width = (100 * seconds() / total) + '%';
    video.currentTime = a;
    enable(true);
    say();
  }
  function edit() {
    panel.hidden = false;
    tools.hidden = false;
    update();
  }
  function load(selected, options = {}) {
    if (!open()) return false;
    reset();
    requiredFormat = options.requiredFormat || '';
    change.hidden = options.disableChange === true;
    file = selected;
    panel.hidden = false;
    tools.hidden = true;
    say('Abriendo video…');
    url = URL.createObjectURL(file);
    const bad = () => {
      clearTimeout(timeout);
      tools.hidden = true;
      say(options.disableChange ? 'No se pudo leer este video. Cierra el editor para volver.' : 'No se pudo leer el video. Pulsa Cambiar y prueba con otro archivo.');
    };
    function ready() {
      if (total || !Number.isFinite(video.duration) || !video.videoWidth) return;
      clearTimeout(timeout);
      const minimum = requiredFormat ? 3 : 5;
      // Una toma de 3 s puede cerrar a 2,998 s por la duración del último fotograma.
      total = requiredFormat && Math.round(video.duration * 10) === minimum * 10
        ? Math.max(minimum, video.duration) : video.duration;
      if (total < minimum) {
        say(options.disableChange ? 'El video debe durar al menos 3 segundos para recortarlo.' : 'El video debe durar al menos 5 segundos. Pulsa Cambiar para elegir otro.');
        return;
      }
      length.max = String(Math.min(100, Math.floor(total * 10)));
      length.min = String(minimum * 10);
      length.previousElementSibling.textContent = minimum + ' s';
      length.nextElementSibling.textContent = String(Number(length.max) / 10).replace('.', ',') + ' s';
      length.value = String(Math.min(50, Number(length.max)));
      start.value = '0';
      edit();
      thumbnails();
    }
    video.onerror = bad;
    video.ondurationchange = video.onloadeddata = ready;
    video.onloadedmetadata = () => {
      if (video.duration === Infinity) video.currentTime = 1e9;
      else ready();
    };
    timeout = setTimeout(bad, 20000);
    video.src = url;
    return true;
  }
  picker.onchange = () => {
    const selected = picker.files[0];
    if (selected && !job) load(selected);
  };
  get('pickVideo').onclick = change.onclick = () => { picker.value = ''; picker.click(); };
  get('trimClose').onclick = cancel;
  start.oninput = length.oninput = update;
  for (const button of tools.querySelectorAll('[data-delta]')) {
    button.onclick = () => { start.value = String(Number(start.value) + Number(button.dataset.delta)); update(); };
  }
  function slide(event) {
    const box = track.getBoundingClientRect();
    const t = total * (event.clientX - box.left) / box.width;
    if (!dragging) {
      dragging = { id: event.pointerId, offset: t >= from() && t <= from()+seconds() ? t-from() : seconds()/2 };
    }
    start.value = String(Math.round((t - dragging.offset) * 10));
    update();
  }
  track.onpointerdown = e => {
    if (!e.isPrimary || job || !total || tools.hidden) return;
    track.setPointerCapture(e.pointerId);
    slide(e);
  };
  track.onpointermove = e => { if (dragging?.id === e.pointerId && !job) slide(e); };
  track.onlostpointercapture = () => { dragging = null; };
  function tick() {
    if (video.ended || video.currentTime >= from() + seconds()) {
      stop();
      video.currentTime = from();
      cursor.style.left = region.style.left;
      return;
    }
    cursor.style.left = (100 * video.currentTime / total) + '%';
    frame = requestAnimationFrame(tick);
  }
  play.onclick = async () => {
    if (!video.paused) { stop(); return; }
    say();
    video.currentTime = from();
    try {
      await video.play();
      if (!video.paused) { play.textContent = 'Pausar'; tick(); }
    } catch (error) {
      if (error.name !== 'AbortError') say('No se pudo reproducir el archivo.');
    }
  };
  document.addEventListener('visibilitychange', () => {
    if (document.hidden && !panel.hidden) stop();
  });
  get('trimApply').onclick = async () => {
    if (job || !file || !total || tools.hidden) return;
    stop();
    stopSampling();
    const controller = job = new AbortController();
    const {signal} = controller;
    const a = from(), n = seconds();
    enable(false);
    say('Preparando recorte…');
    try {
      if (requiredFormat && a === 0 && video.duration <= 10 && Math.abs(n - video.duration) < .1) {
        // Conservar los bytes originales cuando no se ha movido ningún extremo.
        panel.hidden = true;
        accept(null);
        return;
      }
      const { recortar } = await import('./convertir.js?v=5');
      if (signal.aborted) return;
      const blob = await recortar(file, a, n, signal, ratio => {
        if (!signal.aborted) say('Recortando · ' + Math.floor(ratio * 100) + ' %');
      }, requiredFormat);
      if (signal.aborted) return;
      if (!blob.size || blob.size > 16 * 1024 * 1024) throw Error('size');
      panel.hidden = true;
      accept(blob);
    } catch (error) {
      if (!signal.aborted) {
        console.warn('Recorte', error);
        say(error.message === 'duration' ? 'La duración final no es válida. Ajusta el recorte y vuelve a intentar.' :
          error.message === 'size' ? 'Archivo demasiado grande. Reduce la duración.' :
          'No se pudo recortar. Prueba otro video o actualiza tu navegador o Android System WebView.');
      }
    } finally {
      if (job === controller) { job = null; enable(true); }
    }
  };
  return {reset, edit, load, get active() { return !!file; }};
}
