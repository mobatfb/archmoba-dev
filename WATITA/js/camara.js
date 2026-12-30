// La toma es local hasta que la persona pulsa Publicar.
export function setupCamera({ profiles, onOpen, onClose, token: publishToken }) {
  const get = id => document.getElementById(id);
  const panel = get('cameraPanel'), shutter = get('shutter');
  const live = get('viewfinder'), preview = get('takePreview');
  const exit = get('exitCamera'), retry = get('cameraRetry');
  const notice = get('cameraNotice'), clock = get('recordTime');
  const actions = get('takeActions'), save = get('saveTake'), retake = get('newTake');
  const publish = get('publishTake'), countdown = get('lastSeconds'), description = get('takeDescription'), descriptionCount = get('descriptionCount');
  const MINIMUM = 3000, LAP = 5000, LIMIT = LAP * 2;
  let minimumStop = MINIMUM;
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
  let take = null, takeKey = '', thumbnailTask = null, thumbnailAbort = null, sending = false, numberPulse = null;
  let phase = 'feed', session = 0, stream = null, recorder = null;
  let pointer = null, holdTimer = null, limitTimer = null, stopTimer = null, frame = null;
  let pressReady = false, previewURL = null, started = 0;
  let handsFree = false, editor = null, choosingFile = false, managedEdit = null;
  const pickerButton = get('pickVideo'), picker = get('localVideo');

  description.addEventListener('input', () => {
    let count = 0, limited = false;
    const value = description.value.replace(/#[\p{L}\p{N}_]+/gu, tag => {
      if (++count <= 5) return tag;
      limited = true;
      return tag.slice(1);
    });
    if (limited) {
      description.value = value;
      say('Puedes añadir hasta 5 hashtags.');
    }
    descriptionCount.textContent = description.value.length + '/100';
  });

  function say(text) {
    notice.textContent = text;
    notice.hidden = !text;
  }
  function setPhase(next, text = '') {
    phase = next;
    const feed = next === 'feed', review = next === 'review', error = next === 'error';
    const recording = next === 'recording', finishing = next === 'finishing';
    if (feed || review || error) handsFree = false;
    const editing = next === 'editing';
    panel.hidden = feed || editing;
    panel.parentElement.classList.toggle('camera-open', !feed);
    panel.classList.toggle('error', error);
    panel.classList.toggle('review', review);
    panel.classList.toggle('opening', next === 'opening');
    if (!recording && !finishing) {
      panel.classList.remove('urgent', 'final-seconds');
      shutter.classList.remove('second', 'final-seconds');
      countdown.hidden = true;
      countdown.textContent = '';
      if (numberPulse) numberPulse.cancel();
    }
    live.hidden = feed || review || error;
    actions.hidden = preview.hidden = description.hidden = descriptionCount.hidden = !review;
    retry.hidden = !error;
    clock.hidden = !recording && !finishing;
    shutter.hidden = editing || review || error;
    pickerButton.hidden = !editor || (next !== 'ready' && next !== 'error');
    retake.textContent = editor?.active ? 'Editar' : 'Repetir';
    shutter.classList.toggle('recording', recording || finishing);
    shutter.setAttribute('aria-expanded', String(!feed));
    shutter.setAttribute('aria-label', feed ? 'Abrir cámara' :
      recording && handsFree ? 'Detener grabación' :
      recording ? 'Suelta para detener la grabación' : 'Mantén pulsado para grabar');
    exit.setAttribute('aria-label', review ? 'Descartar la toma y cerrar' : 'Cerrar cámara');
    say(text);
  }
  function clearPress() {
    clearTimeout(holdTimer);
    pressReady = false;
    pointer = null;
  }
  function stopClock() {
    cancelAnimationFrame(frame);
    clearTimeout(limitTimer);
    clearTimeout(stopTimer);
    stopTimer = null;
  }
  function stopStream() {
    if (stream) stream.getTracks().forEach(track => track.stop());
    live.srcObject = null;
    stream = null;
  }
  function clearPreview() {
    thumbnailAbort?.abort();
    thumbnailAbort = thumbnailTask = null;
    take = null;
    takeKey = '';
    if (!previewURL) return;
    preview.onplaying = preview.onerror = null;
    preview.controls = false;
    preview.pause();
    preview.removeAttribute('src');
    preview.load();
    save.removeAttribute('href');
    URL.revokeObjectURL(previewURL);
    previewURL = null;
  }
  function reset() {
    editor?.reset();
    ++session;
    clearPress();
    stopClock();
    const old = recorder;
    recorder = null;
    if (old && old.state !== 'inactive') old.stop();
    stopStream();
    clearPreview();
    description.value = '';
    descriptionCount.textContent = '0/100';
  }
  function closeCamera(publishedClip = null, publishedDetails = null) {
    if (phase === 'feed' || sending) return;
    reset();
    setPhase('feed');
    onClose(publishedClip, publishedDetails);
  }
  function fail(text) {
    reset();
    setPhase('error', text);
  }
  // El deslizamiento ya terminó cuando llega el permiso de cámara.
  function recordFromSwipe() {
    if (phase !== 'feed' || document.hidden) return;
    handsFree = true;
    openCamera();
  }
  async function openCamera() {
    if (phase === 'feed') onOpen();
    clearPreview();
    setPhase('opening', 'Abriendo cámara…');
    const token = ++session;
    if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia) {
      fail('Abre WATITA por HTTPS en un navegador con acceso a la cámara.');
      return;
    }
    try {
      const source = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: { ideal: 'environment' }, width: { ideal: 1280, max: 1280 },
          height: { ideal: 720, max: 1280 }, frameRate: { ideal: 30, max: 30 } },
        audio: false
      });
      if (token !== session || document.hidden) {
        source.getTracks().forEach(track => track.stop());
        if (token === session) closeCamera();
        return;
      }
      stream = source;
      source.getVideoTracks()[0].addEventListener('ended', () => {
        if (token !== session) return;
        if (phase === 'recording') interruptRecording();
        else if (phase === 'ready' || phase === 'opening') fail('Se interrumpió la cámara.');
      });
      live.srcObject = source;
      await live.play();
      if (token !== session) return;
      if (!window.MediaRecorder) {
        fail('Este navegador no permite grabar video. Prueba con otro navegador.');
        return;
      }
      setPhase('ready', handsFree ? '' : 'Mantén pulsado para grabar · 3–10 s');
      if (handsFree || (pointer !== null && pressReady)) start();
    } catch (e) {
      if (token !== session) return;
      if (e.name === 'NotAllowedError') fail('Permite el acceso a la cámara en el navegador y vuelve a intentarlo.');
      else if (e.name === 'NotFoundError') fail('No se encontró una cámara en el dispositivo.');
      else fail('No se pudo abrir la cámara. Comprueba si otra aplicación está usándola.');
    }
  }

  function showTake(parts, format) {
    clearPress();
    stopClock();
    stopStream();
    recorder = null;
    if (!parts.length) {
      fail('La toma fue demasiado corta. Mantén el botón presionado un poco más.');
      return;
    }
    const type = parts[0].type || format || 'video/webm';
    take = new Blob(parts, { type });
    thumbnailAbort?.abort();
    thumbnailAbort = new AbortController();
    const thumbnailSource = take, thumbnailSignal = thumbnailAbort.signal;
    thumbnailTask = import('./miniatura.js?v=1')
      .then(({ makeThumbnail }) => makeThumbnail(thumbnailSource, thumbnailSignal))
      .catch(() => null);
    takeKey = Array.from(crypto.getRandomValues(new Uint8Array(32)), byte => byte.toString(16).padStart(2, '0')).join('');
    previewURL = URL.createObjectURL(take);
    save.href = previewURL;
    save.download = 'WATITA-' + Date.now() + (type.includes('mp4') ? '.mp4' : '.webm');
    const url = previewURL;
    const reveal = () => {
      if (url !== previewURL) return;
      preview.classList.remove('preparing');
      preview.controls = true;
      preview.onplaying = null;
    };
    preview.classList.add('preparing');
    preview.onplaying = reveal;
    preview.onerror = () => {
      if (url === previewURL) say('No se pudo mostrar la vista previa.');
    };
    preview.src = url;
    setPhase('review');
    preview.play().catch(() => {
      // Si se bloquea el inicio automático, conservar el control manual.
      if (!preview.error) reveal();
    });
  }
  function busy(value) {
    sending = value;
    publish.disabled = retake.disabled = exit.disabled = description.disabled = value;
    actions.setAttribute('aria-busy', String(value));
    publish.textContent = value ? 'Subiendo…' : 'Publicar';
  }

  async function publishTake() {
    if (sending || phase !== 'review' || !take) return;
    if (!publishToken) {
      say('No se pudo iniciar la sesión. Guarda el video antes de recargar.');
      return;
    }
    const author = await profiles.author(preview);
    if (!author || phase !== 'review' || sending || !take) return;
    const identity = await profiles.publicIdentity(author);
    if (phase !== 'review' || sending || !take) return;
    busy(true);
    say('Preparando miniatura…');
    const thumbnail = thumbnailTask ? await thumbnailTask : null;
    if (phase !== 'review' || !take) { busy(false); return; }
    const body = new FormData();
    body.append('video', take, save.download);
    if (thumbnail) body.append('thumbnail', thumbnail, 'miniatura.jpg');
    body.append('description', description.value.trim() || 'Mira mi nuevo video! #wtt');
    body.append('author_name', identity.name);
    body.append('author_photo', identity.photo);
    body.append('author_id', identity.authorId);
    body.append('owner_key', takeKey);
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 60000);
    say('');
    let published = null, publishedDetails = null, canManage = false;
    try {
      const response = await fetch('index.php', {
        method: 'POST', credentials: 'same-origin', cache: 'no-store',
        body, signal: controller.signal,
        headers: { 'X-Watita-Token': publishToken, 'Accept': 'application/json' }
      });
      const result = await response.json().catch(() => null);
      if (response.ok && result?.canManage === true && typeof result?.clip === 'string' &&
          /^uploads\/[a-f0-9]{64}\.(mp4|webm)$/.test(result.clip)) {
        published = result.clip;
        canManage = result.canManage === true;
        publishedDetails = result.details || { description: 'Mira mi nuevo video! #wtt', name: identity.name, photo: identity.photo };
      } else if (response.status === 401) {
        profiles.sessionExpired();
        say('Tu sesión caducó. Pulsa Publicar para ingresar de nuevo. La toma sigue guardada aquí.');
      } else if (typeof result?.error === 'string') {
        say(result.error);
      } else {
        say(response.status === 413 ? 'El archivo supera el límite de subida del hosting.'
          : 'El hosting no confirmó la publicación. Puedes volver a intentarlo.');
      }
    } catch {
      say('No se confirmó la publicación. Comprueba tu conexión y vuelve a intentarlo.');
    } finally {
      clearTimeout(timeout);
      busy(false);
    }
    if (published) {
      profiles.publish(author, published, canManage ? takeKey : '');
      closeCamera(published, publishedDetails);
    }
  }

  function progressAt(ms) {
    const second = ms >= LAP;
    const fraction = Math.min(1, Math.max(0, (ms - (second ? LAP : 0)) / LAP));
    shutter.classList.toggle('second', second);
    shutter.style.setProperty('--sweep', (fraction * 360) + 'deg');
    const remaining = Math.max(0, LIMIT - ms);
    const final = remaining <= 3000 && remaining > 0;
    panel.classList.toggle('urgent', second);
    panel.classList.toggle('final-seconds', final);
    shutter.classList.toggle('final-seconds', final);
    const tenths = second ? Math.ceil(remaining / 100) : Math.floor(ms / 100);
    const label = (second ? 'Quedan ' : '') + (tenths / 10).toFixed(1).replace('.', ',') + ' s';
    if (clock.textContent !== label) clock.textContent = label;
    countdown.hidden = !final;
    const digit = String(Math.ceil(remaining / 1000));
    if (final && countdown.textContent !== digit) {
      countdown.textContent = digit;
      if (countdown.animate && !reducedMotion.matches) {
        if (numberPulse) numberPulse.cancel();
        numberPulse = countdown.animate([
          { transform: 'translate(-50%,-50%) scale(1.33)', opacity: .45 },
          { transform: 'translate(-50%,-50%) scale(1)', opacity: 1 }
        ], { duration: 260, easing: 'ease-out' });
      }
    }
  }
  function tick() {
    if (phase !== 'recording') return;
    const elapsed = performance.now() - started;
    if (elapsed >= LIMIT) { finish(); return; }
    progressAt(elapsed);
    frame = requestAnimationFrame(tick);
  }
  function finish() {
    if (phase !== 'recording') return;
    clearPress();
    stopClock();
    progressAt(Math.min(LIMIT, performance.now() - started));
    setPhase('finishing');
    if (recorder && recorder.state !== 'inactive') recorder.stop();
  }
  function requestStop() {
    if (phase !== 'recording') return;
    // Dar tiempo a que el codificador incluya el último fotograma completo.
    const remaining = minimumStop - (performance.now() - started);
    if (remaining <= 0) { finish(); return; }
    if (stopTimer !== null) return;
    say('Terminando a los 3 s…');
    stopTimer = setTimeout(() => {
      stopTimer = null;
      requestStop();
    }, Math.ceil(remaining));
  }
  function interruptRecording() {
    clearPress();
    if (phase !== 'recording') return;
    if (performance.now() - started < MINIMUM) {
      fail('La grabación se interrumpió antes de los 3 s.');
    } else finish();
  }
  function start() {
    if (phase !== 'ready' || !stream || (!handsFree && pointer === null) || document.hidden) return;
    const parts = [];
    try {
      const formats = ['video/mp4', 'video/webm;codecs=vp8', 'video/webm'];
      const mimeType = formats.find(type => MediaRecorder.isTypeSupported?.(type));
      let rec;
      try {
        const options = { videoBitsPerSecond: 1250000 };
        if (mimeType) options.mimeType = mimeType;
        rec = new MediaRecorder(stream, options);
      } catch {
        rec = new MediaRecorder(stream);
      }
      recorder = rec;
      rec.ondataavailable = event => {
        if (rec === recorder && event.data.size) parts.push(event.data);
      };
      rec.onerror = () => {
        if (rec === recorder) fail('La grabación se interrumpió. Inténtalo nuevamente.');
      };
      rec.onstop = () => {
        if (rec !== recorder) return;
        if (phase === 'recording' && performance.now() - started < MINIMUM) {
          fail('La grabación se interrumpió antes de los 3 s.');
          return;
        }
        showTake(parts, rec.mimeType);
      };
      const fps = stream.getVideoTracks()[0]?.getSettings?.().frameRate || 30;
      const interval = Math.min(100, Math.ceil(1000 / fps));
      minimumStop = MINIMUM + interval;
      rec.start();
      started = performance.now();
      // Ajustar solo el mínimo al primer fotograma. El evento start del codificador
      // puede llegar cuando ya hay un bloque completo de video grabado.
      live.requestVideoFrameCallback?.((now, frame) => {
        if (rec !== recorder || phase !== 'recording') return;
        const first = frame.captureTime ?? frame.presentationTime ?? now;
        minimumStop = MINIMUM + Math.max(interval, Math.min(500, first - started));
      });
      limitTimer = setTimeout(finish, LIMIT);
      setPhase('recording', handsFree ? 'Toca el botón rojo para detener' : '');
      if (handsFree && panel.animate && !matchMedia('(prefers-reduced-motion: reduce)').matches) {
        panel.animate([{transform:'translateY(100%)'},{transform:'translateY(0)'}],
          {duration:180,easing:'cubic-bezier(.2,.75,.3,1)'});
      }
      tick();
    } catch {
      fail('No se pudo iniciar la grabación en este dispositivo.');
    }
  }

  function press(id) {
    if (handsFree) {
      if (phase === 'recording') requestStop();
      return;
    }
    if (pointer !== null || !['feed', 'opening', 'ready'].includes(phase)) return;
    pointer = id;
    if (phase === 'ready') {
      start();
      return;
    }
    // Desde el feed, un toque abre el visor. El mismo gesto largo también graba.
    holdTimer = setTimeout(() => {
      if (pointer !== id) return;
      pressReady = true;
      if (phase === 'ready') start();
    }, 250);
    if (phase === 'feed') openCamera();
  }
  function release() {
    clearPress();
    requestStop();
  }
  shutter.addEventListener('pointerdown', event => {
    if (!event.isPrimary || event.button !== 0 || pointer !== null) return;
    shutter.setPointerCapture(event.pointerId);
    press(event.pointerId);
  });
  for (const name of ['pointerup', 'pointercancel', 'lostpointercapture']) {
    shutter.addEventListener(name, event => {
      if (pointer === event.pointerId) release();
    });
  }
  shutter.addEventListener('contextmenu', event => event.preventDefault());
  shutter.addEventListener('keydown', event => {
    if (![' ', 'Enter'].includes(event.key)) return;
    event.preventDefault();
    if (!event.repeat) press('keyboard');
  });
  shutter.addEventListener('keyup', event => {
    if (pointer === 'keyboard' && [' ', 'Enter'].includes(event.key)) {
      event.preventDefault();
      release();
    }
  });
  shutter.addEventListener('blur', () => { if (pointer === 'keyboard') release(); });
  shutter.addEventListener('click', event => {
    if (event.detail !== 0) return;
    if (phase === 'feed') openCamera();
    else if (handsFree && phase === 'recording') requestStop();
  });
  retry.addEventListener('click', openCamera);
  retake.addEventListener('click', () => {
    if (!editor?.active) return openCamera();
    clearPreview();
    setPhase('editing');
    editor.edit();
  });
  publish.addEventListener('click', publishTake);
  function exitCamera() {
    if (phase === 'recording') release();
    else if (phase !== 'finishing') closeCamera();
  }
  exit.addEventListener('click', exitCamera);
  document.addEventListener('keydown', event => {
    if (event.key === 'Escape' && !event.repeat && !profiles.isOpen()) exitCamera();
  });
  window.addEventListener('blur', interruptRecording);
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden || choosingFile) return;
    if (phase === 'recording') interruptRecording();
    if (phase === 'finishing') stopStream();
    else if (phase === 'opening' || phase === 'ready') closeCamera();
  });
  window.addEventListener('pagehide', () => {
    if (phase !== 'feed' && phase !== 'review') closeCamera();
  });
  pickerButton.addEventListener('click', () => { choosingFile = true; }, true);
  picker.addEventListener('change', () => { choosingFile = false; }, true);
  picker.addEventListener('cancel', () => { choosingFile = false; });
  shutter.hidden = false;
  const editorReady = import('./recorte.js?v=5').then(({ setupTrim }) => {
    editor = setupTrim({
      open() {
        if (managedEdit) return true;
        if (phase === 'ready' || phase === 'error') {
          ++session;
          clearPress();
          stopStream();
        } else if (phase !== 'editing') return false;
        setPhase('editing');
        return true;
      },
      cancel() {
        if (!managedEdit) return closeCamera();
        const done = managedEdit;
        managedEdit = null;
        editor.reset();
        done(null);
      },
      accept(blob) {
        if (managedEdit) {
          const done = managedEdit;
          managedEdit = null;
          editor.reset();
          done(blob);
        } else if (phase === 'editing') showTake([blob], blob.type);
      }
    });
    pickerButton.hidden = phase !== 'ready' && phase !== 'error';
    return editor;
  }).catch(error => { console.error('Error al abrir el editor', error); return null; });
  return {
    recordFromSwipe,
    async editExisting(clip, blob, done) {
      const instance = await editorReady;
      if (!instance || phase !== 'feed' || managedEdit) return false;
      managedEdit = done;
      const opened = instance.load(blob, { requiredFormat: clip.endsWith('.mp4') ? 'mp4' : 'webm', disableChange:true });
      if (!opened) managedEdit = null;
      return opened;
    }
  };
}
