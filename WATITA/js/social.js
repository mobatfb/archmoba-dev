function setupWatitaSocial(initial, token, initialAccount, published = []) {
  let state = initial || {}, account = initialAccount?.id || '';
  let syncedClip = state.last || '';
  let seenTimer, lastSeen, refreshing, epoch = 0, sequence = 0, applied = 0;
  const callbacks = [], known = new Set(published);
  const notify = () => callbacks.forEach(fn => fn(state));

  function receive(next) {
    // El servidor solo enumera el catálogo disponible para esta sesión.
    // Conservar las bajas de esta pestaña permite limpiar también la precarga.
    const hidden = new Set(next.hidden || []);
    for (const clip of Object.keys(next.privateClips || {})) hidden.add(clip);
    if (next.publicClips) {
      const visible = new Set(next.publicClips);
      for (const clip of known) if (!visible.has(clip)) hidden.add(clip);
    }
    state = {...next, hidden:[...hidden]};
    notify();
  }

  async function request(action, data = {}, actor = account, keepalive = false) {
    const id = ++sequence, session = epoch, body = new FormData();
    for (const [key, value] of Object.entries({action, actor, ...data})) body.append(key, value);
    const response = await fetch('index.php', {
      method:'POST', credentials:'same-origin', headers:{'X-Watita-Token':token, 'Accept':'application/json'},
      body, keepalive
    });
    const result = await response.json().catch(() => null);
    if (!response.ok || !result?.ok) {
      const error = Error(result?.error || 'No se pudo completar la acción.');
      error.status = response.status;
      throw error;
    }
    if (session === epoch && actor === account) {
      if (result.state && id > applied) {
        applied = id;
        receive(result.state);
      }
      if (action === 'social_like' && Number.isSafeInteger(result.total)) {
        state.likes[data.clip] = result.total;
      }
    }
    return result;
  }
  function refresh() {
    if (refreshing) return refreshing;
    const task = request('social_snapshot', {revision:state.revision || ''})
      .finally(() => { if (refreshing === task) refreshing = null; });
    return refreshing = task;
  }
  function flush() {
    const item = lastSeen;
    lastSeen = null;
    if (!item || syncedClip === item.clip || state.hidden?.includes(item.clip)) return;
    syncedClip = item.clip;
    const session = epoch;
    request('social_seen', {clip:item.clip}, item.actor, true).catch(() => {
      if (session === epoch && syncedClip === item.clip) syncedClip = '';
    });
  }
  const sync = () => { if (!document.hidden && navigator.onLine !== false) refresh().catch(() => {}); };
  window.addEventListener('pagehide', flush);
  window.addEventListener('online', sync);
  document.addEventListener('visibilitychange', () => document.hidden ? flush() : sync());
  setInterval(sync, 20000);
  return {
    get state() { return state; },
    get account() { return account; },
    onChange(fn) { callbacks.push(fn); },
    request, refresh,
    published(clip) {
      known.add(clip);
      applied = sequence;
      state.revision = '';
      state.hidden = state.hidden.filter(id => id !== clip);
    },
    setAccount(id) {
      if (account !== id) {
        ++epoch;
        clearTimeout(seenTimer);
        lastSeen = refreshing = null;
        syncedClip = '';
        account = id || '';
        state = {...state, revision:'', following:[], followers:[], notifications:[], favorites:[],
          privateClips:{}, interests:{}, last:''};
        notify();
      }
      return refresh();
    },
    seen(clip) {
      if (!account || !clip) return;
      lastSeen = {clip, actor:account};
      clearTimeout(seenTimer);
      seenTimer = setTimeout(flush, 700);
    },
    randomBatch() {
      return Array.from(crypto.getRandomValues(new Uint8Array(16)), x => x.toString(16).padStart(2,'0')).join('');
    }
  };
}
