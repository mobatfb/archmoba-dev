import { $ } from './pulsaciones.js';
import { csrf } from './canal.js?v=020a';

const scope = new URL('.',location.href).pathname;
const encode = text => new TextEncoder().encode(text);
const fields = ['#user','#pass','#remember','#login-button','#reload','#forget','#logout','#refrescar'];

// La clave de cifrado es local, no exportable. La opción es voluntaria y se puede borrar.
function vault(op, value) {
  return new Promise((resolve,reject) => {
    const open = indexedDB.open('amoc.cuenta.v1.' + scope,1);
    open.onupgradeneeded = () => open.result.createObjectStore('cuenta');
    open.onerror = open.onblocked = () => reject(new Error('Almacenamiento no disponible'));
    open.onsuccess = () => {
      const db = open.result;
      const tx = db.transaction('cuenta',op === 'get' ? 'readonly' : 'readwrite');
      const store = tx.objectStore('cuenta');
      const request = op === 'put' ? store.put(value,'actual') : store[op]('actual');
      tx.oncomplete = () => { db.close(); resolve(request.result); };
      tx.onabort = () => { db.close(); reject(new Error('No se pudo acceder a la cuenta local')); };
    };
  });
}
function binding(config) { return encode(config.app + '\n' + config.api + '\n' + scope); }
async function remember(config,username,password) {
  const key = await crypto.subtle.generateKey({name:'AES-GCM',length:256},false,['encrypt','decrypt']);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const data = await crypto.subtle.encrypt({name:'AES-GCM',iv,additionalData:binding(config)},key,encode(password));
  await vault('put',{key,iv,data,username});
}
async function retrieve(config,row) {
  if (!row) row = await vault('get');
  if (!row) return null;
  const password = await crypto.subtle.decrypt({name:'AES-GCM',iv:row.iv,additionalData:binding(config)},row.key,row.data);
  return {username:row.username,password:new TextDecoder().decode(password)};
}

async function account(op, data = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(),20000);
  try {
    const res = await fetch('cuenta.php',{
      method:'POST',redirect:'error',mode:'same-origin',cache:'no-store',signal:controller.signal,
      headers:{'Content-Type':'application/json','X-AM-CSRF':csrf},
      body:JSON.stringify({op,...data})
    });
    const result = await res.json();
    if (!res.ok || result.error) {
      const error = new Error(result.error || 'No se pudo consultar AM Link.');
      error.status = res.status;
      error.code = result.code;
      throw error;
    }
    return result;
  } finally { clearTimeout(timer); }
}

