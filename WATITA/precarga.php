<?php
header('Content-Type: text/javascript; charset=utf-8');
header('Cache-Control: no-cache');
?>
import { Input, StreamSource, ALL_FORMATS, EncodedPacketSink } from './js/mediabunny-1.27.0.js';

// Solo se atienden los archivos de video del reproductor de WATITA.
const base = self.registration.scope;
const memory = new Map();
const block = 128 * 1024;
const pathOK = name => /^(?:assets\/[\w-]+\.mp4|uploads\/[a-f0-9]{64}\.(?:mp4|webm))$/.test(name);
self.oninstall = event => event.waitUntil(self.skipWaiting());
self.onactivate = event => event.waitUntil(self.clients.claim());

async function part(item, index) {
  if (item.parts.has(index)) return item.parts.get(index);
  if (item.parts.size >= 24) throw Error('Límite de precarga');
  const first = index * block;
  const r = await fetch(item.url, {
    headers: {Range:'bytes=' + first + '-' + (first + block - 1)},
    signal:item.stop.signal, priority:'low', redirect:'error'
  });
  const range = /^bytes (\d+)-(\d+)\/(\d+)$/.exec(r.headers.get('Content-Range'));
  if (r.status !== 206 || !range || Number(range[1]) !== first ||
      Number(range[2]) >= first + block || (item.size && Number(range[3]) !== item.size)) {
    await r.body?.cancel();
    throw Error('Sin soporte de rangos');
  }
  const bytes = new Uint8Array(await r.arrayBuffer());
  item.size = Number(range[3]);
  if (bytes.length !== Math.min(block, item.size - first)) throw Error('Rango incompleto');
  item.parts.set(index, bytes);
  return bytes;
}
async function prepare(item) {
  await part(item,0);
  if (item.size <= block) return;
  const source = new StreamSource({
    getSize: () => item.size, prefetchProfile:'none', maxCacheSize:512*1024,
    async read(start,end) {
      if (end - start > block * 24) throw Error('Rango grande');
      const result = new Uint8Array(end-start);
      for (let p=start; p<end;) {
        const bytes = await part(item,Math.floor(p/block));
        const n = Math.min(end-p, bytes.length-p%block);
        if (n <= 0) throw Error('Rango inválido');
        result.set(bytes.subarray(p%block,p%block+n), p-start);
        p += n;
      }
      return result;
    }
  });
  const input = new Input({source, formats:ALL_FORMATS});
  try {
    for (const track of [await input.getPrimaryVideoTrack(),await input.getPrimaryAudioTrack()]) {
      if (!track) continue;
      const sink = new EncodedPacketSink(track);
      let packet = await sink.getFirstPacket();
      for (let i=0; packet && i<500 && packet.timestamp + packet.duration < 3; i++) {
        packet = await sink.getNextPacket(packet);
      }
    }
  } finally { input.dispose(); }
}

let queue = [], workers = [];
async function warm() {
  while (queue.length) {
    const url = queue.shift();
    if (memory.has(url)) continue;
    const item = {url, parts:new Map(), stop:new AbortController(), size:0};
    memory.set(url,item);
    try { await prepare(item); } catch { /* El reproductor siempre puede leer el original. */ }
  }
}
self.onmessage = event => {
  const data = event.data;
  if(data?.type==='watita-hide'&&Array.isArray(data.clips)){const urls=new Set(data.clips.filter(pathOK).map(path=>base+path));queue=queue.filter(url=>!urls.has(url));for(const url of urls){memory.get(url)?.stop.abort();memory.delete(url);}return;}
  if (data?.type !== 'watita-next' || !Array.isArray(data.next) || !pathOK(data.now)) return;
  queue = data.next.filter(pathOK).slice(0,10).map(path=>base+path);
  for (const [url,item] of memory) {
    if (url === base + data.now) { item.stop.abort(); continue; }
    if (!queue.includes(url)) { item.stop.abort(); memory.delete(url); }
  }
  workers = workers.filter(w=>!w.done);
  while (workers.length < 2) {
    const task = warm();
    task.finally(()=>{task.done=true;});
    workers.push(task);
  }
  event.waitUntil(Promise.all(workers));
};

// Entregar los bloques ya leídos y pedir solo los huecos al comenzar la reproducción.
function respond(request, item, start, end, partial) {
  const size = item.size, stop = new AbortController();
  let pos = start, reader, readerEnd = -1;
  const body = new ReadableStream({
    async pull(controller) {
      if (pos > end) { controller.close(); return; }
      if (!reader) {
        const i = Math.floor(pos/block), bytes = item.parts.get(i);
        if (bytes) {
          const chunk = bytes.subarray(pos%block, Math.min(block, end+1-i*block));
          controller.enqueue(chunk); pos += chunk.length;
          return;
        }
        let last = end;
        for (const k of item.parts.keys()) if (k > i) last = Math.min(last, k*block-1);
        const r = await fetch(item.url, {headers:{Range:'bytes='+pos+'-'+last},signal:stop.signal});
        if (r.status !== 206 || r.headers.get('Content-Range') !== 'bytes '+pos+'-'+last+'/'+size)
          throw Error('Rango no disponible');
        if (!r.body) throw Error('No se recibió el video');
        readerEnd = last;
        reader = r.body.getReader();
      }
      const {done,value} = await reader.read();
      if (done) {
        reader = null;
        if (pos !== readerEnd + 1) throw Error('Rango truncado');
        return this.pull(controller);
      }
      if (!value?.length || pos + value.length > readerEnd + 1) throw Error('Rango no válido');
      pos += value.length;
      controller.enqueue(value);
    },
    cancel() { stop.abort(); }
  });
  const headers = {'Content-Type':item.url.endsWith('.mp4')?'video/mp4':'video/webm',
    'Content-Length':String(end-start+1),'Accept-Ranges':'bytes','Cache-Control':'no-store'};
  if (partial) headers['Content-Range'] = 'bytes '+start+'-'+end+'/'+size;
  return new Response(body,{status:partial?206:200,headers});
}
self.onfetch = event => {
  const r = event.request, item = memory.get(r.url);
  if (!item?.parts.size || r.method !== 'GET' || r.destination !== 'video') return;
  const range = r.headers.get('Range');
  const match = /^bytes=(\d+)-(\d*)$/.exec(range);
  if (range && !match) return;
  const start = match ? Number(match[1]) : 0;
  const end = match?.[2] ? Math.min(item.size-1, Number(match[2])) : item.size-1;
  if (start > end || !item.parts.has(Math.floor(start/block))) return;
  if(r.url.startsWith(base+'uploads/')){
    event.respondWith((async()=>{try{const check=await fetch(r.url,{method:'HEAD',cache:'no-store'});if(check.ok)return respond(r,item,start,end,!!range);}catch{}item.stop.abort();memory.delete(r.url);return fetch(r,{cache:'no-store'});})());
  }else event.respondWith(respond(r,item,start,end,!!range));
};
