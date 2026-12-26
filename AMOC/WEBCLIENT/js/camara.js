export function cameraPanel(connect,disconnect) {
  const $ = id => document.getElementById('cam-' + id);
  const button = $('connect'), flip = $('switch'), info = $('info');
  const listen = $('listen'), mic = $('mic'), volume = $('level'), img = $('image');
  const initial = info.textContent;
  let session = null;
  function toggle(button,value) {
    button.setAttribute('aria-pressed',String(value));
    button.querySelector('small').textContent = value ? 'Activado' : 'Apagado';
  }
  function notice(message) {
    info.textContent = message;
  }
  function state(label,live = false) {
    $('state').textContent = label;
    $('state').classList.toggle('live',live);
  }
  function picture(s,bytes,caption) {
    if (s.url) URL.revokeObjectURL(s.url);
    s.url = null;
    img.hidden = $('caption').hidden = !bytes?.length;
    $('empty').hidden = !img.hidden;
    if (!img.hidden) {
      s.url = URL.createObjectURL(new Blob([bytes],{type:'image/jpeg'}));
      img.src = s.url;
      $('caption').textContent = caption;
    } else img.removeAttribute('src');
  }
  function mute(s) {
    s.capture?.disconnect();
    if (s.node) {
      s.node.port.onmessage = null;
      s.node.disconnect();
    }
    s.stream?.getTracks().forEach(t => t.stop());
    s.capture = s.node = s.stream = null;
    s.blocks = [];
    toggle(mic,false);
  }
  function quiet(s) {
    s.listening = false;
    s.gain?.disconnect();
    s.gain = null;
    s.next = 0;
    toggle(listen,false);
  }
  function stop(message = initial) {
    const s = session;
    session = null;
    if (s) {
      clearTimeout(s.timer);
      mute(s);
      quiet(s);
      s.context?.close().catch(() => {});
      picture(s);
      disconnect();
    }
    state('Vista previa');
    button.querySelector('b').textContent = 'Conectar';
    button.querySelector('small').textContent = 'Iniciar cámara';
    button.classList.remove('ending');
    flip.disabled = listen.disabled = mic.disabled = true;
    flip.querySelector('small').textContent = '—';
    $('detail').textContent = 'La imagen aparecerá aquí';
    notice(message);
  }
  button.onclick = () => {
    if (session) return stop();
    session = {index:0,count:0,blocks:[],next:0};
    state('Conectando');
    button.classList.add('ending');
    button.querySelector('b').textContent = 'Detener';
    button.querySelector('small').textContent = 'Desconectar';
    notice('Espera la autorización en la PC');
    if (!connect() && session) stop();
  };
  flip.onclick = () => {
    const s = session;
    if (!s || s.count < 2) return;
    s.index = (s.index + 1) % s.count;
    flip.querySelector('small').textContent = (s.index + 1) + '/' + s.count;
    picture(s);
    state('Cambiando');
    $('detail').textContent = 'Cambiando cámara…';
  };
  volume.oninput = () => {
    volume.previousElementSibling.textContent = volume.value + '%';
    if (session?.gain) session.gain.gain.value = volume.value / 100;
  };
  async function sound(s) {
    if (!s.context) s.context = new AudioContext();
    await s.context.resume();
    if (s !== session) throw new Error();
    return s.context;
  }
  listen.onclick = async () => {
    const s = session;
    if (!s || !s.audio) return;
    if (s.listening) return quiet(s);
    try {
      const ctx = await sound(s);
      if (session !== s || !s.audio || s.listening) return;
      s.gain = ctx.createGain();
      s.gain.connect(ctx.destination);
      s.listening = true;
      volume.oninput();
      toggle(listen,true);
    } catch { if (session === s) notice('No se pudo activar el sonido.'); }
  };
  mic.onclick = async () => {
    const s = session;
    if (!s || !s.audio || s.requesting) return;
    if (s.stream) return mute(s);
    s.requesting = true;
    mic.disabled = true;
    try {
      const ctx = await sound(s);
      if (!s.loaded) {
        await ctx.audioWorklet.addModule(new URL('./voz.js?v=010a',import.meta.url));
        s.loaded = true;
      }
      if (s !== session || !s.audio) return;
      const stream = await navigator.mediaDevices.getUserMedia({
        audio:{echoCancellation:true,noiseSuppression:true,channelCount:1},video:false
      });
      if (s !== session || !s.audio || document.hidden) {
        stream.getTracks().forEach(t => t.stop());
        return;
      }
      s.stream = stream;
      s.capture = ctx.createMediaStreamSource(stream);
      s.node = new AudioWorkletNode(ctx,'amoc-voz',{numberOfOutputs:0});
      s.node.port.onmessage = e => {
        if (session !== s || s.stream !== stream) return;
        s.blocks.push(new Uint8Array(e.data.buffer));
        if (s.blocks.length > 25) s.blocks.shift();
      };
      s.capture.connect(s.node);
      stream.getAudioTracks()[0].onended = () => { if (s.stream === stream) mute(s); };
      toggle(mic,true);
    } catch {
      if (session === s) {
        mute(s);
        notice('Revisa los permisos del micrófono y usa HTTPS.');
      }
    } finally {
      s.requesting = false;
      if (session === s) mic.disabled = !s.audio;
    }
  };
  function play(s,pcm) {
    if (!s.listening || !pcm.length) return;
    const ctx = s.context;
    const samples = new Int16Array(pcm.slice().buffer);
    const buffer = ctx.createBuffer(1,samples.length,16000);
    const out = buffer.getChannelData(0);
    for (let i=0; i<samples.length; ++i) out[i] = samples[i]/32768;
    if (s.next > ctx.currentTime + 1.4 || !s.gain) return;
    const source = ctx.createBufferSource();
    source.buffer = buffer;
    source.connect(s.gain);
    if (s.next < ctx.currentTime) s.next = ctx.currentTime + .18;
    source.start(s.next);
    s.next += buffer.duration;
  }
  async function poll(s) {
    if (session !== s) return;
    const index = s.index, started = performance.now();
    try {
      const body = new Uint8Array(2 + s.blocks.length*1280);
      body[0] = (s.listening ? 1 : 0) | (s.stream ? 2 : 0);
      body[1] = index;
      s.blocks.splice(0).forEach((chunk,i) => body.set(chunk,2+i*1280));
      const {meta,data} = await s.channel.cameraRequest(body);
      if (s !== session) return;
      if (meta.size > data.length || meta.size % 2) throw new Error('Audio incompleto');
      if (s.audio !== meta.audio || s.warning !== meta.warning) {
        s.audio = meta.audio;
        s.warning = meta.warning;
        if (!s.audio) { mute(s); quiet(s); }
        listen.disabled = !s.audio;
        mic.disabled = !s.audio || s.requesting;
        notice(meta.warning || (s.audio ? 'Audio disponible · Usa auriculares para evitar eco' : 'La PC autorizó solo la cámara'));
      }
      play(s,data.subarray(0,meta.size));
      if (index === s.index) {
        s.count = meta.count;
        s.index = meta.index;
        flip.disabled = s.count < 2;
        flip.querySelector('small').textContent = s.count ? (s.index+1) + '/' + s.count : '—';
        const jpeg = data.subarray(meta.size);
        picture(s,jpeg,meta.name || 'Cámara ' + (s.index+1));
        state(jpeg.length ? 'En vivo' : 'Sin imagen',!!jpeg.length);
        $('detail').textContent = meta.message || 'Esperando imagen…';
      }
      s.timer = setTimeout(() => poll(s),Math.max(0,105 - (performance.now()-started)));
    } catch (error) {
      if (s === session) stop(error.message || 'Se perdió la conexión');
    }
  }
  function status(channel,text,style) {
    const s = session;
    if (!s) return;
    if (style === 'error') return stop(text.replace(' · Reintentar',''));
    if (style !== 'ready') {
      if (s.channel) return stop(text);
      $('detail').textContent = text;
      return;
    }
    if (!s.channel && channel?.panel === 'camara') {
      s.channel = channel;
      notice('Buscando cámaras…');
      poll(s);
    }
  }
  return {stop,status};
}
