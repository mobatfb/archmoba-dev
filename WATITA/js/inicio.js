(() => {
  const initial = JSON.parse(document.getElementById('watitaData').textContent);
  const logo = document.querySelector('.brand img');
  async function revealLogo() {
    if (!logo.naturalWidth) return;
    if (typeof logo.decode === 'function') {
      try {
        await logo.decode();
      } catch {
        // Algunas WebViews rechazan decode() pese a haber completado la carga.
        if (!logo.complete || !logo.naturalWidth) return;
      }
    }
    requestAnimationFrame(() => {
      const brand = logo.parentElement;
      brand.classList.add('ready');
      startVortex(brand);
    });
  }
  if (logo.complete) revealLogo();
  else logo.addEventListener('load', revealLogo, { once: true });

  // Refractar solo el área del video que rodea al emblema.
  function startVortex(brand) {
    const canvas = document.getElementById('vortex');
    const motion = window.matchMedia('(prefers-reduced-motion: reduce)');
    if (motion.matches) return;
    const gl = canvas.getContext('webgl', {
      alpha: true, premultipliedAlpha: false, antialias: false, depth: false, stencil: false
    });
    if (!gl) return;
    const program = gl.createProgram();
    function shader(type, code) {
      const part = gl.createShader(type);
      gl.shaderSource(part, code);
      gl.compileShader(part);
      gl.attachShader(program, part);
      gl.deleteShader(part);
    }
    shader(gl.VERTEX_SHADER, `
      attribute vec2 position;
      varying mediump vec2 p;
      void main() {
        p = vec2(position.x, -position.y);
        gl_Position = vec4(position, 0.0, 1.0);
      }
    `);
    shader(gl.FRAGMENT_SHADER, `
      precision mediump float;
      varying mediump vec2 p;
      uniform sampler2D frame;
      uniform vec4 videoBounds;
      uniform float insetUV;
      uniform float t;
      void main() {
        float r = length(p);
        if (r >= 1.0) { gl_FragColor = vec4(0.0); return; }
        float opening = smoothstep(0.0, 0.65, t);
        float pulse = 1.0 - smoothstep(0.25, 1.35, t);
        float falloff = 1.0 - smoothstep(0.36, 1.0, r);
        float phase = 19.0*r - 2.0*atan(p.y,p.x + 0.0001) - 2.1*t;
        float wave = sin(phase);
        float twist = -falloff * (0.32 + 0.15*wave + 0.52*pulse);
        float s = sin(twist), c = cos(twist);
        vec2 bend = mat2(c,s,-s,c)*p * (1.0 + 0.105*falloff*cos(phase));
        // Reflejar las muestras que saldrían del video sin modificar el aro.
        vec2 original = 0.5 + 0.5*p;
        vec2 uv = 0.5 + 0.5*bend;
        vec2 lo = videoBounds.xy + insetUV;
        vec2 hi = videoBounds.zw - insetUV;
        uv = lo + abs(uv - lo);
        uv = hi - abs(hi - uv);
        vec2 inside = step(videoBounds.xy, original) * step(original, videoBounds.zw);
        vec3 color = texture2D(frame, clamp(uv, lo, hi)).rgb * inside.x * inside.y;
        float rim = pow(max(0.0, wave), 12.0);
        float arc = 0.5 + 0.5*cos(phase*0.5 + 1.9*r + 1.65*t);
        color += vec3(0.50,1.0,0.36) * falloff * (0.035 + rim*(0.08 + 0.23*arc));
        float alpha = opening * (1.0 - smoothstep(0.78,1.0,r));
        gl_FragColor = vec4(color, alpha);
      }
    `);
    gl.linkProgram(program);
    if (!gl.getProgramParameter(program, gl.LINK_STATUS)) return;
    gl.useProgram(program);
    gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1,-1, 3,-1, -1,3]), gl.STATIC_DRAW);
    const pos = gl.getAttribLocation(program, 'position');
    gl.enableVertexAttribArray(pos);
    gl.vertexAttribPointer(pos, 2, gl.FLOAT, false, 0, 0);
    gl.bindTexture(gl.TEXTURE_2D, gl.createTexture());
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    const time = gl.getUniformLocation(program, 't');
    const bounds = gl.getUniformLocation(program, 'videoBounds');
    const inset = gl.getUniformLocation(program, 'insetUV');
    const patch = document.createElement('canvas');
    const ctx = patch.getContext('2d', { alpha: false });
    if (!ctx) return;
    let crop;
    function layout() {
      crop = null;
      if (!video.videoWidth || !video.videoHeight) return;
      // El video ocupa el ancho del reproductor y se centra verticalmente.
      const size = brand.offsetWidth;
      const side = 2 * size;
      const x = brand.offsetParent.offsetLeft + brand.offsetLeft - size / 2;
      const y = brand.offsetParent.offsetTop + brand.offsetTop - size / 2;
      const player = video.parentElement.getBoundingClientRect();
      const rect = video.getBoundingClientRect();
      const scale = rect.width / video.videoWidth;
      if (!scale || !side || !rect.height) return;
      const left = rect.left - player.left;
      const top = rect.top - player.top;
      const pixels = Math.min(320, Math.round(side * devicePixelRatio));
      canvas.style.cssText = 'left:'+x+'px;top:'+y+'px;width:'+side+'px;height:'+side+'px';
      canvas.width = canvas.height = patch.width = patch.height = pixels;
      gl.viewport(0, 0, pixels, pixels);
      gl.uniform4f(bounds, (left-x)/side, (top-y)/side,
        (left+rect.width-x)/side, (top+rect.height-y)/side);
      gl.uniform1f(inset, 1.5 / pixels);
      crop = [(x-left)/scale, (y-top)/scale, side/scale, side/scale, 0, 0, pixels, pixels];
    }
    // El reloj del remolino avanza solo mientras se presentan fotogramas.
    let elapsed = 0, lastFrame = null;
    const useFrames = typeof video.requestVideoFrameCallback === 'function' &&
      typeof video.cancelVideoFrameCallback === 'function';
    let pending = null;
    function freezeVortex() {
      lastFrame = null;
      if (pending === null) return;
      if (useFrames) video.cancelVideoFrameCallback(pending);
      else cancelAnimationFrame(pending);
      pending = null;
    }
    function hide() {
      freezeVortex();
      canvas.hidden = true;
    }
    function schedule() {
      if (pending !== null || document.hidden || motion.matches || video.paused || video.ended) return;
      pending = useFrames ? video.requestVideoFrameCallback(draw) : requestAnimationFrame(draw);
    }
    function draw(now) {
      pending = null;
      if (document.hidden || motion.matches || video.paused || video.ended) return;
      if (crop && video.readyState >= 2) {
        ctx.clearRect(0, 0, patch.width, patch.height);
        ctx.drawImage(video, ...crop);
        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, patch);
        // Repetir la fase de ambas ondas sin perder precisión en sesiones largas.
        if (lastFrame !== null) elapsed += Math.max(0, now - lastFrame) / 1000;
        lastFrame = now;
        gl.uniform1f(time, elapsed < 2 ? elapsed : 2 + (elapsed - 2) % (20 * Math.PI / 3));
        gl.drawArrays(gl.TRIANGLES, 0, 3);
        canvas.hidden = false;
      }
      schedule();
    }
    function refresh() {
      hide();
      layout();
      schedule();
    }
    if (window.ResizeObserver) {
      const observer = new ResizeObserver(refresh);
      observer.observe(video.parentElement);
      for (const media of players) observer.observe(media);
      observer.observe(brand);
    }
    window.addEventListener('resize', refresh);
    document.addEventListener('visibilitychange', refresh);
    if (motion.addEventListener) motion.addEventListener('change', refresh);
    for (const media of players) {
      media.addEventListener('pause', () => { if (media === video) freezeVortex(); });
      media.addEventListener('playing', () => { if (media === video) schedule(); });
      media.addEventListener('resize', () => { if (media === video) refresh(); });
    }
    player.addEventListener('beforeclip', hide);
    player.addEventListener('afterclip', refresh);
    refresh();
  }

  const social=setupWatitaSocial(initial.social,initial.token,initial.account,initial.published);
  const clips = [
    ...initial.published,
    'assets/velero.mp4', 'assets/cielo.mp4', 'assets/jaguar.mp4', 'assets/taxi.mp4'
  ].filter(clip=>!social.state.hidden?.includes(clip));
  const descriptions = initial.descriptions;
  descriptions['assets/velero.mp4'] = {
    name: 'WATITA',
    photo: '',
    description: "Viaje al horizonte, guardando cada instante ¿A dónde irías? #WATITA #Viajes #Mar #Momentos #Aventura"
  };
  const rawHashtags = initial.hashtags;
  const commentCounts = initial.commentCounts;
  const hashtagGuide = new Map();
  function tagKeys(text) {
    return [...new Set((text.match(/#[\p{L}\p{N}_]+/gu) || []).map(tag => tag.toLowerCase()))];
  }
  for (const [tag, entries] of Object.entries(rawHashtags)) {
    if (!Array.isArray(entries)) continue;
    const key = tag.toLowerCase();
    if (!hashtagGuide.has(key)) hashtagGuide.set(key, new Set());
    for (const clip of entries) if (typeof clip === 'string') hashtagGuide.get(key).add(clip);
  }
  function reindexClip(clip, details) {
    for (const [key, entries] of hashtagGuide) {
      entries.delete(clip);
      if (!entries.size) hashtagGuide.delete(key);
    }
    if (!details) return;
    for (const key of tagKeys(details.description || '')) {
      if (!hashtagGuide.has(key)) hashtagGuide.set(key, new Set());
      hashtagGuide.get(key).add(clip);
    }
  }
  reindexClip('assets/velero.mp4', descriptions['assets/velero.mp4']);
  let indexedHidden = new Set(social.state.hidden || []);
  social.onChange(state => {
    const hidden = new Set(state.hidden || []);
    for (const id of hidden) if (!indexedHidden.has(id)) reindexClip(id, null);
    for (const id of indexedHidden) if (!hidden.has(id) && descriptions[id]) reindexClip(id, descriptions[id]);
    indexedHidden = hidden;
  });
  function normalizeSearch(value) {
    return String(value || '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().trim();
  }
  function searchTags(query) {
    const term = normalizeSearch(query).replace(/^#/, '');
    return [...hashtagGuide.entries()].map(([tag, ids]) => {
      const key = normalizeSearch(tag).slice(1);
      const score = !term ? 1 : key === term ? 3 : key.startsWith(term) ? 2 : key.includes(term) ? 1 : 0;
      return { tag, count: ids.size, score };
    }).filter(item => item.score && item.count).sort((a,b) => b.score - a.score || b.count - a.count || a.tag.localeCompare(b.tag)).slice(0,6);
  }
  function searchClips(query) {
    const term = normalizeSearch(query), items = [...new Set(clips)].filter(clip=>!social.state.hidden?.includes(clip));
    if (!term) {
      for (let i = items.length-1; i > 0; --i) {
        const j = Math.floor(Math.random() * (i+1));
        [items[i],items[j]] = [items[j],items[i]];
      }
      return items;
    }
    const tagTerm = term.replace(/^#/, ''), explicitTag = term.startsWith('#');
    if (!tagTerm) return items;
    const tagScores = new Map();
    for (const [tag, ids] of hashtagGuide) {
      const key = normalizeSearch(tag).slice(1);
      const score = key === tagTerm ? 300 : key.startsWith(tagTerm) ? 200 : key.includes(tagTerm) ? 100 : 0;
      if (score) for (const clip of ids) tagScores.set(clip, Math.max(score, tagScores.get(clip) || 0));
    }
    return items.map(clip => {
      const details = displayDetails(clip);
      let score = tagScores.get(clip) || 0;
      if (!explicitTag) {
        if (normalizeSearch(details?.description).includes(term)) score += 30;
        if (normalizeSearch(details?.name).includes(term)) score += 20;
      }
      return {clip, score};
    }).filter(item => item.score).sort((a,b) => b.score-a.score).map(item => item.clip);
  }
  function renderPublisher(container, details, onTag, onAuthor) {
    container.hidden = !details;
    if (!details) return;
    const name = details.name || 'Usuario', avatar = container.querySelector('.publisherAvatar');
    avatar.textContent = name.trim().charAt(0).toUpperCase() || 'U';
    if (typeof details.photo === 'string' && details.photo.startsWith('data:image/jpeg;base64,')) {
      const img = document.createElement('img');
      img.alt = '';
      img.src = details.photo;
      avatar.replaceChildren(img);
    }
    const authorName = container.querySelector('.publisherName');
    authorName.textContent = name;
    for (const element of [avatar, authorName]) {
      element.setAttribute('aria-label', 'Ver perfil de ' + name);
      element.onclick = event => { event.stopPropagation(); onAuthor?.(); };
    }
    const description = container.querySelector('.publisherText span');
    description.replaceChildren();
    const value = details.description || '';
    const pattern = /#[\p{L}\p{N}_]+/gu;
    let start = 0;
    for (const match of value.matchAll(pattern)) {
      description.append(document.createTextNode(value.slice(start, match.index)));
      const tag = document.createElement('button');
      tag.type = 'button';
      tag.className = 'hashtag';
      tag.textContent = match[0];
      tag.setAttribute('aria-label', 'Ver videos con ' + match[0]);
      tag.addEventListener('click', event => { event.stopPropagation(); onTag(match[0]); });
      description.append(tag);
      start = match.index + match[0].length;
    }
    description.append(document.createTextNode(value.slice(start)));
  }
  function mediaUrl(clip) {
    if(social.state.privateClips?.[clip])return 'private.php?clip='+encodeURIComponent(clip);
    const version = descriptions[clip]?.version;
    return /^[a-f0-9]{16}$/.test(version || '') ? clip + '?v=' + version : clip;
  }
  function displayDetails(clip) {
    const details = social.state.privateClips?.[clip] || descriptions[clip];
    if (!details) return null;
    const local = profiles.publisherFor(clip);
    const remote=social.state.profiles?.[details.authorId];
    return local ? {...details,...local} : remote ? {...details,...remote}:details;
  }
  function showDescription(clip) {
    renderPublisher(document.getElementById('feedInfo'), displayDetails(clip), tag => profiles.openSearch(tag), () => profiles.openAuthor(clip));
    refreshFeedActions(clip);
  }
  const players = [...document.querySelectorAll('.feedClip')];
  let [video, standby] = players;
  let pendingClip = null, muted = true, warmTimer;
  const message = document.getElementById('message');
  const messageText = document.getElementById('messageText'), retry = document.getElementById('retry');
  const sound = document.getElementById('sound'), progress = document.getElementById('progress');
  let current = 0, failed = 0, cameraActive = false;
  let heldBy = null, resumeOnReturn = false;
  let profileOpen = false, resumeFeed = false;
  const views = setupViews(initial.viewCounts, initial.token);
  const profiles = setupProfiles(clips, {
    social,
    bindViews: views.bind,
    recordView: clip=>{views.record(clip);social.seen(clip);},
    initialAccount: initial.account,
    refreshActions: () => refreshFeedActions(clips[current]),
    updateCommentCount(clip, count) {
      commentCounts[clip] = count;
      if (clips[current] === clip) renderCommentCount(clip);
      profiles.updatePreviewComments(clip, count);
    },
    commentCount: clip => Number(commentCounts[clip]) || 0,
    likeDisplay: clip => {
      const state = likes.get(clip);
      const count = state?.total || 0;
      return {count, label:state?.timer != null ? String(count) : compactLikes(count)};
    },
    likeClip: clip => addLike(clip, 0, 0, false),
    floatHeart: (layer, icon, x, y) => floatHeart(layer, icon, x, y),
    toast(text) {
      const status = document.getElementById('publishStatus');
      status.textContent = text;
      status.hidden = false;
      setTimeout(() => { if (status.textContent === text) status.hidden = true; }, 1800);
    },
    async countLikes(ids) {
      await likesReady;
      return ids.reduce((sum, id) => sum + (likes.get(id)?.total || 0), 0);
    },
    pause() {
      if (profileOpen) return;
      profileOpen = true;
      resumeFeed = !!pendingClip || !video.paused || heldBy !== null || resumeOnReturn;
      releaseHold();
      pauseFeed();
      clearWave();
    },
    token: initial.token,
    isMuted: () => muted,
    mediaUrl,
    editExisting: (clip, blob, done) => cameraReady.then(camera => camera.editExisting(clip, blob, done)),
    refreshPublisher: () => showDescription(clips[current]),
    details: clip => social.state.privateClips?.[clip] || descriptions[clip],
    publicDetails: clip => displayDetails(clip),
    searchClips,
    searchTags,
    authorClips(clip) {
      const details = displayDetails(clip), local = profiles.localClipsFor(clip);
      const authorId = details?.authorId;
      return clips.filter(item => !social.state.hidden?.includes(item) && (local.includes(item) ||
        (authorId && displayDetails(item)?.authorId === authorId) || item === clip));
    },
    updateClip(clip, details) {
      const wasVersion = descriptions[clip]?.version || '';
      descriptions[clip] = details;
      reindexClip(clip, details);
      if ((details.version || '') !== wasVersion && clips[current] === clip) startAt(clip);
      if (clips[current] === clip) showDescription(clip);
    },
    removeClip(clip) {
      const at = clips.indexOf(clip);
      if (at < 0) return;
      const playing = clips[current];
      clips.splice(at, 1);
      delete descriptions[clip];
      delete commentCounts[clip];
      reindexClip(clip, null);
      discardLikes(clip);
      current = Math.max(0, clips.indexOf(playing));
      startAt(clips.includes(playing) ? playing : clips[0]);
    },
    showPublisher: (container, clip, onTag, onAuthor) => renderPublisher(container, displayDetails(clip), onTag || (tag => profiles.openSearch(tag)), onAuthor || (() => profiles.openAuthor(clip))),
    resume() {
      profileOpen = false;
      if(social.state.hidden?.includes(pendingClip?.clip||clips[current])){exitSharedLoop();const available=clips.find(id=>!social.state.hidden?.includes(id));if(available)startAt(available);else{cancelPending();pauseFeed();showMessage('No hay videos disponibles.');}return;}
      if (resumeFeed && (pendingClip || (!video.ended && !video.error))) {
        if (document.hidden) resumeOnReturn = true;
        else play();
      }
    }
  });
  const feedActions = document.getElementById('feedActions');
  function renderCommentCount(clip) {
    const count = Number(commentCounts[clip]) || 0;
    document.getElementById('commentCount').textContent = compactLikes(count);
    const button = document.getElementById('feedCommentClip');
    button.title = count + ' comentarios';
    button.setAttribute('aria-label', 'Comentar. Total: ' + count);
  }
  function refreshFeedActions(clip) {
    renderCommentCount(clip);
    const own = profiles.canManage(clip);
    document.getElementById('feedReportClip').hidden = own || (social.account && descriptions[clip]?.authorId === social.account) || !clip?.startsWith('uploads/');
    document.getElementById('feedEditClip').hidden = !own;
    document.getElementById('feedDeleteClip').hidden = !own;
  }
  for (const [id, mode] of [['feedCommentClip','comments'],['feedShareClip','share'],['feedEditClip','edit'],['feedDeleteClip','delete']]) {
    document.getElementById(id).onclick = () => {
      if (pendingClip || cameraActive || profileOpen || !clips[current]) return;
      profiles.openFeedAction(mode, clips[current]);
    };
  }
  document.getElementById('feedReportClip').onclick=()=>{if(!pendingClip&&!cameraActive&&!profileOpen)profiles.reportClip(clips[current]);};
  function showMessage(text) { messageText.textContent = text; message.hidden = false; }
  function pauseFeed() {
    clearTimeout(warmTimer);
    for (const media of players) media.pause();
  }
  function play() {
    if (profileOpen || cameraActive || heldBy !== null || resumeOnReturn || document.hidden) return;
    const request = pendingClip;
    const media = request ? request.media : video;
    if (request) watchFrame(request);
    media.muted = muted;
    media.play()?.catch(error => {
      if (request !== pendingClip || error.name === 'AbortError' || !media.paused || media.error ||
          profileOpen || cameraActive || heldBy !== null || document.hidden) return;
      if (error.name === 'NotAllowedError' && !media.muted) {
        setMuted(true);
        play();
      } else showMessage('Toca para iniciar el video.');
    });
  }
  // Una onda breve en la parte visible del video, por debajo del aro y los controles.
  const wave = document.getElementById('touchWave');
  let waveFrame = null;
  function clearWave() {
    if (waveFrame !== null) cancelAnimationFrame(waveFrame);
    waveFrame = null;
    wave.hidden = true;
  }
  function rippleAt(event) {
    clearWave();
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    const ctx = wave.getContext('2d');
    if (!ctx) return;
    const box = video.getBoundingClientRect();
    const player = video.parentElement.getBoundingClientRect();
    const top = Math.max(box.top, player.top);
    const width = box.width, height = Math.min(box.bottom, player.bottom) - top;
    if (width <= 0 || height <= 0) return;
    const x = event.clientX - box.left, y = event.clientY - top;
    const ratio = Math.min(window.devicePixelRatio || 1, 1.5);
    wave.width = Math.ceil(width * ratio);
    wave.height = Math.ceil(height * ratio);
    wave.style.cssText = 'left:0;top:' + (top - player.top) + 'px;width:' + width + 'px;height:' + height + 'px';
    ctx.setTransform(wave.width / width, 0, 0, wave.height / height, 0, 0);
    const reach = Math.min(440, width * 0.95,
      Math.hypot(Math.max(x, width-x), Math.max(y, height-y)));
    const start = performance.now();
    function drawWave(now) {
      const t = Math.max(0, (now - start) / 720);
      if (t >= 1 || document.hidden) { clearWave(); return; }
      const r = 8 + reach * (1 - Math.pow(1 - t, 1.65));
      const inner = Math.max(0, r - 15), outer = r + 9;
      ctx.clearRect(0, 0, width, height);
      ctx.save();
      ctx.globalAlpha = (1 - t) * (1 - t * t);
      ctx.beginPath();
      ctx.arc(x, y, outer, 0, Math.PI * 2);
      if (inner > 0) {
        ctx.moveTo(x + inner, y);
        ctx.arc(x, y, inner, 0, Math.PI * 2, true);
      }
      ctx.clip('evenodd');
      // Refractar una franja del fotograma detenido sin mover el resto.
      if (video.paused && video.readyState >= 2) {
        const zoom = 1 + 3.5 / (r + 12);
        ctx.drawImage(video, x * (1 - zoom), y + (box.top - top - y) * zoom,
          width * zoom, box.height * zoom);
      }
      const light = ctx.createRadialGradient(x, y, inner, x, y, outer);
      light.addColorStop(0, 'rgba(165,255,82,0)');
      light.addColorStop(0.38, 'rgba(156,255,74,.16)');
      light.addColorStop(0.54, 'rgba(15,53,28,.32)');
      light.addColorStop(0.62, 'rgba(244,255,229,.95)');
      light.addColorStop(0.69, 'rgba(177,255,94,.56)');
      light.addColorStop(1, 'rgba(177,255,94,0)');
      ctx.fillStyle = light;
      ctx.fillRect(x-outer, y-outer, outer*2, outer*2);
      ctx.restore();
      wave.hidden = false;
      waveFrame = requestAnimationFrame(drawWave);
    }
    waveFrame = requestAnimationFrame(drawWave);
  }
  for (const media of players) media.addEventListener('emptied', () => { if (media === video) clearWave(); });
  window.addEventListener('resize', clearWave);
  document.addEventListener('visibilitychange', clearWave);

  // Cada video conserva su propia cola aunque el reproductor ya haya pasado al siguiente.
  const likeButton = document.getElementById('likeButton');
  const likeCount = document.getElementById('likeCount');
  const hearts = document.getElementById('hearts');
  const heartIcon = likeButton.querySelector('.heart');
  const likes = new Map([...clips,...Object.keys(social.state.privateClips||{})].map(id => [id,{total:Number(social.state.likes?.[id])||0,pending:0,timer:null,queue:[],busy:false}]));
  const saveDelay = 2000;
  let likePulse;
  function compactLikes(n) {
    if (n < 1000) return String(n);
    const unit = n >= 1000000 ? 1000000 : 1000;
    return String(Math.floor(n * 10 / unit) / 10) + (unit === 1000 ? 'k' : 'M');
  }
  function renderLikes(id = clips[current]) {
    const state = likes.get(id);
    if (!state) return;
    const n = state.total, label = state.timer !== null ? String(n) : compactLikes(n);
    if (id === clips[current]) {
      likeCount.textContent = label;
      likeButton.title = n + ' Me gusta';
      likeButton.setAttribute('aria-label', 'Dar Me gusta. Total: ' + n);
    }
    profiles.updatePreviewLikes(id, n, label);
  }
  function validCount(value) {
    return Number.isSafeInteger(value) && value >= 0 ? value : 0;
  }
  function clearLikes(state) {
    clearTimeout(state.timer);
    state.timer = null;
    state.pending = 0;
    state.queue = [];
    state.actor = '';
  }
  async function saveLikes(id) {
    const state = likes.get(id);
    if (!state) return;
    clearTimeout(state.timer);
    state.timer = null;
    if (state.busy) return state.busy;
    while (state.pending && state.actor) {
      const amount = Math.min(100, state.pending);
      state.pending -= amount;
      state.queue.push({amount, actor:state.actor, batch:social.randomBatch(), retries:0});
    }
    const entry = state.queue[0];
    if (!entry || entry.actor !== social.account) return;
    state.busy = social.request('social_like', {clip:id, amount:entry.amount, batch:entry.batch}, entry.actor, true)
      .then(result => {
        if (state.queue[0] !== entry || entry.actor !== social.account) return;
        state.queue.shift();
        state.total = validCount(result.total) + state.pending + state.queue.reduce((sum, e) => sum + e.amount, 0);
      }).catch(error => {
        if (state.queue[0] !== entry) return;
        const temporary = !error.status || error.status >= 500 || error.status === 429;
        if (temporary && entry.retries < 4) {
          clearTimeout(state.timer);
          state.timer = setTimeout(() => saveLikes(id), 2000 * 2 ** entry.retries++);
          return;
        }
        clearLikes(state);
        state.total = validCount(social.state.likes?.[id]);
        if (error.status === 401) profiles.sessionExpired();
        social.refresh().catch(() => {});
      }).finally(() => {
        state.busy = null;
        if (likes.get(id) !== state) return;
        renderLikes(id);
        // Los toques durante la petición anterior conservan su propio plazo.
        if ((state.pending || state.queue.length) && state.timer === null) return saveLikes(id);
      });
    return state.busy;
  }
  function discardLikes(id) {
    const state = likes.get(id);
    if (state) clearLikes(state);
    likes.delete(id);
  }
  function flushLikes() {
    const saves = [];
    for (const [id, state] of likes) if (state.pending || state.queue.length) saves.push(saveLikes(id));
    return Promise.all(saves);
  }
  window.addEventListener('pagehide',flushLikes);
  document.addEventListener('visibilitychange',()=>{if(document.hidden)flushLikes();});
  window.addEventListener('online',flushLikes);
  const likesReady=Promise.resolve();
  social.onChange(data => {
    const hidden = new Set(data.hidden);
    for (const [id, item] of likes) {
      if (hidden.has(id) || (item.actor && item.actor !== social.account)) clearLikes(item);
      const total = validCount(data.likes?.[id]);
      if (!item.pending && !item.queue.length && item.total !== total) {
        item.total = total;
        renderLikes(id);
      }
    }
  });
  function addLike(id, clientX, clientY, animateFeed = true) {
    const state = likes.get(id);
    if (!state || social.state.privateClips?.[id] || social.state.hidden?.includes(id) || !profiles.like(id)) return false;
    state.actor=social.account;
    state.total++;
    state.pending++;
    clearTimeout(state.timer);
    state.timer = setTimeout(() => saveLikes(id), saveDelay);
    renderLikes(id);
    if (animateFeed && id === clips[current]) {
      floatHeart(hearts, heartIcon, clientX, clientY);
      if (heartIcon.animate && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
        if (likePulse) likePulse.cancel();
        likePulse = heartIcon.animate([
          { transform: 'scale(1)' }, { transform: 'scale(1.32)' }, { transform: 'scale(1)' }
        ], { duration: 230, easing: 'ease-out' });
      }
    }
    return true;
  }
  function floatHeart(layer, icon, clientX, clientY) {
    const box = layer.getBoundingClientRect();
    const x = clientX - box.left, y = clientY - box.top;
    const heart = icon.cloneNode(true);
    heart.style.left = x + 'px';
    heart.style.top = y + 'px';
    const direction = x < 60 ? 1 : x > box.width - 60 ? -1 : Math.random() < .5 ? -1 : 1;
    heart.style.setProperty('--drift', direction * (18 + Math.random() * 32) + 'px');
    heart.style.setProperty('--rise', Math.min(160 + Math.random() * 65, Math.max(68, y + 18)) + 'px');
    heart.style.setProperty('--tilt', direction * (8 + Math.random() * 13) + 'deg');
    heart.addEventListener('animationend', () => heart.remove(), { once: true });
    heart.addEventListener('animationcancel', () => heart.remove(), { once: true });
    layer.appendChild(heart);
  }
  likeButton.addEventListener('click', event => {
    if (pendingClip || video.readyState < 2 || video.error || !message.hidden) return;
    const box = heartIcon.getBoundingClientRect();
    addLike(clips[current], event.detail ? event.clientX : box.left + box.width/2,
      event.detail ? event.clientY : box.top + box.height/2);
  });

  // Los gestos funcionan también en las franjas libres de los videos horizontales.
  // Solo los toques sobre el video pueden dar un Me gusta o congelar el fotograma.
  const player = video.parentElement;
  const cue = document.getElementById('swipeCue');
  const holdDelay = 250, tapTolerance = 14;
  const dragFrames = watitaDragPreview(player, document.getElementById('clipStill'), true);
  let press = null, refreshing = false;
  function cancelPress() {
    if (press) clearTimeout(press.timer);
    press = null;
    if (!refreshing) cue.hidden = true;
  }
  function readSwipe(point, event) {
    const dx = event.clientX - point.clientX, dy = event.clientY - point.clientY;
    const x = Math.abs(dx), y = Math.abs(dy);
    if (Math.hypot(x, y) <= tapTolerance) return null;
    if (!point.dragged) {
      point.dragged = true;
      clearTimeout(point.timer);
    }
    // Una diagonal ambigua no debe recargar la página ni encender la cámara.
    if (x >= y * 1.35) return { dir: dx < 0 ? 'left' : 'right', ready: x >= point.minX };
    if (y >= x * 1.35) return { dir: dy < 0 ? 'up' : 'down', ready: y >= point.minY };
    return null;
  }
  function refreshPage() {
    if (refreshing) return;
    refreshing = true;
    player.classList.add('refresh-wave');
    const effect = new Promise(resolve => setTimeout(resolve, matchMedia('(prefers-reduced-motion: reduce)').matches ? 0 : 200));
    cue.textContent = '↓ Actualizando…';
    cue.dataset.state = 'ready';
    cue.hidden = false;
    const saved = flushLikes();
    const reload = () => window.location.reload();
    Promise.all([effect, Promise.race([saved, new Promise(resolve => setTimeout(resolve, 700))]).catch(() => {})]).then(reload, reload);
  }
  function runSwipe(dir, index, fraction = 0) {
    if (dir === 'down') {
      refreshPage();
    } else if (dir === 'up') {
      cameraReady.then(camera => {
        if (camera) camera.recordFromSwipe();
        else showMessage('No se pudo cargar la cámara. Desliza hacia abajo para actualizar.');
      });
    } else {
      // Partir del clip bajo el dedo incluso si terminó durante el gesto.
      const target = index + (dir === 'left' ? 1 : -1);
      if (target === position && !video.error) return;
      failed = 0;
      clearWave();
      load(target, dir, fraction);
    }
  }
  player.addEventListener('pointerdown', event => {
    if (profileOpen || cameraActive || refreshing) return;
    if (!event.isPrimary) {
      releaseHold();
      return;
    }
    if (event.button !== 0 || press || heldBy !== null ||
        (event.target !== video && event.target !== player)) return;
    player.setPointerCapture(event.pointerId);
    const point = press = {
      pointerId: event.pointerId, clientX: event.clientX, clientY: event.clientY,
      clip: clips[current], index: position, start: event.timeStamp, dragged: false,
      minX: Math.max(48, Math.min(76, player.clientWidth * .15)),
      minY: Math.max(68, Math.min(108, player.clientHeight * .13)),
      canReact: !pendingClip && event.target === video && !video.paused && !video.ended && !video.error && video.readyState >= 2
    };
    if (!point.canReact) return;
    point.timer = setTimeout(() => {
      if (press !== point || point.dragged || point.clip !== clips[current] ||
          video.paused || video.ended || video.error) return;
      press = null;
      heldBy = point.pointerId;
      video.classList.add('held');
      video.pause();
      rippleAt(point);
    }, holdDelay);
  });
  player.addEventListener('pointermove', event => {
    if (!press || press.pointerId !== event.pointerId) return;
    const swipe = readSwipe(press, event);
    cue.hidden = swipe?.dir !== 'down';
    if (swipe?.dir === 'down') {
      cue.textContent = swipe.ready ? '↓ Suelta para actualizar' : '↓ Actualizar';
      cue.dataset.state = swipe.ready ? 'ready' : 'drag';
    }
    if (swipe && ['left','right'].includes(swipe.dir) && !pendingClip && press.index === position) {
      const target = order[press.index + (swipe.dir === 'left' ? 1 : -1)];
      if (target) {
        if (!press.dragPaused && !video.paused) { press.dragPaused = true; video.pause(); }
        clearTimeout(warmTimer);
        feedSlide.cancel();
        dragFrames.show(video, mediaUrl(target), event.clientX - press.clientX);
        return;
      }
    }
    dragFrames.reset();
  });
  function releaseHold() {
    const paused = press?.dragPaused;
    dragFrames.reset();
    cancelPress();
    if (paused) {
      if (document.hidden) resumeOnReturn = true;
      else play();
    }
    if (heldBy === null) return;
    heldBy = null;
    video.classList.remove('held');
    if (video.error || video.ended) return;
    if (document.hidden) resumeOnReturn = true;
    else play();
  }
  for (const name of ['pointerup', 'pointercancel', 'lostpointercapture']) {
    player.addEventListener(name, event => {
      if (name === 'lostpointercapture' && event.target !== player) return;
      if (event.pointerId === heldBy) { releaseHold(); return; }
      if (!press || event.pointerId !== press.pointerId) return;
      const point = press;
      const swipe = name === 'pointerup' ? readSwipe(point, event) : null;
      const valid = swipe?.ready && !cameraActive && !document.hidden;
      const lateral = valid && ['left','right'].includes(swipe.dir) && point.index + (swipe.dir === 'left' ? 1 : -1) >= 0;
      const fraction = lateral ? dragFrames.fraction() : 0;
      cancelPress();
      if (!lateral || !fraction) dragFrames.reset();
      if (valid) {
        if (point.dragPaused && !lateral && swipe.dir === 'up') play();
        runSwipe(swipe.dir, point.index, fraction);
      } else {
        if (point.dragPaused) {
          if (document.hidden) resumeOnReturn = true;
          else play();
        }
        if (name === 'pointerup' && point.canReact && !point.dragged && event.timeStamp - point.start < holdDelay)
          addLike(point.clip, point.clientX, point.clientY);
      }
    });
  }
  player.addEventListener('contextmenu', event => {
    if (press || heldBy !== null || (event.target === video && event.pointerType === 'touch')) event.preventDefault();
  });
  window.addEventListener('blur', releaseHold);
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) {
      releaseHold();
      if (pendingClip || !video.paused) {
        resumeOnReturn = true;
        pauseFeed();
      }
    } else if (resumeOnReturn) {
      resumeOnReturn = false;
      if (pendingClip || (!video.error && !video.ended)) play();
    }
  });

  // El catálogo es estable. El historial guarda la ruta real de cada gesto.
  let order = [], position = 0, sharedLoopClip = '', unavailableShared = false, repeatPending = false;
  function exitSharedLoop() {
    if (!sharedLoopClip) return;
    sharedLoopClip = '';
    for (const media of players) media.loop = false;
    // Al navegar al feed normal, el enlace deja de fijar el video compartido.
    try {
      const url = new URL(location.href);
      url.searchParams.delete('clip');
      history.replaceState(history.state, '', url.href);
    } catch {}
  }
  function appendRound() {
    const batch=clips.filter(clip=>!social.state.hidden?.includes(clip));
    if(!batch.length)return;
    for (let i = batch.length-1; i>0; --i) {
      const j = Math.floor(Math.random()*(i+1));
      [batch[i],batch[j]] = [batch[j],batch[i]];
    }
    const preferences=social.state.interests||{};
    const scores=new Map(batch.map(clip=>[clip,Math.random()*5+Math.min(10,tagKeys(displayDetails(clip)?.description||'').reduce((n,t)=>n+Math.log2(1+(preferences[t]||0)),0))]));
    batch.sort((a,b)=>scores.get(b)-scores.get(a));
    let last = order[order.length-1];
    if (!last) try { last = sessionStorage.getItem('watita.last'); } catch {}
    if (batch.length>1 && batch[0] === last) {
      const j = 1 + Math.floor(Math.random()*(batch.length-1));
      [batch[0],batch[j]] = [batch[j],batch[0]];
    }
    // Si hay suficientes clips, tampoco repetir dentro de la siguiente ventana.
    for (let n=0; batch.length >= 11 && n<10 && order.length; n++) {
      const span = Math.min(10-n,batch.length-1-n);
      if (!span) break;
      const recent = order.slice(-span);
      if (!recent.includes(batch[n])) continue;
      const j = batch.findIndex((id,k)=>k>n && !recent.includes(id));
      if (j>n) [batch[n],batch[j]]=[batch[j],batch[n]];
    }
    order.push(...batch);
  }
  function startAt(clip) {
    order = [];
    appendRound();
    const i = order.indexOf(clip);
    if (i>0) [order[0],order[i]] = [order[i],order[0]];
    load(0);
  }
  function preload() {
    if (pendingClip || !('serviceWorker' in navigator) || document.hidden || cameraActive || profileOpen ||
        !navigator.serviceWorker.controller) return;
    const next = [...new Set(order.slice(position+1,position+11))]
      .filter(id=>id!==clips[current] && !descriptions[id]?.version).slice(0,10);
    navigator.serviceWorker.controller.postMessage({type:'watita-next', now:clips[current], next});
  }
  if ('serviceWorker' in navigator && window.isSecureContext) {
    navigator.serviceWorker.addEventListener('controllerchange',preload);
    navigator.serviceWorker.register('./precarga.php',{type:'module',scope:'./'})
      .catch(()=>{}); // La reproducción directa funciona también sin caché.
    document.addEventListener('visibilitychange',preload);
  }
  // El elemento visible conserva su imagen. Solo se cambia la fuente del otro.
  const still = document.getElementById('clipStill');
  const feedSlide = watitaSlide();
  function keepPicture() {
    if (!still.hidden || player.classList.contains('starting') || video.readyState < 2 || !video.videoWidth) return;
    // Si Android recicla la superficie de video, la última imagen sigue en el lienzo.
    try {
      const scale = Math.min(1, 1600 / Math.max(video.videoWidth, video.videoHeight));
      still.width = Math.round(video.videoWidth * scale);
      still.height = Math.round(video.videoHeight * scale);
      still.getContext('2d').drawImage(video, 0, 0, still.width, still.height);
      still.hidden = false;
    } catch { still.hidden = true; }
  }
  function prepare(media, clip, priority) {
    media.preload = priority;
    const source = mediaUrl(clip);
    if (media.getAttribute('src') === source && !media.error && !media.ended) {
      if (priority === 'auto' && media.currentTime > 0) media.currentTime = 0;
      return;
    }
    media.pause();
    media.muted = true;
    media.src = source;
    media.load();
  }
  function warmNext() {
    clearTimeout(warmTimer);
    if (position + 1 >= order.length || pendingClip || cameraActive || profileOpen || document.hidden) return;
    // Dar prioridad al video en reproducción y reutilizar la precarga por rangos.
    warmTimer = setTimeout(() => {
      if (pendingClip || cameraActive || profileOpen || document.hidden || video.paused) return;
      prepare(standby, order[position + 1], 'metadata');
    }, 450);
  }
  function cancelPending() {
    const request = pendingClip;
    if (!request) return;
    pendingClip = null;
    clearTimeout(request.timer);
    if (request.frame != null) request.media.cancelVideoFrameCallback?.(request.frame);
    request.media.pause();
    request.media.muted = true;
  }
  function watchFrame(request) {
    const media = request.media;
    if (request.frame != null || !media.requestVideoFrameCallback) return;
    request.frame = media.requestVideoFrameCallback(() => {
      request.frame = null;
      if (pendingClip === request) present(request);
    });
  }
  function present(request) {
    const media = request.media;
    if (pendingClip !== request || media.paused || media.error || media.seeking ||
        media.readyState < 2 || !media.videoWidth || document.hidden || profileOpen || cameraActive) return;
    clearTimeout(request.timer);
    if (request.frame != null) media.cancelVideoFrameCallback?.(request.frame);
    pendingClip = null;
    player.dispatchEvent(new Event('beforeclip'));
    video.removeAttribute('id');
    video.setAttribute('aria-hidden', 'true');
    video.muted = true;
    standby = video;
    standby.loop = false;
    video = media;
    video.id = 'video';
    video.removeAttribute('aria-hidden');
    player.classList.remove('starting');
    feedActions.hidden = false;
    dragFrames.reset();
    feedSlide.start(video, still, request.direction, true, request.fraction);
    current = clips.indexOf(request.clip);
    showDescription(request.clip);
    failed = 0;
    try {sessionStorage.setItem('watita.last',request.clip);if(!social.account)localStorage.setItem('watita.guest.last',request.clip);}catch{}
    clearWave();
    hearts.textContent = '';
    if (likePulse) likePulse.cancel();
    renderLikes();
    progress.style.width = '0%';
    message.hidden = true;
    player.dispatchEvent(new Event('afterclip'));
    views.bind(document.getElementById('feedViews'), request.clip);
    views.record(request.clip);social.seen(request.clip);
    preload();
    for (const neighbor of [order[position+1],order[position-1]]) if(neighbor) watitaFirstFrames.get(mediaUrl(neighbor));
    warmNext();
  }
  function load(index, direction = '', fraction = 0) {
    if (!fraction) dragFrames.reset();
    if (unavailableShared) {
      unavailableShared = false;
      try { const url = new URL(location.href); url.searchParams.delete('clip'); history.replaceState(history.state,'',url.href); } catch {}
      retry.textContent = 'Reproducir';
    }
    if (index < 0) { refreshPage(); return; }
    // Conservar un historial acotado incluso en sesiones largas de reproducción automática.
    if (index > Math.max(160, clips.length * 2)) {
      const drop = index - Math.max(80, clips.length);
      order.splice(0, drop);
      index -= drop;
    }
    if (index + Math.min(10,clips.length-1) >= order.length) appendRound();
    clearTimeout(warmTimer);
    cancelPending();
    feedSlide.cancel();
    position = index;
    repeatPending = false;
    let clip=order[index];
    if(clip&&social.state.hidden?.includes(clip)){order=order.filter(id=>!social.state.hidden?.includes(id));if(!order.length)appendRound();position=Math.min(index,Math.max(0,order.length-1));clip=order[position];}
    if(!clip){showMessage('No hay videos disponibles.');return;}
    if (sharedLoopClip && clip !== sharedLoopClip) exitSharedLoop();
    keepPicture();
    video.pause();
    message.hidden = true;
    prepare(standby, clip, 'auto');
    standby.loop = false; // Cada vuelta se reinicia explícitamente para contarla.
    pendingClip = { media: standby, clip, direction, fraction };
    if (document.hidden) resumeOnReturn = true;
    play();
  }
  for (const media of players) {
    media.addEventListener('playing', () => {
      if (media.paused) return;
      if (media === video && !pendingClip) {
        if (repeatPending) { repeatPending = false; views.record(clips[current]); }
        message.hidden = true;
        warmNext();
        return;
      }
      const request = pendingClip;
      if (!request || request.media !== media) return;
      // Algunos WebView omiten el aviso de fotograma para un video oculto.
      // En ese caso esperar reproducción efectiva y dos ciclos de pintura.
      clearTimeout(request.timer);
      request.timer = setTimeout(() => {
        if (pendingClip !== request) return;
        requestAnimationFrame(() => requestAnimationFrame(() => present(request)));
      }, media.requestVideoFrameCallback ? 180 : 0);
    });
    media.addEventListener('ended', () => {
      if (!media.ended) return;
      if (media === video && !pendingClip) {
        if (sharedLoopClip && clips[current] === sharedLoopClip) {
          repeatPending = true;
          media.currentTime = 0;
          play();
        } else load(position + 1);
      }
      else if (pendingClip?.media === media) skipFailed();
    });
    media.addEventListener('timeupdate', () => {
      if (media !== video || pendingClip) return;
      progress.style.width = (Number.isFinite(media.duration) && media.duration > 0 ?
        media.currentTime / media.duration * 100 : 0) + '%';
    });
    media.addEventListener('error', () => {
      if (media.error && (pendingClip ? media === pendingClip.media : media === video)) skipFailed();
    });
  }
  function skipFailed() {
    dragFrames.reset();
    if (sharedLoopClip && (pendingClip?.clip === sharedLoopClip || clips[current] === sharedLoopClip)) {
      cancelPending();
      failed = clips.length;
      showMessage('No se pudo reproducir el video.');
      return;
    }
    if (++failed < clips.length) load(position + 1);
    else {
      cancelPending();
      showMessage('No se pudieron cargar los videos.');
    }
  }
  retry.addEventListener('click', () => {
    if (unavailableShared) {
      unavailableShared = false;
      try {
        const url = new URL(location.href);
        url.searchParams.delete('clip');
        history.replaceState(history.state, '', url.href);
      } catch {}
      retry.textContent = 'Reproducir';
      load(0);
      return;
    }
    const restart = failed >= clips.length || video.error;
    failed = 0;
    if (restart) load(position); else play();
  });
  function setMuted(value) {
    muted = value;
    (pendingClip?.media || video).muted = value;
    sound.setAttribute('aria-pressed', String(!value));
    const label = value ? 'Activar sonido' : 'Silenciar';
    sound.setAttribute('aria-label', label);
    sound.title = label;
  }
  sound.addEventListener('click', () => setMuted(!muted));
  const modalStack = [];
  function updateModalStack(records) {
    for (const record of records) {
      const dialog = record.target;
      if (!(dialog instanceof HTMLDialogElement)) continue;
      const old = modalStack.indexOf(dialog);
      if (old !== -1) modalStack.splice(old,1);
      if (dialog.open) modalStack.push(dialog);
    }
  }
  const modalObserver = new MutationObserver(updateModalStack);
  modalObserver.observe(document.body,{subtree:true,attributes:true,attributeFilter:['open']});
  window.watitaBack = () => {
    // Leer también las aperturas que todavía no llegaron al observador.
    updateModalStack(modalObserver.takeRecords());
    const top = modalStack.slice().reverse().find(dialog => dialog.open);
    if (top) {
      if (top.dispatchEvent(new Event('cancel',{cancelable:true})) && top.open) top.close();
      return true;
    }
    const trim = document.getElementById('trimPanel');
    if (!trim.hidden) { document.getElementById('trimClose').click(); return true; }
    if (cameraActive) { document.getElementById('exitCamera').click(); return true; }
    return false;
  };
  let lastHidden = new Set(social.state.hidden || []);
  social.onChange(state => {
    const hidden = new Set(state.hidden || []), newly = [...hidden].filter(id => !lastHidden.has(id));
    lastHidden = hidden;
    if (!newly.length) return;
    navigator.serviceWorker?.controller?.postMessage({type:'watita-hide', clips:newly});
    watitaFirstFrames.clear();
    clearTimeout(warmTimer);
    dragFrames.reset();
    const dragged = press?.dragPaused;
    cancelPress();
    if (hidden.has(clips[current]) || hidden.has(pendingClip?.clip)) {
      const next = [pendingClip?.clip, ...order.slice(position + 1), ...clips].find(id => id && !hidden.has(id));
      exitSharedLoop();
      cancelPending();
      pauseFeed();
      releaseHold();
      feedSlide.cancel();
      player.dispatchEvent(new Event('beforeclip'));
      player.classList.add('starting');
      still.hidden = feedActions.hidden = true;
      document.getElementById('feedInfo').hidden = true;
      for (const media of players) {
        media.removeAttribute('src');
        media.load();
      }
      if (next) startAt(next);
      else showMessage('No hay videos disponibles.');
      return;
    }
    position = order.slice(0, position).filter(id => !hidden.has(id)).length;
    order = order.filter(id => !hidden.has(id));
    if (order.length <= position + 10) appendRound();
    if (hidden.has(standby.getAttribute('src')?.split('?')[0])) {
      standby.removeAttribute('src');
      standby.load();
    }
    if (dragged) play();
    preload();
    warmNext();
  });
  const sharedClip = new URLSearchParams(location.search).get('clip');
  if (sharedClip && clips.includes(sharedClip)) {
    sharedLoopClip = sharedClip;
    startAt(sharedClip);
  } else if (sharedClip) {
    unavailableShared = true;
    showMessage('Este video compartido ya no está disponible.');
    retry.textContent = 'Explorar videos';
  } else if(clips.includes(social.state.last))startAt(social.state.last);
  else if(!social.account){let last='';try{last=localStorage.getItem('watita.guest.last')||'';}catch{}if(clips.includes(last))startAt(last);else load(0);}
  else load(0);

  // La cámara mantiene el mismo video y la posición de lectura del reproductor.
  const cameraReady = import('./camara.js?v=20').then(({ setupCamera }) => {
    const status = document.getElementById('publishStatus');
    let wasPlaying = false, toastTimer;
    return setupCamera({
      profiles,
      token: initial.token,
      onOpen() {
        clearTimeout(toastTimer);
        status.hidden = true;
        wasPlaying = !!pendingClip || !video.paused || heldBy !== null || resumeOnReturn;
        cameraActive = true;
        releaseHold();
        clearWave();
        pauseFeed();
      },
      onClose(publishedClip, details) {
        cameraActive = false;
        if (publishedClip) {
          social.published(publishedClip);
          descriptions[publishedClip] = details;
          reindexClip(publishedClip, details);
          const previous = clips.indexOf(publishedClip);
          if (previous !== -1) clips.splice(previous, 1);
          clips.unshift(publishedClip);
          if (!likes.has(publishedClip)) {
            likes.set(publishedClip, {total:0,pending:0,timer:null,queue:[],busy:false});
          }
          failed = 0;
          resumeOnReturn = document.hidden;
          exitSharedLoop();
          sharedLoopClip = publishedClip;
          startAt(publishedClip);
          status.textContent = 'Video publicado';
          status.hidden = false;
          toastTimer = setTimeout(() => { status.hidden = true; }, 2100);
          return;
        }
        if (!wasPlaying || (!pendingClip && video.error)) return;
        if (document.hidden) resumeOnReturn = true;
        else if (pendingClip || !video.ended) play();
      }
    });
  }).catch(error => console.error('No se pudo cargar la cámara de WATITA.', error));
})();
