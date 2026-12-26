// Una respuesta puede contener varias imágenes o solo una si el hosting acumula la salida.
const MAX_JPEG = 524288;
const failures = {
  403:'Se perdió la autorización', 410:'Sesión finalizada', 503:'Windows no pudo capturar la pantalla'
};

async function readFrames(response, signal, decode) {
  const reader = response.body?.getReader ? response.body.getReader() : null;
  let buffer = new Uint8Array(0), count = 0;
  try {
    while (!signal.aborted) {
      const {done,value} = reader ? await reader.read() : {done:false,value:new Uint8Array(await response.arrayBuffer())};
      if (done) break;
      const next = new Uint8Array(buffer.length + value.length);
      next.set(buffer);
      next.set(value,buffer.length);
      buffer = next;
      let latest;
      while (buffer.length >= 4) {
        const size = new DataView(buffer.buffer,buffer.byteOffset).getUint32(0);
        if (size < 16 || (!count && size === 16) || size > MAX_JPEG || count >= 24) throw new Error('Imagen no válida');
        if (buffer.length < 4 + size) break;
        if (size > 16 || !latest) latest = {data:buffer.subarray(4,4+size),index:count};
        count++;
        buffer = buffer.subarray(4+size);
      }
      // Si el proxy agrupó imágenes, mostrar la última sin reproducir el retraso.
      if (latest && !signal.aborted) await decode(latest.data,latest.index);
      if (!reader) break;
    }
    if (!signal.aborted && (buffer.length || !count)) throw new Error('Imagen incompleta');
  } finally {
    if (reader) await reader.cancel().catch(() => {});
  }
}

export function video(channel, post, proof) {
  const abort = new AbortController(), signal = abort.signal;
  const display = channel.link.remote;
  let timer, stale, streaming = typeof ReadableStream !== 'undefined';
  let misses = 0;
  const stop = () => {
    clearTimeout(timer);
    clearTimeout(stale);
    abort.abort();
    channel.hasVideo = false;
    display.clear();
  };
  function expired() {
    if (signal.aborted) return;
    channel.link.release();
    channel.hasVideo = false;
    display.clear('Esperando imagen…');
  }
  async function receive() {
    const request = new Uint8Array(13), view = new DataView(request.buffer);
    view.setBigUint64(0, BigInt(++channel.numberVideo));
    view.setUint32(8, channel.revision);
    request[12] = Number(streaming);
    const start = performance.now();
    let first = true, delay = 0;
    async function decode(cipher, index) {
      const iv = new Uint8Array(12);
      iv.set(request.subarray(0,8));
      new DataView(iv.buffer).setUint32(8,index);
      const bytes = await crypto.subtle.decrypt({name:'AES-GCM',iv,additionalData:request},channel.videoKey,cipher);
      if (signal.aborted) return;
      if (first && (index > 1 || performance.now() - start > 1900)) streaming = false;
      first = false;
      if (bytes.byteLength) {
        const bitmap = await createImageBitmap(new Blob([bytes],{type:'image/jpeg'}));
        try {
          if (signal.aborted) return;
          display.draw(bitmap);
          channel.hasVideo = true;
        } finally {
          bitmap.close();
        }
      }
      misses = 0;
      clearTimeout(stale);
      stale = setTimeout(expired,3500);
    }
    try {
      const mac = await proof(channel.key,'pantalla',request);
      if (signal.aborted) return;
      await post(channel.link.ticket,'remoto/pantalla',request,mac,{},signal,false,
        response => readFrames(response,signal,decode));
      delay = Math.max(0,125 - (performance.now() - start));
    } catch (error) {
      if (signal.aborted) return;
      if ((error.status === 409 || error.status === 429) && ++misses <= 6) {
        delay = 250;
      } else if (failures[error.status] || error.name === 'OperationError' || ++misses > 2) {
        const message = failures[error.status] || 'No se pudo recibir la pantalla';
        channel.failureIfCurrent(new Error(message));
        return;
      } else {
        streaming = false;
        delay = 450;
      }
    }
    if (!signal.aborted) timer = setTimeout(receive,delay);
  }
  display.clear('Recibiendo pantalla…');
  receive();
  return stop;
}
