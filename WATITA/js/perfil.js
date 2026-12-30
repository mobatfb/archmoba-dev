// Simulador de WATITA. Los perfiles y su historial pertenecen a este navegador.
function setupProfiles(clips, feed) {
  const byId = id => document.getElementById(id);
  const social=feed.social;
  // Los nombres antiguos solo se conservan para recuperar datos locales de la demo anterior.
  const legacyPeople = {
    bryan: ['Bryan Paredes','bryan.paredes','BP','gmail.com'],
    sol: ['Sol Andrade','sol.andrade','SA','example.com'],
    nico: ['Nico Rivera','nico.rivera','NR','example.com'],
    ana: ['Ana Vega','ana.vega','AV','example.com']
  };
  const people = { ...legacyPeople };
  const dialog = byId('profile'), account = byId('account'), title = byId('profileTitle');
  const pages = [byId('signIn'), byId('myProfile')];
  const items = byId('profileItems'), tabs = [...dialog.querySelectorAll('nav button')];
  const key = 'watita.demo.profiles.v1';
  let current = '', legacyCurrent = '', data = {}, timer, pending, preview, resumePreview;
  const valid = id => Object.prototype.hasOwnProperty.call(people, id);
  const accountId = id => typeof id === 'string' && /^[a-f0-9]{32}$/.test(id);
  try {
    const saved = JSON.parse(localStorage.getItem(key));
    for (const [id, profile] of Object.entries(saved?.people || {})) {
      if (accountId(id) && Array.isArray(profile) && profile.length === 4 && profile.every(value => typeof value === 'string')) people[id] = profile;
    }
    if (Object.prototype.hasOwnProperty.call(legacyPeople, saved?.legacyCurrent || saved?.current))
      legacyCurrent = saved.legacyCurrent || saved.current;
    for (const [id, record] of Object.entries(saved?.data || {})) {
      if ((valid(id) || accountId(id)) && Array.isArray(record?.videos) && Array.isArray(record?.favorites) && Array.isArray(record?.events)) data[id] = record;
    }
  } catch { byId('storageWarning').hidden = false; }
  function registerAccount(account) {
    if (!account || !accountId(account.id) || typeof account.email !== 'string' || typeof account.username !== 'string') return false;
    const id = account.id, name = account.name || account.username || 'Usuario';
    const initials = name.trim().split(/\s+/).map(part => part.charAt(0)).join('').slice(0,2).toUpperCase() || 'U';
    people[id] = [name, account.username, initials, account.email.split('@')[1] || ''];
    // Transferir el perfil anterior de este navegador una sola vez.
    const matching = Object.keys(legacyPeople).find(old => {
      const [, alias, , domain] = legacyPeople[old];
      return alias + '@' + domain === account.email && data[old];
    });
    const previous = matching || legacyCurrent;
    if (!data[id] && previous && data[previous]) {
      data[id] = data[previous];
      data[id].name ||= legacyPeople[previous][0];
      delete data[previous];
      for (const record of Object.values(data)) {
        for (const event of record.events) if (event.actor === previous) event.actor = id;
        if (Array.isArray(record.following)) record.following = record.following.map(value => value === previous ? id : value);
      }
    }
    legacyCurrent = '';
    current=id;
    const h=historyFor(id),remote=social.state.profiles?.[id];if(remote){h.name=remote.name;h.username=remote.username||account.username;h.photo=remote.photo||'';}
    save();
    return true;
  }
  registerAccount(feed.initialAccount);
  function historyFor(id) {
    return data[id] ||= { videos: [], favorites: [], events: [] };
  }
  function save() {
    clearTimeout(timer);
    timer = null;
    try { localStorage.setItem(key, JSON.stringify({ current, legacyCurrent, people, data })); }
    catch { byId('storageWarning').hidden = false; }
  }
  function flush() { if (timer) save(); }
  window.addEventListener('pagehide', flush);
  document.addEventListener('visibilitychange', () => { if (document.hidden) flush(); });
  function activity(h, clip, kind, actor) {
    const last = h.events[0], now = Date.now();
    if (kind !== 'post' && last?.kind === kind && last.actor === actor && last.clip === clip && now - last.time < 2000) {
      last.count++;
      last.time = now;
    } else h.events.unshift({ kind, clip, actor, time: now, count: 1 });
    h.events.splice(60);
  }
  function record(id, clip, kind) {
    const h = historyFor(id), list = kind === 'post' ? h.videos : h.favorites;
    const index = list.indexOf(clip);
    if (index >= 0) list.splice(index, 1);
    list.unshift(clip);
    activity(h, clip, kind, id);
    if (kind === 'like') {
      for (const [owner, profile] of Object.entries(data)) {
        if (owner !== id && profile.videos.includes(clip)) activity(profile, clip, 'received', id);
      }
    }
    if (kind === 'post') save();
    else {
      clearTimeout(timer);
      timer = setTimeout(save, 2000);
    }
  }
  function icon() {
    account.classList.toggle('signed', !!current);
    account.querySelector('span').hidden = !current;
    const face = account.querySelector('span');
    face.textContent = current ? people[current][2] : '';
    const photo = current && historyFor(current).photo;
    if (photo?.startsWith('data:image/jpeg;base64,')) {
      const image = node('img');
      image.alt = '';
      image.src = photo;
      face.replaceChildren(image);
    }
    account.setAttribute('aria-label', current ? 'Mi perfil, ' + people[current][0] : 'Iniciar sesión');
    queueMicrotask(() => feed.refreshActions());
  }
  function page(n, heading) {
    pages.forEach((p, i) => p.hidden = i !== (n === 2 ? 1 : 0));
    dialog.classList.toggle('fullProfile', n === 2);
    byId('closeProfile').setAttribute('aria-label', n === 2 ? 'Volver a los videos' : 'Cerrar');
    title.textContent = heading;
    if (!dialog.open) dialog.showModal();
    dialog.scrollTop = 0;
    title.focus({ preventScroll: true });
  }
  function close(author) {
    if (!dialog.open) return;
    dialog.close();
    ++otpGeneration;
    clearTiles();
    if (pending) {
      const done = pending;
      pending = null;
      if (resumePreview) preview.play().catch(() => {});
      preview = null;
      done(author || '');
    } else if (!searchView.open && !authorProfile.open && !viewer.open) feed.resume();
  }
  function enter() {
    byId('loginReason').textContent = pending ? 'Ingresa con tu correo para continuar.' :
      'Accede con tu correo electrónico y un código.';
    resetOtp();
    page(0, 'Iniciar sesión');
  }
  function node(tag, label, cls) {
    const el = document.createElement(tag);
    if (label) el.textContent = label;
    if (cls) el.className = cls;
    return el;
  }
  function viewBadge(clip) {
    if (social.state.privateClips?.[clip]) return document.createDocumentFragment();
    const badge = node('span', '', 'tileViews'), label = node('span');
    const like = node('span', '', 'tileStat'), heart = node('span','♥','tileHeart'), value = node('span');
    const {count, label:likeLabel} = feed.likeDisplay(clip);
    value.dataset.likeClip = clip;
    value.textContent = likeLabel;
    value.title = count + ' Me gusta';
    value.setAttribute('aria-label', count + ' Me gusta');
    like.append(heart,value);
    const view = node('span','','tileStat');
    view.append(node('span','▶'),label);
    badge.append(view,like);
    feed.bindViews(label, clip);
    return badge;
  }
  // La cuadrícula no monta reproductores. Dos lectores fuera del DOM extraen
  // fotogramas y liberan sus recursos al cerrar el perfil o cambiar de pestaña.
  const covers = new Map(), jobs = [], active = new Map();
  let thumbnailModule;
  // Animar al entrar en pantalla, incluso si la portada está en caché.
  const coverObserver = typeof IntersectionObserver === 'function' ? new IntersectionObserver(entries => {
    for (const entry of entries) {
      if (!entry.isIntersecting) continue;
      coverObserver.unobserve(entry.target);
      loadCover(entry.target);
    }
  }) : null;
  function cancelThumbnails(root) {
    for (const frame of root.querySelectorAll('.coverPortal')) {
      coverObserver?.unobserve(frame);
      const image = frame.firstElementChild;
      image.onload = image.onerror = null;
      frame.dataset.cover = 'stopped';
    }
    for (let i = jobs.length - 1; i >= 0; --i) if (root.contains(jobs[i].image)) jobs.splice(i, 1);
    for (const [controller, image] of active) if (root.contains(image)) controller.abort();
  }
  function clearTiles() {
    cancelThumbnails(items);
    items.replaceChildren();
  }
  async function saveLegacyThumbnail(clip, blob) {
    if (!canManage(clip) || !feed.token) return;
    const owner = historyFor(current);
    const body = new FormData();
    body.append('action', 'thumbnail');
    body.append('clip', clip);
    body.append('owner_key', owner.keys[clip]);
    body.append('thumbnail', blob, 'miniatura.jpg');
    try {
      const response = await fetch('index.php', { method:'POST', credentials:'same-origin',
        headers:{ 'X-Watita-Token':feed.token, 'Accept':'application/json' }, body });
      const result = await response.json();
      if (response.ok && result.ok && result.details) feed.updateClip(clip, result.details);
    } catch { /* Se conserva la miniatura local mientras no haya conexión. */ }
  }
  function pump() {
    if (viewer.open) return; // El reproductor tiene prioridad sobre los lectores de miniaturas.
    while (active.size < 2 && jobs.length) {
      const { image, clip } = jobs.shift();
      if (!image.isConnected || image.parentElement?.dataset.cover !== 'loading') continue;
      if (covers.has(clip)) {
        image.src = covers.get(clip);
        continue;
      }
      const controller = new AbortController();
      active.set(controller, image);
      thumbnailModule ||= import('./miniatura.js?v=1');
      thumbnailModule.then(({ makeThumbnail }) => makeThumbnail(feed.mediaUrl(clip), controller.signal)).then(blob => {
        if (controller.signal.aborted) return;
        // Dos listas pueden pedir el mismo fotograma mientras se abre un perfil.
        if (covers.has(clip)) {
          image.src = covers.get(clip);
          return;
        }
        const url = URL.createObjectURL(blob);
        covers.set(clip, url);
        image.src = url;
        if (covers.size > 48) {
          const first = covers.keys().next().value;
          URL.revokeObjectURL(covers.get(first));
          covers.delete(first);
        }
        if(!social.state.privateClips?.[clip])saveLegacyThumbnail(clip, blob);
      }).catch(() => {
        if (!controller.signal.aborted) coverUnavailable(image);
      }).finally(() => { active.delete(controller); pump(); });
    }
  }
  function suspendThumbnails() {
    for (const [controller,image] of active) {
      const clip = image.dataset.thumbnailClip;
      if (!controller.signal.aborted && image.isConnected && clip) jobs.unshift({image,clip});
      controller.abort();
    }
  }
  function coverUnavailable(image) {
    const frame = image.parentElement;
    if (frame?.dataset.cover !== 'loading') return;
    image.onload = image.onerror = null;
    frame.dataset.cover = 'unavailable';
    image.src = 'assets/watita.webp';
  }
  function loadCover(frame) {
    if (!frame.isConnected || frame.dataset.cover !== 'waiting') return;
    const image = frame.firstElementChild, clip = image.dataset.thumbnailClip;
    const details = feed.details(clip), cover = details?.thumbnail;
    frame.dataset.cover = 'loading';
    image.onload = async () => {
      // Esperar a que el navegador pueda pintar la imagen, también en WebView.
      try { await image.decode?.(); } catch { /* Algunos WebView rechazan decode() tras cargar. */ }
      if (!frame.isConnected || frame.dataset.cover !== 'loading') return;
      if (!image.naturalWidth) return coverUnavailable(image);
      image.onload = image.onerror = null;
      if (matchMedia('(prefers-reduced-motion: reduce)').matches) {
        frame.dataset.cover = 'ready';
        return;
      }
      const finish = () => {
        if (frame.dataset.cover === 'opening') frame.dataset.cover = 'ready';
      };
      image.addEventListener('animationend', finish, {once:true});
      image.addEventListener('animationcancel', finish, {once:true});
      frame.dataset.cover = 'opening';
    };
    function extract() {
      if (!frame.isConnected || frame.dataset.cover !== 'loading') return;
      image.onerror = () => coverUnavailable(image);
      const cached = covers.get(clip);
      if (cached) image.src = cached;
      else {
        jobs.push({image, clip});
        pump();
      }
    }
    if (social.state.privateClips?.[clip] && cover) {
      image.onerror = () => coverUnavailable(image);
      image.src = cover;
    } else if (typeof cover === 'string' && /^uploads\/[a-f0-9]{64}\.jpg$/.test(cover)) {
      image.onerror = extract;
      image.src = /^[a-f0-9]{16}$/.test(details.version || '') ? cover + '?v=' + details.version : cover;
    } else extract();
  }
  function thumbnail(clip) {
    const frame = node('span', '', 'coverPortal'), image = node('img');
    frame.setAttribute('aria-hidden', 'true');
    frame.dataset.cover = 'waiting';
    image.dataset.thumbnailClip = clip;
    image.alt = '';
    image.draggable = false;
    image.decoding = 'async';
    frame.append(image);
    if (coverObserver) coverObserver.observe(frame);
    else queueMicrotask(() => loadCover(frame));
    return frame;
  }
  function render(tab) {
    const h = historyFor(current);
    const publicVideos=clips.filter(clip=>feed.details(clip)?.authorId===current);
    const privateVideos=Object.keys(social.state.privateClips||{});
    const lists=[[...new Set([...h.videos,...publicVideos,...privateVideos])],[...new Set([...h.favorites,...(social.state.favorites||[])])],h.events].map((list,i)=>
      list.filter(e=>{const clip=typeof e==='string'?e:e.clip;return (i===0&&privateVideos.includes(clip))||(clips.includes(clip)&&!social.state.hidden?.includes(clip));}));
    tabs.forEach((btn, i) => {
      btn.setAttribute('aria-pressed', String(i === tab));
      btn.setAttribute('aria-label', btn.textContent.trim() + ', ' + lists[i].length);
    });
    const owner = current;
    feed.countLikes(lists[0]).then(total => {
      if (owner === current) byId('postLikes').textContent = total.toLocaleString('es-EC');
    });
    clearTiles();
    items.className = tab === 2 ? 'timeline' : 'tiles';
    if (tab === 2) items.append(node('h2','Actividad reciente'));
    const list = lists[tab];
    const sequence = list.map(item => tab === 2 ? item.clip : item);
    if (!list.length) {
      items.append(node('p', ['Tus videos publicados aparecerán aquí.', 'Los videos que te gusten aparecerán aquí.',
        'Aquí verás tus publicaciones y los Me gusta que des.'][tab], 'empty'));
      const explore = node('button', 'Explorar videos', 'explore');
      explore.onclick = () => close();
      items.append(explore);
      return;
    }
    let offset = 0;
    function more() {
      const end = Math.min(offset + 9, list.length);
      for (; offset < end; offset++) {
        const entry = list[offset], clip = tab === 2 ? entry.clip : entry;
        const index = offset;
        const button = node('button');
        button.onclick = () => showClip(clip, tab, '', sequence, index);
        if (tab === 2) {
          const post = entry.kind === 'post';
          const action = entry.kind === 'received' && valid(entry.actor)
            ? 'A ' + people[entry.actor][0] + ' le gustó tu video' : 'Diste Me gusta';
          const copy = node('span', post ? 'Publicaste un video' : action + (entry.count > 1 ? ' × ' + entry.count : ''));
          copy.append(node('small', new Date(entry.time).toLocaleString('es-EC', { dateStyle:'medium', timeStyle:'short' })));
          button.append(node('b', post ? '▶︎' : '♥︎', post ? 'posted' : 'liked'), copy, node('span','›'));
        } else {
          button.setAttribute('aria-label', 'Reproducir video ' + (offset + 1));
          button.append(thumbnail(clip), viewBadge(clip));
          if(social.state.privateClips?.[clip]){button.classList.add('privateTile');button.append(node('span','Privado','privateLabel'));}
        }
        items.append(button);
      }
      if (offset < list.length) {
        const next = node('button','Ver más','explore');
        next.onclick = () => { next.remove(); more(); };
        items.append(next);
      }
    }
    more();
  }
  const sheet = byId('profileSheet');
  const nameOf = id => data[id]?.name || people[id]?.[0] || 'Usuario';
  const viewer = byId('clipPreview'), movie = viewer.querySelector('video');
  const notice = viewer.querySelector(':scope > p');
  let viewedClip = '', viewedTab = 0, previewList = [], previewIndex = 0, previewName = '', previewContext = '', previewGeneration = 0;
  const previewStill = byId('previewStill');
  const previewSlide = watitaSlide();
  const dragFrames = watitaDragPreview(viewer, previewStill);
  let previewDragFraction = 0;
  let previewSlideDirection = '';
  let previewViewPending = false, previewStartTimer = null, neighborTimer = null, previewStartAttempts = 0;
  const previewHearts = byId('previewHearts'), previewWaves = byId('previewWaves');
  const holdDelay = 250, tapTolerance = 14;
  let swipeStart = null, heldPointer = null, previewReturn = false, likeLoginPending = false;
  const actionDialog = byId('clipActionDialog'), actionForm = byId('clipActionForm');
  const actionTitle = byId('clipActionTitle'), actionMessage = byId('clipActionMessage');
  const clipDescription = byId('editClipDescription'), shareLink = byId('shareClipLink');
  let actionMode = '', managing = false, editedVideo = null, feedActionActive = false;
  let commentsLoginPending = false;
  const canManage = clip => !social.state.privateClips?.[clip] && !!current && historyFor(current).videos.includes(clip) && !!historyFor(current).keys?.[clip];
  actionDialog.addEventListener('cancel', event => { if (managing) event.preventDefault(); });
  actionDialog.addEventListener('close', () => endFeedAction());
  const audio = byId('sound').cloneNode(true);
  audio.id = 'clipSound';
  viewer.querySelector('header').append(audio);
  function soundOff(value) {
    movie.muted = value;
    audio.setAttribute('aria-pressed', String(!value));
    audio.title = value ? 'Activar sonido' : 'Silenciar';
    audio.setAttribute('aria-label', audio.title);
  }
  audio.onclick = () => soundOff(!movie.muted);
  async function playClip() {
    const generation = previewGeneration;
    if (!viewer.open || !movie.getAttribute('src') || movie.error) return;
    try { await movie.play(); }
    catch (error) {
      if (!viewer.open || generation !== previewGeneration || error.name === 'AbortError') return;
      if (error.name === 'NotAllowedError' && !movie.muted) {
        // En WebView el inicio con sonido puede ser rechazado; arrancar en silencio.
        soundOff(true);
        try { await movie.play(); return; } catch (fallback) { error = fallback; }
        if (!viewer.open || generation !== previewGeneration || error.name === 'AbortError') return;
      }
      if (error.name === 'NotAllowedError') notice.textContent = 'Toca para reproducir';
      else if (movie.error) notice.textContent = 'No se pudo reproducir este video.';
    }
  }
  function clearPreviewTimers() {
    clearTimeout(previewStartTimer);
    clearTimeout(neighborTimer);
    previewStartTimer = neighborTimer = null;
  }
  function recoverPreviewStart() {
    if (!previewViewPending || previewBlocked() || heldPointer !== null || swipeStart?.dragPaused || movie.error) return;
    playClip();
  }
  function retryPreviewStart(generation) {
    clearTimeout(previewStartTimer);
    if (generation !== previewGeneration || !viewer.open || !previewViewPending || previewStartAttempts >= 8) return;
    previewStartTimer = setTimeout(() => {
      if (generation !== previewGeneration || !viewer.open || !previewViewPending) return;
      previewStartAttempts++;
      recoverPreviewStart();
      retryPreviewStart(generation);
    }, previewStartAttempts < 2 ? 450 : 1000);
  }
  function showClip(clip, tab, publicName = '', sequence = [clip], index = 0, context = '') {
    viewedTab = tab;
    previewName = publicName;
    previewContext = context;
    if (!canPreview(clip)) return;
    previewList = sequence.slice();
    previewIndex = index;
    previewSlide.cancel();
    dragFrames.reset();
    previewStill.hidden = true;
    soundOff(feed.isMuted());
    if (!viewer.open) viewer.showModal();
    suspendThumbnails();
    displayClip(clip);
  }
  function holdPreviewFrame() {
    if (!previewStill.hidden || movie.readyState < 2 || !movie.videoWidth) return;
    try {
      const scale = Math.min(1, 1280 / Math.max(movie.videoWidth, movie.videoHeight));
      previewStill.width = Math.max(1, Math.round(movie.videoWidth * scale));
      previewStill.height = Math.max(1, Math.round(movie.videoHeight * scale));
      previewStill.getContext('2d').drawImage(movie, 0, 0, previewStill.width, previewStill.height);
      previewStill.hidden = false;
    } catch { /* El visor continúa si el navegador no permite capturar el fotograma. */ }
  }
  function updatePreviewLikes(clip, count, label) {
    for (const stat of document.querySelectorAll('[data-like-clip]')) {
      if (stat.dataset.likeClip !== clip) continue;
      stat.textContent = label;
      stat.title = count + ' Me gusta';
      stat.setAttribute('aria-label', count + ' Me gusta');
    }
    if (!viewer.open || viewedClip !== clip) return;
    byId('previewLikeCount').textContent = label;
    byId('previewLike').title = count + ' Me gusta';
    byId('previewLike').setAttribute('aria-label','Dar Me gusta. Total: ' + count);
  }
  function updatePreviewComments(clip, count) {
    if (!viewer.open || viewedClip !== clip) return;
    byId('previewCommentCount').textContent = String(count);
    byId('previewComment').title = count + ' comentarios';
    byId('previewComment').setAttribute('aria-label','Comentar. Total: ' + count);
  }
  function reactToPreview(x, y) {
    if (!viewer.open || !viewedClip || social.state.privateClips?.[viewedClip] ||
        social.state.hidden?.includes(viewedClip) || !feed.likeClip(viewedClip)) return;
    const heart = byId('previewLike').querySelector('.heart');
    feed.floatHeart(previewHearts, heart, x, y);
    if (heart.animate && !matchMedia('(prefers-reduced-motion: reduce)').matches)
      heart.animate([{transform:'scale(1)'},{transform:'scale(1.35)'},{transform:'scale(1)'}],{duration:230});
  }
  byId('previewLike').onclick = event => {
    const box = byId('previewLike').getBoundingClientRect();
    reactToPreview(event.detail ? event.clientX : box.left + box.width/2,
      event.detail ? event.clientY : box.top + box.height/2);
  };
  function requestLikeLogin() {
    if (dialog.open || likeLoginPending) return;
    const inViewer = viewer.open, generation = previewGeneration, wasPlaying = !movie.paused;
    likeLoginPending = true;
    if (inViewer) movie.pause();
    else feed.pause();
    preview = null;
    resumePreview = false;
    pending = () => {
      likeLoginPending = false;
      if (inViewer) {
        if (viewer.open && generation === previewGeneration) {
          byId('editClip').hidden = byId('deleteClip').hidden = !canManage(viewedClip);
          if (wasPlaying) playClip();
        }
      } else feed.resume();
    };
    enter();
    byId('loginReason').textContent = 'Inicia sesión para dar Me gusta.';
  }
  function displayClip(clip, direction = '', fraction = 0) {
    clearPreviewTimers();
    watitaFirstFrames.cancelPending();
    previewStartAttempts = 0;
    previewSlideDirection = direction;
    previewDragFraction = fraction;
    if (!fraction) dragFrames.reset();
    cancelPreviewPress();
    heldPointer = null;
    previewReturn = false;
    previewWaves.replaceChildren();
    previewHearts.replaceChildren();
    ++previewGeneration;
    viewedClip = clip;
    const privateClip=!!social.state.privateClips?.[clip];
    previewViewPending = true;
    byId('previewViews').parentElement.hidden = privateClip;
    feed.bindViews(byId('previewViews'), clip);
    viewer.dataset.context = previewContext;
    byId('previewLike').hidden = byId('previewComment').hidden = privateClip;
    byId('shareClip').hidden=privateClip;
    const {count,label} = feed.likeDisplay(clip);
    updatePreviewLikes(clip,count,label);
    updatePreviewComments(clip,feed.commentCount(clip));
    const own = canManage(clip);
    byId('previewReport').hidden = privateClip || own || (current && feed.details(clip)?.authorId === current) || !clip.startsWith('uploads/');
    byId('editClip').hidden = byId('deleteClip').hidden = !own;
    byId('clipTitle').textContent = privateClip?'Video privado · En revisión':previewContext === 'search' ? 'Resultados' : previewContext==='notification'?'Notificación':previewName ? 'Videos de ' + previewName : ['Videos de ', 'Favoritos de ', 'Actividad de '][viewedTab] + nameOf(current);
    notice.textContent = 'Cargando…';
    feed.showPublisher(byId('previewInfo'), clip, tag => openSearch(tag), () => openAuthor(clip));
    movie.preload = 'auto';
    movie.autoplay = true;
    movie.src = feed.mediaUrl(clip);
    movie.load();
    playClip();
    retryPreviewStart(previewGeneration);
  }
  function canPreview(clip) {
    if (social.state.privateClips?.[clip]) return !!current && !previewContext && !previewName && viewedTab === 0;
    return clips.includes(clip) && !social.state.hidden?.includes(clip);
  }
  function nextPreviewIndex(step) {
    const length = previewList.length;
    // La lista del visor es circular; ignorar elementos eliminados.
    for (let offset = 1; offset < length; offset++) {
      const index = (previewIndex + step * offset + length) % length;
      if (canPreview(previewList[index])) return index;
    }
    return -1;
  }
  function movePreview(step, fraction = 0) {
    const next = nextPreviewIndex(step);
    if (next < 0) return;
    previewSlide.cancel();
    holdPreviewFrame();
    previewIndex = next;
    displayClip(previewList[next], step > 0 ? 'left' : 'right', fraction);
  }
  movie.addEventListener('loadeddata', recoverPreviewStart);
  movie.addEventListener('canplay', recoverPreviewStart);
  movie.onplaying = () => {
    clearTimeout(previewStartTimer);
    movie.autoplay = false;
    notice.textContent = '';
    const generation = previewGeneration;
    let revealed = false;
    const reveal = () => {
      if (generation === previewGeneration && viewer.open && !movie.paused && movie.readyState >= 2) {
        if (!revealed) {
          revealed = true;
          if (previewSlideDirection) {
            const direction = previewSlideDirection;
            previewSlideDirection = '';
            dragFrames.reset();
            previewSlide.start(movie, previewStill, direction, false, previewDragFraction);
          } else if (!previewSlide.active()) previewStill.hidden = true;
        }
        if (previewViewPending) {
          previewViewPending = false;
          if(!social.state.privateClips?.[viewedClip])feed.recordView(viewedClip);
          clearTimeout(neighborTimer);
          neighborTimer = setTimeout(() => {
            if (generation !== previewGeneration || !viewer.open || movie.paused) return;
            for (const neighbor of new Set([previewList[nextPreviewIndex(1)],previewList[nextPreviewIndex(-1)]]))
              if (neighbor) watitaFirstFrames.get(feed.mediaUrl(neighbor));
          }, 350);
        }
      }
    };
    if (movie.requestVideoFrameCallback) movie.requestVideoFrameCallback(reveal);
    else requestAnimationFrame(() => requestAnimationFrame(reveal));
    setTimeout(reveal, 500);
  };
  movie.onended = () => {
    if (!viewer.open || !movie.ended) return;
    previewViewPending = true;
    previewStartAttempts = 0;
    movie.currentTime = 0;
    if (!previewBlocked()) { playClip(); retryPreviewStart(previewGeneration); }
  };
  movie.onerror = () => { clearPreviewTimers(); dragFrames.reset(); if (viewer.open) notice.textContent = 'No se pudo reproducir este video.'; };
  function cancelPreviewPress() {
    if (swipeStart) clearTimeout(swipeStart.timer);
    swipeStart = null;
  }
  function previewBlocked() {
    return !viewer.open || actionDialog.open || commentsDialog.open || reportDialog.open || profileTrim.open || likeLoginPending || document.hidden;
  }
  function waveAt(x, y) {
    if (matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    previewWaves.replaceChildren();
    const box = previewWaves.getBoundingClientRect(), ring = node('i');
    ring.style.left = (x - box.left) + 'px';
    ring.style.top = (y - box.top) + 'px';
    ring.style.setProperty('--wave-size', Math.min(880, box.width * 1.9) + 'px');
    ring.addEventListener('animationend', () => ring.remove(), {once:true});
    previewWaves.append(ring);
  }
  function releasePreviewHold() {
    const paused = swipeStart?.dragPaused;
    dragFrames.reset();
    cancelPreviewPress();
    if (paused) { if (document.hidden) previewReturn = true; else if (!previewBlocked()) playClip(); }
    if (heldPointer === null) return;
    heldPointer = null;
    if (document.hidden) previewReturn = true;
    else if (!previewBlocked() && !movie.error && !movie.ended) playClip();
  }
  movie.addEventListener('pointerdown', event => {
    if (!event.isPrimary) { releasePreviewHold(); return; }
    if (event.button !== 0 || previewBlocked() || swipeStart || heldPointer !== null) return;
    const point = swipeStart = {id:event.pointerId, x:event.clientX, y:event.clientY,
      start:event.timeStamp, clip:viewedClip, generation:previewGeneration, dragged:false};
    movie.setPointerCapture(event.pointerId);
    if (!movie.paused && !movie.ended && !movie.error && movie.readyState >= 2) {
      point.timer = setTimeout(() => {
        if (swipeStart !== point || point.dragged || previewBlocked() || point.generation !== previewGeneration || movie.paused) return;
        cancelPreviewPress();
        heldPointer = point.id;
        movie.pause();
        waveAt(point.x, point.y);
      }, holdDelay);
    }
  });
  function trackPreviewDrag(point, event) {
    const dx = event.clientX - point.x, dy = event.clientY - point.y;
    if (Math.hypot(dx,dy) > tapTolerance) {
      point.dragged = true;
      clearTimeout(point.timer);
    }
    return {dx,dy};
  }
  movie.addEventListener('pointermove', event => {
    if (swipeStart?.id !== event.pointerId) return;
    const {dx,dy} = trackPreviewDrag(swipeStart,event);
    const step = dx < 0 ? 1 : -1;
    const next = nextPreviewIndex(step);
    const target = previewList[next];
    if (target && Math.abs(dx)>tapTolerance && Math.abs(dx)>=Math.abs(dy)*1.35) {
      if (!swipeStart.dragPaused && !movie.paused) { swipeStart.dragPaused = true; movie.pause(); }
      previewSlide.cancel();
      dragFrames.show(movie,feed.mediaUrl(target),dx);
    } else dragFrames.reset();
  });
  for (const type of ['pointerup','pointercancel','lostpointercapture']) {
    movie.addEventListener(type, event => {
      if (heldPointer === event.pointerId) { releasePreviewHold(); return; }
      if (swipeStart?.id !== event.pointerId) return;
      const point = swipeStart, {dx,dy} = trackPreviewDrag(point,event);
      cancelPreviewPress();
      const valid = type === 'pointerup' && !previewBlocked() && point.generation === previewGeneration;
      const step = dx < 0 ? 1 : -1;
      const next = nextPreviewIndex(step);
      if (valid && previewList[next] && Math.abs(dx) >= Math.max(48,Math.min(76,viewer.clientWidth*.15)) && Math.abs(dx) >= Math.abs(dy)*1.35) {
        movePreview(step,dragFrames.fraction());
        return;
      }
      dragFrames.reset();
      if (point.dragPaused) { if(document.hidden) previewReturn=true; else if(!previewBlocked()) playClip(); }
      if (!valid) return;
      if (!point.dragged && event.timeStamp - point.start < holdDelay) {
        if (movie.paused || movie.readyState < 2) { if (!movie.error) playClip(); }
        else if (!movie.ended && !movie.error) reactToPreview(point.x,point.y);
      }
    });
  }
  movie.addEventListener('contextmenu', event => event.preventDefault());
  window.addEventListener('blur',releasePreviewHold);
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) {
      releasePreviewHold();
      previewWaves.replaceChildren();
      if (viewer.open && !movie.paused) { previewReturn = true; movie.pause(); }
    } else if (previewReturn) {
      previewReturn = false;
      if (!previewBlocked() && !movie.error && !movie.ended) playClip();
    }
  });
  function leaveClip() {
    clearPreviewTimers();
    watitaFirstFrames.cancelPending();
    movie.autoplay = false;
    previewViewPending = false;
    dragFrames.reset();
    previewSlide.cancel();
    previewSlideDirection = '';
    ++previewGeneration;
    previewStill.hidden = true;
    cancelPreviewPress();
    heldPointer = null;
    previewReturn = false;
    previewWaves.replaceChildren();
    previewHearts.replaceChildren();
    if (actionDialog.open) actionDialog.close();
    movie.pause();
    movie.removeAttribute('src');
    movie.load();
    viewer.close();
    if (!dialog.open && !searchView.open && !authorProfile.open && !notificationDialog.open && !reportDialog.open) feed.resume();
    pump();
  }
  byId('backToProfile').onclick = leaveClip;
  viewer.oncancel = e => { e.preventDefault(); leaveClip(); };

  clipDescription.addEventListener('input', () => {
    byId('editClipCount').textContent = clipDescription.value.length + '/100';
  });
  function showAction(mode) {
    actionMode = mode;
    actionDialog.dataset.mode = mode;
    editedVideo = null;
    const key = historyFor(current).keys?.[viewedClip];
    actionTitle.textContent = mode === 'edit' ? 'Editar descripción' : '¿Eliminar este video?';
    actionMessage.textContent = key
      ? (mode === 'edit' ? 'Hasta 100 caracteres y 5 hashtags.' : '')
      : 'Este video se publicó antes de activar la gestión segura y no tiene una clave en este dispositivo.';
    clipDescription.hidden = mode !== 'edit' || !key;
    byId('trimExisting').hidden = mode !== 'edit' || !key;
    byId('trimExisting').textContent = 'Recortar video';
    shareLink.hidden = true;
    clipDescription.value = feed.details(viewedClip)?.description || '';
    byId('editClipCount').hidden = clipDescription.hidden;
    byId('editClipCount').textContent = clipDescription.value.length + '/100';
    byId('confirmClipAction').hidden = !key;
    byId('confirmClipAction').textContent = mode === 'edit' ? 'Guardar' : 'Eliminar';
    byId('cancelClipAction').textContent = key ? 'Cancelar' : 'Cerrar';
    actionDialog.showModal();
  }
  const profileTrim = byId('profileTrimDialog');
  let profileTrimReady = false;
  profileTrim.addEventListener('cancel', event => {
    event.preventDefault();
    event.stopPropagation();
    if (profileTrimReady) byId('trimClose').click();
  });
  byId('trimExisting').onclick = async () => {
    if (managing || !viewedClip) return;
    managing = true;
    const editButton = byId('trimExisting'), cancelButton = byId('cancelClipAction');
    editButton.disabled = cancelButton.disabled = byId('confirmClipAction').disabled = true;
    actionMessage.textContent = 'Abriendo video…';
    const target = viewedClip;
    try {
      const response = await fetch(feed.mediaUrl(target), { credentials:'same-origin', cache:'no-store' });
      if (!response.ok) throw Error('No se pudo descargar el video.');
      const blob = await response.blob();
      if (blob.size > 16 * 1024 * 1024 || !blob.size) throw Error('No se pudo abrir el video.');
      const panel = byId('trimPanel'), parent = panel.parentNode, next = panel.nextSibling;
      const resume = !movie.paused;
      movie.pause();
      actionDialog.close();
      profileTrim.append(panel);
      profileTrim.showModal();
      let finished = false;
      function finish(result) {
        if (finished) return;
        finished = true;
        profileTrimReady = false;
        if (profileTrim.open) profileTrim.close();
        parent.insertBefore(panel, next);
        if (result) {
          editedVideo = result;
          editButton.textContent = 'Recorte listo · Cambiar';
          actionMessage.textContent = 'El recorte se aplicará al guardar.';
        } else actionMessage.textContent = 'Hasta 100 caracteres y 5 hashtags.';
        if (viewer.open || feedActionActive) {
          actionDialog.showModal();
          if (viewer.open && resume) playClip();
        }
      }
      try {
        profileTrimReady = await feed.editExisting(target, blob, finish);
        if (!profileTrimReady) {
          finish(null);
          actionMessage.textContent = 'No se pudo abrir el editor de recorte.';
        }
      } catch {
        finish(null);
        actionMessage.textContent = 'No se pudo abrir el editor de recorte.';
      }
    } catch (error) {
      actionMessage.textContent = error.message || 'No se pudo abrir el video.';
    } finally {
      managing = false;
      editButton.disabled = cancelButton.disabled = byId('confirmClipAction').disabled = false;
    }
  };
  byId('editClip').onclick = () => showAction('edit');
  byId('deleteClip').onclick = () => showAction('delete');
  byId('cancelClipAction').onclick = () => actionDialog.close();
  byId('shareClip').onclick = shareAction;
  async function shareAction() {
    const url = new URL(location.href);
    url.search = '';
    url.hash = '';
    url.searchParams.set('clip', viewedClip);
    try {
      // La APK usa el menú de Android. Los navegadores mantienen Web Share y el portapapeles.
      if (typeof window.WatitaAndroid?.shareVideo === 'function' && window.WatitaAndroid.shareVideo(url.href)) return;
    } catch { /* Si el acceso nativo no está disponible, se utiliza el navegador. */ }
    try {
      if (navigator.share) { await navigator.share({ title: 'Video en Watita', url: url.href }); return; }
      if (navigator.clipboard?.writeText) { await navigator.clipboard.writeText(url.href); if (feedActionActive) feed.toast('Enlace copiado'); else notice.textContent = 'Enlace copiado'; return; }
    } catch (error) { if (error.name === 'AbortError') return; }
    actionMode = 'share';
    actionDialog.dataset.mode = 'share';
    actionTitle.textContent = 'Compartir video';
    actionMessage.textContent = 'Copia este enlace para compartirlo.';
    shareLink.hidden = false;
    shareLink.value = url.href;
    clipDescription.hidden = true;
    byId('editClipCount').hidden = true;
    byId('trimExisting').hidden = true;
    byId('confirmClipAction').hidden = true;
    byId('cancelClipAction').textContent = 'Cerrar';
    actionDialog.showModal();
    shareLink.focus();
    shareLink.select();
  }
  actionForm.onsubmit = async event => {
    event.preventDefault();
    if (actionMode !== 'edit' && actionMode !== 'delete') return;
    const key = historyFor(current).keys?.[viewedClip];
    if (!key) return;
    if (actionMode === 'edit' && (clipDescription.value.match(/#[\p{L}\p{N}_]+/gu) || []).length > 5) {
      actionMessage.textContent = 'Puedes añadir hasta 5 hashtags.';
      return;
    }
    const button = byId('confirmClipAction');
    managing = true;
    button.disabled = byId('cancelClipAction').disabled = true;
    const body = new FormData();
    body.append('action', actionMode);
    body.append('clip', viewedClip);
    body.append('owner_key', key);
    if (actionMode === 'edit') {
      body.append('description', clipDescription.value);
      if (editedVideo) {
        body.append('video', editedVideo, viewedClip.endsWith('.mp4') ? 'video.mp4' : 'video.webm');
        try {
          const { makeThumbnail } = await import('./miniatura.js?v=1');
          const thumbnail = await makeThumbnail(editedVideo);
          body.append('thumbnail', thumbnail, 'miniatura.jpg');
        } catch { /* Se vuelve a crear la miniatura al abrir la lista. */ }
      }
    }
    try {
      const response = await fetch('index.php', { method: 'POST', credentials: 'same-origin',
        headers: { 'X-Watita-Token': feed.token, 'Accept': 'application/json' }, body });
      const result = await response.json();
      if (!response.ok || !result.ok) { actionMessage.textContent = result.error || 'No se pudo completar la acción.'; return; }
      if (actionMode === 'edit') {
        feed.updateClip(viewedClip, result.details);
        if (!feedActionActive) feed.showPublisher(byId('previewInfo'), viewedClip, tag => openSearch(tag));
        if (editedVideo) {
          const oldCover = covers.get(viewedClip);
          if (oldCover) URL.revokeObjectURL(oldCover);
          covers.delete(viewedClip);
          if (!feedActionActive) {
            movie.src = feed.mediaUrl(viewedClip);
            playClip();
            if (dialog.open) render(viewedTab);
          }
          editedVideo = null;
        }
        if (searchView.open) renderSearch();
        actionDialog.close();
      } else {
        const removed = viewedClip;
        for (const profile of Object.values(data)) {
          profile.videos = profile.videos.filter(id => id !== removed);
          profile.favorites = profile.favorites.filter(id => id !== removed);
          profile.events = profile.events.filter(entry => entry.clip !== removed);
          if (profile.keys) delete profile.keys[removed];
        }
        save();
        actionDialog.close();
        if (!feedActionActive) leaveClip();
        feed.removeClip(removed);
        if (searchView.open) renderSearch();
        else if (!feedActionActive && dialog.open) render(viewedTab);
      }
    } catch { actionMessage.textContent = 'No se pudo conectar. Inténtalo de nuevo.'; }
    finally { managing = false; button.disabled = byId('cancelClipAction').disabled = false; endFeedAction(); }
  };

  const commentsDialog = byId('feedComments'), commentsList = byId('commentList');
  const commentForm = byId('commentForm'), commentText = byId('commentText'), commentStatus = byId('commentStatus');
  const commentLogin = byId('commentLogin'), sendComment = byId('sendComment');
  let replyTo='',commentsGeneration=0,previewCommentActive = false, previewCommentResume = false;
  function endCommentAction() {
    if (commentsDialog.open || commentsLoginPending) return;
    if (previewCommentActive) {
      const resume = previewCommentResume;
      previewCommentActive = previewCommentResume = false;
      if (resume && viewer.open) playClip();
    } else endFeedAction();
  }
  function endFeedAction() {
    if (!feedActionActive || managing || commentsLoginPending || actionDialog.open || profileTrim.open || commentsDialog.open) return;
    feedActionActive = false;
    feed.refreshActions();
    feed.resume();
  }
  function sessionExpired() {
    current='';social.setAccount('').catch(()=>{});
    save();
    icon();
  }
  async function commentRequest(action, clip, extra = {}) {
    const body = new FormData();
    for (const [key, value] of Object.entries({ action, clip, ...extra })) body.append(key, value);
    const response = await fetch('index.php', { method:'POST', credentials:'same-origin',
      headers:{ 'X-Watita-Token':feed.token, 'Accept':'application/json' }, body });
    const result = await response.json();
    if (response.status === 401) {
      sessionExpired();
      if (commentsDialog.open) {
        commentForm.hidden = true;
        commentLogin.hidden = false;
      }
    }
    if (!response.ok || !result.ok) throw Error(result.error || 'No se pudieron cargar los comentarios.');
    const comments = Array.isArray(result.comments) ? result.comments : [];
    feed.updateCommentCount(clip, comments.length);
    return comments;
  }
  function setCommentAvatar(avatar, name, photo) {
    avatar.textContent = name.trim().charAt(0).toUpperCase() || 'U';
    if (typeof photo === 'string' && photo.startsWith('data:image/jpeg;base64,')) {
      const image = node('img');
      image.alt = '';
      image.loading = 'lazy';
      image.onerror = () => { avatar.textContent = name.trim().charAt(0).toUpperCase() || 'U'; };
      image.src = photo;
      avatar.replaceChildren(image);
    }
  }
  function clearReply(){replyTo='';byId('replyContext').hidden=true;}
  byId('cancelReply').onclick=clearReply;
  function renderComments(comments) {
    commentsList.replaceChildren();
    byId('feedCommentsTitle').textContent = 'Comentarios (' + comments.length + ')';
    if (!comments.length) commentsList.append(node('p', 'Todavía no hay comentarios.', 'commentEmpty'));
    for (const comment of comments) {
      const row = node('div', '', 'commentRow'), body = node('div', '', 'commentBody');
      const name = comment.name || 'Usuario';
      body.append(node('b',name),node('span',comment.text));
      if(comment.reply){const parent=comments.find(item=>item.id===comment.reply);body.prepend(node('small','↳ Respuesta a '+(parent?.name||'un comentario'),'replyLabel'));}
      const reply=node('button','Responder','replyAction');reply.onclick=()=>{if(!current){commentLogin.click();return;}replyTo=comment.id;byId('replyName').textContent='Respondiendo a '+name;byId('replyContext').hidden=false;commentText.focus();};body.append(reply);
      const avatar = node('span', '', 'commentAvatar');
      setCommentAvatar(avatar, name, comment.photo);
      row.append(avatar, body);
      commentsList.append(row);
    }
  }
  function commentError(message) {
    commentStatus.textContent = message;
    commentStatus.hidden = !message;
  }
  async function openComments() {
    const target = viewedClip, generation = ++commentsGeneration;
    commentError('');
    byId('feedCommentsTitle').textContent = 'Comentarios';
    commentsList.replaceChildren(node('p','Cargando…','commentEmpty'));
    commentForm.hidden = !current;
    commentLogin.hidden = !!current;
    if (current) setCommentAvatar(byId('commentComposerAvatar'), nameOf(current), historyFor(current).photo);
    commentText.value='';clearReply();
    sendComment.disabled=true;
    commentsDialog.showModal();
    try {
      const comments = await commentRequest('comments', target);
      if (commentsDialog.open && generation === commentsGeneration) renderComments(comments);
    } catch (error) {
      if (commentsDialog.open && generation === commentsGeneration) {
        commentsList.replaceChildren();
        commentError(error.message || 'No se pudieron cargar los comentarios.');
      }
    } finally { if (generation === commentsGeneration) sendComment.disabled = false; }
  }
  byId('previewComment').onclick = () => {
    if (!viewer.open || commentsDialog.open || previewCommentActive) return;
    previewCommentActive = true;
    previewCommentResume = !movie.paused;
    movie.pause();
    openComments();
  };
  byId('closeComments').onclick = () => commentsDialog.close();
  commentsDialog.addEventListener('close', () => {
    if (!commentsDialog.open) { ++commentsGeneration; endCommentAction(); }
  });
  commentLogin.onclick = () => {
    commentsLoginPending = true;
    commentsDialog.close();
    preview = null;
    resumePreview = false;
    pending = id => {
      commentsLoginPending = false;
      if (id) openComments();
      else endCommentAction();
    };
    enter();
    byId('loginReason').textContent = 'Ingresa con tu correo para comentar.';
  };
  commentForm.onsubmit = async event => {
    event.preventDefault();
    const value = commentText.value.trim();
    if (!current || !value || sendComment.disabled) return;
    const generation = commentsGeneration, target = viewedClip;
    sendComment.disabled = true;
    commentError('');
    try {
      const comments = await commentRequest('comment', target, {text:value,author_id:current,reply:replyTo});
      if (commentsDialog.open && generation === commentsGeneration) {
        renderComments(comments);
        commentText.value='';clearReply();
        commentsList.scrollTop = commentsList.scrollHeight;
      }
    } catch (error) {
      if (commentsDialog.open && generation === commentsGeneration) commentError(error.message || 'No se pudo enviar el comentario.');
    } finally { if (generation === commentsGeneration) sendComment.disabled = false; }
  };
  function openFeedAction(mode, clip) {
    if (feedActionActive || !clip || (['edit','delete'].includes(mode) && !canManage(clip))) return;
    viewedClip = clip;
    feedActionActive = true;
    feed.pause();
    if (mode === 'comments') openComments();
    else if (mode === 'share') shareAction().finally(endFeedAction);
    else showAction(mode);
  }

  function ensurePublicId(id) {
    const h=historyFor(id);
    if(accountId(id)){if(h.publicId!==id){h.publicId=id;if(Object.keys(h.keys||{}).length){h.profileRevision=(Number(h.profileRevision)||0)+1;h.profilePending=true;}save();}return id;}
    if (!/^[a-f0-9]{32}$/.test(h.publicId || '')) {
      h.publicId = Array.from(crypto.getRandomValues(new Uint8Array(16)),
        byte => byte.toString(16).padStart(2, '0')).join('');
      if (Object.keys(h.keys || {}).length) {
        h.profileRevision = (Number(h.profileRevision) || 0) + 1;
        h.profilePending = true;
        queueMicrotask(() => syncProfile(id));
      }
      save();
    }
    return h.publicId;
  }
  // Mantener la vista de recorte a alta resolución y reducir una sola vez al guardar.
  function profilePhotoCanvas(source) {
    const canvas = document.createElement('canvas');
    canvas.width = canvas.height = 128;
    const context = canvas.getContext('2d');
    context.imageSmoothingQuality = 'high';
    context.drawImage(source, 0, 0, canvas.width, canvas.height);
    return canvas;
  }
  function photoThumbnail(canvas) {
    const jpeg = canvas.toDataURL('image/jpeg', .88);
    return jpeg.length <= 30000 ? jpeg : canvas.toDataURL('image/jpeg', .72);
  }
  function showPortrait(target, id, initials, thumbnail) {
    const version = social.state.profiles?.[id]?.portraitVersion;
    const full = accountId(id) && /^[a-f0-9]{16}$/.test(version || '')
      ? 'uploads/avatar-' + id + '.jpg?v=' + version : '';
    const small = thumbnail?.startsWith('data:image/jpeg;base64,') ? thumbnail : '';
    const src = full || small;
    if (src && target.querySelector('img')?.getAttribute('src') === src) return;
    target.textContent = initials;
    if (!src) return;
    const image = node('img');
    image.alt = '';
    image.onerror = () => {
      if (image.parentNode !== target) return;
      if (small && image.getAttribute('src') !== small) image.src = small;
      else target.textContent = initials;
    };
    target.replaceChildren(image);
    image.src = src;
  }
  async function publicIdentity(id) {
    if (!valid(id)) return { name: 'Usuario', photo: '', authorId: '' };
    const name = nameOf(id), source = historyFor(id).photo, authorId = ensurePublicId(id);
    if (!source?.startsWith('data:image/jpeg;base64,')) return { name, photo: '', authorId };
    // Reutilizar la miniatura validada al editar el nombre o subir otro video.
    if (source === social.state.profiles?.[id]?.photo) return {name, photo:source, authorId};
    try {
      const image = new Image();
      image.src = source;
      await image.decode();
      return { name, photo:photoThumbnail(profilePhotoCanvas(image)), authorId };
    } catch { return { name, photo: '', authorId }; }
  }

  const syncing = new Set();
  async function syncProfile(id) {
    if (syncing.has(id) || !valid(id) || id!==current) return;
    syncing.add(id);
    try {
      while (current === id && historyFor(id).profilePending) {
        const h = historyFor(id), revision = h.profileRevision;
        const keys = Object.entries(h.keys || {}).filter(([clip]) => h.videos.includes(clip) && clips.includes(clip) && !social.state.hidden?.includes(clip));
        const identity = await publicIdentity(id);
        let failed = false;
        for (const [clip, key] of keys) {
          if (id !== current) return;
          const body = new FormData();
          body.append('action', 'profile');
          body.append('clip', clip);
          body.append('owner_key', key);
          body.append('author_name', identity.name);
          body.append('author_photo', identity.photo);
          body.append('author_id', identity.authorId);
          try {
            const response = await fetch('index.php', { method:'POST', credentials:'same-origin',
              headers:{ 'X-Watita-Token':feed.token, 'Accept':'application/json' }, body });
            const result = await response.json();
            if (!response.ok || !result.ok) { failed = true; continue; }
            feed.updateClip(clip, result.details);
          } catch { failed = true; }
        }
        if (historyFor(id).profileRevision !== revision) continue;
        if (failed) break;
        h.profilePending = false;
        save();
      }
    } finally { syncing.delete(id); }
  }
  function changedProfile(id, alreadySaved = false) {
    const h = historyFor(id);
    h.profileRevision = (Number(h.profileRevision) || 0) + 1;
    h.profilePending = true;
    save();
    icon();
    feed.refreshPublisher();
    syncProfile(id);
    if (!alreadySaved) registerSocialProfile().catch(error => feed.toast(error.message));
  }
  window.addEventListener('online', () => {
    for (const id of Object.keys(data)) if (data[id]?.profilePending) syncProfile(id);
  });
  const authorProfile = byId('authorProfile');
  function openAuthor(clip,explicitId='') {
    const details=clip?feed.publicDetails(clip):social.state.profiles?.[explicitId];if(!details)return;
    const authorId=explicitId||details.authorId||'';
    if(social.state.hidden?.includes(clip))return;
    if (viewer.open) leaveClip();
    if(canManage(clip)||(current&&authorId===current)){
      if (authorProfile.open) authorProfile.close();
      if (!dialog.open) feed.pause();
      showProfile();
      return;
    }
    if (!dialog.open && !authorProfile.open && !searchView.open) feed.pause();
    const name = details.name || 'Usuario';
    showPortrait(byId('authorAvatar'), authorId, name.trim().charAt(0).toUpperCase() || 'U', details.photo);
    byId('authorName').textContent = name;
    const list=clip?feed.authorClips(clip):clips.filter(item=>feed.publicDetails(item)?.authorId===authorId&&!social.state.hidden?.includes(item)),grid=byId('authorVideos');
    byId('authorHandle').textContent=details.username?'@'+details.username:'';
    byId('authorFollow').hidden=!authorId||authorId===current;
    const refresh=()=>{const c=social.state.counts?.[authorId]||{};byId('authorSocialStats').textContent=(c.followers||0)+' seguidores · '+(c.following||0)+' siguiendo';byId('authorFollow').textContent=social.state.following?.includes(authorId)?'Dejar de seguir':'Seguir';};
    refresh();byId('authorFollow').onclick=async()=>{if(!await loginForSocial('Inicia sesión para seguir usuarios.'))return;try{await social.request('social_follow',{target:authorId});refresh();}catch(error){feed.toast(error.message);}};
    byId('authorCount').textContent = list.length + (list.length === 1 ? ' video' : ' videos');
    cancelThumbnails(grid);
    grid.replaceChildren();
    for (const [index, item] of list.entries()) {
      const button = node('button');
      button.type = 'button';
      button.dataset.authorClip = item;
      button.setAttribute('aria-label', 'Ver video de ' + name);
      button.append(thumbnail(item), viewBadge(item));
      button.onclick = () => showClip(item, 0, name, list, index);
      grid.append(button);
    }
    if (!authorProfile.open) authorProfile.showModal();
  }
  byId('closeAuthorProfile').onclick = () => authorProfile.close();
  authorProfile.addEventListener('close', () => {
    cancelThumbnails(byId('authorVideos'));
    if (!dialog.open && !searchView.open && !viewer.open) feed.resume();
  });

  const searchView = byId('searchView'), searchInput = byId('searchInput'), searchGrid = byId('searchGrid');
  const searchTags = byId('searchTags'), searchMore = byId('searchMore'), clearSearch = byId('clearSearch');
  let searchList = [], searchOffset = 0, searchTimer;
  function renderSearch() {
    clearTimeout(searchTimer);
    if (!searchView.open) return;
    cancelThumbnails(searchGrid);
    searchGrid.replaceChildren();
    searchTags.replaceChildren();
    const query = searchInput.value.trim();
    clearSearch.hidden = !query;
    const peopleBox=byId('searchPeople');peopleBox.replaceChildren();
    const term=query.toLowerCase().replace(/^@/,'');
    if(term&&!query.startsWith('#'))for(const [id,person] of Object.entries(social.state.profiles||{}).filter(([id,v])=>v.name.toLowerCase().includes(term)||v.username?.toLowerCase().includes(term)).slice(0,8)){const button=node('button',person.name+(person.username?' · @'+person.username:''));button.onclick=()=>openAuthor('',id);peopleBox.append(button);}
    peopleBox.hidden=!peopleBox.childElementCount;
    searchList=feed.searchClips(query);
    searchOffset = 0;
    for (const match of feed.searchTags(query)) {
      const chip = node('button', match.tag);
      chip.type = 'button';
      chip.onclick = () => {
        searchInput.value = match.tag;
        searchInput.blur();
        renderSearch();
      };
      searchTags.append(chip);
    }
    searchTags.hidden = !searchTags.childElementCount;
    if (!searchList.length) {
      searchGrid.append(node('p', 'No se encontraron videos.', 'searchEmpty'));
      searchMore.hidden = true;
    } else moreSearch();
    searchView.scrollTop = 0;
  }
  function moreSearch() {
    const end = Math.min(searchOffset + 12, searchList.length);
    for (; searchOffset < end; ++searchOffset) {
      const clip = searchList[searchOffset], index = searchOffset;
      const button = node('button', '', 'searchTile');
      button.type = 'button';
      const details = feed.publicDetails(clip);
      const caption = details?.description || details?.name || '';
      button.setAttribute('aria-label', caption ? 'Ver video: ' + caption : 'Reproducir video');
      button.append(thumbnail(clip), viewBadge(clip));
      if (caption) button.append(node('span', caption, 'searchCaption'));
      button.onclick = () => {
        searchInput.blur();
        showClip(clip, 0, '', searchList, index, 'search');
      };
      searchGrid.append(button);
    }
    searchMore.hidden = searchOffset >= searchList.length;
  }
  function openSearch(query = '') {
    if (viewer.open) leaveClip();
    if (!searchView.open) {
      feed.pause();
      searchView.showModal();
    }
    // Conservar la pausa del feed al pasar del perfil o su visor a la búsqueda.
    if (authorProfile.open) authorProfile.close();
    if (dialog.open) close();
    searchInput.value = query;
    searchInput.blur();
    renderSearch();
  }
  byId('searchButton').onclick = () => openSearch();
  byId('closeSearch').onclick = () => searchView.close();
  searchView.addEventListener('close', () => {
    clearTimeout(searchTimer);
    cancelThumbnails(searchGrid);
    searchGrid.replaceChildren();
    if (!dialog.open && !authorProfile.open && !viewer.open) feed.resume();
  });
  searchInput.oninput = () => {
    clearTimeout(searchTimer);
    clearSearch.hidden = !searchInput.value.trim();
    searchTimer = setTimeout(renderSearch, 120);
  };
  byId('searchForm').onsubmit = event => {
    event.preventDefault();
    searchInput.blur();
    renderSearch();
  };
  clearSearch.onclick = () => { searchInput.value = ''; renderSearch(); searchInput.focus(); };
  searchMore.onclick = moreSearch;

  function identity() {
    const h = historyFor(current);
    h.following ||= [];
    byId('profileName').querySelector('span').textContent = nameOf(current);
    byId('handle').textContent = '@' + (h.username || people[current][1]);
    byId('following').firstElementChild.textContent=social.state.following?.length||0;
    byId('followers').firstElementChild.textContent=social.state.followers?.length||0;
    showPortrait(dialog.querySelector('.identity .avatar'), current, people[current][2], h.photo);
  }
  function showProfile() {
    identity();
    byId('postLikes').textContent = '0';
    render(0);
    page(2, 'Mi perfil, ' + nameOf(current));
  }
  function section(id, heading) {
    byId('sheetTitle').textContent = heading;
    for (const key of ['editForm','contactList']) byId(key).hidden = key !== id;
    byId('findPeople').hidden = id !== 'contactList' || heading === 'Personas de prueba';
    if (!sheet.open) sheet.showModal();
  }
  byId('dismissSheet').onclick = () => sheet.close();
  byId('profileName').onclick = () => {
    byId('displayName').value = nameOf(current);
    byId('userName').value = historyFor(current).username || people[current][1];
    updateEditAvatar();
    section('editForm','Editar perfil');
  };
  byId('editForm').onsubmit = event => {
    event.preventDefault();
    const h = historyFor(current);
    h.name = byId('displayName').value.trim() || people[current][0];
    h.username = byId('userName').value.trim();
    changedProfile(current); identity(); sheet.close();
  };
  function updateEditAvatar() {
    const target = byId('changeProfilePhoto').querySelector('.editAvatar');
    showPortrait(target, current, people[current][2], historyFor(current).photo);
  }
  byId('profilePhoto').onclick = () => byId('profileName').click();
  byId('changeProfilePhoto').onclick = () => byId('selectPhoto').click();
  const cropDialog = byId('photoCropDialog'), cropCanvas = byId('photoCropCanvas');
  const cropZoom = byId('photoCropZoom'), cropContext = cropCanvas.getContext('2d');
  const cropApply = byId('photoCropApply'), cropError = byId('photoCropError');
  cropContext.imageSmoothingQuality = 'high';
  let cropPicture = null, cropOwner = '', cropX = 0, cropY = 0, cropDrag = null, cropGeneration = 0;
  function releasePicture() {
    cropGeneration++;
    cropPicture?.close?.();
    cropPicture = null;
    cropDrag = null;
  }
  function drawCrop() {
    if (!cropPicture) return;
    const size = cropCanvas.width;
    const scale = Math.max(size / cropPicture.width, size / cropPicture.height) * Number(cropZoom.value);
    const width = cropPicture.width * scale, height = cropPicture.height * scale;
    cropX = Math.max((size - width) / 2, Math.min((width - size) / 2, cropX));
    cropY = Math.max((size - height) / 2, Math.min((height - size) / 2, cropY));
    cropContext.clearRect(0, 0, size, size);
    cropContext.drawImage(cropPicture, (size - width) / 2 + cropX, (size - height) / 2 + cropY, width, height);
  }
  cropCanvas.addEventListener('pointerdown', event => {
    if (cropApply.disabled || !cropPicture || !event.isPrimary || event.button !== 0) return;
    cropDrag = { id: event.pointerId, x: event.clientX, y: event.clientY, offsetX: cropX, offsetY: cropY };
    cropCanvas.setPointerCapture(event.pointerId);
    event.preventDefault();
  });
  cropCanvas.addEventListener('pointermove', event => {
    if (!cropDrag || cropDrag.id !== event.pointerId) return;
    const rect = cropCanvas.getBoundingClientRect();
    cropX = cropDrag.offsetX + (event.clientX - cropDrag.x) * cropCanvas.width / rect.width;
    cropY = cropDrag.offsetY + (event.clientY - cropDrag.y) * cropCanvas.height / rect.height;
    drawCrop();
  });
  for (const name of ['pointerup', 'pointercancel', 'lostpointercapture']) {
    cropCanvas.addEventListener(name, event => {
      if (cropDrag?.id === event.pointerId) cropDrag = null;
    });
  }
  cropZoom.addEventListener('input', drawCrop);
  byId('photoCropCancel').onclick = () => cropDialog.close();
  cropDialog.addEventListener('close', releasePicture);
  cropApply.onclick = async () => {
    if (!cropPicture || !cropOwner || cropOwner !== current || cropApply.disabled) return;
    const owner = cropOwner, generation = cropGeneration;
    cropDrag = null;
    cropError.hidden = true;
    cropApply.disabled = cropZoom.disabled = true;
    cropApply.textContent = 'Guardando…';
    try {
      const canvas = profilePhotoCanvas(cropCanvas);
      const photo = photoThumbnail(canvas);
      const portrait = await new Promise(resolve => canvas.toBlob(resolve, 'image/jpeg', .95));
      if (!portrait) throw Error('No se pudo preparar la foto.');
      if (generation !== cropGeneration || current !== owner || !cropDialog.open) return;
      await registerSocialProfile({photo, portrait});
      if (current !== owner) return;
      historyFor(owner).photo = photo;
      changedProfile(owner, true);
      identity();
      updateEditAvatar();
      if (generation === cropGeneration) cropDialog.close();
    } catch (error) {
      cropError.textContent = error.message || 'No se pudo guardar la foto.';
      cropError.hidden = false;
    } finally {
      cropApply.disabled = cropZoom.disabled = false;
      cropApply.textContent = 'Usar foto';
    }
  };
  byId('selectPhoto').onchange = async event => {
    const file = event.target.files[0], owner = current;
    if (!file) return;
    event.target.value = '';
    byId('photoError').hidden = true;
    releasePicture();
    const generation = cropGeneration;
    try {
      const picture = await createImageBitmap(file);
      if (generation !== cropGeneration || !sheet.open || owner !== current) {
        picture.close();
        return;
      }
      cropError.hidden = true;
      cropPicture = picture;
      cropOwner = owner;
      cropX = cropY = 0;
      cropZoom.value = '1';
      drawCrop();
      cropDialog.showModal();
    } catch {
      byId('photoError').textContent = 'No se pudo abrir la foto. Elige otra imagen.';
      byId('photoError').hidden = false;
    }
  };
  function contacts(mode){
    const list=byId('contactList');list.replaceChildren();
    const ids=mode==='Siguiendo'?social.state.following:mode==='Seguidores'?social.state.followers:Object.keys(social.state.profiles||{});
    for(const id of ids||[]){if(id===current)continue;const person=social.state.profiles?.[id],following=social.state.following?.includes(id);
      const row=node('div'),name=node('button',person?.name||'Usuario'),action=node('button',following?'Dejar de seguir':'Seguir');
      if(person)name.onclick=()=>{sheet.close();close();openAuthor('',id);};
      action.onclick=async()=>{try{await social.request('social_follow',{target:id});identity();contacts(mode);}catch(error){feed.toast(error.message);}};
      row.append(name,action);list.append(row);}
    if(!list.childElementCount)list.append(node('p','Aún no hay cuentas aquí.'));section('contactList',mode);
  }
  byId('following').onclick=()=>contacts('Siguiendo');byId('followers').onclick=()=>contacts('Seguidores');byId('findPeople').onclick=()=>contacts('Buscar personas');
  async function registerSocialProfile(picture) {
    if (!current) return;
    const id = current, h = historyFor(id);
    const fields = picture || {photo:(await publicIdentity(id)).photo};
    if (id !== current) return;
    return social.request('social_profile', {
      name:nameOf(id), username:h.username || people[id][1], ...fields
    }, id);
  }
  async function loginForSocial(reason){
    if(current)return true;if(dialog.open)return false;const inViewer=viewer.open,wasPlaying=inViewer&&!movie.paused;
    if(inViewer)movie.pause();else feed.pause();
    return new Promise(resolve=>{pending=id=>{if(inViewer&&viewer.open&&wasPlaying)playClip();else if(!authorProfile.open&&!searchView.open&&!viewer.open)feed.resume();resolve(!!id);};enter();byId('loginReason').textContent=reason;});
  }
  const notificationDialog=byId('notificationsDialog'),notificationList=byId('notificationItems'),badge=byId('notificationBadge');
  function notificationBadge(){const count=(social.state.notifications||[]).filter(item=>!item.read).length;badge.hidden=!count;badge.textContent=count>99?'99+':String(count);}
  function renderNotifications(){
    notificationList.replaceChildren();
    for(const item of social.state.notifications||[]){const person=social.state.profiles?.[item.actor],name=person?.name||'Alguien';
      const verb={like:' indicó Me gusta'+(item.count>1?' × '+item.count:''),follow:' comenzó a seguirte',comment:' comentó tu video',reply:' respondió a tu comentario'}[item.kind]||' interactuó contigo';
      const button=node('button',name+verb);button.append(node('small',new Date(item.time*1000).toLocaleString('es-EC')));
      button.onclick=()=>{notificationDialog.close();if(item.clip&&clips.includes(item.clip))showClip(item.clip,2,'',[item.clip],0,'notification');else if(person)openAuthor('',item.actor);};notificationList.append(button);}
    if(!notificationList.childElementCount)notificationList.append(node('p','No tienes notificaciones todavía.'));
  }
  byId('notificationButton').onclick=async()=>{if(!await loginForSocial('Inicia sesión para ver tus notificaciones.'))return;feed.pause();notificationDialog.showModal();renderNotifications();try{await social.refresh();renderNotifications();await social.request('social_read');}catch(error){feed.toast(error.message);}};
  byId('closeNotifications').onclick=()=>notificationDialog.close();
  notificationDialog.addEventListener('close',()=>{if(!viewer.open&&!authorProfile.open&&!dialog.open&&!searchView.open)feed.resume();});
  let visibilitySignature=JSON.stringify([social.state.hidden||[],Object.keys(social.state.privateClips||{})]);
  social.onChange(()=>{notificationBadge();if(dialog.open&&current&&!pages[1].hidden)identity();if(notificationDialog.open)renderNotifications();
    const next=JSON.stringify([social.state.hidden||[],Object.keys(social.state.privateClips||{})]);
    if(next!==visibilitySignature){visibilitySignature=next;
      if (viewer.open) {
        dragFrames.reset();
        previewSlide.cancel();
        previewStill.hidden = true;
        if (!canPreview(viewedClip)) leaveClip();
        else if (social.state.privateClips?.[viewedClip] && !movie.getAttribute('src')?.startsWith('private.php')) displayClip(viewedClip);
      }
      if (commentsDialog.open && social.state.hidden?.includes(viewedClip)) commentsDialog.close();
      if (actionDialog.open && social.state.hidden?.includes(viewedClip)) actionDialog.close();
      if(dialog.open&&current&&!pages[1].hidden){const tab=tabs.findIndex(btn=>btn.getAttribute('aria-pressed')==='true');render(Math.max(0,tab));}
      if(searchView.open)renderSearch();
      if (authorProfile.open) {
        const grid = byId('authorVideos');
        for (const button of grid.querySelectorAll('[data-author-clip]'))
          if (social.state.hidden?.includes(button.dataset.authorClip)) {
            cancelThumbnails(button);
            button.remove();
          }
        const count = grid.childElementCount;
        byId('authorCount').textContent = count + (count === 1 ? ' video' : ' videos');
      }
    }
  });notificationBadge();
  const reportDialog=byId('reportDialog');let reportTarget='',resumeReport=false;
  async function reportClip(clip){if(!clip||!await loginForSocial('Inicia sesión para denunciar un video.'))return;reportTarget=clip;resumeReport=viewer.open&&!movie.paused;if(viewer.open)movie.pause();else feed.pause();byId('reportStatus').textContent='';byId('reportReason').value='';reportDialog.showModal();}
  byId('previewReport').onclick=()=>reportClip(viewedClip);byId('cancelReport').onclick=()=>reportDialog.close();
  byId('reportForm').onsubmit=async event=>{event.preventDefault();const button=byId('sendReport');button.disabled=true;try{await social.request('social_report',{clip:reportTarget,reason:byId('reportReason').value});reportDialog.close();feed.toast('Denuncia enviada. El video ya no te aparecerá.');}catch(error){byId('reportStatus').textContent=error.message;}finally{button.disabled=false;}};
  reportDialog.addEventListener('close',()=>{if(viewer.open){if(resumeReport)playClip();}else if(!dialog.open&&!searchView.open&&!authorProfile.open)feed.resume();});
  const otpEmailForm = byId('otpEmailForm'), otpCodeForm = byId('otpCodeForm');
  const otpEmail = byId('otpEmail'), otpCode = byId('otpCode'), otpStatus = byId('otpStatus');
  let otpAddress = '', otpExpires = 0, otpResendAt = 0, otpBusy = false, otpGeneration = 0;
  function otpMessage(message) {
    otpStatus.textContent = message;
    otpStatus.hidden = !message;
  }
  function updateOtpClock() {
    const now = Math.floor(Date.now() / 1000);
    const remaining = Math.max(0, otpExpires - now), resend = Math.max(0, otpResendAt - now);
    byId('otpRemaining').textContent = otpExpires ? (remaining ? 'Vence en ' + Math.floor(remaining / 60) + ':' + String(remaining % 60).padStart(2,'0') : 'Código vencido') : '';
    byId('otpResend').textContent = resend ? 'Nuevo código (' + resend + ' s)' : 'Nuevo código';
    byId('otpResend').disabled = otpBusy || resend > 0;
    byId('otpVerify').disabled = otpBusy || remaining === 0;
    byId('otpSend').disabled = otpBusy;
    byId('otpChangeEmail').disabled = otpBusy;
  }
  function resetOtp() {
    ++otpGeneration;
    otpAddress = '';
    otpExpires = otpResendAt = 0;
    otpEmailForm.hidden = false;
    otpCodeForm.hidden = true;
    otpCode.value = '';
    byId('otpDemoCode').textContent = '';
    otpMessage('');
    updateOtpClock();
  }
  async function authRequest(action, options = {}) {
    const body = new FormData();
    for (const [key, value] of Object.entries({ action, ...options })) body.append(key,value);
    const response = await fetch('index.php', { method:'POST', credentials:'same-origin',
      headers:{ 'X-Watita-Token':feed.token, 'Accept':'application/json' }, body });
    const result = await response.json();
    if (!response.ok || !result.ok) {
      const error = Error(result.error || 'No se pudo completar el acceso.');
      error.details = result;
      throw error;
    }
    return result;
  }
  function showOtpError(error) {
    let message = error.message || 'No se pudo conectar.';
    if (error.details?.locked_until) message += ' Hasta ' + new Date(error.details.locked_until * 1000).toLocaleTimeString('es-EC', {hour:'2-digit',minute:'2-digit'}) + '.';
    if (error.details?.resend_at) otpResendAt = error.details.resend_at;
    otpMessage(message);
  }
  async function sendOtp(email) {
    if (otpBusy) return;
    const generation = otpGeneration;
    otpBusy = true;
    updateOtpClock();
    otpMessage('');
    try {
      const result = await authRequest('otp_send', {email});
      if (generation !== otpGeneration || !dialog.open) return;
      otpAddress = email;
      otpExpires = result.expires_at;
      otpResendAt = result.resend_at;
      byId('otpAddress').textContent = email;
      byId('otpDemoCode').textContent = result.demo_code;
      otpEmailForm.hidden = true;
      otpCodeForm.hidden = false;
      otpCode.value = '';
      otpCode.focus();
    } catch (error) { if (generation === otpGeneration) showOtpError(error); }
    finally { otpBusy = false; updateOtpClock(); }
  }
  otpEmailForm.onsubmit = event => {
    event.preventDefault();
    sendOtp(otpEmail.value.trim().toLowerCase());
  };
  byId('otpResend').onclick = () => sendOtp(otpAddress);
  byId('otpChangeEmail').onclick = () => { resetOtp(); otpEmail.focus(); };
  otpCodeForm.onsubmit = async event => {
    event.preventDefault();
    if (otpBusy || !/^[0-9]{6}$/.test(otpCode.value)) return;
    const generation = otpGeneration;
    otpBusy = true;
    updateOtpClock();
    otpMessage('');
    try {
      const result = await authRequest('otp_verify', {email:otpAddress, code:otpCode.value});
      if (!registerAccount(result.account)) throw Error('No se pudo recuperar el perfil.');
      try{await social.setAccount(current);const remote=social.state.profiles?.[current];if(remote){const h=historyFor(current);h.name=remote.name;h.username=remote.username||result.account.username;h.photo=remote.photo||'';save();}else await registerSocialProfile();}catch(error){feed.toast(error.message);}
      ensurePublicId(current);syncProfile(current);
      icon();
      feed.refreshPublisher();
      if (generation === otpGeneration && dialog.open) {
        if (pending) close(current); else showProfile();
      }
    } catch (error) { if (generation === otpGeneration) showOtpError(error); }
    finally { otpBusy = false; updateOtpClock(); }
  };
  setInterval(() => { if (dialog.open && !otpCodeForm.hidden) updateOtpClock(); }, 1000);
  tabs.forEach((btn, i) => btn.onclick = () => {
    const position = Math.max(0, tabs[0].parentElement.getBoundingClientRect().top -
      dialog.querySelector('header').getBoundingClientRect().bottom);
    render(i);
    if (position < 1) dialog.scrollTop = Math.max(0, tabs[0].parentElement.offsetTop - dialog.querySelector('header').offsetHeight);
  });
  account.onclick = () => {
    if (dialog.open) return;
    feed.pause();
    if (current) showProfile();
    else enter();
  };
  byId('logout').onclick = async () => {
    const button = byId('logout');
    if (button.disabled) return;
    button.disabled = true;
    try {
      await authRequest('otp_logout');
      current='';social.setAccount('').catch(()=>{});
      save();
      icon();
      close();
    } catch (error) { feed.toast(error.message || 'No se pudo cerrar sesión.'); }
    finally { button.disabled = false; }
  };
  byId('closeProfile').onclick = () => close();
  dialog.addEventListener('cancel', e => { e.preventDefault(); close(); });
  dialog.onclick = e => {
    if (e.target !== dialog) return;
    const r = dialog.getBoundingClientRect();
    if (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom) close();
  };
  icon();
  queueMicrotask(() => {
    if(current){ensurePublicId(current);if(!social.state.profiles?.[current])registerSocialProfile().catch(()=>{});if(data[current]?.profilePending)syncProfile(current);}
  });
  return {
    isOpen: () => dialog.open || authorProfile.open || viewer.open || searchView.open || notificationDialog.open || reportDialog.open || feedActionActive,
    openSearch,
    reportClip,
    updatePreviewLikes,
    updatePreviewComments,
    canManage,
    openFeedAction,
    like(clip) {
      if (!current) { requestLikeLogin(); return false; }
      record(current, clip, 'like');
      return true;
    },
    publish(id, clip, key) {
      record(id, clip, 'post');
      if (key) { (historyFor(id).keys ||= {})[clip] = key; save(); }
    },
    publicIdentity,
    sessionExpired,
    publisherFor(clip) {
      if (!canManage(clip)) return null;
      const h = historyFor(current);
      return { name: nameOf(current), photo: h.photo || '', ...(h.publicId ? { authorId: h.publicId } : {}) };
    },
    localClipsFor(clip) {
      return canManage(clip) ? historyFor(current).videos : [];
    },
    openAuthor,
    author(take) {
      if (current) return current;
      if (dialog.open) return '';
      preview = take;
      resumePreview = !take.paused;
      take.pause();
      return new Promise(resolve => { pending = resolve; enter(); });
    }
  };
}
