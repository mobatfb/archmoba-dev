// Contrato binario v1 de AMOC_Anfitrion. Todas las cifras multibyte van en orden de red.
import { video } from './pantalla.js?v=004s2';
export const csrf = document.querySelector('meta[name="am-csrf"]').content;
const utf = text => new TextEncoder().encode(text);
const bytes = (...arrays) => {
  const result = new Uint8Array(arrays.reduce((n,a) => n + a.length, 0));
  let offset = 0;
  for (const a of arrays) { result.set(a, offset); offset += a.length; }
  return result;
};
const hex = b => Array.from(b, v => v.toString(16).padStart(2,'0')).join('');
const random = n => crypto.getRandomValues(new Uint8Array(n));
const keyOf = raw => crypto.subtle.importKey('raw', raw, {name:'HMAC', hash:'SHA-256'}, false, ['sign','verify']);
const sign = async (key, data) => new Uint8Array(await crypto.subtle.sign('HMAC', key, data));
const domain = (role, data) => bytes(utf('OmniControl/http-pad/v1\0' + role + '\0'), data);
const proof = (key, role, data) => sign(key, domain(role, data));
async function verify(key, role, data, mac) {
  if (!(await crypto.subtle.verify('HMAC', key, mac, domain(role, data)))) {
    throw new Error('Firma del anfitrión no válida');
  }
}

const modes = {mouse:1, teclado:2, mando:3, remoto:4, archivos:5, camara:6, 'omni-ia':7};
const faults = {
  400:'Versión incompatible', 401:'Sesión vencida · Recarga la página',
  403:'Cuenta o sesión no válida', 409:'Orden vencida', 410:'Sesión finalizada',
  424:'Instala Pillow y cryptography en la PC', 429:'Demasiadas solicitudes', 502:'Anfitrión sin conexión'
};

const retryDelays = [750, 1800, 4000];
const transient = new Set([408, 410, 429, 502, 503, 504]);
function networkError(status, message) {
  return Object.assign(new Error(message || faults[status] || 'Revisa la conexión con el anfitrión'), {status});
}

async function post(ticket, route, body, mac, extra = {}, signal, keepalive = false, read = null) {
  // El límite también cubre la espera de un proceso PHP libre y la lectura del cuerpo.
  const mouse = route === 'mouse' || route === 'mouse/abrir' || (route === 'modo' && body[0] === modes.mouse);
  const remote = route.startsWith('remoto') || (route === 'modo' && body[0] === modes.remoto);
  const files = route.startsWith('archivos') || (route === 'modo' && body[0] === modes.archivos);
  const camera = route.startsWith('camara') || (route === 'modo' && body[0] === modes.camara);
  const ai = route.startsWith('omni-ia') || (route === 'modo' && body[0] === modes['omni-ia']);
  const deadline = mouse || remote || files || camera || ai || route === 'latido' ? new AbortController() : null;
  const cancel = () => deadline.abort();
  let timer;
  if (deadline) {
    if (signal?.aborted) cancel();
    else signal?.addEventListener('abort',cancel,{once:true});
    timer = setTimeout(cancel,ai ? 10500 : route === 'archivos/datos' ? 30000 : read ? 10500 : 7000);
  }
  try {
    const response = await fetch('canal.php?ruta=' + encodeURIComponent(route), {
      method:'POST', body, signal:deadline?.signal || signal, keepalive, redirect:'error', mode:'same-origin', cache:'no-store',
      headers:{'Content-Type':'application/octet-stream','X-AM-CSRF':csrf,
               'X-AM-Ticket':ticket,'X-AM-Firma':hex(mac),...extra}
    });
    if (ai && response.status === 403) throw networkError(403,'Revisa la cuenta y actualiza el anfitrión');
    if (ai && [400,404].includes(response.status)) throw networkError(400,'Actualiza el anfitrión y el cliente web');
    if (ai && response.status === 424) throw networkError(424,'Falta cryptography en la PC');
    if (camera && response.status === 424) throw networkError(424,'Instala cryptography en la PC');
    if (camera && [400,404].includes(response.status)) throw networkError(400,'Actualiza la web y el anfitrión');
    if (camera && response.status === 410) throw networkError(410,'Sesión de cámara finalizada');
    if (files && response.status === 424) throw networkError(424,'Instala cryptography en la PC');
    if (files && response.status === 400) throw networkError(400,'Actualiza el anfitrión para usar Archivos');
    if (response.status !== (route === 'modo' ? 204 : 200)) throw networkError(response.status);
    if (read) return await read(response);
    return new Uint8Array(await response.arrayBuffer());
  } catch (error) {
    if (deadline && !signal?.aborted && (deadline.signal.aborted || error instanceof TypeError)) {
      throw networkError(408,'El enlace no responde');
    }
    throw error;
  } finally {
    if (deadline) {
      clearTimeout(timer);
      signal?.removeEventListener('abort',cancel);
    }
  }
}

