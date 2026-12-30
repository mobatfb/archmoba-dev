// Transiciones cortas de navegación: el fotograma anterior evita fundidos a negro.
function watitaSlide() {
  let running = null;
  function cancel() {
    if (!running) return;
    const state = running;
    running = null;
    state.animations.forEach(animation => animation.cancel());
    state.still.hidden = true;
  }
  function start(video, still, direction, centered = false, fraction = 0) {
    cancel();
    if (!direction || still.hidden || !video.animate || matchMedia('(prefers-reduced-motion: reduce)').matches) {
      still.hidden = true;
      return;
    }
    const offset = direction === 'left' ? 100 : -100;
    const progress = Math.max(0, Math.min(.95, fraction));
    const transform = x => centered ? 'translate(' + x + '%, -50%)' : 'translateX(' + x + '%)';
    const options = {duration:180,easing:'cubic-bezier(.2,.75,.3,1)',fill:'forwards'};
    const animations = [];
    try {
      animations.push(video.animate([{transform:transform(offset * (1-progress))},{transform:transform(0)}],options));
      animations.push(still.animate([{transform:transform(-offset * progress)},{transform:transform(-offset)}],options));
      const state = running = {animations,still};
      animations[0].finished.then(() => { if (running === state) cancel(); }, () => {});
    } catch {
      animations.forEach(animation => animation.cancel());
      still.hidden = true;
    }
  }
  return {start,cancel,active:() => !!running};
}

// Precarga únicamente los primeros fotogramas; no reproduce ni registra vistas.
const watitaFirstFrames = (() => {
  const cache = new Map(), jobs = new Map(), queue = [];
  let active = 0;
  function snapshot(media) {
    if (media.readyState < 2 || !media.videoWidth) return null;
    const canvas = document.createElement('canvas'), scale = Math.min(1,720/Math.max(media.videoWidth,media.videoHeight));
    canvas.width = Math.max(1,Math.round(media.videoWidth*scale));
    canvas.height = Math.max(1,Math.round(media.videoHeight*scale));
    try { canvas.getContext('2d').drawImage(media,0,0,canvas.width,canvas.height); return canvas; } catch { return null; }
  }
  function pump() {
    while (active < 2 && queue.length) {
      const job = queue.shift();
      active++;
      const media = document.createElement('video');
      media.muted = true; media.playsInline = true; media.preload = 'auto';
      let done = false;
      const finish = frame => {
        if (done) return;
        done = true;
        clearTimeout(timer);
        media.onloadeddata = media.onseeked = media.onerror = null;
        media.removeAttribute('src'); media.load();
        jobs.delete(job.url); active--;
        if (frame) {
          cache.delete(job.url); cache.set(job.url,frame);
          while (cache.size > 10) cache.delete(cache.keys().next().value);
        }
        job.resolve(frame);
        pump();
      };
      job.cancel = () => finish(null);
      const timer = setTimeout(() => finish(null),7000);
      media.onloadeddata = () => {
        if (media.currentTime > .04) { try { media.currentTime = 0; } catch { finish(null); } }
        else finish(snapshot(media));
      };
      media.onseeked = () => finish(snapshot(media));
      media.onerror = () => finish(null);
      media.src = job.url; media.load();
    }
  }
  function get(url, priority=false) {
    if (!url) return Promise.resolve(null);
    if (cache.has(url)) return Promise.resolve(cache.get(url));
    if (jobs.has(url)) return jobs.get(url).promise;
    let resolve;
    const promise = new Promise(r => { resolve = r; });
    const job = {url,resolve,promise}; jobs.set(url,job);
    if (priority) queue.unshift(job); else queue.push(job);
    while (queue.length > 6) {
      const old = queue.pop(); jobs.delete(old.url); old.resolve(null);
    }
    pump();
    return promise;
  }
  function cancelPending() {
    while (queue.length) {
      const job = queue.pop();
      jobs.delete(job.url); job.resolve(null);
    }
    for (const job of [...jobs.values()]) job.cancel?.();
  }
  return {get,snapshot,cancelPending,clear() { cancelPending(); cache.clear(); }};
})();
function watitaDragPreview(host, anchor, centered=false) {
  let layer, oldPanel, newPanel, oldCanvas, newCanvas, target = '', frame = null, distance = 0, generation = 0, painted = null;
  function create() {
    layer = document.createElement('div'); layer.className = 'dragFrames'; layer.hidden = true;
    const make = () => {
      const panel = document.createElement('div'); panel.className = 'dragFramePanel';
      const canvas = document.createElement('canvas'); if (centered) canvas.className = 'widthPriority';
      panel.append(canvas); layer.append(panel); return [panel,canvas];
    };
    [oldPanel,oldCanvas] = make(); [newPanel,newCanvas] = make();
    anchor.after(layer);
  }
  function copy(source,dest) {
    dest.width=source.width; dest.height=source.height;
    dest.getContext('2d').drawImage(source,0,0);
  }
  function paint() {
    if (!frame || !layer || !distance) { if(layer) layer.hidden=true; return; }
    const width=host.clientWidth || 1, x=Math.max(-width,Math.min(width,distance));
    if (painted !== frame) { copy(frame,newCanvas); painted = frame; }
    oldPanel.style.transform='translateX('+x+'px)';
    newPanel.style.transform='translateX('+(x+(x<0?width:-width))+'px)';
    layer.hidden=false;
  }
  function show(media,url,dx) {
    if (!url) { reset(); return; }
    if (!layer) create();
    if (!target) {
      const source=watitaFirstFrames.snapshot(media);
      if (!source) return;
      copy(source,oldCanvas);
    }
    distance=dx;
    if (target!==url) {
      target=url; frame=null; layer.hidden=true;
      const seq=++generation;
      watitaFirstFrames.get(url,true).then(value => {
        if(seq!==generation) return;
        frame=value; paint();
      });
    }
    paint();
  }
  function reset() {
    ++generation; target=''; frame=null; distance=0;
    if(layer) layer.hidden=true;
  }
  return {show,reset,fraction:()=>layer && !layer.hidden ? Math.min(.95,Math.abs(distance)/(host.clientWidth||1)) : 0};
}
