(() => {
  const root = document.getElementById('watita-viaje');
  const page = root.querySelector('#wt-page'),
    logo = root.querySelector('#wt-emblem');
  const announce = (msg) => {
    root.querySelector('#wt-announce').textContent = msg;
  };
  const status = root.querySelector('#wt-status');
  const $ = (sel) => page.querySelector(sel);
  // Recursos incluidos en el ZIP.
  const i = (x, size = 19) => {
    const dibujo = iconosWatita[x];
    if (!dibujo) throw new Error('Falta el ícono ' + x);
    return `<svg xmlns="http://www.w3.org/2000/svg" class="lucide lucide-${x}" width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${dibujo}</svg>`;
  };
  const btn = (act, label, css = 'soft', access = '') =>
    '<button class="cursor-interaction ' +
    css +
    '" type="button" data-do="' +
    act +
    '"' +
    (access ? ' aria-label="' + access + '"' : '') +
    '>' +
    label +
    '</button>';
  const cc = (variant, mode = 'mix', s = 3, txt = '') =>
    '<canvas class="scene" data-mode="' +
    mode +
    '" data-v="' +
    variant +
    '" data-sec="' +
    s +
    '" ' +
    (txt ? 'role="img" aria-label="' + txt + '"' : 'aria-hidden="true"') +
    '></canvas>';
  const logoImg = (cls) => '<img data-emblem class="' + cls + '" alt="WATITA">';
  let samples = [], sampleCreators = {}, creators = {}, community = [], followers = 0;
  const titles = [
    'El callejón que volaba',
    'Globos sobre el agua',
    'Próxima parada, Saturno',
    'Un vagón en el cielo',
  ];
  const two = (n) => String(Math.floor(n)).padStart(2, '0');
  const clock = (t) => two((t / 3600) % 24) + ':' + two((t / 60) % 60);
  const short = (t) => two(t / 60) + ':' + two(t % 60);
  let cuentas = {}, cuenta = '', correo = '';
  let state = { name: '', rev: 0, trips: [], likes: [], shared: [], clips: {} };
  let base = 0, sync = performance.now(), wallSync = Date.now(), busy = false, failed = false;
  const now = () => base + (performance.now() - sync) / 1000;
  function notice(msg) {
    status.textContent = msg;
    status.hidden = !msg;
  }
  function problema(msg) {
    failed = true;
    AvisosViaje.actualizar('', '', 0);
    stop();
    Camara.parar();
    page.innerHTML = '<div class="loading"><h1 class="title">No se pudo continuar</h1>' +
      '<p class="note" id="wt-error"></p>' + btn('reload', 'Volver a cargar', 'cta wide') + '</div>';
    $('#wt-error').textContent = msg;
    announce(msg);
  }
  async function api(accion, datos = {}) {
    if (busy || failed) return false;
    busy = true;
    const body = new FormData();
    body.set('accion', accion);
    body.set('rev', String(state.rev));
    body.set('cuenta', cuenta);
    Object.entries(datos).forEach(([clave, valor]) => body.set(clave, valor));
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 45000);
    const espera = setTimeout(() => notice(['leer', 'elegir'].includes(accion) ? 'Abriendo tu viaje…' : accion === 'salir' ? 'Cerrando sesión…' : 'Guardando en el hosting…'), 360);
    page.setAttribute('aria-busy', 'true');
    try {
      const res = await fetch('api.php', {method: 'POST', body, cache: 'no-store',
        credentials: 'same-origin', headers: { 'X-Watita': 'demo-php' }, signal: controller.signal});
      const payload = await res.json();
      if (!res.ok || !payload.estado) {
        problema(payload.error || 'No se pudo guardar el cambio. Vuelve a cargar la página.');
        return false;
      }
      state = payload.estado;
      if (payload.muestras && payload.creadores) {
        samples = Object.entries(payload.muestras).map(([key, p]) => ({key, ...p}));
        sampleCreators = payload.creadores;
      }
      if (payload.comunidad) {
        community = Object.entries(payload.comunidad.posts).map(([key, p]) =>
          ({key, ...p, title: titles[p.v]}));
        creators = {...payload.comunidad.autores, ...sampleCreators};
        followers = payload.comunidad.seguidores;
      } else if (!payload.cuenta) {
        creators = sampleCreators = {};
        samples = [];
        community = [];
        followers = 0;
      }
      const previous = cuenta;
      cuenta = payload.cuenta || '';
      if (cuenta !== previous) resetInbox();
      updateInbox(payload.bandeja);
      correo = payload.correo || '';
      cuentas = payload.cuentas || {};
      base = payload.ahora;
      sync = performance.now();
      wallSync = Date.now();
      refreshNotice();
      return true;
    } catch {
      problema('No se confirmó el guardado. Revisa tu conexión y vuelve a abrir la prueba.');
      return false;
    } finally {
      busy = false;
      clearTimeout(timeout);
      clearTimeout(espera);
      notice('');
      page.removeAttribute('aria-busy');
    }
  }
  const trip = () => state.trips[state.trips.length - 1];
  const active = () => trip() && !trip().closed;
  const available = (t) =>
    t &&
    !t.closed &&
    t.turn < t.times.length &&
    now() >= t.times[t.turn] &&
    now() < t.times[t.turn] + 180 &&
    now() < t.end;
  // El primer aviso se presenta al pulsar Iniciar. Los siguientes pueden
  // mostrarse también en el sistema, una sola vez por viaje y turno.
  const noticeId = (t) => [cuenta, state.start, state.trips.length, t.turn, t.times[t.turn]].join(':');
  function refreshNotice() {
    const t = trip();
    if (!available(t) || t.turn === 0) return AvisosViaje.actualizar(cuenta, '', 0);
    const until = Math.min(t.end, t.times[t.turn] + 180);
    AvisosViaje.actualizar(cuenta, noticeId(t), until - now());
  }
  function notificationControls() {
    if (!AvisosViaje.soporte) return '';
    const enabled = AvisosViaje.activos(cuenta);
    return '<div id="wt-notifications">' +
      btn('toggle-notices', i(enabled ? 'check' : 'bell-ring', 17) +
        (enabled ? 'Desactivar notificaciones' : 'Activar notificaciones del navegador'),
        'soft wide') + '<p class="small muted center" role="status"></p></div>';
  }
  async function configureNotifications(button) {
    const box = $('#wt-notifications');
    if (!box || view !== 'plan') return;
    button.disabled = true;
    const message = await AvisosViaje.cambiar(cuenta);
    if (!box.isConnected) return;
    box.outerHTML = notificationControls();
    $('#wt-notifications p').textContent = message;
  }
  // Durante el viaje se reserva la última toma hasta que llegue la siguiente.
  const mixKeys = (t) =>
    t ? Array.from({ length: Math.max(0, t.count - (t.closed ? 0 : 1)) }, (_, i) => 'm' + (t.first + i)) : [];
  const post = (k) =>
    community.find((p) => p.key === k) ||
    samples.find((p) => p.key === k) || {
      key: k,
      owner: state.name,
      v: Number(k.slice(1)) % 4,
      title: titles[Number(k.slice(1)) % 4],
    };
  const own = (k) => k.startsWith('m');
  const feed = () => [...community, ...samples].map(p => p.key);
  // Si el hosting retira un video, su enlace no debe abrir una mezcla inexistente.
  const favorites = () => {
    const available = new Set(feed());
    return state.likes.filter(key => own(key) || available.has(key)).reverse();
  };
  const creatorId = p => p.author || p.owner;
  const handle = id => creators[id]?.alias || id;
  const hasRecording = p => Boolean(p.camara || state.clips[p.key]);
  const thumb = key => {
    const p = post(key);
    return p.media ? '<img class="scene" src="assets/' + p.media + '.webp" alt="">' : cc(p.v);
  };
  const avatar = (key, cls = '') => {
    const id = key && !own(key) ? creatorId(post(key)) : '';
    const frame = id ? creators[id]?.cover : state.shared[state.shared.length - 1];
    const art = frame && id !== 'watita' ? thumb(frame) : logoImg('');
    return '<span class="avatar ' + cls + '">' + art + '</span>';
  };
  const demoTime = () =>
    '<span class="clock time">Demo · <span data-clock>' + clock(now()) + '</span></span>';
  const social = ['all', 'profile', 'favorites', 'activity'];
  let view = state.name ? 'profile' : 'login',
    duration = 3,
    pageN = 0,
    current = '',
    collection = [],
    origin = 'profile',
    question = false,
    savedPrivately = false,
    earlyFrom = 'wait',
    story = false,
    warning = '',
    position = 3,
    playing = false;
  let cameraStart = 0,
    frame = 0,
    mediaId = 0,
    clockId = 0,
    lastFrame = -1,
    modeBefore = '',
    turnSeen = -1;
  const prefersLess = () => window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  const stop = () => {
    cancelAnimationFrame(frame);
    frame = 0;
    mediaId++;
    playing = false;
    $('.movie video')?.pause();
  };
  function mount(html, caption) {
    stop();
    notice('');
    page.innerHTML = html;
    root.dataset.screen = view;
    updateBadge();
    if (['activity', 'record', 'offer', 'saving', 'login'].includes(view)) hideToast();
    if ($('.correo-activo')) $('.correo-activo').textContent = correo;
    if (!['player', 'all', 'favorites'].includes(view)) window.scrollTo(0, 0);
    page.querySelectorAll('[data-emblem]').forEach((n) => {
      n.src = logo.src;
    });
    page
      .querySelectorAll('canvas')
      .forEach((canvas) =>
        paint(canvas, Number(canvas.dataset.v), Number(canvas.dataset.sec), canvas.dataset.mode),
      );
    if (caption) announce(caption);
  }
  const top = (label, back = 'profile') =>
    '<div class="topline">' +
    btn('go-' + back, i('chevron-left', 23), 'round', 'Volver') +
    '<span>' +
    label +
    '</span><span></span></div>';
  const hero = (type, inner = '', typeclass = 'cover') =>
    '<div class="art ' + typeclass + '">' + cc(0, type) + inner + '</div>';
  const mast = () =>
    '<div class="mast"><span class="flex">' +
    logoImg('') +
    '<span class="word">WATITA</span></span>' +
    demoTime() +
    '</div>';
  const nav = () => {
    const names = ['Todo', 'Mi perfil', 'Favoritas', 'Actividad'],
      images = ['orbit', '', 'heart', 'activity'];
    return (
      '<nav class="navigation" aria-label="Navegación de prueba">' +
      social
        .map(
          (key, k) =>
            '<button type="button" data-do="tab-' +
            key +
            '" aria-pressed="' +
            (view === key) +
            '" class="navitem cursor-interaction"><span class="ring">' +
            (k === 1 ? avatar() : i(images[k], 23)) +
            '</span>' +
            (key === 'activity' ? '<span class="activity-count" hidden></span>' : '') +
            names[k] +
            '</button>',
        )
        .join('') +
      '</nav>'
    );
  };
  const note = (icon, txt) => '<div class="help">' + i(icon, 17) + '<span>' + txt + '</span></div>';
  const xp = () => (available(trip()) ? 'Hay un aviso para ti' : 'Viaje activo');
  const banner = () =>
    active() && view !== 'profile'
      ? btn(
          'resume',
          i(available(trip()) ? 'bell-ring' : 'orbit', 16) + xp() + i('chevron-right', 16),
          'banner',
        )
      : '';
  function login() {
    mount(
      '<div class="splash"><div class="backdrop">' +
        '<video muted playsinline autoplay loop poster="assets/cielo.webp" aria-hidden="true"' +
        (prefersLess() ? '' : ' src="assets/cielo.mp4"') + '></video>' +
        '<div class="brand-top">' + logoImg('hero-logo') +
        '<span class="private-tag">' + i('globe', 14) + ' Demo social</span></div>' +
        '</div><div class="join"><div class="intro"><span class="label lime">Viajes de 1, 3 o 6 horas</span>' +
        '<h1 class="title">Tu universo te espera</h1>' +
        '<p class="note">Graba 5 segundos y descubre en tu próxima toma cómo se transformó la anterior.</p></div>' +
        btn('google', '<img src="assets/google.png" alt="" width="22" height="22">Continuar con Google', 'google-button wide') +
        '<p class="muted small">Acceso simulado con correos de prueba.<br>Tu cuenta real de Google no se utiliza.</p>' +
      '</div></div>' +
      '<dialog class="cuentas" aria-labelledby="titulo-cuentas" aria-describedby="explica-cuentas">' +
        '<div class="flex between"><span class="label lime">WATITA · Demo</span>' +
        btn('cancel-accounts','<svg width="20" height="20" viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M6 18 18 6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/></svg>', 'round', 'Cerrar') + '</div>' +
        '<h2 class="title" id="titulo-cuentas">Elige una cuenta</h2>' +
        '<p class="note" id="explica-cuentas">Cada cuenta conserva sus viajes y favoritas. En «Todo» verás lo que comparten los demás.</p>' +
        '<div class="lista-cuentas"></div></dialog>',
      'Continuar con Google en el simulador de WATITA'
    );
    const dialog = $('.cuentas');
    const portada = $('.backdrop video');
    if (prefersLess()) portada.pause();
    for (const [id, persona] of Object.entries(cuentas)) {
      const opcion = document.createElement('button');
      opcion.type = 'button';
      opcion.dataset.do = 'account-' + id;
      opcion.className = 'opcion-cuenta cursor-interaction';
      opcion.innerHTML = '<span aria-hidden="true" class="iniciales"></span>' +
        '<span class="datos-cuenta"><b></b><span class="small muted"></span></span>' + i('chevron-right', 19);
      opcion.querySelector('.iniciales').textContent = persona.iniciales;
      opcion.querySelector('b').textContent = persona.nombre;
      opcion.querySelector('.small').textContent = persona.correo;
      $('.lista-cuentas').append(opcion);
    }
    dialog.addEventListener('close', () => {
      if (!prefersLess() && portada.isConnected) portada.play().catch(() => {});
    });
    dialog.addEventListener('click', (event) => {
      if (event.target !== dialog) return;
      const box = dialog.getBoundingClientRect();
      if (event.clientX < box.left || event.clientX > box.right ||
          event.clientY < box.top || event.clientY > box.bottom) dialog.close();
    });
  }

  async function elegir(id) {
    if (!Object.hasOwn(cuentas, id)) return;
    $('.cuentas').close();
    if (await api('elegir', { id })) {
      modeBefore = -1;
      duration = 3;
      go('profile');
    }
  }

  async function salir() {
    if (!await api('salir')) return;
    collection = [];
    current = warning = '';
    pageN = 0;
    story = question = savedPrivately = false;
    modeBefore = -1;
    duration = 3;
    go('login');
  }

  // La cuenta activa y el perfil visitado siempre se mantienen separados.
  let visiting = '';
  const followed = () => (state.following || []).filter(id => Object.hasOwn(creators, id));
  const totalLikes = p => p.comunidad ? p.likes : p.likes + (liked(p.key) ? 1 : 0);
  const gallery = id => {
    const cover = creators[id].cover;
    const clips = (creators[id].comunidad ? community : samples)
      .filter(p => creatorId(p) === id && p.key !== cover);
    return [post(cover), ...clips];
  };
  const formatter = new Intl.NumberFormat('es-EC');
  const number = n => formatter.format(n);
  function creatorStrip(title, ids, css = '') {
    if (!ids.length) return '';
    return '<section class="people ' + css + '"><h2>' + title + '</h2><div class="people-row">' +
      ids.map(id => btn('visit-' + id,
        avatar(creators[id].cover, 'creator-mini') + '<span>@' + handle(id) + '</span>',
        'person', 'Ver perfil de @' + handle(id))).join('') + '</div></section>';
  }

  function renderCreator() {
    const id = visiting, person = creators[id], posts = gallery(id);
    const isFollowing = followed().includes(id), alias = handle(id);
    const badge = person.comunidad ? 'Comunidad' : 'Perfil simulado';
    const identity = person.comunidad
      ? '<div class="creator-name"><h1 class="title">@' + alias + '</h1></div>'
      : '<div class="creator-name"><h1 class="title">' + person.name + '</h1>' +
        '<span class="muted">@' + alias + '</span></div><p class="bio">' + person.bio + '</p>';
    const counter = (n, label) => '<div><b>' + number(n) + '</b><span>' + label + '</span></div>';
    const stats = counter(posts.length, 'Publicaciones') +
      counter(person.fans + Number(isFollowing && !person.comunidad), 'Seguidores') +
      counter(posts.reduce((n, p) => n + totalLikes(p), 0), 'Me gusta');
    const cards = posts.map(p => btn('show-' + p.key,
      thumb(p.key) +
      '<span class="clip-icon">' + i('play', 14) + '</span>' +
      '<span class="clip-text"><b>' + p.title + '</b><span class="clip-count' +
      (liked(p.key) ? ' is-liked' : '') + '">' + i('heart', 13) + number(totalLikes(p)) + '</span></span>',
      'clip-card', 'Reproducir ' + p.title + ', ' + totalLikes(p) + ' Me gusta')).join('');
    const other = Object.keys(creators).filter(otherId => otherId !== id);
    mount(
      '<article class="creator" data-owner="' + id + '"><header class="creator-cover">' +
        thumb(person.cover) + '<div class="flex between">' +
        btn('back-creator', i('chevron-left', 25), 'round', 'Volver') +
        '<span class="sample-badge">' + badge + '</span></div></header>' +
        '<section class="identity"><div class="portrait-row">' +
        avatar(person.cover, 'creator-photo') +
        btn('follow', i(isFollowing ? 'check' : 'plus', 18) + (isFollowing ? 'Siguiendo' : 'Seguir'),
          'follow-button', (isFollowing ? 'Dejar de seguir a @' : 'Seguir a @') + alias) +
        '</div>' + identity +
        '<div class="stats">' + stats + '</div></section>' +
        '<section class="gallery"><div class="flex between"><h2 class="subtitle">Publicaciones</h2>' +
        '<span class="small muted">' + i('timer', 15) + ' 5 s</span></div>' +
        '<div class="clip-grid">' + cards + '</div></section>' +
        creatorStrip('Más perfiles', other, 'more-people') + '</article>',
      'Perfil de @' + alias
    );
    $('[data-do="follow"]').setAttribute('aria-pressed', String(isFollowing));
  }

  async function toggleFollowing() {
    if (view !== 'creator') return;
    const id = visiting, seguir = !followed().includes(id);
    if (!await api('seguir', {id, seguir: seguir ? '1' : '0'})) return;
    if (view !== 'creator' || visiting !== id) return;
    const y = window.scrollY;
    renderCreator();
    $('[data-do="follow"]').focus({preventScroll:true});
    window.scrollTo(0, y);
    announce((seguir ? 'Ahora sigues a @' : 'Dejaste de seguir a @') + handle(id));
  }

  // Guarda solo un índice en el historial del navegador. Los datos del
  // reproductor viven en esta pestaña y se descartan al cambiar de sección.
  let trail = [], depth = 0, visitSequence = 0, browserNav = false;
  function forgetVisits() {
    trail = [];
    depth = 0;
    visiting = '';
    browserNav = false;
  }
  function captureView() {
    return { view, visiting, origin, current, collection: collection.slice(), pageN,
      playing, position, story, question, savedPrivately, y: window.scrollY,
      focus: document.activeElement?.dataset.do || '' };
  }
  function pushVisit() {
    if (!trail.length) {
      visitSequence++;
      try {
        history.replaceState({watita:visitSequence, depth:0}, '');
        history.scrollRestoration = 'manual';
        browserNav = true;
      } catch { browserNav = false; }
    }
    trail[depth] = captureView();
    depth++;
    trail.length = depth;
    if (browserNav) {
      try { history.pushState({watita:visitSequence, depth}, ''); }
      catch { browserNav = false; }
    }
  }
  function restoreVisit(index) {
    const snap = trail[index];
    if (!snap || failed || !state.name) return;
    trail[depth] = captureView();
    depth = index;
    ({view, visiting, origin, current, pageN, position, story, question, savedPrivately} = snap);
    collection = snap.collection.slice();
    if (view === 'creator') {
      renderCreator();
    } else if (view === 'all' || view === 'favorites' || view === 'player') {
      if (view === 'all') collection = feed();
      if (view === 'favorites') collection = favorites();
      const clipIndex = collection.indexOf(current);
      pageN = clipIndex === -1 ? Math.min(pageN, collection.length - 1) : clipIndex;
      if (collection.length) mediaView(snap.playing, clipIndex !== -1);
      else go('favorites');
    } else {
      go(view, true);
    }
    if (snap.focus) {
      const anchor = Array.from(page.querySelectorAll('[data-do]')).find(b => b.dataset.do === snap.focus);
      anchor?.focus({preventScroll:true});
    }
    window.scrollTo(0, snap.y);
  }
  function backVisit() {
    if (!depth) return go('all');
    if (browserNav && history.state?.watita === visitSequence && history.state.depth === depth)
      return history.back();
    restoreVisit(depth - 1);
  }
  function openCreator(id) {
    if (!Object.hasOwn(creators,id)) return;
    if (view === 'player' && origin === 'creator' && visiting === id) return backVisit();
    pushVisit();
    visiting = id;
    view = 'creator';
    renderCreator();
    $('[data-do="back-creator"]').focus({preventScroll:true});
  }
  function openCreatorClip(key) {
    if (view !== 'creator') return;
    const keys = gallery(visiting).map(p => p.key);
    if (!keys.includes(key)) return;
    pushVisit();
    window.scrollTo(0,0);
    showCollection(keys, keys.indexOf(key), 'creator');
    $('[data-do="go-creator"]').focus({preventScroll:true});
  }
  window.addEventListener('popstate', e => {
    if (!browserNav || e.state?.watita !== visitSequence) return;
    // Si se estaba guardando un cambio, restablecer la pantalla con los datos ya confirmados.
    const restore = () => {
      if (failed || !browserNav || history.state?.watita !== visitSequence) return;
      if (busy) return setTimeout(restore, 75);
      if (depth !== history.state.depth) restoreVisit(history.state.depth);
    };
    restore();
  });
  window.addEventListener('keydown', e => {
    if (depth && e.key === 'Escape' && !busy && !failed) {
      e.preventDefault();
      backVisit();
    }
  });

  function profile() {
    const t = trip(),
      ready = available(t);
    const title = active()
      ? (ready ? '¡Es tu momento!' : 'Viaje activo')
      : (t ? 'Iniciar otro viaje' : 'Iniciar viaje');
    const flag = active()
      ? (ready ? 'Graba 5 segundos' : 'Fin del viaje a las ' + clock(t.end))
      : 'Elige por cuánto tiempo recibir avisos';
    const glyph = active() ? (ready ? 'camera' : 'bell-ring') : 'plus';
    const action = active() ? 'resume' : 'go-plan';
    const mine = community.filter(p => own(p.key));
    const earlier = state.shared.filter(k => !published(k));
    const stats = [state.trips.length, mine.length, favorites().length]
      .map(
        (n, k) =>
          '<div><b>' + n + '</b><span>' + ['Viajes', 'Publicaciones', 'Favoritas'][k] + '</span></div>',
      )
      .join('');
    const info =
      '<div class="profile"><div class="flex" style="gap:14px">' +
      avatar(null, 'pic') +
      '<div class="grow"><h1 class="handle">@' +
      state.name +
      '</h1><div class="small muted correo-activo"></div></div>' +
      btn('logout', 'Salir', 'mini salir', 'Cerrar sesión') + '</div><div class="stats">' +
      stats +
      '</div>' +
      (mine.length ? '<div class="community-info">' + reactionSummary(mine) + '</div>' : '') +
      (state.shared.length ? btn('posted', i('globe', 17) + ' Mis publicaciones', 'soft wide') : '') +
      (earlier.length ? '<div class="previous-posts"><p>Las publicaciones anteriores solo las ves tú. Elige cuáles quieres compartir.</p>' +
        btn('previous-posts', 'Revisar anteriores (' + earlier.length + ')', 'mini wide') + '</div>' : '') +
      '</div>';
    const portal = hero(
      'gate',
      btn(
        action,
        '<span class="middle bubble">' +
          i(glyph, 30) +
          '</span><span class="title">' +
          title +
          '</span><span class="small">' +
          flag +
          '</span>',
        'portal-tap',
        title,
      ),
      'portal',
    );
    let history = '';
    const historyOffset = active() ? 1 : 0;
    if (state.trips.length > historyOffset || (active() && t.count > 1)) {
      history =
        '<div class="foot v">' +
        (active() && t.count > 1 ? btn('past', i('play', 17) + ' Mezclas disponibles', 'soft wide') : '') +
        state.trips
          .slice()
          .reverse()
          .slice(historyOffset)
          .map((old, j) => {
            const number = state.trips.length - historyOffset - j;
            const label = 'Viaje ' + number + ' · ';
            if (!old.count) return '<div class="small muted center">' + label + 'Sin tomas</div>';
            return btn(
              'archive-' + (j + historyOffset),
              label + old.count + (old.count === 1 ? ' toma' : ' tomas'),
              'soft wide',
            );
          })
          .join('') +
        '</div>';
    }
    const ids = followed().reverse();
    const strip = ids.length
      ? creatorStrip('Siguiendo', ids, 'following-people')
      : creatorStrip('Descubre perfiles', Object.keys(creators));
    return info + portal + strip + history;
  }
  const scheduleText = () => duration === 1
    ? 'Recibirás 3 avisos en 1 hora. El primero llega al empezar.'
    : 'Recibirás 4 avisos en ' + duration + ' horas. El primero llega al empezar.';
  function setup() {
    mount(
      top('Nuevo viaje') +
        hero('gate', '<span class="label lime">Avisos de WATITA</span>') +
        '<div class="sheet expand"><h1 class="title center">¿Por cuánto tiempo quieres recibir avisos?</h1><div class="durations" role="group" aria-label="Duración del viaje">' +
        [1, 3, 6]
          .map(
            (n) =>
              '<button type="button" data-do="hours-' +
              n +
              '" class="duration cursor-interaction" aria-pressed="' +
              (n === duration) +
              '">' +
              n +
              (n === 1 ? ' hora' : ' horas') +
              '</button>',
          )
          .join('') +
        '</div>' +
        note('bell-ring', '<span id="wt-schedule" aria-live="polite">' + scheduleText() + '</span>') +
        note('timer', 'Tienes 3 minutos por aviso para grabar una toma de 5 segundos.') +
        notificationControls() +
        '<p class="small muted center">Deja esta página abierta para recibir los avisos.</p>' +
        btn('begin', 'Iniciar viaje', 'cta wide') +
        '</div>',
      'Elige la duración del viaje',
    );
  }
  // Se guarda el calendario de avisos una sola vez por viaje.
  async function begin() {
    if (active()) return go('profile');
    warning = '';
    modeBefore = -1;
    if (await api('viaje', { horas: duration })) go('offer');
  }
  function offer(mensaje = '') {
    const t = trip();
    if (!available(t)) return go('wait');
    const prompt = t.count === 0 ? 'Graba tu primer momento' : 'Graba algo diferente';
    const copy =
      t.count === 0
        ? 'La mezcla se revelará con tu próxima toma.'
        : 'Al terminar verás cómo cambió la toma anterior.';
    mount(
      top('Viaje activo') +
        '<div class="art cover">' +
        cc(t.first + t.count, 'raw', 0, 'Vista simulada de la cámara trasera') +
        '<div class="center"><span class="live">' +
        i('bell-ring', 16) +
        ' Aviso · <span class="time" data-deadline>' +
        short(Math.ceil(t.times[t.turn] + 180 - now())) +
        '</span></span></div></div>' +
        '<div class="sheet expand center"><span class="lime label">Es tu momento</span><h1 class="title">' +
        prompt +
        '</h1><p class="note">' +
        copy +
        '</p>' +
        (mensaje ? '<p id="wt-camera-error" role="alert" class="error"></p>' : '') +
        (Camara.soporta() ? btn('camera', i('camera') + ' Usar mi cámara · 5 s', 'cta wide') +
          '<p class="small muted">La toma se guarda sin audio en la carpeta privada de esta demo.</p>'
          : '<p class="small muted">Para usar la cámara, abre la demo por HTTPS en un navegador compatible.</p>') +
        btn('ok', i('play', 17) + ' Usar escena de prueba', (Camara.soporta() ? 'soft' : 'cta') + ' wide') +
        '<div class="flex between">' +
        btn('skip', 'Dejar pasar el aviso', 'link') +
        btn('end', 'Terminar viaje', 'link') +
        '</div></div>',
      prompt,
    );
    if (mensaje) $('#wt-camera-error').textContent = mensaje;
  }
  // La cámara solo se pide tras pulsar el botón. El turno se consume al guardar en PHP.
  let tomaId = 0;
  function cancelCapture(mensaje = '') {
    if (view !== 'record') return;
    tomaId++;
    Camara.parar();
    cancelAnimationFrame(frame);
    if (!available(trip())) return go('wait');
    view = 'offer';
    offer(mensaje);
  }
  async function capture(real = false) {
    if (view !== 'offer' || !available(trip())) return;
    const t = trip(), variant = (t.first + t.count) % 4;
    const id = ++tomaId;
    view = 'record';
    turnSeen = t.turn;
    mount(
      '<div class="art camera">' +
        (real ? '<video class="scene" muted playsinline autoplay></video>' : cc(variant, 'raw', 0, 'Escena de demostración')) +
        '<span class="live" id="rec-label">' + (real ? 'Cámara · Sin audio' : 'Escena de prueba') +
        '</span><div class="reticle time" id="wt-digit">' + (real ? '…' : '3') +
        '</div><div id="rec-footer" class="wide center v">' +
        btn('cancel', 'Cancelar', 'soft wide') + '</div></div>', 'Cuenta atrás de tres segundos');
    if (real) {
      try {
        await Camara.abrir($('.camera video'));
      } catch {
        if (id === tomaId) cancelCapture('No se pudo abrir la cámara. Revisa el permiso o usa la escena de prueba.');
        return;
      }
    }
    if (id !== tomaId) return;
    cameraStart = performance.now();
    let last = -1, begun = 0;
    async function guardar(clip) {
      if (id !== tomaId) return;
      Camara.parar();
      cancelAnimationFrame(frame);
      view = 'saving';
      mount('<div class="loading"><span class="spinner"></span>Guardando la toma…</div>', 'Guardando');
      const datos = { turno: turnSeen, modo: real ? 'camara' : 'escena' };
      if (clip) datos.clip = clip;
      if (!await api('toma', datos)) return;
      const actual = trip();
      if (actual.count > 1) showCollection(mixKeys(actual), actual.count - 2, 'wait', true);
      else go('wait');
    }
    function step(stamp) {
      if (id !== tomaId || view !== 'record') return;
      const sec = Math.max(0, (stamp - cameraStart) * 0.001);
      if (sec < 3) {
        $('#wt-digit').textContent = String(3 - Math.floor(sec));
      } else {
        if (!begun) {
          if (!available(t) || t.times[t.turn] + 180 - now() < 6) {
            return cancelCapture('Queda muy poco tiempo para grabar. Espera el siguiente aviso.');
          }
          begun = stamp;
          $('#wt-digit').textContent = '';
          $('#rec-label').classList.add('red');
          $('#rec-footer').innerHTML = '<div class="bar"><div id="rec-progress"></div></div>' +
            btn('cancel', 'Cancelar toma', 'soft wide');
          if (real) Camara.grabar().then(guardar).catch(() => {
            if (id === tomaId) cancelCapture('No se completó la toma. Prueba de nuevo o usa una escena.');
          });
        }
        const pos = Math.min(5, (stamp - begun) / 1000);
        if (pos >= 5 && !real) return guardar();
        if (stamp - last >= 48 || last === -1) {
          last = stamp;
          $('#rec-label').textContent = 'REC · 0:0' + Math.floor(pos) + ' / 0:05';
          $('#rec-progress').style.width = pos * 20 + '%';
          if (!real && !prefersLess()) paint($('canvas'), variant, pos, 'raw');
        }
      }
      frame = requestAnimationFrame(step);
    }
    frame = requestAnimationFrame(step);
  }
  document.addEventListener('visibilitychange', () => {
    if (document.hidden && view === 'record') cancelCapture('La toma se canceló al salir de la pantalla.');
  });
  window.addEventListener('pagehide', () => cancelCapture());
  function waitScreen() {
    const t = trip();
    if (!active()) return go('profile');
    if (available(t)) return go('offer');
    const left = t.turn < t.times.length;
    const headline = warning ? 'Se cerró el portal' : 'Nos vemos luego';
    mount(
      top('Viaje activo') +
        hero(
          'locked',
          '<span class="middle bubble" style="background:#e0d8ff;box-shadow:none">' +
            i('lock-keyhole', 26) +
            '</span><span class="label">Portal cerrado</span>',
        ) +
        '<div class="sheet expand center"><h1 class="title">' +
        headline +
        '</h1><p class="note" id="wait-text" role="status">' +
        (warning || (left ? 'Espera al próximo aviso o adelanta el reloj para seguir probando.' : 'Ya no quedan avisos. Adelanta el cierre para ver la última mezcla.')) +
        '</p>' +
        '<div class="small muted time">' +
        t.count +
        (t.count === 1 ? ' toma' : ' tomas') +
        ' · ' +
        clock(now()) +
        ' · Fin ' +
        clock(t.end) +
        '</div>' +
        btn('blocked', i('lock-keyhole', 17) + ' Intentar grabar', 'soft wide') +
        btn(
          'jump',
          i('fast-forward', 16) + (left ? ' Demo · Adelantar al aviso' : ' Demo · Adelantar al cierre'),
          'sim wide',
        ) +
        btn('end', 'Terminar viaje', 'link wide') +
        '</div>',
      headline,
    );
    warning = '';
  }
  function closeDialog() {
    mount(
      top('Cerrar viaje', earlyFrom) +
        hero(
          'locked',
          '<span class="middle bubble" style="background:#e2cdff;box-shadow:none">' +
            i('lock-keyhole', 26) +
            '</span>',
        ) +
        '<div class="sheet expand center"><h1 class="title">¿Terminar el viaje?</h1><p class="note">' +
        (trip().count ? 'Verás tu última mezcla. ' : '') +
        'Se cancelarán los avisos de este viaje. Puedes iniciar otro enseguida.</p>' +
        btn('finish', 'Sí, terminar viaje', 'cta wide') +
        btn('go-' + earlyFrom, 'Seguir viajando', 'link wide') +
        '</div>',
      'Confirmar cierre del viaje',
    );
  }
  function revealLast() {
    const t = trip();
    if (!t.count) return go('complete');
    showCollection(mixKeys(t), t.count - 1, 'complete', true);
  }
  async function finish() {
    if (!active()) return go('profile');
    if (await api('cerrar')) revealLast();
  }
  function complete() {
    const t = trip();
    mount(
      top('Viaje terminado') +
        hero('gate', '<span class="label lime">Hasta la próxima</span>') +
        '<div class="sheet expand center"><h1 class="title">' +
        (t.count ? 'Tu viaje está listo' : 'Viaje terminado') +
        '</h1><p class="note">' +
        (t.count
          ? t.count +
            (t.count === 1 ? ' mezcla guardada' : ' mezclas guardadas') +
            ' · Solo compartes lo que eliges.'
          : 'No se guardaron tomas.') +
        '</p>' +
        btn('go-plan', i('plus', 18) + ' Iniciar otro viaje', 'cta wide') +
        (t.count ? btn('archive-0', i('play', 17) + ' Ver viaje completo', 'soft wide') : '') +
        btn('go-profile', 'Ir a mi perfil', 'link wide') +
        '</div>',
      'Tu viaje terminó',
    );
  }
  function empty(kind) {
    const fav = kind === 'favorites';
    return (
      '<div class="blank"><span class="bubble">' +
      i(fav ? 'heart' : 'activity', 27) +
      '</span><h2 class="subtitle">' +
      (fav ? 'Tus favoritas' : 'Tu actividad') +
      '</h2><p class="note">' +
      (fav
        ? 'Los videos que te gusten aparecerán aquí.'
        : 'Aquí verás tus «Me gusta» y las mezclas que compartas.') +
      '</p>' +
      btn('tab-all', 'Explorar videos', 'mini') +
      '</div>'
    );
  }
  // Los avisos de la comunidad no reservan el reproductor ni el reloj del viaje.
  const toast = root.querySelector('#wt-social');
  let inbox = {version: -1, lista: []}, toastTimer, polling = false, generation = 0;
  const unread = () => inbox.lista.filter(n => !n.leida).length;
  const reactionSummary = mine =>
    number(followers) + (followers === 1 ? ' seguidor' : ' seguidores') + ' · ' +
    number(mine.reduce((acc, p) => acc + p.likes, 0)) + ' Me gusta en tus publicaciones';
  const alertText = n => n.video
    ? 'A @' + n.alias + ' le gustó tu video «' + post(n.video).title + '».'
    : '@' + n.alias + ' empezó a seguirte.';
  const alertIcon = n => '<span class="alert-icon ' + (n.video ? 'love' : 'follow') + '">' +
    i(n.video ? 'heart' : 'plus', 19) + '</span>';
  function hideToast() {
    clearTimeout(toastTimer);
    toast.hidden = true;
    toast.replaceChildren();
  }
  function resetInbox() {
    ++generation;
    inbox = {version: -1, lista: []};
    hideToast();
    AvisosViaje.seleccionar(cuenta);
  }
  function updateBadge() {
    const badge = $('.activity-count');
    if (!badge) return;
    const n = unread();
    badge.hidden = !n;
    badge.textContent = n > 99 ? '99+' : String(n);
    badge.parentElement.setAttribute('aria-label', n ? 'Actividad, ' + n + ' sin leer' : 'Actividad');
  }
  function updateInbox(next) {
    if (!next || next.version <= inbox.version || !cuenta) return;
    inbox = next;
    updateBadge();
    const list = $('#wt-inbox');
    if (list) list.innerHTML = inboxRows();
    if (!unread() || !inbox.lista.some(n => String(n.id) === toast.dataset.id && !n.leida)) hideToast();
    const fresh = AvisosViaje.novedades(state.socialId || cuenta, inbox.lista);
    if (!fresh.length) return;
    const first = fresh[0];
    const text = fresh.length > 1 ? 'Tienes ' + fresh.length + ' notificaciones nuevas.' : alertText(first);
    announce(text);
    if (view === 'activity' && !document.hidden) return;
    AvisosViaje.notificar(cuenta, first.id, text);
    if (['record', 'saving', 'offer'].includes(view)) return;
    clearTimeout(toastTimer);
    toast.dataset.id = first.id;
    toast.innerHTML = (fresh.length === 1 ? alertIcon(first) : i('bell-ring', 19)) +
      '<span class="grow">' + text + '</span>' + i('chevron-right', 17);
    toast.hidden = false;
    toastTimer = setTimeout(hideToast, 5500);
  }
  async function requestInbox(mark = false) {
    if (!cuenta || failed || (!mark && (polling || busy ||
        (document.hidden && !AvisosViaje.activos('actividad-' + cuenta))))) return;
    const token = generation;
    if (!mark) polling = true;
    const data = new URLSearchParams({accion: mark ? 'leidas' : 'avisos',
      cuenta, version: String(inbox.version), hasta: String(inbox.version)});
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 9000);
    try {
      const res = await fetch('api.php', {method: 'POST', body: data, cache: 'no-store',
        headers: {'X-Watita': 'demo-php'}, signal: controller.signal});
      if (token !== generation) return;
      if (!res.ok) throw new Error('Bandeja no disponible');
      const payload = await res.json();
      if (token !== generation || payload.cuenta !== cuenta || !payload.bandeja ||
          payload.bandeja.version <= inbox.version) return;
      if (payload.totales) {
        followers = payload.seguidores;
        const mine = community.filter(p => own(p.key));
        for (const p of mine) p.likes = payload.totales[p.key] ?? p.likes;
        const summary = $('.community-info'), count = $('.reaction-total');
        if (summary) summary.textContent = reactionSummary(mine);
        if (count && own(current)) count.textContent = number(post(current).likes);
      }
      updateInbox(payload.bandeja);
    } catch {
      const error = $('#wt-inbox-error');
      if (mark && token === generation && error) error.textContent = 'No se pudo marcar la lectura. Inténtalo de nuevo.';
    } finally {
      clearTimeout(timeout);
      if (!mark) polling = false;
    }
  }
  function inboxRows() {
    const count = unread();
    const rows = inbox.lista.map(n => {
      const action = n.video ? 'watch-' + n.video : creators[n.actor] ? 'visit-' + n.actor : '';
      const time = new Date(n.fecha * 1000).toLocaleString('es-EC', {
        day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit'});
      const content = alertIcon(n) + '<span class="grow">' + alertText(n) +
        '<span class="alert-date">' + time + '</span></span>';
      const css = 'alert-row' + (n.leida ? '' : ' fresh');
      return action ? btn(action, content + i('chevron-right', 16), css)
        : '<div class="' + css + '">' + content + '</div>';
    });
    return '<div class="alert-heading"><h2 class="subtitle">Notificaciones</h2>' +
      (count ? btn('read-alerts', 'Marcar como leídas', 'alert-read') : '') + '</div>' +
      (rows.length ? rows.slice(0, 5).join('') + (rows.length > 5 ?
        '<details><summary>Ver ' + (rows.length - 5) + ' anteriores</summary>' +
          rows.slice(5).join('') + '</details>' : '') :
        '<p class="small muted">Aquí verás quién te sigue y a quién le gustan tus videos.</p>');
  }
  function socialControls() {
    if (!AvisosViaje.soporte) return '';
    const on = AvisosViaje.activos('actividad-' + cuenta);
    return '<div id="wt-social-opt">' + btn('social-opt', i(on ? 'check' : 'bell-ring', 16) +
      (on ? 'Desactivar avisos del navegador' : 'Activar avisos del navegador'), 'soft wide') +
      '<p class="small muted center" role="status">Para Me gusta y seguidores mientras WATITA esté abierta.</p></div>';
  }
  async function configureSocial(button) {
    const box = $('#wt-social-opt');
    button.disabled = true;
    const message = await AvisosViaje.cambiar('actividad-' + cuenta, true);
    if (!box?.isConnected) return;
    box.outerHTML = socialControls();
    $('#wt-social-opt p').textContent = message;
  }
  async function openInbox() {
    if (busy || failed || !cuenta || ['record', 'saving'].includes(view)) return;
    hideToast();
    if (await api('leer')) go('activity');
  }
  toast.addEventListener('click', openInbox);
  setInterval(() => requestInbox(), 8000);
  document.addEventListener('visibilitychange', () => { if (!document.hidden) requestInbox(); });

  function activity() {
    const alerts = '<section class="alert-section"><div id="wt-inbox">' + inboxRows() +
      '</div><div id="wt-inbox-error" class="small" role="status"></div>' + socialControls() + '</section>';
    const liked = favorites(),
      shared = state.shared.slice().reverse();
    if (!liked.length && !shared.length) return alerts;
    const entries = (arr, label) =>
      arr.length
        ? '<section><h2 class="subtitle">' +
          label +
          '</h2>' +
          arr
            .map((k) => {
              const p = post(k);
              return btn(
                'watch-' + k,
                '<span class="thumb">' +
                  thumb(k) +
                  '</span><span class="grow"><span class="act-title">' +
                  p.title +
                  '</span><span class="small muted">@' +
                  p.owner +
                  '</span></span>' +
                  i('play', 16),
                'rowlog',
              );
            })
            .join('') +
          '</section>'
        : '';
    return alerts + '<div class="sheet">' + entries(shared.filter(published), 'En Todo') +
      entries(shared.filter(k => !published(k)), 'Anteriores · Solo para ti') + entries(liked, 'Me gusta') + '</div>';
  }
  const liked = (k) => state.likes.includes(k),
    published = k => Boolean(state.publicadas?.[k]),
    earlierPost = k => state.shared.includes(k) && !published(k);
  const caption = () =>
    published(current) ? 'Compartida en Todo' : own(current) ? 'Solo para ti' : 'WATITA';
  const autoNext = () => view === 'player' && story && pageN < collection.length - 1;
  function pantalla(p) {
    if (p.media) {
      const src = 'assets/' + p.media;
      return '<video class="scene" playsinline muted preload="metadata" poster="' + src + '.webp" src="api.php?muestra=' + p.key + '&amp;v=3"></video>';
    }
    if (!hasRecording(p)) return cc(p.v, 'mix', position, p.title + ', animación de prueba');
    const source = own(p.key) ? 'clip' : 'publicacion';
    return '<video class="scene" muted playsinline preload="auto" src="api.php?cuenta=' +
      encodeURIComponent(cuenta) + '&amp;' + source + '=' + encodeURIComponent(p.key) + '"></video>' +
      cc(p.v, 'mix', position, 'Mezcla de cinco segundos') + '<span class="portal-fx"></span>';
  }
  function movie() {
    const p = post(current),
      isOwn = own(current);
    const author = avatar(current, 'pic-small') + '<span class="short">@' + p.owner + '</span>';
    return (
      '<div class="shelf"><figure class="art movie ' +
      (view === 'player' ? 'tall' : '') +
      '">' +
      pantalla(p) +
      '<div class="flex between">' +
      (isOwn ? '<div class="flex grow">' + author + '</div>'
        : btn('visit-' + creatorId(p), author + i('chevron-right', 16), 'creator-link', 'Ver perfil de @' + p.owner)) +
      '<span class="live time" id="wt-sec">0:05</span></div>' +
      btn('play', i('play', 23), 'videoplay', 'Reproducir') +
      '<figcaption class="v"><div class="v no-gap"><span class="small">' +
      (isOwn ? caption() : btn('visit-' + creatorId(p), 'Viaje de @' + p.owner, 'byline', 'Ver perfil de @' + p.owner)) +
      '</span><h2 class="subtitle">' +
      p.title +
      '</h2></div><div class="bar"><div id="wt-time"></div></div></figcaption></figure></div>' +
      '<div class="action-row">' +
      btn(
        'love',
        i('heart', 18) + (liked(current) ? 'Te gusta' : 'Me gusta') +
          (p.comunidad ? ' <span class="reaction-total">' + number(p.likes) + '</span>' : ''),
        'soft liker' + (liked(current) ? ' liked filled' : ''),
        'Me gusta · ' + p.title,
      ) +
      '<div class="grow"></div><div class="pager">' +
      (collection.length > 1
        ? btn('prev', i('chevron-left', 20), 'round', 'Video anterior') +
          '<span class="time">' +
          (pageN + 1) +
          ' / ' +
          collection.length +
          '</span>' +
          btn('next', i('chevron-right', 20), 'round', 'Video siguiente')
        : '') +
      '</div></div>'
    );
  }
  function sharePanel() {
    if (!own(current)) return '';
    if (published(current))
      return (
        '<div class="flex center small lime">' +
        i('check', 15) +
        ' Visible para las demás cuentas en Todo</div>'
      );
    if (question && (liked(current) || earlierPost(current)))
      return (
        '<div class="v share"><h3 class="subtitle">¿Compartir en Todo?</h3><p class="small muted">' +
        'Las demás cuentas de esta web podrán ver tu ' +
        (hasRecording(post(current)) ? 'grabación de 5 segundos y su mezcla' : 'mezcla') +
        ' con tu usuario @' + state.name + ', incluso desde otros dispositivos.</p><div class="flex">' +
        btn('publish', i('send', 16) + ' Compartir', 'cta grow') +
        btn('private', 'Solo para mí', 'link grow') +
        '</div></div>'
      );
    if (liked(current) || earlierPost(current))
      return (
        '<div class="flex between"><span class="small muted">' +
        (savedPrivately ? 'Guardada en privado' : 'Solo para ti') +
        '</span>' +
        btn('ask-share', i('send', 16) + ' Compartir en Todo', 'mini') +
        '</div>'
      );
    return '<div class="small muted center">Al dar «Me gusta» podrás compartir esta mezcla.</div>';
  }
  function setPlayButton() {
    const trigger = $('[data-do="play"]');
    if (!trigger) return;
    trigger.innerHTML = i(playing ? 'pause' : position >= 4.98 ? 'rotate-ccw' : 'play', 23);
    trigger.setAttribute('aria-label', playing ? 'Pausar' : 'Reproducir');
    trigger.classList.toggle('quietplay', playing);
  }
  function updateFrame(redraw) {
    const time = $('#wt-time');
    if (!time) return;
    time.style.width = Math.min(100, position * 20) + '%';
    $('#wt-sec').textContent = '0:0' + Math.ceil(5 - position);
    const canvas = $('.movie>canvas');
    if (redraw && canvas) paint(canvas, post(current).v, position, 'mix');
    if (canvas && hasRecording(post(current))) {
      const k = Math.max(0, Math.min(1, (position - 1.68) / 1.29));
      const radio = 84 * k * k * (3 - 2 * k);
      canvas.style.clipPath = 'circle(' + radio + '% at 50% 46%)';
      const luz = $('.portal-fx');
      luz.style.transform = 'translate(-50%,-50%) rotate(' + (k * 280) + 'deg) scale(' +
        radio * Math.hypot(canvas.clientWidth, canvas.clientHeight) * Math.SQRT2 / 10000 + ')';
      luz.style.opacity = Math.min(1, k * 8, (1 - k) * 5);
    }
  }
  function play() {
    const video = $('.movie video');
    if (playing) {
      stop();
      setPlayButton();
      return;
    }
    if (position >= 4.98) position = 0;
    const token = ++mediaId;
    let start = performance.now() - position * 1000;
    playing = true;
    lastFrame = -1;
    setPlayButton();
    if (video) {
      video.muted = true;
      if (Math.abs(video.currentTime - position) > 0.14) {
        try { video.currentTime = position; } catch { position = 0; }
      }
      video.play().catch(() => {
        if (token !== mediaId) return;
        stop();
        setPlayButton();
        announce('Pulsa reproducir para ver el video.');
      });
    }
    function step(stamp) {
      if (token !== mediaId || !playing) return;
      if (stamp - lastFrame >= 47 || lastFrame < 0) {
        lastFrame = stamp;
        const sec = video ? (video.ended ? 5 : video.currentTime) : (stamp - start) / 1000;
        position = Math.min(5, Math.max(0, sec));
        updateFrame(true);
        if (position >= 5) {
          playing = false;
          video?.pause();
          if (autoNext() && !question) {
            pageN++;
            return mediaView(true);
          }
          setPlayButton();
          return;
        }
      }
      frame = requestAnimationFrame(step);
    }
    frame = requestAnimationFrame(step);
  }
  function mediaView(autoplay = true, keep = false) {
    if (!collection.length) return go(view === 'favorites' ? 'favorites' : 'profile');
    if (!keep) {
      current = collection[pageN];
      position = prefersLess() ? 3 : 0;
      question = false;
      savedPrivately = false;
    }
    const p = post(current),
      privateClip = own(current);
    let html = '';
    if (view === 'player') {
      const label = story
        ? 'Mi viaje'
        : origin === 'complete'
          ? 'Tu última mezcla'
          : origin === 'wait'
            ? 'Tu toma anterior'
            : privateClip
              ? 'Mi mezcla'
              : origin === 'creator' ? '@' + p.owner : 'Video';
      const nextText =
        origin === 'complete' ? 'Ver cierre del viaje' : origin === 'wait' ? 'Nos vemos luego' :
          origin === 'creator' ? 'Volver al perfil' : 'Volver';
      html =
        top(label, origin) +
        movie() +
        '<div class="foot v">' +
        sharePanel() +
        btn('go-' + origin, nextText, 'cta wide') +
        '</div>';
    } else {
      html = mast() + nav() + banner() +
        (view === 'all' ? creatorStrip('Explora perfiles', Object.keys(creators), 'explore') : '') + movie();
      if (privateClip && !published(current)) html += '<div class="foot v">' + sharePanel() + '</div>';
    }
    mount(html, p.title);
    const like = $('[data-do="love"]');
    like.setAttribute('aria-pressed', String(liked(current)));
    if (collection.length > 1) {
      let startX, startY;
      const card = $('.movie');
      card.addEventListener(
        'touchstart',
        (e) => {
          startX = e.touches[0].clientX;
          startY = e.touches[0].clientY;
        },
        { passive: true },
      );
      card.addEventListener(
        'touchend',
        (e) => {
          const dx = e.changedTouches[0].clientX - startX,
            dy = e.changedTouches[0].clientY - startY;
          if (Math.abs(dx) > 55 && Math.abs(dx) > Math.abs(dy) * 1.2) changeClip(dx < 0 ? 1 : -1);
        },
        { passive: true },
      );
    }
    const video = $('.movie video');
    if (video) {
      video.addEventListener('error', () => {
        if (!video.isConnected) return;
        stop();
        setPlayButton();
        notice('No se pudo reproducir el video en este navegador.');
      });
      video.addEventListener('loadedmetadata', () => {
        if (video.isConnected && !playing && position > 0) video.currentTime = position;
      }, { once: true });
    }
    updateFrame(false);
    if (autoplay && !prefersLess()) play();
    else setPlayButton();
  }
  function showCollection(keys, n, back, reveal = false, continuous = false) {
    if (!keys.length) return go('profile');
    origin = back;
    story = continuous;
    collection = keys.slice();
    pageN = n;
    view = 'player';
    mediaView(true);
  }
  function changeClip(delta) {
    if (busy || failed || collection.length < 2) return;
    if (depth === 0) forgetVisits();
    pageN = (pageN + delta + collection.length) % collection.length;
    mediaView(true);
  }
  async function toggleLove() {
    const found = liked(current), resume = playing;
    stop();
    if (!await api('favorita', {id: current})) return;
    if (depth === 0) forgetVisits();
    if (view === 'favorites' && found) {
      collection = favorites();
      if (!collection.length) return go('favorites');
      pageN = Math.min(pageN, collection.length - 1);
      return mediaView(true);
    }
    question = !found && own(current) && !published(current);
    savedPrivately = false;
    mediaView(resume && !question, true);
    announce(found ? 'Se quitó de Favoritas' : 'En Favoritas');
  }
  // La confirmación expresa también se aplica a las publicaciones de versiones anteriores.
  async function publish() {
    if (!question || !own(current) || (!liked(current) && !earlierPost(current)) || published(current)) return;
    if (!await api('compartir', {id: current, alcance: 'todo'})) return;
    question = false;
    mediaView(false, true);
    announce('Compartida en Todo. Las otras cuentas ya pueden ver tu mezcla.');
  }
  function go(target, restoring = false) {
    if (!restoring) forgetVisits();
    const t = trip();
    if ((target === 'plan' || target === 'offer' || target === 'wait') && active() && now() >= t.end)
      return syncTime();
    if (target === 'plan' && active()) target = 'profile';
    if ((target === 'wait' || target === 'offer') && active()) target = available(t) ? 'offer' : 'wait';
    if ((target === 'wait' || target === 'offer' || target === 'end') && !active()) target = 'profile';
    view = target;
    if (!state.name || view === 'login') {
      view = 'login';
      return login();
    }
    if (social.includes(view)) {
      if (view === 'all' || view === 'favorites') {
        collection = view === 'all' ? feed() : favorites();
        pageN = 0;
        if (collection.length) return mediaView(true);
      }
      mount(
        mast() +
          nav() +
          banner() +
          (view === 'profile' ? profile() : view === 'activity' ? activity() : empty('favorites')),
        view === 'profile' ? 'Mi perfil, ' + state.name : view === 'activity' ? 'Actividad' : 'Favoritas',
      );
    } else if (view === 'plan') setup();
    else if (view === 'offer') offer();
    else if (view === 'wait') waitScreen();
    else if (view === 'end') closeDialog();
    else if (view === 'complete') complete();
    else go('profile');
  }
  async function syncTime() {
    const anterior = view;
    if (!await api('leer')) return;
    if (trip()?.closed) return revealLast();
    if (anterior === 'offer') warning = 'El aviso venció. Espera al próximo turno.';
    go(social.includes(anterior) ? anterior : 'wait');
  }
  // Confirmar con el hosting que el turno sigue vigente antes de notificar.
  async function scheduledOffer() {
    if (!await api('leer')) return;
    if (!active()) return revealLast();
    const t = trip();
    if (!available(t)) return go('wait');
    modeBefore = t.times[t.turn];
    go('offer');
  }
  function tick() {
    if (busy || failed || view === 'saving' || view === 'record' || view === 'login') return;
    if (!page.isConnected) {
      clearInterval(clockId);
      stop();
      return;
    }
    page.querySelectorAll('[data-clock]').forEach((n) => {
      n.textContent = clock(now());
    });
    const t = trip();
    if (!active() || view === 'record') return;
    if (now() >= t.end || (t.turn < t.times.length && now() >= t.times[t.turn] + 180)) return syncTime();
    if (available(t)) {
      const timer = $('[data-deadline]');
      if (timer) timer.textContent = short(Math.ceil(t.times[t.turn] + 180 - now()));
      if (view === 'wait' || (view !== 'offer' && view !== 'end' && modeBefore !== t.times[t.turn])) {
        return scheduledOffer();
      }
      if (view === 'offer') modeBefore = t.times[t.turn];
    }
  }
  page.addEventListener('click', async (e) => {
    const button = e.target.closest('button[data-do]');
    if (!button || button.disabled || !page.contains(button)) return;
    const action = button.dataset.do,
      t = trip();
    if (action === 'reload') return location.reload();
    if (busy || failed) return;
    if (view === 'login') {
      if (action === 'google') {
        $('.backdrop video').pause();
        $('.cuentas').showModal();
      } else if (action === 'cancel-accounts') $('.cuentas').close();
      else if (action.startsWith('account-')) return elegir(action.slice(8));
      return;
    }
    if (action === 'logout') return salir();
    if (action === 'read-alerts') return requestInbox(true);
    if (action === 'social-opt') return configureSocial(button);
    if (action.startsWith('visit-')) return openCreator(action.slice(6));
    if (action.startsWith('show-')) return openCreatorClip(action.slice(5));
    if (action === 'back-creator' || action === 'go-creator') return backVisit();
    if (action === 'follow') return toggleFollowing();
    if (action.startsWith('tab-')) {
      // Al volver a Todo se ven también los cambios hechos en otros dispositivos.
      if (await api('leer')) go(action.slice(4));
      return;
    }
    if (action.startsWith('go-')) {
      if (view === 'offer' && active()) modeBefore = t.times[t.turn];
      return go(action.slice(3));
    }
    if (action.startsWith('hours-')) {
      duration = Number(action.slice(6));
      $('#wt-schedule').textContent = scheduleText();
      page.querySelectorAll('.duration').forEach((b) => b.setAttribute('aria-pressed', String(b === button)));
      return;
    }
    if (action === 'toggle-notices') return configureNotifications(button);
    if (action === 'begin') return begin();
    if (action === 'resume') return go('wait');
    if (action === 'ok' || action === 'camera') return capture(action === 'camera');
    if (action === 'cancel') return cancelCapture();
    if (action === 'skip' && view === 'offer' && available(t)) {
      if (!await api('omitir')) return;
      warning = 'Dejaste pasar el aviso. Esta oportunidad ya terminó.';
      return go('wait');
    }
    if (action === 'jump' && view === 'wait' && active()) {
      if (!await api('adelantar')) return;
      if (!active()) return revealLast();
      return go('offer');
    }
    if (action === 'blocked') {
      const hint = $('#wait-text');
      hint.textContent = 'Todavía no es tu momento. La cámara solo se abre con un aviso.';
      hint.className = 'feedback';
      announce(hint.textContent);
      return;
    }
    if (action === 'end') {
      earlyFrom = view;
      return go('end');
    }
    if (action === 'finish') return finish();
    if (action.startsWith('archive-')) {
      const j = state.trips[state.trips.length - 1 - Number(action.slice(8))];
      return j?.count ? showCollection(mixKeys(j), 0, 'profile', false, true) : go('profile');
    }
    if (action === 'past') return showCollection(mixKeys(t), 0, 'profile', false, true);
    if (action === 'posted' || action === 'previous-posts') {
      const keys = action === 'posted' ? state.shared : state.shared.filter(earlierPost);
      window.scrollTo(0, 0);
      return showCollection(keys.slice().reverse(), 0, 'profile');
    }
    if (action.startsWith('watch-')) {
      forgetVisits();
      window.scrollTo(0, 0);
      return showCollection([action.slice(6)], 0, 'activity');
    }
    if (action === 'play') return play();
    if (action === 'prev' || action === 'next') return changeClip(action === 'prev' ? -1 : 1);
    if (action === 'love') return toggleLove();
    if (action === 'ask-share') {
      question = true;
      return mediaView(false, true);
    }
    if (action === 'private') {
      question = false;
      savedPrivately = true;
      return mediaView(false, true);
    }
    if (action === 'publish') return publish();
  });
  window.addEventListener('pageshow', e => { if (e.persisted) location.reload(); });
  document.addEventListener('visibilitychange', () => {
    if (document.hidden || !active() || busy || failed || view === 'record') return;
    // Algunos teléfonos detienen el reloj de la pestaña al suspenderla.
    if (Math.abs(Date.now() - wallSync - (performance.now() - sync)) > 1500) {
      api('leer').then(ok => {
        if (ok && !active()) revealLast();
        else if (ok && view === 'offer' && !available(trip())) go('wait');
        else if (ok) tick();
      });
    } else tick();
  });
  if (AvisosViaje.soporte) navigator.serviceWorker.addEventListener('message', e => {
    const t = trip();
    if (e.data?.type === 'actividad-watita' && e.data.cuenta === cuenta) return openInbox();
    if (e.data?.type !== 'aviso-watita' || busy || failed || view === 'record' ||
        !available(t) || noticeId(t) !== e.data.id) return;
    scheduledOffer();
  });
  api('leer').then(ok => {
    if (!ok) return;
    const activityLink = cuenta && location.hash === '#actividad-' + cuenta;
    if (location.hash.startsWith('#actividad-')) history.replaceState(history.state, '', location.pathname + location.search);
    go(activityLink ? 'activity' : state.name ? 'profile' : 'login');
    clockId = setInterval(tick, 500);
  });
  if (typeof ResizeObserver !== 'undefined') {
    let lastWidth = 0;
    const observer = new ResizeObserver(() => {
      if (lastWidth === page.clientWidth) return;
      lastWidth = page.clientWidth;
      page
        .querySelectorAll('canvas:not([data-mode="mix"]):not([data-mode="raw"])')
        .forEach((n) => paint(n, Number(n.dataset.v), Number(n.dataset.sec), n.dataset.mode));
    });
    observer.observe(page);
  }
})();