export class Link {
  static async pair(info, password, notify, release) {
    const seed = await crypto.subtle.importKey('raw', utf(password), 'PBKDF2', false, ['deriveBits']);
    const salt = utf('OmniControl/panel/v1\n' + info.app + '\n' + info.url);
    const root = await crypto.subtle.deriveBits({name:'PBKDF2',hash:'SHA-256',salt,iterations:600000},seed,256);
    const link = new Link(info.ticket, await keyOf(root), notify, release);
    link.cuentaIA = info.cuentaIA;
    return link;
  }
  constructor(ticket, key, notify, release) {
    Object.assign(this, {ticket,key,notify,release,id:random(12),order:0,active:null});
  }
  async heartbeat(signal) {
    const nonce = random(16);
    const mac = await proof(this.key,'latido',nonce);
    const response = await post(this.ticket,'latido',nonce,mac,{},signal);
    if (response.length !== 32) throw new Error('Respuesta incompleta');
    await verify(this.key,'latido-respuesta',nonce,response);
  }
  async mode(code, order, signal, keep = false) {
    const name = hex(this.id) + '.' + order.toString(16);
    const body = Uint8Array.of(code);
    const mac = await sign(this.key, bytes(utf('POST /modo\n' + name + '\n'), body));
    return post(this.ticket, 'modo', body, mac, {'X-AM-Orden':name}, signal, keep);
  }
  close() {
    this.resumeOnTouch = false;
    if (!this.active) return Promise.resolve();
    this.active.stop();
    this.active = null;
    return this.mode(0, ++this.order, undefined, true).catch(() => {});
  }
  open(panel, attempt = 0) {
    if (!Object.hasOwn(modes,panel)) return this.close();
    this.resumeOnTouch = false;
    this.active?.stop();
    this.active = new Channel(this, panel, attempt);
    const channel = this.active;
    channel.start().catch(e => channel.failureIfCurrent(e));
  }
  send(frame,ack) { return this.active?.queue(frame,ack) || false; }
}

