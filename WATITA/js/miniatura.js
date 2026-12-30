// Extrae una miniatura vertical sin mostrar el reproductor en pantalla.
export function makeThumbnail(source, signal) {
  return new Promise((resolve, reject) => {
    const video = document.createElement('video');
    const url = source instanceof Blob ? URL.createObjectURL(source) : source;
    let stage = 'metadata', target = 0, done = false;
    const timer = setTimeout(() => finish(new Error('Tiempo agotado')), 15000);
    video.muted = true;
    video.playsInline = true;
    video.preload = 'auto';
    function finish(error, blob) {
      if (done) return;
      done = true;
      clearTimeout(timer);
      signal?.removeEventListener('abort', abort);
      video.onloadedmetadata = video.ondurationchange = video.onloadeddata = video.onseeked = video.onerror = null;
      video.removeAttribute('src');
      video.load();
      if (source instanceof Blob) URL.revokeObjectURL(url);
      if (error) reject(error);
      else resolve(blob);
    }
    function abort() { finish(new DOMException('Cancelado', 'AbortError')); }
    function seek(duration) {
      if (stage === 'seek' || stage === 'capture' || !Number.isFinite(duration) || duration <= 0) return;
      target = duration > 2 ? 2 : duration / 2;
      stage = 'seek';
      try { video.currentTime = target; }
      catch (error) { finish(error); }
    }
    function capture() {
      if (stage !== 'seek' || video.seeking || video.readyState < 2 || !video.videoWidth ||
          Math.abs(video.currentTime - target) > 0.25) return;
      stage = 'capture';
      try {
        const canvas = document.createElement('canvas');
        canvas.width = 270;
        canvas.height = 360;
        const scale = Math.max(canvas.width / video.videoWidth, canvas.height / video.videoHeight);
        const width = video.videoWidth * scale, height = video.videoHeight * scale;
        canvas.getContext('2d').drawImage(video, (270 - width) / 2, (360 - height) / 2, width, height);
        canvas.toBlob(blob => blob ? finish(null, blob) : finish(new Error('No se pudo generar la miniatura')), 'image/jpeg', .72);
      } catch (error) { finish(error); }
    }
    video.onerror = () => finish(new Error('No se pudo leer el video'));
    video.onloadedmetadata = () => {
      if (Number.isFinite(video.duration) && video.duration > 0) seek(video.duration);
      else {
        stage = 'probe';
        try { video.currentTime = 1e9; } catch (error) { finish(error); }
      }
    };
    video.ondurationchange = () => { if (stage === 'probe') seek(video.duration); };
    video.onseeked = () => {
      if (stage === 'probe') {
        const duration = Number.isFinite(video.duration) ? video.duration : video.currentTime;
        seek(duration);
      } else capture();
    };
    video.onloadeddata = capture;
    if (signal?.aborted) return abort();
    signal?.addEventListener('abort', abort, { once:true });
    video.src = url;
    video.load();
  });
}
