// Avisos opcionales del navegador. El calendario y los turnos los confirma PHP.
// El servicio no intercepta la página ni recibe mensajes de un proveedor externo.
const AvisosViaje = (() => {
  const soporte = window.isSecureContext && 'Notification' in window &&
    'serviceWorker' in navigator && 'ServiceWorkerRegistration' in window &&
    'showNotification' in ServiceWorkerRegistration.prototype;
  const scope = new URL('src/watita-avisos/', location.href).href;
  const clave = (cuenta) => 'watita-avisos:' + scope + ':' + cuenta;
  const tag = 'watita-toma';
  const memoria = new Map();
  let registro, actual = null;
  function leer(id) {
    try { return localStorage.getItem(id); } catch { return memoria.get(id); }
  }
  function guardar(id, valor) {
    memoria.set(id, valor);
    try { localStorage.setItem(id, valor); } catch { /* La preferencia dura esta pestaña. */ }
  }
  function activos(cuenta) {
    return soporte && Notification.permission === 'granted' && leer(clave(cuenta)) === '1';
  }
  async function preparar() {
    if (registro?.active) return registro;
    const r = await navigator.serviceWorker.register('src/avisos-sw.js', {scope});
    const worker = r.installing || r.waiting;
    if (!r.active && worker) {
      await new Promise((resolve, reject) => {
        const timer = setTimeout(reject, 7000);
        const comprobar = () => {
          if (worker.state !== 'activated' && worker.state !== 'redundant') return;
          clearTimeout(timer);
          worker.removeEventListener('statechange', comprobar);
          if (worker.state === 'activated') resolve();
          else reject();
        };
        worker.addEventListener('statechange', comprobar);
        comprobar();
      });
    }
    if (!r.active) throw new Error('Servicio de avisos sin activar');
    registro = r;
    return r;
  }
  async function cambiar(cuenta, social = false) {
    if (activos(cuenta)) {
      guardar(clave(cuenta), '0');
      if (social) retirarSocial();
      else actualizar('', '', 0);
      return 'Seguirás viendo los avisos dentro de WATITA.';
    }
    try {
      const permiso = Notification.permission === 'default'
        ? await Notification.requestPermission() : Notification.permission;
      if (permiso !== 'granted') return 'Sin permiso. Los avisos aparecerán dentro de WATITA.';
      await preparar();
      guardar(clave(cuenta), '1');
      return social ? 'Recibirás avisos de Me gusta y seguidores mientras WATITA esté abierta.'
        : 'Recibirás un aviso cuando te toque grabar.';
    } catch {
      return 'Este navegador solo mostrará avisos dentro de WATITA.';
    }
  }
  // Retirar los avisos anteriores al grabar, omitir, vencer, cerrar o cambiar de cuenta.
  async function actualizar(cuenta, id, segundos) {
    if (!soporte) return;
    const nuevo = id && activos(cuenta) ? id : '';
    if (actual === nuevo) return;
    actual = nuevo;
    const vence = Date.now() + segundos * 1000;
    try {
      const r = nuevo ? await preparar() : registro || await navigator.serviceWorker.getRegistration(scope);
      if (actual !== nuevo || !r?.active || r.scope !== scope) return;
      const lista = await r.getNotifications({tag});
      if (actual !== nuevo) return;
      for (const aviso of lista) if (aviso.data?.id !== nuevo) aviso.close();
      if (!nuevo || Date.now() >= vence || leer(clave(cuenta) + ':ultimo') === nuevo) return;
      await r.showNotification('WATITA · Es tu momento', {
        body: 'Toca para grabar 5 segundos antes de que termine el aviso.',
        icon: new URL('assets/watita.png', location.href).href,
        tag, data: {id: nuevo, vence}
      });
      guardar(clave(cuenta) + ':ultimo', nuevo);
      if (actual !== nuevo) {
        for (const aviso of await r.getNotifications({tag})) {
          if (aviso.data?.id === nuevo) aviso.close();
        }
      }
    } catch { /* Aunque falle el aviso del sistema, la invitación sigue en pantalla. */ }
  }
  const etiqueta = 'watita-actividad';
  let perfil = '';
  async function retirarSocial() {
    if (!soporte) return;
    try {
      const r = registro || await navigator.serviceWorker.getRegistration(scope);
      if (!r?.active || r.scope !== scope) return;
      for (const n of await r.getNotifications({tag: etiqueta})) {
        if (n.tag === etiqueta && (!perfil || n.data?.cuenta !== perfil ||
            !activos('actividad-' + perfil))) n.close();
      }
    } catch { /* La bandeja de la web sigue disponible. */ }
  }
  function seleccionar(cuenta) {
    if (perfil === cuenta) return;
    perfil = cuenta;
    retirarSocial();
  }
  function novedades(id, lista) {
    const key = clave('actividad-' + id) + ':ultimo';
    const ultimo = Number(leer(key) || 0);
    if (!lista.length || lista[0].id <= ultimo) return [];
    guardar(key, String(lista[0].id));
    return lista.filter(n => !n.leida && n.id > ultimo);
  }
  async function notificar(cuenta, id, body) {
    if (!activos('actividad-' + cuenta)) return;
    try {
      const r = await preparar();
      if (perfil !== cuenta || !activos('actividad-' + cuenta)) return;
      await r.showNotification('WATITA · Actividad', {
        body, icon: new URL('assets/watita.png', location.href).href,
        tag: etiqueta, renotify: true, data: {cuenta, id}
      });
      if (perfil !== cuenta) retirarSocial();
    } catch { /* El aviso se conserva en Actividad. */ }
  }
  return {soporte, activos, cambiar, actualizar, seleccionar, novedades, notificar};
})();