export function settings({connect,disconnect,probe,signIn,signedIn,notify}) {
  const user = $('#user'), pass = $('#pass'), auto = $('#remember'), url = $('#url');
  let config, busy = false, sessionLogin = null, heartbeatTimer, heartbeatAbort, generation = 0;
  function stopHeartbeat() {
    generation++;
    clearTimeout(heartbeatTimer);
    heartbeatAbort?.abort();
    heartbeatAbort = null;
  }
  function startHeartbeat() {
    stopHeartbeat();
    const epoch = generation;
    let failures = 0;
    async function tick() {
      if (epoch !== generation || !sessionLogin) return;
      if (document.hidden) { heartbeatTimer = setTimeout(tick,30000); return; }
      heartbeatAbort = new AbortController();
      try {
        await probe(heartbeatAbort.signal);
        if (epoch !== generation) return;
        if (failures) tell('Anfitrión conectado','ready');
        failures = 0;
        heartbeatTimer = setTimeout(tick,30000);
      } catch (error) {
        if (epoch !== generation || error.name === 'AbortError') return;
        failures++;
        if (failures < 3) {
          tell('Conexión interrumpida · Reintentando ' + failures + '/3','error');
          heartbeatTimer = setTimeout(tick,10000);
          return;
        }
        tell('Consultando actualización del enlace…');
        try {
          const info = await account('consultar',{...sessionLogin,app:config.app});
          if (epoch !== generation) return;
          await disconnect();
          if (!info.url) throw new Error('El anfitrión no está activo.');
          target(info.url);
          await connect(info,sessionLogin.password);
          await probe();
          if (epoch !== generation) return;
          failures = 0;
          tell('Anfitrión conectado','ready');
          heartbeatTimer = setTimeout(tick,30000);
          return;
        } catch (problem) {
          if (epoch !== generation) return;
          tell(problem.status === 401 || problem.status === 403
            ? 'La sesión venció. Inicia sesión nuevamente.'
            : problem.status && problem.status !== 502
              ? 'No se pudo consultar AM Link. Revisa la conexión.'
              : 'El anfitrión no está activo.','error');
          heartbeatTimer = setTimeout(tick,30000);
          failures = 2;
        }
      }
    }
    heartbeatTimer = setTimeout(tick,0);
  }
  const lockKey = 'amoc.login.bloqueo.' + scope;
  let localLock = {failures:0,until:0}, lockTimer;
  function readLock() {
    try {
      const saved = JSON.parse(localStorage.getItem(lockKey));
      if (saved && Number.isInteger(saved.failures) && Number.isFinite(saved.until))
        localLock = saved;
    } catch {}
    return localLock;
  }
  function writeLock(value) {
    localLock = value;
    try { localStorage.setItem(lockKey,JSON.stringify(value)); } catch {}
  }
  function remaining() {
    const state = readLock();
    if (state.until && state.until <= Date.now()) {
      writeLock({failures:0,until:0});
      return 0;
    }
    return Math.max(0,state.until-Date.now());
  }
  function updateLock() {
    clearTimeout(lockTimer);
    const ms = remaining();
    if (ms) {
      const secs = Math.ceil(ms/1000);
      $('#login-error').textContent = 'Acceso bloqueado. Intenta nuevamente en ' +
        Math.floor(secs/60) + ':' + String(secs%60).padStart(2,'0') + '.';
      $('#login-button').disabled = true;
      lockTimer = setTimeout(updateLock,Math.min(1000,ms));
    } else if (!busy) {
      $('#login-button').disabled = false;
      if ($('#login-error').textContent.startsWith('Acceso bloqueado.')) $('#login-error').textContent = '';
    }
  }
  window.addEventListener('storage',e => { if (e.key === lockKey || e.key === null) updateLock(); });
  const names = $('#names'), nameKey = 'amoc.nombres.' + scope;
  function showNames(visible) {
    $('#inicio').classList.toggle('labels',visible);
    names.setAttribute('aria-pressed',String(visible));
  }
  try { showNames(localStorage.getItem(nameKey) === '1'); } catch { showNames(false); }
  names.onclick = () => {
    const visible = !$('#inicio').classList.contains('labels');
    showNames(visible);
    try { localStorage.setItem(nameKey,visible ? '1' : '0'); } catch {}
  };

  function tell(text,style = '') {
    $('#message').textContent = text;
    notify(text,style);
  }
  function target(link) {
    url.value = link;
    url.hidden = !link;
    $('#copy').disabled = !link;
  }
  function lock(state) {
    busy = state;
    fields.forEach(id => { $(id).disabled = state; });
  }
  const errorBox = $('#login-error');
  async function run(job,login = false) {
    if (busy) return;
    lock(true);
    errorBox.textContent = '';
    if (login) $('#login-button').textContent = 'Conectando…';
    try { await job(); }
    catch (error) {
      if (error.status === 409) config = null;
      const message = error instanceof TypeError || error instanceof SyntaxError || error.name === 'AbortError'
        ? 'No se obtuvo conexión con el servidor.' : error.message;
      tell(message,'error');
      if (login || error.status === 403) {
        errorBox.textContent = message;
        signIn();
      }
    } finally {
      $('#login-button').textContent = 'Continuar';
      lock(false);
      updateLock();
    }
  }
  async function loadConfig() {
    if (!globalThis.crypto?.subtle) throw new Error('Abre la página con HTTPS en un navegador actualizado.');
    config = null;
    $('#server').textContent = 'Consultando configuración…';
    try {
      config = await account('config');
      $('#brand').textContent = config.app;
      $('#server').textContent = new URL(config.api).hostname + ' · v' + config.version;
    } catch (e) {
      $('#server').textContent = 'Configuración no disponible';
      throw e;
    }
  }
  async function query(login,save) {
    const {username,password} = login;
    if (!username || Array.from(username).length > 90 || !password.trim() || encode(password).length > 72) {
      throw new Error('Revisa el usuario y la contraseña de AM Link.');
    }
    stopHeartbeat();
    sessionLogin = null;
    pass.value = '';
    target('');
    tell('Consultando el enlace…');
    await disconnect();
    if (remaining()) {
      signIn();
      updateLock();
      return;
    }
    let info;
    try {
      info = await account('consultar',{username,password,app:config.app});
    } catch (error) {
      if (error.code === 'invalid_credentials') {
        const state = readLock();
        if (!remaining()) {
          state.failures = Math.min((state.failures || 0)+1,3);
          if (state.failures >= 3) state.until = Date.now()+5*60*1000;
          writeLock(state);
        }
        if (remaining()) {
          signIn();
          updateLock();
          return;
        }
      }
      throw error;
    }
    writeLock({failures:0,until:0});
    let warning = '';
    if (save) {
      try { await remember(config,username,password); }
      catch { auto.checked = false; warning = ' No se pudo guardar la cuenta en el navegador.'; }
    }
    if (info.url) {
      target(info.url);
      await connect(info,password);
      tell('Enlace obtenido · ' + username + warning,'ready');
    } else tell('Aún no hay enlace. Inicia el anfitrión y actualiza.' + warning);
    sessionLogin = {username,password};
    startHeartbeat();
    signedIn();
  }
  async function reload() {
    if (remaining()) { signIn(); updateLock(); return; }
    const row = await vault('get').catch(() => null);
    if (!row) {
      signIn();
      return;
    }
    user.value = row.username;
    auto.checked = true;
    await loadConfig();
    const saved = await retrieve(config,row).catch(() => null);
    if (!saved) throw new Error('No se pudo leer el acceso guardado. Ingresa la contraseña.');
    await query(saved,false);
  }
  function refresh() {
    return run(async () => {
      const saved = auto.checked && config ? await retrieve(config).catch(() => null) : null;
      if (!saved || saved.username !== user.value.trim()) {
        await disconnect();
        target('');
        signIn();
        return;
      }
      await query(saved,false);
    });
  }
  $('#login').onsubmit = e => {
    e.preventDefault();
    if (remaining()) { updateLock(); return; }
    run(async () => {
      if (!config) await loadConfig();
      await query({username:user.value.trim(),password:pass.value},auto.checked);
    },true);
  };
  $('#refrescar').onclick = refresh;
  $('#reload').onclick = () => run(async () => {
    await disconnect();
    target('');
    config = null;
    await reload();
  },true);
  auto.onchange = () => {
    if (auto.checked) return;
    run(async () => {
      try { await vault('delete'); }
      catch {
        auto.checked = true;
        errorBox.textContent = 'No se pudo borrar la cuenta local.';
      }
    });
  };
  $('#logout').onclick = $('#forget').onclick = () => run(async () => {
    stopHeartbeat();
    sessionLogin = null;
    const closing = disconnect();
    target('');
    user.value = pass.value = '';
    auto.checked = false;
    config = null;
    signIn();
    const removed = await vault('delete').then(() => true,() => false);
    await closing;
    await account('salir');
    if (!removed) throw new Error('Sesión cerrada. Comprueba los datos guardados en tu navegador.');
    tell('Cuenta olvidada');
  },true);
  $('#copy').onclick = async () => {
    try { await navigator.clipboard.writeText(url.value); $('#message').textContent = 'URL copiada.'; }
    catch { url.select(); $('#message').textContent = 'Copia el enlace seleccionado.'; }
  };
  document.addEventListener('visibilitychange',() => {
    if (!document.hidden && sessionLogin) {
      clearTimeout(heartbeatTimer);
      startHeartbeat();
    }
  });
  return {start:() => run(reload,true),refresh};
}
