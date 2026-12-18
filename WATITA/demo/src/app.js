(() => {
  const root = document.getElementById('watita-viaje');
  const page = root.querySelector('#wt-page'),
    logo = root.querySelector('#wt-emblem');
  const announce = (msg) => {
    root.querySelector('#wt-announce').textContent = msg;
  };
  const ID = 'watita-viaje-demo-1';
  const $ = (sel) => page.querySelector(sel);
  // Los íconos están incluidos para poder abrir la demo sin internet.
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
  const samples = [
    { key: 'p0', v: 1, owner: 'luna.ec', title: 'La laguna al revés' },
    { key: 'p1', v: 2, owner: 'celin', title: 'Un cable hasta Saturno' },
    { key: 'p2', v: 3, owner: 'maria.ec', title: 'El último vagón' },
  ];
  const titles = [
    'El callejón que volaba',
    'Globos sobre el agua',
    'Próxima parada, Saturno',
    'Un vagón en el cielo',
  ];
  const two = (n) => String(Math.floor(n)).padStart(2, '0');
  const clock = (t) => two((t / 3600) % 24) + ':' + two((t / 60) % 60);
  const short = (t) => two(t / 60) + ':' + two(t % 60);
  const remaining = (t) => {
    const m = Math.max(1, Math.ceil((t.start + 86400 - now()) / 60)),
      hours = Math.floor(m / 60);
    return [hours ? hours + ' h' : '', m % 60 ? (m % 60) + ' min' : ''].filter(Boolean).join(' ');
  };
  const valid = (v) => typeof v === 'string' && /^[a-z0-9_ñ][a-z0-9_ñ.]{1,17}$/.test(v);
  const fresh = () => ({ tag: ID, name: '', start: Date.now(), skip: 0, trips: [], likes: [], shared: [] });
  let state = fresh();
  // Los navegadores pueden bloquear el almacenamiento de archivos locales.
  // En ese caso el viaje sigue funcionando en memoria mientras la pestaña esté abierta.
  let previous;
  try {
    previous = JSON.parse(localStorage.getItem(ID));
  } catch {
    previous = null;
  }
  if (
    previous?.tag === ID &&
    valid(previous.name) &&
    Number.isFinite(previous.start) &&
    Number.isFinite(previous.skip) &&
    Array.isArray(previous.trips) &&
    previous.trips.every(
      (j) =>
        j &&
        Number.isFinite(j.start) &&
        Number.isFinite(j.end) &&
        Number.isInteger(j.turn) &&
        Number.isInteger(j.first) &&
        Number.isInteger(j.count) &&
        Array.isArray(j.times) &&
        j.times.every(Number.isFinite),
    ) &&
    ['likes', 'shared'].every(
      (list) =>
        Array.isArray(previous[list]) && previous[list].every((v) => /^(p[0-2]|m[0-9]{1,4})$/.test(v)),
    )
  )
    state = JSON.parse(JSON.stringify(previous));
  const save = () => {
    try {
      localStorage.setItem(ID, JSON.stringify(state));
    } catch {
      // Mantener el estado en memoria si el navegador no permite guardarlo.
    }
  };
  // Reloj simulado. El viaje comienza a las 21 h y los avisos duran tres minutos.
  const now = () => 75600 + state.skip + Math.max(0, (Date.now() - state.start) / 1000);
  const jump = (t) => {
    state.skip += Math.max(0, t - now());
  };
  const trip = () => state.trips[state.trips.length - 1];
  // El plazo de 24 horas corre desde el inicio, incluso si cierras antes.
  const newDay = () => !trip() || now() >= trip().start + 86400;
  const active = () => trip() && !trip().closed;
  const available = (t) =>
    t &&
    !t.closed &&
    t.turn < t.times.length &&
    now() >= t.times[t.turn] &&
    now() < t.times[t.turn] + 180 &&
    now() < t.end;
  // Durante el viaje se reserva la última toma hasta que llegue la siguiente.
  const mixKeys = (t) =>
    t ? Array.from({ length: Math.max(0, t.count - (t.closed ? 0 : 1)) }, (_, i) => 'm' + (t.first + i)) : [];
  const post = (k) =>
    samples.find((p) => p.key === k) || {
      key: k,
      owner: state.name,
      v: Number(k.slice(1)) % 4,
      title: titles[Number(k.slice(1)) % 4],
    };
  const own = (k) => k.startsWith('m');
  const feed = () => [...state.shared].reverse().concat(samples.map((p) => p.key));
  const avatar = (key, cls = '') => {
    const a = key && own(key) ? null : key;
    const frame = a || state.shared[state.shared.length - 1];
    return (
      '<span class="avatar ' +
      cls +
      '">' +
      (frame
        ? cc(post(frame).v, 'mix', 3, a ? 'Avatar de ' + post(a).owner : 'Tu avatar del segundo 3')
        : logoImg('')) +
      '</span>'
    );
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
  };
  function mount(html, caption) {
    stop();
    page.innerHTML = html;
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
      '<nav class="navigation" aria-label="Red social">' +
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
        cc(0, 'intro') +
        '</div>' +
        logoImg('hero-logo') +
        '<div class="join"><div class="intro"><span class="label lime">Un viaje al día</span><h1 class="title">¿Cómo te llamamos?</h1></div>' +
        '<div class="name"><span aria-hidden="true">@</span><input id="wt-name" aria-label="Nombre de usuario" placeholder="tu_usuario" inputmode="text" maxlength="20" autocapitalize="none" spellcheck="false" autocomplete="off" enterkeyhint="go">' +
        btn('pick', i('dices', 21), '', 'Sugerir nombre de usuario') +
        '</div>' +
        '<div role="alert" class="error" id="wt-problem" hidden></div>' +
        btn('enter', 'Crear mi perfil', 'cta wide') +
        '<p class="muted small">Perfil de prueba · Solo en esta demo</p></div></div>',
      'Elige un nombre de usuario para entrar a WATITA',
    );
  }
  function register() {
    const input = $('#wt-name');
    const value = input.value.trim().toLowerCase().replace(/^@/, '');
    const err = $('#wt-problem');
    if (
      !valid(value) ||
      value.endsWith('.') ||
      value.includes('..') ||
      [...samples.map((p) => p.owner), 'watita'].includes(value)
    ) {
      err.textContent = !value
        ? 'Escribe tu nombre o toca los dados.'
        : !valid(value) || value.endsWith('.') || value.includes('..')
          ? 'Usa de 2 a 18 letras, números, puntos o guiones bajos.'
          : 'Ese nombre ya está ocupado en la demo.';
      err.hidden = false;
      input.setAttribute('aria-invalid', 'true');
      input.focus();
      return;
    }
    state.name = value;
    state.start = Date.now();
    save();
    go('profile');
  }
  function profile() {
    const t = trip(),
      ready = available(t);
    const title = active()
      ? ready
        ? '¡Es tu momento!'
        : 'Viaje activo'
      : newDay()
        ? 'Iniciar viaje'
        : 'Ver mi viaje';
    const flag = active()
      ? ready
        ? 'OK para grabar · Un solo intento'
        : 'El portal está cerrado por ahora'
      : newDay()
        ? 'Una oportunidad cada 24 horas.'
        : t.count
          ? t.count + (t.count === 1 ? ' momento' : ' momentos') + ' · Viaje terminado'
          : 'Viaje terminado';
    const glyph = active()
      ? ready
        ? 'camera'
        : 'lock-keyhole'
      : newDay()
        ? 'plus'
        : t.count
          ? 'play'
          : 'lock-keyhole';
    const action = active() ? 'resume' : newDay() ? 'go-plan' : 'archive-0';
    const stats = [state.trips.length, state.shared.length, state.likes.length]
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
      '</h1><div class="small muted">' +
      (state.shared.length ? 'Avatar del segundo 3' : 'Perfil de WATITA') +
      '</div></div></div><div class="stats">' +
      stats +
      '</div></div>';
    const portal = hero(
      glyph === 'lock-keyhole' ? 'locked' : 'gate',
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
    const recent =
      !active() && !newDay()
        ? '<div class="foot">' +
          btn(
            'check-lock',
            i('lock-keyhole', 16) + ' Próximo viaje a las ' + clock(t.start + 86400),
            'soft wide',
          ) +
          '<div id="lock-alert" class="feedback" role="status" hidden></div></div>'
        : '';
    let history = '';
    const historyOffset = t && newDay() ? 0 : 1;
    if (state.trips.length > historyOffset || state.shared.length || (active() && t.count > 1)) {
      history =
        '<div class="foot v">' +
        (state.shared.length ? btn('posted', i('globe', 17) + ' Mis publicaciones', 'soft wide') : '') +
        (active() && t.count > 1 ? btn('past', i('play', 17) + ' Mezclas disponibles', 'soft wide') : '') +
        state.trips
          .slice()
          .reverse()
          .slice(historyOffset)
          .map((old, j) =>
            btn(
              'archive-' + (j + historyOffset),
              'Viaje ' +
                (state.trips.length - historyOffset - j) +
                ' · ' +
                old.count +
                (old.count === 1 ? ' toma' : ' tomas'),
              'soft wide',
            ),
          )
          .join('') +
        '</div>';
    }
    return info + portal + recent + history;
  }
  function setup() {
    mount(
      top('Nuevo viaje') +
        hero('gate', '<span class="label lime">Una vez cada 24 horas</span>') +
        '<div class="sheet expand"><h1 class="title center">¿Cuánto durará tu viaje?</h1><div class="durations" role="group" aria-label="Duración del viaje">' +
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
        note('bell-ring', 'Graba ahora. WATITA elige cuándo volver a avisarte.') +
        note('timer', 'Cada aviso dura 3 minutos y permite una sola toma de 5 segundos.') +
        btn('begin', 'Iniciar viaje', 'cta wide') +
        '</div>',
      'Elige la duración del viaje',
    );
  }
  // Se guarda el calendario de avisos una sola vez por viaje.
  function begin() {
    if (!newDay() || active()) return go('profile');
    const start = Math.floor(now()),
      len = duration * 3600,
      n = duration === 1 ? 3 : 4;
    const times = [start];
    for (let j = 1; j < n; j++) times.push(start + Math.round(((j - 0.23 + 0.45 * Math.random()) * len) / n));
    const first = state.trips.reduce((a, z) => a + z.count, 0);
    state.trips.push({ start, end: start + len, times, first, turn: 0, count: 0, closed: false });
    save();
    go('offer');
  }
  function offer() {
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
        btn('ok', i('camera') + ' OK, grabar 5 s', 'cta wide') +
        '<div class="small muted">Cámara trasera simulada</div><div class="flex between">' +
        btn('skip', 'Dejar pasar el aviso', 'link') +
        btn('end', 'Terminar viaje', 'link') +
        '</div></div>',
      prompt,
    );
  }
  // Cuenta atrás de 3 segundos y toma simulada de 5 segundos.
  function capture() {
    if (view !== 'offer' || !available(trip())) return;
    const t = trip(),
      variant = (t.first + t.count) % 4;
    view = 'record';
    cameraStart = performance.now();
    turnSeen = t.turn;
    mount(
      '<div class="art camera">' +
        cc(variant, 'raw', 0, 'Cámara trasera de demostración') +
        '<span class="live" id="rec-label">Trasera · Simulación</span><div class="reticle time" id="wt-digit">3</div><div id="rec-footer" class="wide center v">' +
        btn('cancel', 'Cancelar cuenta atrás', 'soft wide') +
        '</div></div>',
      'Cuenta atrás de tres segundos',
    );
    const key = mediaId;
    let last = -1,
      begun = false;
    function step(stamp) {
      if (key !== mediaId || view !== 'record') return;
      const sec = Math.max(0, (stamp - cameraStart) * 0.001);
      if (sec < 3) {
        $('#wt-digit').textContent = String(3 - Math.floor(sec));
      } else {
        if (!begun) {
          begun = true;
          t.turn++;
          save();
          $('#wt-digit').textContent = '';
          $('#rec-label').classList.add('red');
          $('#rec-footer').innerHTML =
            '<div class="bar"><div id="rec-progress"></div></div><span class="small">Grabación simulada · 5 segundos</span>';
          announce('Grabando cinco segundos');
        }
        if (sec >= 8) {
          t.count++;
          save();
          if (now() >= t.end) return finish();
          return t.count > 1 ? showCollection(mixKeys(t), t.count - 2, 'wait', true) : go('wait');
        }
        if (stamp - last >= 48 || last === -1) {
          last = stamp;
          const pos = sec - 3;
          $('#rec-label').textContent = 'REC · 0:0' + Math.floor(pos) + ' / 0:05';
          $('#rec-progress').style.width = pos * 20 + '%';
          if (!prefersLess()) paint($('canvas'), variant, pos, 'raw');
        }
      }
      frame = requestAnimationFrame(step);
    }
    frame = requestAnimationFrame(step);
  }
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
        (warning || 'Disfruta la noche. Yo te aviso cuando sea el momento.') +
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
        'Se cancelarán los avisos. El próximo viaje se abrirá 24 horas después del inicio de este.</p>' +
        btn('finish', 'Sí, terminar viaje', 'cta wide') +
        btn('go-' + earlyFrom, 'Seguir viajando', 'link wide') +
        '</div>',
      'Confirmar cierre del viaje',
    );
  }
  function finish() {
    const t = trip();
    if (!active()) return go('profile');
    t.closed = true;
    t.closedAt = now();
    save();
    if (!t.count) return go('complete');
    showCollection(mixKeys(t), t.count - 1, 'complete', true);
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
        (t.count ? btn('archive-0', i('play', 17) + ' Ver viaje completo', 'cta wide') : '') +
        note(
          'lock-keyhole',
          'Próximo viaje a las ' + clock(t.start + 86400) + '. Se abre 24 horas después del inicio.',
        ) +
        btn('go-profile', 'Ir a mi perfil', 'soft wide') +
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
  function activity() {
    const liked = state.likes.slice().reverse(),
      shared = state.shared.slice().reverse();
    if (!liked.length && !shared.length) return empty('activity');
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
                  cc(p.v) +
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
    return '<div class="sheet">' + entries(shared, 'Compartidas') + entries(liked, 'Me gusta') + '</div>';
  }
  const liked = (k) => state.likes.includes(k),
    published = (k) => state.shared.includes(k);
  const caption = () =>
    published(current) ? 'Compartida en Todo' : own(current) ? 'Solo para ti' : 'WATITA';
  const autoNext = () => view === 'player' && story && pageN < collection.length - 1;
  function movie() {
    const p = post(current),
      isOwn = own(current);
    return (
      '<div class="shelf"><figure class="art movie ' +
      (view === 'player' ? 'tall' : '') +
      '">' +
      cc(p.v, 'mix', position, p.title + ', video simulado de 5 segundos') +
      '<div class="flex between"><div class="flex grow">' +
      avatar(current, 'pic-small') +
      '<span class="short">@' +
      p.owner +
      '</span></div><span class="live time" id="wt-sec">0:05</span></div>' +
      btn('play', i('play', 23), 'videoplay', 'Reproducir') +
      '<figcaption class="v"><div class="v no-gap"><span class="small">' +
      (isOwn ? caption() : 'Viaje de @' + p.owner) +
      '</span><h2 class="subtitle">' +
      p.title +
      '</h2></div><div class="bar"><div id="wt-time"></div></div></figcaption></figure></div>' +
      '<div class="action-row">' +
      btn(
        'love',
        i('heart', 18) + (liked(current) ? 'Te gusta' : 'Me gusta'),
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
        ' Compartida en Todo · Avatar actualizado</div>'
      );
    if (question && liked(current))
      return (
        '<div class="v share"><h3 class="subtitle">¿Compartir en Todo?</h3><p class="small muted">El segundo 3 será tu nuevo avatar en la demo.</p><div class="flex">' +
        btn('publish', i('send', 16) + ' Compartir', 'cta grow') +
        btn('private', 'Solo para mí', 'link grow') +
        '</div></div>'
      );
    if (liked(current))
      return (
        '<div class="flex between"><span class="small muted">' +
        (savedPrivately ? 'Guardada en privado' : 'Solo para ti') +
        '</span>' +
        btn('ask-share', i('send', 16) + ' Compartir', 'mini') +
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
    if (redraw) paint($('.movie>canvas'), post(current).v, position, 'mix');
  }
  function play() {
    if (playing) {
      stop();
      setPlayButton();
      return;
    }
    if (position >= 4.98) position = 0;
    let start = performance.now() - position * 1000,
      token = ++mediaId;
    playing = true;
    lastFrame = -1;
    setPlayButton();
    function step(stamp) {
      if (token !== mediaId || !playing) return;
      if (stamp - lastFrame >= 50 || lastFrame < 0) {
        lastFrame = stamp;
        position = Math.min(5, Math.max(0, (stamp - start) / 1000));
        updateFrame(true);
        if (position >= 5) {
          playing = false;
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
              : 'Video';
      const nextText =
        origin === 'complete' ? 'Ver cierre del viaje' : origin === 'wait' ? 'Nos vemos luego' : 'Volver';
      html =
        top(label, origin) +
        movie() +
        '<div class="foot v">' +
        sharePanel() +
        btn('go-' + origin, nextText, 'cta wide') +
        '</div>';
    } else {
      html = mast() + nav() + banner() + movie();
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
    if (collection.length < 2) return;
    pageN = (pageN + delta + collection.length) % collection.length;
    mediaView(true);
  }
  function toggleLove() {
    const found = liked(current),
      resume = playing;
    if (found) state.likes = state.likes.filter((k) => k !== current);
    else state.likes.push(current);
    save();
    if (view === 'favorites' && found) {
      collection = state.likes.slice().reverse();
      if (!collection.length) return go('favorites');
      pageN = Math.min(pageN, collection.length - 1);
      return mediaView(true);
    }
    question = !found && own(current) && !published(current);
    savedPrivately = false;
    mediaView(resume && !question, true);
    announce(found ? 'Se quitó de Favoritas' : 'En Favoritas');
  }
  // Compartir solo afecta al perfil y al feed de esta demo.
  function publish() {
    if (!question || !own(current) || !liked(current) || published(current)) return;
    state.shared.push(current);
    question = false;
    save();
    mediaView(false, true);
    announce('Compartida en esta demo. Se actualizó tu avatar con el segundo tres.');
  }
  function go(target) {
    const t = trip();
    if ((target === 'plan' || target === 'offer' || target === 'wait') && active() && now() >= t.end)
      return finish();
    if (target === 'plan' && !newDay()) target = 'profile';
    if ((target === 'wait' || target === 'offer') && active()) target = available(t) ? 'offer' : 'wait';
    if ((target === 'wait' || target === 'offer' || target === 'end') && !active()) target = 'profile';
    view = target;
    if (!state.name || view === 'login') {
      view = 'login';
      return login();
    }
    if (social.includes(view)) {
      if (view === 'all' || view === 'favorites') {
        collection = view === 'all' ? feed() : state.likes.slice().reverse();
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
  function tick() {
    if (!page.isConnected) {
      clearInterval(clockId);
      stop();
      return;
    }
    page.querySelectorAll('[data-clock]').forEach((n) => {
      n.textContent = clock(now());
    });
    const t = trip();
    if (!active() || view === 'record') {
      if (view === 'profile' && newDay() && $('#lock-alert')) go('profile');
      return;
    }
    if (now() >= t.end) return finish();
    let missed = false;
    while (t.turn < t.times.length && now() >= t.times[t.turn] + 180) {
      t.turn++;
      missed = true;
    }
    if (missed) {
      save();
      if (view === 'offer') {
        warning = 'El aviso venció. Tendrás que esperar al próximo turno.';
        return go('wait');
      }
      if (social.includes(view)) return go(view);
    }
    if (available(t)) {
      const timer = $('[data-deadline]');
      if (timer) timer.textContent = short(Math.ceil(t.times[t.turn] + 180 - now()));
      if (view === 'wait' || (social.includes(view) && modeBefore !== t.times[t.turn])) {
        modeBefore = t.times[t.turn];
        return go('offer');
      }
      modeBefore = t.times[t.turn];
    }
  }
  const suggestions = ['orbita.ec', 'luna_verde', 'callejon5', 'viajero.01', 'toma_cinco'];
  let suggestion = 0;
  page.addEventListener('keydown', (e) => {
    if (view === 'login' && e.target.id === 'wt-name' && e.key === 'Enter' && !e.isComposing) {
      e.preventDefault();
      register();
    }
  });
  page.addEventListener('input', (e) => {
    if (view === 'login') {
      $('#wt-problem').hidden = true;
      e.target.removeAttribute('aria-invalid');
    }
  });
  page.addEventListener('click', (e) => {
    const button = e.target.closest('button[data-do]');
    if (!button || button.disabled || !page.contains(button)) return;
    const action = button.dataset.do,
      t = trip();
    if (action === 'enter' && view === 'login') return register();
    if (action === 'pick') {
      const field = $('#wt-name');
      field.value = suggestions[suggestion++ % suggestions.length];
      field.removeAttribute('aria-invalid');
      $('#wt-problem').hidden = true;
      return;
    }
    if (action.startsWith('tab-')) return go(action.slice(4));
    if (action.startsWith('go-')) {
      if (view === 'offer' && active()) modeBefore = t.times[t.turn];
      return go(action.slice(3));
    }
    if (action.startsWith('hours-')) {
      duration = Number(action.slice(6));
      page.querySelectorAll('.duration').forEach((b) => b.setAttribute('aria-pressed', String(b === button)));
      return;
    }
    if (action === 'begin') return begin();
    if (action === 'resume') return go('wait');
    if (action === 'ok') return capture();
    if (action === 'cancel' && view === 'record' && turnSeen === t.turn) return go('offer');
    if (action === 'skip' && view === 'offer' && available(t)) {
      jump(t.times[t.turn] + 180);
      t.turn++;
      warning = 'Dejaste pasar el aviso. Esta oportunidad ya terminó.';
      save();
      return go('wait');
    }
    if (action === 'jump' && view === 'wait' && active()) {
      if (available(t)) return go('offer');
      if (t.turn < t.times.length) {
        jump(t.times[t.turn]);
        save();
        return go('offer');
      }
      jump(t.end);
      return finish();
    }
    if (action === 'blocked') {
      const hint = $('#wait-text');
      hint.textContent = 'Todavía no es tu momento. La cámara solo se abre con un aviso.';
      hint.className = 'feedback';
      announce(hint.textContent);
      return;
    }
    if (action === 'check-lock') {
      const hint = $('#lock-alert');
      hint.hidden = false;
      hint.textContent = 'Ya hiciste tu viaje. Tiempo para el siguiente · ' + remaining(t);
      return;
    }
    if (action === 'end') {
      earlyFrom = view;
      return go('end');
    }
    if (action === 'finish') return finish();
    if (action.startsWith('archive-')) {
      const j = state.trips[state.trips.length - 1 - Number(action.slice(8))];
      return j?.count ? showCollection(mixKeys(j), 0, 'profile', false, true) : go('complete');
    }
    if (action === 'past') return showCollection(mixKeys(t), 0, 'profile', false, true);
    if (action === 'posted') return showCollection(state.shared.slice().reverse(), 0, 'profile');
    if (action.startsWith('watch-')) return showCollection([action.slice(6)], 0, 'activity');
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
  if (active() && now() >= trip().end) finish();
  else go(view);
  clockId = setInterval(tick, 500);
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
