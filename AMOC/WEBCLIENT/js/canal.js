// Contrato binario v1 de AMOC_Anfitrion. Todas las cifras multibyte van en orden de red.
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

const modes = {mouse:1, teclado:2, mando:3, remoto:4};
const faults = {
  400:'Versión incompatible', 401:'Sesión vencida · Recarga la página',
  403:'Cuenta o sesión no válida', 409:'Orden vencida', 410:'Sesión finalizada',
  429:'Demasiadas solicitudes', 502:'Anfitrión sin conexión'
};

async function post(ticket, route, body, mac, extra = {}, signal, keepalive = false) {
  const response = await fetch('canal.php?ruta=' + encodeURIComponent(route), {
    method:'POST', body, signal, keepalive, redirect:'error', mode:'same-origin', cache:'no-store',
    headers:{'Content-Type':'application/octet-stream','X-AM-CSRF':csrf,
             'X-AM-Ticket':ticket,'X-AM-Firma':hex(mac),...extra}
  });
  if (response.status !== (route === 'modo' ? 204 : 200)) {
    throw new Error(faults[response.status] || 'Revisa la conexión con el anfitrión');
  }
  return new Uint8Array(await response.arrayBuffer());
}

export class Link {
  static async pair(info, password, notify, release) {
    const seed = await crypto.subtle.importKey('raw', utf(password), 'PBKDF2', false, ['deriveBits']);
    const salt = utf('OmniControl/panel/v1\n' + info.app + '\n' + info.url);
    const root = await crypto.subtle.deriveBits({name:'PBKDF2',hash:'SHA-256',salt,iterations:600000},seed,256);
    return new Link(info.ticket, await keyOf(root), notify, release);
  }
  constructor(ticket, key, notify, release) {
    Object.assign(this, {ticket,key,notify,release,id:random(12),order:0,active:null});
  }
  async mode(code, order, signal, keep = false) {
    const name = hex(this.id) + '.' + order.toString(16);
    const body = Uint8Array.of(code);
    const mac = await sign(this.key, bytes(utf('POST /modo\n' + name + '\n'), body));
    return post(this.ticket, 'modo', body, mac, {'X-AM-Orden':name}, signal, keep);
  }
  close() {
    if (!this.active) return Promise.resolve();
    this.active.stop();
    this.active = null;
    return this.mode(0, ++this.order, undefined, true).catch(() => {});
  }
  open(panel) {
    if (!Object.hasOwn(modes,panel)) return this.close();
    this.active?.stop();
    this.active = new Channel(this, panel);
    const channel = this.active;
    channel.start().catch(e => channel.failureIfCurrent(e));
  }
  send(frame) { return this.active?.queue(frame) || false; }
}

class Channel {
  constructor(link, panel) {
    Object.assign(this, {link,panel,code:modes[panel],controller:new AbortController(),
      ready:false, backlog:[], pending:[], revision:0, sequence:0, request:0,
      confirmed:0, busy:0, next:0, poll:0, latency:0});
  }
  get signal() { return this.controller.signal; }
  stop() {
    this.ready = false;
    this.controller.abort();
    clearInterval(this.renew);
    clearInterval(this.clock);
    this.backlog.length = this.pending.length = 0;
    this.link.release();
  }
  failureIfCurrent(error) {
    if (this.signal.aborted) return;
    this.link.close();
    this.link.notify((error instanceof TypeError ? 'Error de red' : error.message) + ' · Reintentar','error');
  }
  async start() {
    const l = this.link, order = ++l.order;
    l.notify('Conectando…');
    await l.mode(this.code,order,this.signal);
    if (this.signal.aborted) return;
    if (this.panel !== 'remoto') {
      const base = this.panel === 'mouse' ? l.key :
        await keyOf(await proof(l.key,this.panel + '-v1',Uint8Array.of(this.code)));
      const hello = bytes(l.id,new Uint8Array(8),random(16));
      new DataView(hello.buffer).setBigUint64(12,BigInt(order));
      const auth = await proof(base,'inicio',hello);
      const reply = await post(l.ticket,this.panel + '/abrir',hello,auth,{},this.signal);
      if (reply.length !== 56) throw new Error('Apertura incompleta');
      const context = bytes(hello,reply.slice(0,24));
      await verify(base,'host',context,reply.subarray(24));
      this.key = await keyOf(await proof(base,'sesion',context));
      if (this.signal.aborted) return;
      this.clock = setInterval(() => this.pump(),16);
      this.pump();
    } else {
      l.notify('Modo remoto activo','ready');
    }
    this.renew = setInterval(() => {
      l.mode(this.code,++l.order,this.signal).catch(e => this.failureIfCurrent(e));
    },30000);
  }
  queue(frame) {
    if (!this.ready || this.signal.aborted) return false;
    const last = this.backlog.at(-1);
    if (frame[0] === 0x10 && last?.frame[0] === 0x10) {
      const prior = new DataView(last.frame.buffer);
      const current = new DataView(frame.buffer);
      for (const i of [1,3]) {
        current.setInt16(i,Math.min(2048,Math.max(-2048,prior.getInt16(i) + current.getInt16(i))));
      }
      this.backlog.pop();
    }
    if (this.backlog.length >= 24) {
      this.failureIfCurrent(new Error('Enlace saturado'));
      return false;
    }
    this.backlog.push({time:performance.now(),frame});
    this.pump();
    return true;
  }
  pump() {
    const now = performance.now();
    if (this.signal.aborted || this.busy >= 3 || now < this.next) return;
    if (this.pending.length && now - this.pending[0].sent > 2500) {
      this.failureIfCurrent(new Error('Sin confirmación del anfitrión'));
      return;
    }
    if ((!this.backlog.length || this.pending.length === 64) && now < this.poll) return;
    while (this.backlog.length && this.pending.length < 64) {
      const {time,frame} = this.backlog.shift();
      if (this.panel === 'mouse' && now - time > 250) continue;
      if (now - time > (this.panel === 'mando' ? 450 : 1500)) {
        this.failureIfCurrent(new Error('Enlace lento'));
        return;
      }
      this.pending.push({id:++this.sequence,frame,sent:now});
    }
    // Cada solicitud incluye lo pendiente. El anfitrión deduplica por secuencia.
    const first = this.pending[0]?.id || 0;
    const body = first ? bytes(...this.pending.map(a => a.frame)) : Uint8Array.of(0);
    const number = ++this.request;
    const batch = [number,this.revision,first].map(n => n.toString(16)).join('.');
    this.next = now + 16;
    this.poll = now + (this.ready ? 450 : 300);
    this.busy++;
    this.exchange(number,batch,body,now).catch(e => {
      if (number >= this.confirmed) this.failureIfCurrent(e);
    }).finally(() => { this.busy--; });
  }
  async exchange(number,batch,body,start) {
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
      this.backlog.length = this.pending.length = 0;
      this.ready = state === 241;
    }
    while (this.pending.length && this.pending[0].id <= applied) this.pending.shift();
    const elapsed = performance.now() - start;
    this.latency = this.latency ? this.latency * .75 + elapsed * .25 : elapsed;
    if (this.ready) this.link.notify('Conectado · ' + Math.round(this.latency) + ' ms','ready');
    else this.link.notify(state === 242 ? 'Pausa en el anfitrión' : 'Esperando al anfitrión');
  }
}
