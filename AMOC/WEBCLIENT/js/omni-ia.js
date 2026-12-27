// Solo el DOM de la vista activa. No hay copia de los mensajes para reenvío ni almacenamiento web.
export function omniPanel(root) {
  const el = name => root.querySelector('#ia-' + name);
  const chat = el('chat'), log = el('messages'), menu = el('menu'), drawer = el('drawer');
  const badge = el('state'), toast = el('toast'), welcome = root.querySelector('.welcome');
  const suggestions = el('suggestions');
  const picker = el('models'), modelButton = el('model'), modelList = el('model-list');
  let hasSelector = false;
  const newId = () => Array.from(crypto.getRandomValues(new Uint8Array(16)),
    v => v.toString(16).padStart(2,'0')).join('');
  let input = el('input'), channel = null, revision = -1, epoch = 0, chatId = '';
  let ready = false, busy = false, pending = null, toastTimer;
  let before = null, warning = '', memory = null;
  function notice(text) {
    clearTimeout(toastTimer);
    toast.textContent = text;
    toast.hidden = false;
    toastTimer = setTimeout(() => { toast.hidden = true; toast.textContent = ''; },3000);
  }
  function alertText(text = '') {
    el('alert').textContent = text;
    el('alert').hidden = !text;
  }
  function state(text, style = '', detail = '') {
    badge.dataset.state = style;
    badge.querySelector('span').textContent = text;
    badge.title = detail || text;
    badge.disabled = style !== 'error';
    alertText(detail);
  }
  function controls() {
    const active = ready && !busy && !pending;
    modelButton.disabled = !active;
    el('model-refresh').disabled = !active || !hasSelector;
    for (const row of modelList.querySelectorAll('button')) row.disabled = !active;
    input.disabled = !ready || busy || !!warning;
    el('previous').hidden = !before;
    el('previous').disabled = !active;
    menu.disabled = el('new').disabled = el('fresh').disabled = !active;
    el('send').disabled = !active || !!warning;
    el('send').hidden = !!pending;
    el('stop').hidden = !pending || !!pending.finish;
    el('skip').hidden = !pending?.finish;
    el('memory').disabled = el('forget').disabled = !active || memory === null;
    el('memory').setAttribute('aria-checked',String(memory === true));
    el('memory-status').textContent = memory === null ? 'Historial en la PC' :
      memory ? 'Memoria activa · PC' : 'Memoria desactivada';
    el('stop').disabled = !!pending?.stop;
    for (const button of suggestions.querySelectorAll('button')) button.disabled = !active || !!warning;
    for (const element of el('history').querySelectorAll('button,input')) element.disabled = !active;
  }
  function resizeInput() {
    if (root.hidden) return;
    input.style.height = 'auto';
    input.style.height = input.scrollHeight + 'px';
  }
  function bindInput() {
    input.oninput = resizeInput;
    input.onkeydown = event => {
      if (event.key === 'Enter' && !event.shiftKey && !event.isComposing && event.keyCode !== 229) {
        event.preventDefault();
        if (!event.repeat) send();
      }
    };
  }
  function eraseDraft() {
    // Retirar también la pila de deshacer del editor al cambiar de conversación.
    input.value = '';
    const replacement = input.cloneNode(false);
    input.replaceWith(replacement);
    input = replacement;
    input.value = '';
    bindInput();
    resizeInput();
  }
  function eraseView() {
    if (drawer.open) drawer.close();
    el('history').replaceChildren();
    log.replaceChildren();
    chatId = '';
    before = null;
    welcome.hidden = false;
    chat.scrollTop = 0;
    eraseDraft();
    alertText(warning);
    clearTimeout(toastTimer);
    toast.hidden = true;
    toast.textContent = '';
  }
  function reset() {
    ++epoch;
    pending?.finish?.(false);
    pending?.wake?.();
    memory = null;
    if (picker.open) picker.close();
    hasSelector = false;
    modelList.replaceChildren();
    showModel('');
    channel = pending = null;
    revision = -1;
    ready = busy = false;
    warning = '';
    suggestions.replaceChildren();
    eraseView();
    state('Sin conexión','error');
    controls();
  }
  // El marcado permitido crea nodos DOM; nunca se interpreta HTML del modelo.
  function answerParts(text) {
    const parts = [];
    const pattern = /\x60{3}(?:[^\x60\r\n]*\r?\n)?([\s\S]*?)\x60{3}|\x60([^\x60\r\n]+)\x60|\*\*([^*\r\n](?:[^\r\n]*?[^*\r\n])?)\*\*/g;
    let pos = 0;
    for (const match of text.matchAll(pattern)) {
      if (match.index > pos) parts.push({text:text.slice(pos,match.index)});
      if (match[1] !== undefined) parts.push({text:match[1],tag:'code',block:true});
      else if (match[2] !== undefined) parts.push({text:match[2],tag:'code'});
      else parts.push({text:match[3],tag:'strong'});
      pos = match.index + match[0].length;
    }
    if (pos < text.length) parts.push({text:text.slice(pos)});
    return parts;
  }
  function partNode(target,part) {
    if (!part.tag) return target;
    const node = document.createElement(part.tag);
    if (part.block) node.className = 'ia-code-block';
    target.append(node);
    return node;
  }
  function renderAnswer(target,parts) {
    target.replaceChildren();
    for (const part of parts) partNode(target,part).append(document.createTextNode(part.text));
  }
  function bubble(user,text,note='') {
    welcome.hidden = true;
    if (!user) {
      const label = document.createElement('div');
      label.className = 'author';
      label.textContent = '✦ Omni IA';
      log.append(label);
    }
    const message = document.createElement('div'), span = document.createElement('span');
    message.className = user ? 'msg user' : 'msg';
    if (user) span.textContent = text;
    else renderAnswer(span,answerParts(text));
    message.append(span);
    if (note) addNote(message,note);
    log.append(message);
    return message;
  }
  function sources(message,items) {
    if (!Array.isArray(items)) return;
    for (const item of items.slice(0,5)) {
      try {
        const url = new URL(item.url);
        if (!['https:','http:'].includes(url.protocol) || url.username || url.password) continue;
        const link = document.createElement('a');
        link.href = url.href;
        link.target = '_blank';
        link.rel = 'noopener noreferrer';
        link.referrerPolicy = 'no-referrer';
        link.className = 'ia-source';
        link.textContent = (item.tipo==='leida' ? 'Página leída · ' : 'Resultado · ') + url.hostname + ' — ' + item.titulo;
        message.append(link);
      } catch {}
    }
  }
  function addNote(message,text) {
    const small = document.createElement('small');
    small.textContent = text;
    message.append(small);
  }
  function atBottom() { return chat.scrollHeight - chat.clientHeight - chat.scrollTop < 48; }
  function bottom() { chat.scrollTop = chat.scrollHeight; }
  function valid(n) {
    return n === epoch && !root.hidden && !document.hidden && channel?.ready &&
      !channel.signal.aborted && channel.revision === revision;
  }
  function showModel(name) {
    el('model-name').textContent = name || 'Elegir modelo';
    modelButton.title = name ? 'Cambiar modelo · ' + name : 'Elegir modelo';
    modelButton.setAttribute('aria-label',modelButton.title);
  }
  function modelFeedback(text) {
    el('model-feedback').textContent = text;
    el('model-feedback').hidden = !text;
  }
  function modelRow(item,active) {
    const row = document.createElement('button');
    row.type = 'button';
    row.disabled = busy;
    row.setAttribute('aria-pressed',String(active));
    const name = document.createElement('b');
    name.textContent = item.nombre;
    const mark = document.createElement('strong');
    mark.textContent = active ? '✓ En uso' : '';
    const info = document.createElement('small');
    const size = item.bytes > 0 ? (item.bytes / 1073741824).toLocaleString('es-EC',{maximumFractionDigits:2}) + ' GiB · ' : '';
    info.textContent = size + (item.capacidades || 'Chat');
    row.append(name,mark,info);
    if (item.aviso) {
      const note = document.createElement('em');
      note.textContent = item.aviso;
      row.append(note);
    }
    row.onclick = () => models(item.nombre);
    return row;
  }
  async function models(choice = '') {
    const n = epoch;
    if (!valid(n) || !ready || busy || pending) return;
    if (!hasSelector) {
      modelFeedback('Actualiza el anfitrión de la PC para cambiar de modelo desde aquí.');
      return;
    }
    busy = true;
    controls();
    modelFeedback(choice ? 'Cambiando de modelo…' : 'Consultando Ollama…');
    try {
      if (choice) {
        const result = await channel.chatRequest({op:'elegir_modelo',modelo:choice});
        if (!valid(n)) return;
        if (result.modelo !== choice) throw new Error('No se confirmó el cambio. Actualiza la lista.');
        showModel(choice);
        warning = '';
        state('Conectado','ready');
        picker.close();
        notice('Modelo activo · ' + choice);
        return;
      }
      modelList.replaceChildren();
      const available = new Map();
      let from = 0;
      do {
        const result = await channel.chatRequest({op:'modelos',desde:from});
        if (!valid(n) || !picker.open) return;
        if (!Array.isArray(result.modelos)) throw new Error('Actualiza el anfitrión de la PC.');
        for (const item of result.modelos) {
          if (typeof item?.nombre === 'string' && item.nombre) available.set(item.nombre,item);
        }
        const next = result.siguiente;
        if (!Number.isSafeInteger(next) || next <= from) break;
        from = next;
      } while (picker.open);
      const selected = available.keys().next().value || '';
      showModel(selected);
      for (const item of available.values()) modelList.append(modelRow(item,item.nombre === selected));
      warning = selected ? '' : 'No hay modelos de chat locales. Actualiza la lista cuando estén disponibles.';
      modelFeedback(warning);
      if (warning) state('Reintentar','error',warning);
      else state('Conectado','ready');
    } catch (error) {
      if (!valid(n)) return;
      if (error.status || error.name === 'OperationError') channel.failureIfCurrent(error);
      else if (picker.open) modelFeedback(error.message);
      else notice(error.message);
    } finally {
      if (n === epoch) { busy = false; controls(); }
    }
  }
  modelButton.onclick = () => {
    if (modelButton.disabled || picker.open) return;
    modelList.replaceChildren();
    picker.showModal();
    models();
  };
  el('model-close').onclick = () => picker.close();
  el('model-refresh').onclick = () => models();
  picker.onclick = event => {
    if (event.target !== picker) return;
    const box = picker.getBoundingClientRect();
    if (event.clientX < box.left || event.clientX > box.right ||
        event.clientY < box.top || event.clientY > box.bottom) picker.close();
  };
  async function verify() {
    const n = epoch;
    if (!valid(n) || busy) return;
    busy = true;
    ready = false;
    controls();
    state('Verificando…');
    try {
      const info = await channel.chatRequest({op:'estado'});
      if (!valid(n)) return;
      if (!info.historial || typeof info.modelo !== 'string') throw new Error('Revisa la versión del anfitrión.');
      hasSelector = info.selector === true;
      showModel(info.aviso ? '' : info.modelo);
      if (typeof info.memoria !== 'boolean' || info.entrega !== 'completa' || info.gestion !== 'ocultar' ||
          !Array.isArray(info.sugerencias)) throw new Error('Actualiza el anfitrión y la web a la versión 018a.');
      suggestions.replaceChildren();
      for (const item of info.sugerencias.slice(0,3)) {
        if (typeof item?.titulo !== 'string' || typeof item.prompt !== 'string') continue;
        const button = document.createElement('button');
        button.type = 'button';
        button.textContent = item.titulo;
        button.title = item.prompt;
        button.onclick = () => send(item.prompt);
        suggestions.append(button);
      }
      memory = info.memoria;
      el('memory-help').textContent = memory ?
        'Usa tus mensajes relevantes de otros chats de esta cuenta. El historial se guarda solo en la PC.' :
        'Solo se usará esta conversación. El historial se sigue guardando en la PC.';
      ready = true;
      warning = info.aviso || '';
      if (warning) state('Reintentar','error',warning + ' Puedes abrir el historial desde el menú.');
      else state('Conectado','ready');
    } catch (error) {
      if (valid(n)) state('Reintentar','error',error.message);
    } finally {
      if (n === epoch) { busy = false; controls(); }
    }
  }
  function session(next,text,style) {
    if (!next) {
      if (channel || ready || pending || input.value || chatId) reset();
      const retry = style === 'error' || /Conectar AM Link|reanudar/.test(text);
      state(retry ? 'Reintentar' : /pausa/i.test(text) ? 'En pausa' : 'Conectando…',
            retry ? 'error' : '',retry || /pausa/i.test(text) ? text : '');
      controls();
      return;
    }
    if (next === channel && revision === next.revision) return;
    reset();
    channel = next;
    revision = next.revision;
    verify();
  }
  badge.onclick = event => {
    if (channel?.ready) {
      event.stopPropagation();
      verify();
    }
  };
  function showAnswer(reply, text, job, n) {
    const target = reply.firstChild;
    const follow = atBottom();
    target.replaceChildren();
    reply.classList.remove('waiting');
    const parts = answerParts(text);
    if (!text || job.stop || text.length < 3 || window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) {
      renderAnswer(target,parts);
      if (follow) bottom();
      return Promise.resolve();
    }
    const segmenter = typeof Intl.Segmenter === 'function'
      ? new Intl.Segmenter('es',{granularity:'grapheme'}) : null;
    const pieces = parts.map(part => ({...part,letters:segmenter
      ? Array.from(segmenter.segment(part.text), p => p.segment) : Array.from(part.text),
      node:null, offset:0}));
    const length = pieces.reduce((sum,p) => sum+p.letters.length,0);
    const duration = Math.min(3400,Math.max(320,length * 4.6));
    const start = performance.now();
    let cursor = 0, pieceIndex = 0, frame;
    reply.classList.add('typing');
    log.setAttribute('aria-busy','true');
    return new Promise(resolve => {
      function finish(show = true) {
        cancelAnimationFrame(frame);
        job.finish = null;
        const scroll = atBottom();
        if (show && pending === job && valid(n)) renderAnswer(target,parts);
        reply.classList.remove('typing');
        log.setAttribute('aria-busy','false');
        if (show && scroll) bottom();
        resolve();
      }
      function draw(now) {
        if (pending !== job || !valid(n)) { finish(false); return; }
        const elapsed = Math.max(0,now-start);
        const end = Math.ceil(length * Math.min(1,elapsed/duration));
        if (end >= length) { finish(); return; }
        if (end > cursor) {
          const scroll = atBottom();
          while (cursor < end && pieceIndex < pieces.length) {
            const piece = pieces[pieceIndex];
            if (!piece.node) piece.node = partNode(target,piece);
            const count = Math.min(end-cursor,piece.letters.length-piece.offset);
            if (count) piece.node.append(document.createTextNode(piece.letters.slice(piece.offset,piece.offset+count).join('')));
            cursor += count;
            piece.offset += count;
            if (piece.offset >= piece.letters.length) pieceIndex++;
          }
          if (scroll) bottom();
        }
        frame = requestAnimationFrame(draw);
      }
      job.finish = finish;
      controls();
      if (follow) bottom();
      frame = requestAnimationFrame(draw);
    });
  }
  function pausePoll(job) {
    return new Promise(resolve => {
      const timer = setTimeout(wake,480);
      function wake() { clearTimeout(timer); job.wake = null; resolve(); }
      job.wake = wake;
    });
  }
  async function send(prompt) {
    const n = epoch;
    let text = (prompt ?? input.value).trim();
    if (!text || warning || !ready || !valid(n) || busy || pending) return;
    const chatKey = chatId || newId();
    const job = pending = {turno:newId(),stop:false};
    controls();
    alertText();
    if (prompt == null) { input.value = ''; resizeInput(); }
    const msg = bubble(true,text);
    const reply = bubble(false,'Preparando respuesta');
    reply.classList.add('waiting');
    bottom();
    const req = {chat:chatKey,turno:job.turno};
    let accepted = false;
    try {
      await channel.chatRequest({op:'enviar',...req,texto:text});
      text = '';
      if (!valid(n)) return;
      accepted = true;
      chatId = chatKey;
      // Sondeos breves de estado. Un único bloque de texto al finalizar.
      while (valid(n) && pending === job) {
        const part = await channel.chatRequest({op:job.stop ? 'parar' : 'leer',...req,desde:0});
        if (!valid(n)) return;
        if (!part.listo) {
          if (!job.stop) reply.firstChild.textContent = part.generados ? 'Redactando' : (part.fase || 'Preparando respuesta');
          if (!job.stop) await pausePoll(job);
          continue;
        }
        if (typeof part.modelo === 'string') showModel(part.modelo);
        await showAnswer(reply,part.delta || '',job,n);
        if (!valid(n) || pending !== job) return;
        const scroll = atBottom();
        sources(reply,part.fuentes);
        if (part.nota) addNote(reply,part.nota);
        if (part.recuerdos) addNote(reply,'Recuerdo');
        if (scroll) bottom();
        break;
      }
    } catch (error) {
      if (!valid(n)) return;
      if (error.status || error.name === 'OperationError') {
        channel.failureIfCurrent(error);
        return;
      }
      if (!accepted) {
        if (prompt == null && !input.value) { input.value = msg.textContent; resizeInput(); }
        msg.remove();
        reply.previousElementSibling?.remove();
        reply.remove();
        welcome.hidden = !!log.childElementCount;
        alertText(error.message);
      } else {
        reply.firstChild.textContent = '';
        reply.classList.remove('waiting');
        addNote(reply,error.message);
        await channel.chatRequest({op:'parar',...req}).catch(() => {});
      }
    } finally {
      if (pending === job) { pending = null; controls(); }
    }
  }
  el('composer').onsubmit = event => { event.preventDefault(); send(); };
  el('skip').onclick = () => pending?.finish?.();
  el('stop').onclick = () => {
    if (!pending) return;
    pending.stop = true;
    pending.wake?.();
    controls();
    notice('Deteniendo respuesta…');
  };

  async function action(query,done) {
    const n = epoch;
    if (!valid(n) || busy || pending || !ready) return;
    busy = true;
    controls();
    try {
      const info = await channel.chatRequest(query);
      if (valid(n)) done(info);
    } catch (error) {
      if (!valid(n)) return;
      if (error.status) channel.failureIfCurrent(error);
      else { drawer.close(); notice(error.message); }
    } finally {
      if (n === epoch) { busy = false; controls(); }
    }
  }
  el('memory').onclick = () => action({op:'memoria',activa:!memory},data => {
    memory = data.memoria;
    el('memory-help').textContent = memory ?
      'Se usarán tus mensajes relevantes de otros chats. Los que escribiste con la memoria apagada quedan excluidos.' :
      'Solo se usará esta conversación. El historial se sigue guardando en la PC.';
  });
  el('forget').onclick = () => {
    if (confirm('¿Dejar de usar todos los mensajes anteriores como memoria entre chats? Conservarás el historial y el contexto de cada conversación.')) {
      return action({op:'olvidar',confirmar:true},() => {
        drawer.close();
        notice('Memoria anterior descartada. Se conservó el historial.');
      });
    }
  };
  function renderPage(data) {
    before = data.antes;
    for (const m of data.mensajes) sources(bubble(m.role === 'user',m.content,m.nota),m.fuentes);
  }
  el('previous').onclick = () => {
    if (!before || !chatId) return;
    action({op:'ver',chat:chatId,antes:before},data => {
      const height = chat.scrollHeight, top = chat.scrollTop;
      const visible = Array.from(log.childNodes);
      log.replaceChildren();
      renderPage(data);
      log.append(...visible);
      el('previous').hidden = !before;
      chat.scrollTop = top + chat.scrollHeight - height;
    });
  };
  function listChats(cursor = null) {
    return action({op:'lista',antes:cursor},info => {
      const list = el('history');
      if (!cursor) list.replaceChildren();
      else {
        if (!drawer.open) return;
        list.querySelector('.more')?.remove();
      }
      if (!info.chats.length && !cursor) list.textContent = 'Todavía no hay conversaciones.';
      for (const item of info.chats) {
        const row = document.createElement('div');
        row.className = 'ia-history-row';
        const button = document.createElement('button');
        button.className = 'ia-chat-title';
        button.type = 'button';
        button.textContent = button.title = item.titulo;
        button.setAttribute('aria-current',String(item.chat === chatId));
        button.onclick = () => {
          if (item.chat === chatId) { drawer.close(); return; }
          return action({op:'ver',chat:item.chat},data => {
            if (!drawer.open) return;
            eraseView();
            chatId = item.chat;
            renderPage(data);
            el('previous').hidden = !before;
            bottom();
          });
        };
        function icon(symbol,label,extra='') {
          const control = document.createElement('button');
          control.className = 'ia-chat-action ' + extra;
          control.type = 'button';
          control.textContent = symbol;
          control.title = label;
          control.setAttribute('aria-label',label);
          return control;
        }
        const rename = icon('✎','Renombrar conversación');
        const remove = icon('×','Quitar conversación','ia-remove');
        function restore() {
          row.replaceChildren(button,rename,remove);
          controls();
        }
        rename.onclick = () => {
          const field = document.createElement('input');
          field.type = 'text';
          field.maxLength = 80;
          field.required = true;
          field.setAttribute('aria-label','Nuevo nombre de conversación');
          field.autocomplete = 'off';
          field.value = item.titulo;
          field.className = 'ia-rename-input';
          const save = icon('✓','Guardar nombre');
          const cancel = icon('×','Cancelar cambio');
          save.onclick = () => {
            const title = field.value.trim();
            if (!title || title.length > 80) { field.focus(); return; }
            return action({op:'renombrar',chat:item.chat,titulo:title},data => {
              item.titulo = button.textContent = button.title = data.titulo;
              restore();
            });
          };
          cancel.onclick = restore;
          field.onkeydown = event => {
            if (event.key === 'Enter' && !event.isComposing) { event.preventDefault(); save.onclick(); }
            if (event.key === 'Escape') { event.preventDefault(); event.stopPropagation(); restore(); }
          };
          row.replaceChildren(field,save,cancel);
          field.focus();
          field.select();
        };
        remove.onclick = () => {
          if (!confirm('¿Quitar esta conversación? Dejará de aparecer y no podrás volver a abrirla. Sus recuerdos se conservarán en la memoria de tu cuenta.')) return;
          return action({op:'borrar',chat:item.chat},data => {
            if (!data.oculta) { drawer.close(); notice('No se pudo quitar la conversación.'); return; }
            if (item.chat === chatId) { eraseView(); notice('Conversación quitada. Se conservaron sus recuerdos.'); }
            else {
              row.remove();
              if (!list.childElementCount) list.textContent = 'Todavía no hay conversaciones.';
            }
          });
        };
        row.append(button,rename,remove);
        list.append(row);
      }
      if (info.antes) {
        const more = document.createElement('button');
        more.className = 'more';
        more.textContent = 'Ver más conversaciones';
        more.onclick = () => listChats(info.antes);
        list.append(more);
      }
      if (!drawer.open) drawer.showModal();
      menu.setAttribute('aria-expanded','true');
    });
  }
  menu.onclick = () => listChats();
  drawer.onclose = () => {
    menu.setAttribute('aria-expanded','false');
    el('history').replaceChildren();
  };
  drawer.onclick = event => {
    if (event.target === drawer && event.clientX >= drawer.getBoundingClientRect().right) drawer.close();
  };
  el('close').onclick = () => drawer.close();
  el('fresh').onclick = el('new').onclick = () => { eraseView(); controls(); };
  // En algunos móviles el teclado reduce solo la zona visible del navegador.
  function fit() {
    if (root.hidden) return;
    const atEnd = chat.scrollHeight - chat.clientHeight - chat.scrollTop < 36;
    const view = window.visualViewport;
    const area = root.parentElement.getBoundingClientRect();
    const keyboard = view && view.scale === 1 && view.height < area.height - 60;
    const bottom = keyboard ? Math.min(view.offsetTop + view.height,area.bottom) : area.bottom;
    const top = keyboard ? Math.max(view.offsetTop,area.top) : area.top;
    root.style.height = Math.max(0,bottom - top) + 'px';
    root.style.alignSelf = 'start';
    root.style.top = (top - area.top) + 'px';
    resizeInput();
    if (atEnd && log.childElementCount) chat.scrollTop = chat.scrollHeight;
  }
  function enter() {
    window.addEventListener('resize',fit);
    window.visualViewport?.addEventListener('resize',fit);
    window.visualViewport?.addEventListener('scroll',fit);
    fit();
    reset();
  }
  function leave() {
    window.removeEventListener('resize',fit);
    window.visualViewport?.removeEventListener('resize',fit);
    window.visualViewport?.removeEventListener('scroll',fit);
    reset();
  }
  controls();
  return {enter,leave,reset,session};
}
