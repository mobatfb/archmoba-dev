const $ = id => document.getElementById('files-' + id);
const node = (tag,value,cls) => {
  const el = document.createElement(tag);
  if (value != null) el.textContent = value;
  if (cls) el.className = cls;
  return el;
};
const button = (text,run,cls) => {
  const b = node('button',text,cls);
  b.type = 'button';
  b.onclick = run;
  return b;
};
const MAX_PREVIEW = 10000000;
const formatSize = n => {
  const units = ['B','KB','MB','GB','TB','PB'];
  let u = 0;
  while (n >= 1000 && u < units.length-1) { n /= 1000; u++; }
  return n.toLocaleString('es-EC',{maximumFractionDigits:2}) + ' ' + units[u];
};
const ext = f => f.name.includes('.') ? f.name.split('.').pop().toLowerCase() : '';
const type = f => f.drive ? 'Unidad' : f.dir ? 'Carpeta' : ext(f).toUpperCase() || 'Archivo';
const date = f => f.modified ? new Date(f.modified).toLocaleString('es-EC',{dateStyle:'short',timeStyle:'short'}) : '';
const order = new Intl.Collator('es',{numeric:true,sensitivity:'base'});
const image = {png:'png',jpg:'jpeg',jpeg:'jpeg',webp:'webp',gif:'gif',bmp:'bmp',avif:'avif',svg:'svg+xml'};
const media = {mp3:'audio/mpeg',m4a:'audio/mp4',wav:'audio/wav',ogg:'audio/ogg',mp4:'video/mp4',webm:'video/webm'};
function icon(f) {
  const e = ext(f);
  const i = node('i',f.drive ? 'HD' : f.dir ? '' : (e.toUpperCase() || '···').slice(0,3),
    f.dir && !f.drive ? 'file-icon folder-art' : 'file-icon');
  i.setAttribute('aria-hidden','true');
  const shade = f.drive ? '#586987' : e==='pdf' ? '#d34d67' : Object.hasOwn(image,e) ? '#229a87' :
    Object.hasOwn(media,e) ? '#8150cc' : ['xlsx','csv','xls'].includes(e) ? '#229764' : '#4973cc';
  i.style.setProperty('--hue',shade);
  return i;
}

