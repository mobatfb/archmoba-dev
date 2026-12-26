import { $ } from './pulsaciones.js';
import { csrf } from './canal.js?v=004r1';

const scope = new URL('.',location.href).pathname;
const encode = text => new TextEncoder().encode(text);
const fields = ['#user','#pass','#remember','#login-button','#reload','#forget','#refrescar'];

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
async function retrieve(config) {
  const row = await vault('get');
  if (!row) return null;
  const password = await crypto.subtle.decrypt({name:'AES-GCM',iv:row.iv,additionalData:binding(config)},row.key,row.data);
  return {username:row.username,password:new TextDecoder().decode(password)};
}

async function account(op, data = {}) {
  const res = await fetch('cuenta.php',{
    method:'POST',redirect:'error',mode:'same-origin',cache:'no-store',
    headers:{'Content-Type':'application/json','X-AM-CSRF':csrf},
    body:JSON.stringify({op,...data})
  });
  const result = await res.json();
  if (!res.ok || result.error) throw new Error(result.error || 'No se pudo consultar AM Link.');
  return result;
}

export function settings({connect,disconnect,configure,notify}) {
  const user = $('#user'), pass = $('#pass'), auto = $('#remember'), url = $('#url');
  let config, busy = false;
  const names = $('#names'), nameKey = 'amoc.nombres.' + scope;
  try { names.checked = localStorage.getItem(nameKey) === '1'; } catch {}
  $('#inicio').classList.toggle('labels',names.checked);
  names.onchange = () => {
    $('#inicio').classList.toggle('labels',names.checked);
    try { localStorage.setItem(nameKey, names.checked ? '1' : '0'); } catch {}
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
  async function run(job) {
    if (busy) return;
    lock(true);
    try { await job(); }
    catch (error) {
      tell(error instanceof TypeError || error instanceof SyntaxError ? 'No se obtuvo conexión con el servidor.' : error.message,'error');
    } finally { lock(false); }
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
    pass.value = '';
    target('');
    tell('Consultando el enlace…');
    await disconnect();
    const info = await account('consultar',{username,password,app:config.app});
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
  }
  async function reload() {
    await disconnect();
    target('');
    tell('Cargando AM Link…');
    await loadConfig();
    let saved;
    try { saved = await retrieve(config); }
    catch { tell('Ingresa tu cuenta. No se pudo leer el acceso guardado.'); return; }
    if (saved) {
      user.value = saved.username;
      auto.checked = true;
      await query(saved,false);
    } else tell('Conectar AM Link');
  }
  function refresh() {
    return run(async () => {
      if (!config) await loadConfig();
      const username = user.value.trim();
      let password = pass.value;
      if (!password && auto.checked) {
        const saved = await retrieve(config).catch(() => null);
        if (saved?.username === username) password = saved.password;
      }
      if (!username || !password) {
        configure();
        tell('Ingresa tu usuario y contraseña de AM Link.');
        return;
      }
      await query({username,password},auto.checked);
    });
  }
  $('#login').onsubmit = e => { e.preventDefault(); refresh(); };
  $('#refrescar').onclick = refresh;
  $('#reload').onclick = () => run(reload);
  auto.onchange = async () => {
    if (auto.checked) { $('#message').textContent = 'Consulta el enlace para guardar la cuenta en este navegador.'; return; }
    try { await vault('delete'); $('#message').textContent = 'Acceso automático desactivado.'; }
    catch { auto.checked = true; $('#message').textContent = 'No se pudo borrar la cuenta local.'; }
  };
  user.addEventListener('input',() => {
    if (url.value) { disconnect(); target(''); pass.value = ''; tell('Conectar AM Link'); }
  });
  $('#forget').onclick = () => run(async () => {
    const closing = disconnect();
    target('');
    user.value = pass.value = '';
    auto.checked = false;
    const removed = await vault('delete').then(() => true,() => false);
    await closing;
    await account('salir');
    if (!removed) throw new Error('Sesión cerrada. Comprueba los datos guardados en tu navegador.');
    tell('Cuenta olvidada');
  });
  $('#copy').onclick = async () => {
    try { await navigator.clipboard.writeText(url.value); $('#message').textContent = 'URL copiada.'; }
    catch { url.select(); $('#message').textContent = 'Copia el enlace seleccionado.'; }
  };
  return {start:() => run(reload),refresh};
}
