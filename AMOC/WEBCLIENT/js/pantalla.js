// Una respuesta puede contener varias imágenes o solo una si el hosting acumula la salida.
import { smartDecoder, FPS, BURST, MAX_PACKET } from './smart.js?v=004s1';
const TAG = 16;
const failures = {
  400:'Actualiza el anfitrión y el cliente web', 403:'Se perdió la autorización', 410:'Sesión finalizada', 503:'Windows no pudo capturar la pantalla'
};

async function readFrames(response, signal, decode, smart) {
  const maxSize = smart ? MAX_PACKET + TAG : 524288;
  const limit = smart ? BURST : 24;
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
        const minimum = smart ? TAG + 32 : TAG + (count ? 0 : 1);
        if (size < minimum || size > maxSize || count >= limit) throw new Error('Imagen no válida');
        if (buffer.length < 4 + size) break;
        const data = buffer.subarray(4,4+size);
        buffer = buffer.subarray(4+size);
        const more = buffer.length >= 4 &&
          buffer.length >= 4 + new DataView(buffer.buffer,buffer.byteOffset).getUint32(0);
        if (signal.aborted) return;
        if (smart) {
          // Conservar la base FS30 aunque haya varias imágenes en la misma lectura.
          await decode(data,count,!more);
        } else if (size > TAG || !latest) {
          // En JPEG una etiqueta sin contenido indica que la imagen se repite.
          latest = {data,index:count};
        }
        count++;
      }
      if (latest && !signal.aborted) await decode(latest.data,latest.index,true);
      if (!reader) break;
    }
    if (!signal.aborted && (buffer.length || !count)) throw new Error('Imagen incompleta');
  } finally {
    if (reader) await reader.cancel().catch(() => {});
  }
}

export function video(channel, post, proof) {
  const abort = new AbortController(), signal = abort.signal;
  const display = channel.link.remote, smart = display.smart();
  const decoder = smart ? smartDecoder() : null;
  let timer, stale, streaming = typeof ReadableStream !== 'undefined';
  let misses = 0;
  const stop = () => {
    clearTimeout(timer);
    clearTimeout(stale);
    abort.abort();
    decoder?.reset();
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
    const request = new Uint8Array(smart ? 17 : 13), view = new DataView(request.buffer);
    view.setBigUint64(0, BigInt(++channel.numberVideo));
    view.setUint32(8, channel.revision);
    request[12] = Number(streaming);
    if (smart) view.setUint32(13,decoder.baseId);
    const start = performance.now();
    let first = true, delay = 0;
    async function decode(cipher, index, present) {
      const iv = new Uint8Array(12);
      iv.set(request.subarray(0,8));
      new DataView(iv.buffer).setUint32(8,index);
      const bytes = await crypto.subtle.decrypt({name:'AES-GCM',iv,additionalData:request},channel.videoKey,cipher);
      if (signal.aborted) return;
      if (smart) {
        const image = await decoder.decode(bytes,present,signal);
        if (signal.aborted || !image) return;
        display.draw(image);
      } else if (bytes.byteLength) {
        const bitmap = await createImageBitmap(new Blob([bytes],{type:'image/jpeg'}));
        try {
          if (signal.aborted) return;
          display.draw(bitmap);
        } finally {
          bitmap.close();
        }
      }
      // Un par de imágenes agrupadas por la red no implica que PHP retenga
      // toda la ráfaga. Cambiar a una por petición solo ante retención larga.
      if (first && (index >= (smart ? FPS : 8) || performance.now() - start > 1900)) streaming = false;
      first = false;
      channel.hasVideo = true;
      misses = 0;
      clearTimeout(stale);
      stale = setTimeout(expired,3500);
    }
    try {
      const mac = await proof(channel.key,'pantalla',request);
      if (signal.aborted) return;
      await post(channel.link.ticket,'remoto/pantalla',request,mac,{},signal,false,
        response => readFrames(response,signal,decode,smart));
      delay = Math.max(0,Math.ceil(1000 / (smart ? FPS : 8) - (performance.now() - start)));
    } catch (error) {
      if (signal.aborted) return;
      if ((error.status === 409 || error.status === 429) && ++misses <= 6) {
        delay = 250;
      } else if (failures[error.status] || error.name === 'OperationError' || ++misses > 2) {
        const message = failures[error.status] || 'No se pudo recibir la pantalla';
        channel.failureIfCurrent(new Error(message));
        return;
      } else {
        decoder?.reset();
        streaming = false;
        delay = 450;
      }
    }
    if (!signal.aborted) timer = setTimeout(receive,delay);
  }
  display.clear(smart ? 'Recibiendo FSS…' : 'Recibiendo pantalla…');
  receive();
  return stop;
}