export function explorer() {
  const shell = document.querySelector('.files-shell');
  const list = $('list'), search = $('search'), quick = $('quick'), shade = $('shade'), content = $('content');
  const dialog = shade.querySelector('section');
  let channel, revision, task, transfer, objectURL, focus, selected, lastTap, pressTimer;
  let roots = [], items = [], next = null, cursor = 0, history = [[]], sort = 'name', direction = 1;
  const here = () => history[cursor];
  const root = () => roots.find(f => f.root === here()[0]);
  const names = () => here().length ? ['Este equipo',root()?.name || 'Carpeta',...here().slice(1)] : ['Este equipo'];
  const location = () => ({root:here()[0],path:here().slice(1)});
  const message = text => list.replaceChildren(node('p',text,'files-empty'));

  function go(path,step=0) {
    if (!channel) return;
    if (step) cursor += step;
    else if (JSON.stringify(path) !== JSON.stringify(here())) {
      history.splice(++cursor);
      history.push(path);
    }
    search.value = '';
    load();
  }
  function navigation() {
    const path = here(), trail = names();
    $('back').disabled = !cursor || !channel;
    $('forward').disabled = cursor + 1 >= history.length || !channel;
    $('up').disabled = !path.length || !channel;
    $('path').replaceChildren();
    trail.forEach((name,i) => {
      if (i) $('path').append('›');
      $('path').append(button(name,() => go(path.slice(0,i))));
    });
    $('path').scrollLeft = $('path').scrollWidth;
    const side = $('side');
    side.replaceChildren();
    quick.replaceChildren();
    for (const f of [{name:'Este equipo',root:'',drive:true},...roots]) {
      if (f === roots.find(item => !item.drive)) side.append(node('h3','Acceso rápido'));
      if (f === roots.find(item => item.drive)) side.append(node('h3','Dispositivos'));
      const link = button('',() => go(f.root ? [f.root] : []));
      link.append(icon(f),node('span',f.name));
      if (f.root === (path[0] || '')) link.className = 'current';
      side.append(link);
      quick.add(new Option(f.name,f.root));
    }
    if (path.length > 1) {
      quick.add(new Option(trail.at(-1),'current'));
      side.append(node('h3','Ruta actual'));
      trail.slice(1).forEach((name,i) => {
        const link = button('',() => go(path.slice(0,i+1)));
        link.append(icon({dir:true,name}),node('span',name));
        if (i+1 === path.length) link.className = 'current';
        side.append(link);
      });
    }
    quick.value = path.length > 1 ? 'current' : path[0] || '';
    quick.disabled = search.disabled = !channel;
  }
  $('back').onclick = () => go(null,-1);
  $('forward').onclick = () => go(null,1);
  $('up').onclick = () => go(here().slice(0,-1));
  quick.onchange = () => { if (quick.value !== 'current') go(quick.value ? [quick.value] : []); };
  $('reload').onclick = () => {
    if (!channel) { shell.querySelector('.status').click(); return; }
    load(false,true);
  };
  $('more').onclick = () => load(true);
  search.oninput = () => { if (channel) render(); };
  for (const b of shell.querySelectorAll('[data-sort]')) b.onclick = () => {
    if (!channel) return;
    direction = sort === b.dataset.sort ? -direction : 1;
    sort = b.dataset.sort;
    render();
  };
  function cancel() {
    clearTimeout(pressTimer);
    task?.abort();
    task = null;
    lastTap = selected = null;
    close();
  }
  async function load(more=false,refresh=false) {
    cancel();
    const ctl = task = new AbortController();
    $('more').hidden = true;
    $('count').textContent = 'Cargando…';
    if (!more) { next = null; items = []; message('Cargando…'); list.scrollTop = 0; }
    navigation();
    try {
      if (!here().length || refresh) {
        const {meta} = await channel.fileRequest({op:'roots'},ctl.signal);
        if (ctl.signal.aborted) return;
        roots = meta.items;
        if (here().length && !root()) { history = [[]]; cursor = 0; }
        navigation();
      }
      if (here().length) {
        const {meta} = await channel.fileRequest({op:'list',...location(),offset:next || 0},ctl.signal);
        if (ctl.signal.aborted) return;
        items.push(...meta.items);
        next = meta.next;
      } else items = roots.slice();
      render();
    } catch (e) {
      if (ctl.signal.aborted) return;
      if (!more) message(e.message);
      $('count').textContent = 'No se pudo cargar. Pulsa ↻ para reintentar.';
      $('more').hidden = !more;
    } finally { if (task === ctl) task = null; }
  }
  function render() {
    clearTimeout(pressTimer);
    const q = search.value.trim().toLocaleLowerCase();
    const visible = items.filter(f => f.name.toLocaleLowerCase().includes(q));
    const compare = (a,b) => sort === 'name' ? order.compare(a.name,b.name) :
      sort === 'type' ? order.compare(type(a),type(b)) : (a[sort] || 0)-(b[sort] || 0);
    if (here().length) visible.sort((a,b) => Number(b.dir)-Number(a.dir) || direction*compare(a,b) || order.compare(a.name,b.name));
    else visible.sort((a,b) => Number(!!a.drive)-Number(!!b.drive) ||
      (a.drive ? order.compare(a.name,b.name) : roots.indexOf(a)-roots.indexOf(b)));
    for (const b of shell.querySelectorAll('[data-sort]')) b.dataset.order = b.dataset.sort === sort ? direction : '';
    const part = document.createDocumentFragment();
    let group = '';
    for (const f of visible) {
      if (!here().length) {
        const current = f.drive ? 'Dispositivos' : 'Accesos rápidos';
        if (current !== group) { group = current; part.append(node('h3',group,'files-group')); }
      }
      part.append(row(f));
    }
    list.replaceChildren(part);
    if (!visible.length) message(q ? 'Sin resultados en los elementos cargados.' : here().length ?
      'Esta carpeta está vacía.' : 'No se encontraron ubicaciones accesibles en el equipo.');
    $('more').hidden = next == null;
    $('count').textContent = visible.length + (visible.length===1 ? ' elemento' : ' elementos') + (next == null ? '' : ' · Hay más');
  }
  function select(el,f) {
    list.querySelector('.chosen')?.classList.remove('chosen');
    el.classList.add('chosen');
    selected = f;
  }
  function row(f) {
    const el = node('div',null,'file-row');
    el.tabIndex = 0;
    el.title = f.name;
    el.setAttribute('role','group');
    el.setAttribute('aria-label',f.name);
    if (selected === f) el.classList.add('chosen');
    const name = node('div',null,'file-name');
    name.append(icon(f),node('span',f.name));
    const open = () => {
      clearTimeout(pressTimer);
      if (!shade.hidden || !list.contains(el)) return;
      if (f.dir) return go(f.root ? [f.root] : [...here(),f.name]);
      select(el,f);
      lastTap = null;
      showMenu(f,el);
    };
    const more = button(f.dir ? '›' : '⋮',e => { e.stopPropagation(); open(); });
    more.setAttribute('aria-label',(f.dir ? 'Abrir ' : 'Opciones de ') + f.name);
    const size = f.total ? formatSize(f.free)+' libres' : f.dir ? '' : formatSize(f.size);
    el.append(name,node('span',date(f),'detail'),node('span',type(f),'detail'),node('span',size,'file-size'),more);
    el.onclick = e => {
      if (f.dir) return open();
      select(el,f);
      const now = performance.now();
      if (e.detail >= 2 || (lastTap?.file === f && now-lastTap.time < 450)) open();
      else lastTap = {file:f,time:now};
    };
    el.onkeydown = e => {
      if (e.target === el && ['Enter',' '].includes(e.key)) { e.preventDefault(); open(); }
    };
    if (!f.dir) {
      let x,y;
      el.onpointerdown = e => {
        if (e.button || !e.isPrimary || e.target.closest('button')) return;
        x = e.clientX; y = e.clientY;
        clearTimeout(pressTimer);
        pressTimer = setTimeout(open,550);
      };
      el.onpointermove = e => { if (Math.hypot(e.clientX-x,e.clientY-y)>9) clearTimeout(pressTimer); };
      el.onpointerup = el.onpointerleave = el.onpointercancel = () => clearTimeout(pressTimer);
      el.oncontextmenu = e => { e.preventDefault(); open(); };
    }
    return el;
  }

  function close() {
    transfer?.abort();
    transfer = null;
    if (objectURL) URL.revokeObjectURL(objectURL);
    objectURL = null;
    content.replaceChildren();
    shade.hidden = true;
    shell.inert = false;
    focus?.focus({preventScroll:true});
    focus = null;
  }
  function showMenu(f,el) {
    focus = el;
    shade.hidden = false;
    shell.inert = true;
    dialog.classList.remove('viewing');
    $('title').textContent = f.name;
    const preview = button('Visualizar',() => read(f,true),'clay primary');
    preview.disabled = f.size >= MAX_PREVIEW;
    const details = button('Propiedades',() => {
      const dl = node('dl');
      for (const [label,value] of [['Nombre',f.name],['Tipo',type(f)],['Tamaño',formatSize(f.size)+' ('+f.size.toLocaleString('es-EC')+' bytes)'],
          ['Ubicación',names().join(' / ')],['Modificado',new Date(f.modified).toLocaleString('es-EC')]]) {
        dl.append(node('dt',label),node('dd',value));
      }
      content.replaceChildren(dl,button('Volver',() => showMenu(f,el),'clay'));
      $('close').focus({preventScroll:true});
    },'clay');
    content.replaceChildren(preview,button('Descargar',() => read(f,false),'clay'),details);
    if (preview.disabled) content.append(node('p','La vista previa solo admite archivos menores de 10 MB.'));
    $('close').focus({preventScroll:true});
  }
  $('close').onclick = close;
  shade.onclick = e => { if (e.target === shade) close(); };
  shade.onkeydown = e => {
    if (e.key === 'Escape') { e.preventDefault(); close(); }
    if (e.key === 'Tab') {
      const nodes = dialog.querySelectorAll('button:enabled,a[href],input,iframe,video,audio');
      const first = nodes[0], last = nodes[nodes.length-1];
      if (e.shiftKey && document.activeElement===first) { e.preventDefault(); last.focus(); }
      else if (!e.shiftKey && document.activeElement===last) { e.preventDefault(); first.focus(); }
    }
  };
  async function read(f,preview) {
    if (transfer || (preview && f.size >= MAX_PREVIEW)) return;
    const ctl = transfer = new AbortController();
    const signal = ctl.signal;
    const check = () => { if (signal.aborted) throw new DOMException('Cancelado','AbortError'); };
    const back = () => {
      if (objectURL) URL.revokeObjectURL(objectURL);
      objectURL = null;
      showMenu(f,focus);
    };
    const progress = node('progress'), label = node('p','Preparando…');
    progress.max = Math.max(1,f.size);
    progress.value = 0;
    content.replaceChildren(label,progress,button('Cancelar',close,'clay'));
    $('close').focus({preventScroll:true});
    let stream;
    try {
      if (!preview && f.size >= MAX_PREVIEW && typeof window.showSaveFilePicker === 'function') {
        try {
          const file = await window.showSaveFilePicker({suggestedName:f.name});
          check();
          stream = await file.createWritable();
        } catch (e) {
          if (e.name === 'AbortError') { if (!signal.aborted) back(); return; }
          if (e.name !== 'SecurityError' && e.name !== 'TypeError') throw e;
        }
      }
      const parts = [];
      let offset = 0;
      do {
        check();
        label.textContent = (preview ? 'Abriendo ' : 'Descargando ') + formatSize(offset) + ' de ' + formatSize(f.size);
        const {meta,data} = await channel.fileRequest({op:preview?'preview':'download',...location(),
          name:f.name,stamp:f.stamp,offset},signal);
        check();
        if (meta.offset!==offset || meta.size!==f.size || offset + data.length > f.size || (!data.length && f.size!==0))
          throw new Error('El archivo cambió durante la transferencia.');
        if (stream) await stream.write(data);
        else parts.push(data);
        offset += data.length;
        progress.value = offset;
      } while (offset < f.size);
      check();
      if (stream) {
        await stream.close();
        stream = null;
        if (!signal.aborted) content.replaceChildren(node('p','Archivo guardado.'));
      } else if (preview) {
        dialog.classList.add('viewing');
        content.replaceChildren(node('p','Preparando la vista…'));
        const view = await viewer(f,new Blob(parts),check);
        check();
        content.replaceChildren(view,button('Volver',back,'clay'));
      } else {
        const a = node('a','Guardar '+f.name,'clay');
        a.download = f.name;
        const url = URL.createObjectURL(new Blob(parts,{type:'application/octet-stream'}));
        a.href = url;
        content.replaceChildren(a,node('p','Si la descarga no inicia, pulsa Guardar o abre el cliente en el navegador.'));
        a.click();
        setTimeout(() => { URL.revokeObjectURL(url); if (a.isConnected) back(); },60000);
      }
    } catch (e) {
      if (!signal.aborted) {
        dialog.classList.remove('viewing');
        content.replaceChildren(node('p',e.message || 'No se pudo leer el archivo.'),button('Volver',back,'clay'));
      }
    } finally {
      if (stream) await stream.abort().catch(()=>{});
      if (transfer === ctl) transfer = null;
    }
  }
  async function viewer(f,blob,check) {
    const e = ext(f);
    if (!f.size) return node('p','Archivo vacío.');
    let mime = '', tag = '';
    if (Object.hasOwn(image,e)) { mime = 'image/'+image[e]; tag = 'img'; }
    else if (Object.hasOwn(media,e)) { mime = media[e]; tag = mime.split('/')[0]; }
    else if (e === 'pdf' && (await blob.slice(0,5).text()) === '%PDF-') {
      mime = 'application/pdf'; tag = 'iframe';
    }
    check();
    if (tag) {
      const view = node(tag);
      view.title = f.name;
      if (tag === 'img') view.alt = f.name;
      if (tag === 'video' || tag === 'audio') view.controls = true;
      view.onerror = () => view.replaceWith(node('p','El navegador no pudo abrir este formato.'));
      objectURL = URL.createObjectURL(blob.slice(0,blob.size,mime));
      view.src = objectURL;
      return view;
    }
    if (['zip','docx','pptx','xlsx'].includes(e)) {
      const { documentText } = await import('./documentos.js?v=007a');
      check();
      return node('pre',await documentText(e,blob));
    }
    if (['txt','log','md','js','py','php','json','xml','html','htm','css','csv','ini','sql','yaml','yml','ts','java','c','cpp','h','bat','ps1','sh','conf','toml'].includes(e)) {
      const text = await blob.slice(0,500000).text();
      return node('pre',text + (blob.size > 500000 ? '\n… Vista parcial. Descarga el archivo para leerlo completo.' : ''));
    }
    return node('p','Este formato no tiene vista previa. Puedes descargar el archivo.');
  }
  return {
    session(active,text) {
      if (active && channel === active && active.revision === revision) return;
      cancel();
      channel = active;
      revision = active?.revision;
      roots = []; items = []; history = [[]]; cursor = 0; next = null;
      search.value = '';
      $('count').textContent = '';
      $('more').hidden = true;
      navigation();
      if (channel) load();
      else message(text || 'Sin conexión.');
    }
  };
}