class Channel {
  constructor(link, panel, attempt) {
    Object.assign(this, {link,panel,attempt,mouse:panel === 'mouse',lastAck:0,stableSince:0,
      code:modes[panel],controller:new AbortController(),
      remote:panel === 'remoto',numberVideo:0,hasVideo:false,
      ready:false, backlog:[], pending:[], revision:0, sequence:0, request:0,
      confirmed:0, busy:0, next:0, poll:0, latency:0});
  }
  get signal() { return this.controller.signal; }
  async fileRequest(query,signal) {
    if (this.panel !== 'archivos' || !this.ready || this.signal.aborted) throw new Error('Archivos sin conexión');
    return this.dataRequest(utf(JSON.stringify(query)),signal);
  }
  async chatRequest(query) {
    if (this.panel !== 'omni-ia' || !this.ready || this.signal.aborted) throw new Error('Chat desconectado');
    const {meta} = await this.dataRequest(utf(JSON.stringify(query)),this.signal);
    return meta;
  }
  async cameraRequest(plain) {
    if (this.panel !== 'camara' || !this.ready || this.signal.aborted) throw new Error('Cámara desconectada');
    return this.dataRequest(plain,this.signal);
  }
  async dataRequest(plain,signal) {
    const revision = this.revision, iv = new Uint8Array(12), seq = new DataView(iv.buffer);
    seq.setUint32(0,revision);
    seq.setBigUint64(4,BigInt(++this.fileNumber));
    if (plain.length > (['camara','omni-ia'].includes(this.panel) ? 32768 : 8192) - 28) throw new Error('Solicitud demasiado larga.');
    const body = bytes(iv,new Uint8Array(await crypto.subtle.encrypt(
      {name:'AES-GCM',iv,additionalData:utf(this.panel+'-v1')},this.fileOut,plain)));
    const mac = await proof(this.key,this.panel,body);
    const abort = () => { throw new DOMException('Solicitud cancelada','AbortError'); };
    const check = () => {
      if (signal.aborted || this.signal.aborted || !this.ready || this.revision !== revision) abort();
    };
    check();
    const reply = await post(this.link.ticket,this.panel+'/datos',body,mac,{},signal);
    const data = new Uint8Array(await crypto.subtle.decrypt(
      {name:'AES-GCM',iv,additionalData:mac},this.fileIn,reply));
    check();
    const n = new DataView(data.buffer).getUint32(0);
    if (n > data.length - 4) throw new Error('Respuesta incompleta.');
    const meta = JSON.parse(new TextDecoder().decode(data.subarray(4,4+n)));
    if (meta.error) throw new Error(meta.error);
    return {meta, data:data.subarray(4+n)};
  }
  restartVideo() {
    if (!this.remote || !this.ready || this.signal.aborted) return;
    if (this.stopVideo) {
      this.link.release();
      this.stopVideo();
    }
    // La autenticación, los lotes y el contador de vídeo siguen en la misma sesión.
    this.stopVideo = video(this,post,proof);
  }
  discard() {
    this.stopVideo?.();
    this.stopVideo = null;
    for (const item of [...this.pending,...this.backlog]) item.ack?.(false);
    this.backlog.length = this.pending.length = 0;
  }
  stop() {
    clearTimeout(this.retryTimer);
    if (this.signal.aborted) return;
    this.ready = false;
    this.controller.abort();
    clearInterval(this.renew);
    clearInterval(this.clock);
    this.discard();
    this.link.release();
  }
  failureIfCurrent(error) {
    const link = this.link;
    if (this.signal.aborted || link.active !== this) return;
    if (this.mouse && !document.hidden && transient.has(error.status)) {
      // Antes de los 12 s de caducidad, un 410 puede ser un cierre manual.
      // Pedir un contacto nuevo para evitar reabrir la sesión tras un cierre manual.
      if (error.status === 410 && (!this.lastAck || performance.now() - this.lastAck < 12000)) {
        link.close();
        link.resumeOnTouch = true;
        link.notify('Sesión cerrada · Toca el panel para reconectar','error');
        return;
      }
      if (this.attempt < retryDelays.length) {
        this.stop();
        const delay = Math.max(retryDelays[this.attempt],error.status === 429 ? 3000 : 0);
        link.notify('Reconectando mouse…');
        this.retryTimer = setTimeout(() => {
          if (link.active === this && !document.hidden) link.open('mouse',this.attempt + 1);
        },delay);
        return;
      }
    }
    this.link.close();
    this.link.notify((error instanceof TypeError ? 'Error de red' : error.message) + ' · Reintentar','error');
  }
  async start() {
    const l = this.link, order = ++l.order;
    l.notify(this.attempt ? 'Reconectando mouse…' : 'Conectando…');
    await l.mode(this.code,order,this.signal);
    if (this.signal.aborted) return;
    if (this.panel === 'omni-ia' && !l.cuentaIA) throw new Error('Vuelve a iniciar sesión con AM Link');
    const base = this.panel === 'omni-ia' ?
      await keyOf(await proof(l.key,'omni-ia-v2',bytes(Uint8Array.of(this.code),utf(l.cuentaIA)))) :
      this.panel === 'mouse' ? l.key :
      await keyOf(await proof(l.key,this.panel + '-v1',Uint8Array.of(this.code)));
    const hello = bytes(l.id,new Uint8Array(8),random(16));
    new DataView(hello.buffer).setBigUint64(12,BigInt(order));
    const auth = await proof(base,'inicio',hello);
    const reply = await post(l.ticket,this.panel + '/abrir',hello,auth,{},this.signal);
    if (reply.length !== 56) throw new Error('Apertura incompleta');
    const context = bytes(hello,reply.slice(0,24));
    await verify(base,'host',context,reply.subarray(24));
    this.key = await keyOf(await proof(base,'sesion',context));
    if (['archivos','camara','omni-ia'].includes(this.panel)) {
      this.fileNumber = 0;
      const derive = async (role,op) => crypto.subtle.importKey('raw',
        await proof(this.key,role,Uint8Array.of(this.code)), 'AES-GCM', false, [op]);
      this.fileOut = await derive(this.panel+'-in','encrypt');
      this.fileIn = await derive(this.panel+'-out','decrypt');
    }
    if (this.remote) {
      if (typeof createImageBitmap === 'undefined') throw new Error('Actualiza el navegador para ver la pantalla');
      const derive = async (role,op) => crypto.subtle.importKey('raw',
        await proof(this.key,role,Uint8Array.of(this.code)), 'AES-GCM', false, [op]);
      this.videoKey = await derive('video-v1','decrypt');
      this.inputKey = await derive('entrada-v1','encrypt');
    }
    if (this.signal.aborted) return;
    this.clock = setInterval(() => this.pump(),['archivos','camara','omni-ia'].includes(this.panel) ? 250 : 16);
    this.pump();
    this.renew = setInterval(() => {
      l.mode(this.code,++l.order,this.signal).catch(e => this.failureIfCurrent(e));
    },30000);
  }
  queue(frame,ack) {
    if (!this.ready || this.signal.aborted || (this.remote && !this.hasVideo)) return false;
    const last = this.backlog.at(-1);
    if (frame[0] === 0x1b && last?.frame[0] === 0x1b && last.frame[5] === 0) {
      this.backlog.pop();
    }
    if (frame[0] === 0x10 && last?.frame[0] === 0x10) {
      const prior = new DataView(last.frame.buffer);
      const current = new DataView(frame.buffer);
      for (const i of [1,3]) {
        current.setInt16(i,Math.min(2048,Math.max(-2048,prior.getInt16(i) + current.getInt16(i))));
      }
      this.backlog.pop();
    }
    if (this.backlog.length >= 24) {
      this.failureIfCurrent(networkError(408,'Enlace saturado'));
      return false;
    }
    this.backlog.push({time:performance.now(),frame,ack});
    this.pump();
    return true;
  }
  pump() {
    const now = performance.now();
    if (this.signal.aborted || this.busy >= (this.mouse ? 2 : 3) || now < this.next) return;
    if (this.pending.length && now - this.pending[0].sent > (this.mouse || this.remote ? 6000 : 2500)) {
      this.failureIfCurrent(networkError(408,'Sin confirmación del anfitrión'));
      return;
    }
    // Con un lote en vuelo no hace falta otro sondeo sin entradas nuevas.
    if ((!this.backlog.length || this.pending.length === 64) &&
        (now < this.poll || ((this.mouse || this.remote) && this.busy))) return;
    while (this.backlog.length && this.pending.length < 64) {
      const {time,frame,ack} = this.backlog[0];
      // No descartar un clic tras 250 ms ni ejecutarlo tarde después de un corte.
      if (now - time > (this.panel === 'mando' ? 450 : 1500)) {
        this.failureIfCurrent(networkError(408,'Enlace lento'));
        return;
      }
      this.backlog.shift();
      this.pending.push({id:++this.sequence,frame,ack,sent:now});
    }
    // Cada solicitud incluye lo pendiente. El anfitrión deduplica por secuencia.
    const first = this.pending[0]?.id || 0;
    const body = first ? bytes(...this.pending.map(a => a.frame)) : Uint8Array.of(0);
    const number = ++this.request;
    const batch = [number,this.revision,first].map(n => n.toString(16)).join('.');
    // Espaciar los lotes según la latencia media. queue() agrupa el movimiento
    // entre envíos sin mezclarlo con los clics o el desplazamiento de la rueda.
    const interval = this.remote ? Math.max(40,Math.min(220,Math.round(this.latency / 3))) : this.mouse ? Math.max(40,Math.min(400,Math.round(this.latency / 2))) : 16;
    this.next = now + interval;
    this.poll = now + (this.panel === 'archivos' || (['camara','omni-ia'].includes(this.panel) && this.ready) ? 2000 : this.ready ? (this.mouse ? 1200 : 450) : 300);
    this.busy++;
    this.exchange(number,batch,body,now).catch(e => {
      if (number >= this.confirmed) this.failureIfCurrent(e);
    }).finally(() => { this.busy--; });
  }
  async exchange(number,batch,body,start) {
    if (this.remote) {
      const iv = new Uint8Array(12);
      new DataView(iv.buffer).setBigUint64(4,BigInt(number));
      body = new Uint8Array(await crypto.subtle.encrypt({name:'AES-GCM',iv,additionalData:utf(batch)},this.inputKey,body));
    }
    const mac = await proof(this.key,'lote',bytes(utf(batch + '\0'),body));
    const reply = await post(this.link.ticket,this.panel,body,mac,{'X-AM-Lote':batch},this.signal);
    if (reply.length !== 45) throw new Error('Acuse incompleto');
    await verify(this.key,'acuse',bytes(mac,reply.subarray(0,13)),reply.subarray(13));
    const view = new DataView(reply.buffer);
    const state = reply[0], revision = view.getUint32(1), applied = Number(view.getBigUint64(5));
    if (this.signal.aborted || number <= this.confirmed || revision < this.revision) return;
    this.confirmed = number;
    if (state === 244) throw new Error('Windows bloqueó la entrada');
    if (![240,241,242].includes(state)) throw new Error('Estado no válido');
    if (state !== this.state || revision !== this.revision) {
      this.ready = false;
      this.link.release();
      this.state = state;
      this.revision = revision;
      this.sequence = applied;
      this.discard();
      this.ready = state === 241;
      this.restartVideo();
    }
    while (this.pending.length && this.pending[0].id <= applied) this.pending.shift().ack?.(true);
    const now = performance.now();
    this.lastAck = now;
    if (!this.stableSince) this.stableSince = now;
    if (now - this.stableSince >= 12000) this.attempt = 0;
    const elapsed = now - start;
    this.latency = this.latency ? this.latency * .75 + elapsed * .25 : elapsed;
    if (this.ready) this.link.notify('Conectado · ' + Math.round(this.latency) + ' ms','ready');
    else this.link.notify(state === 242 ? 'Pausa en el anfitrión' : 'Esperando al anfitrión');
  }
}
