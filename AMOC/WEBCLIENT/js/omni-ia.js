// Adaptador local de la vista de prueba. No consulta Ollama, el micrófono ni AM Link.
function demoReply({text, attachment, signal}) {
  return new Promise((resolve,reject) => {
    const timer = setTimeout(() => {
      if (attachment) {
        resolve({text:'Seleccionaste «' + attachment + '». En esta prueba solo se muestra el nombre. El archivo no se ha enviado ni leído.'});
      } else if (/gamepad|mando|control de juego/i.test(text)) {
        resolve({text:'Prueba las flechas y los botones de este mando. Las pulsaciones se quedan en la pantalla.',pad:true});
      } else if (/escribir|redactar|mensaje/i.test(text)) {
        resolve({text:'¿A quién va dirigido el mensaje? Indícame el tema y si prefieres un tono formal o informal.'});
      } else if (/puedes hacer|explorar/i.test(text)) {
        resolve({text:'Puedes probar el chat, cambiar de conversación y crear un mando interactivo. Escribe «crear mando» para verlo.'});
      } else if (/hola|buenas/i.test(text)) {
        resolve({text:'¡Hola! ¿En qué puedo ayudarte hoy?'});
      } else {
        resolve({text:'Recibí tu mensaje de prueba. Cuando el anfitrión se conecte a Qwen, aquí verás su respuesta.'});
      }
    },550);
    signal.addEventListener('abort',() => {
      clearTimeout(timer);
      reject(new DOMException('Respuesta cancelada','AbortError'));
    },{once:true});
  });
}

export function omniPanel(root, reply = demoReply) {
  const el = name => root.querySelector('#ia-' + name);
  const chat = el('chat'), log = el('messages'), input = el('input');
  const menu = el('menu'), drawer = el('drawer'), toast = el('toast');
  const empty = () => ({messages:[],draft:'',attachment:'',pending:null});
  let current = empty(), chats = [current], toastTimer;

  function notice(text) {
    clearTimeout(toastTimer);
    toast.textContent = text;
    toast.hidden = false;
    toastTimer = setTimeout(() => { toast.hidden = true; },2600);
  }
  function resizeInput() {
    if (root.hidden) return;
    input.style.height = 'auto';
    input.style.height = input.scrollHeight + 'px';
  }
  function attachment(name) {
    current.attachment = name;
    el('attachment').hidden = !name;
    el('attachment').querySelector('span').textContent = name ? '📎 ' + name : '';
  }
  function bubble({user,text,pad}) {
    if (!user) {
      const label = document.createElement('div');
      label.className = 'author';
      label.textContent = '✦ Omni IA';
      log.append(label);
    }
    const message = document.createElement('div');
    message.className = user ? 'msg user' : 'msg';
    const content = document.createElement('span');
    content.textContent = text;
    message.append(content);
    if (pad) message.append(el('pad').content.cloneNode(true));
    log.append(message);
  }
  function render() {
    root.querySelector('.welcome').hidden = current.messages.length > 0;
    log.replaceChildren();
    current.messages.forEach(bubble);
    if (current.pending) bubble({text:'Pensando…'});
    el('send').hidden = !!current.pending;
    el('stop').hidden = !current.pending;
    chat.scrollTop = current.messages.length ? chat.scrollHeight : 0;
  }
  log.addEventListener('click',event => {
    const button = event.target.closest('.pad button');
    if (!button) return;
    button.closest('.msg').querySelector('.readout').textContent = 'Botón pulsado · ' + button.textContent;
  });

  function select(conversation) {
    if (drawer.open) drawer.close();
    current = conversation;
    input.value = current.draft;
    attachment(current.attachment);
    resizeInput();
    render();
  }
  function fresh() {
    let next = chats.find(c => !c.messages.length && !c.draft && !c.attachment);
    if (!next) {
      next = empty();
      chats.unshift(next);
    }
    select(next);
  }
  function history() {
    const list = el('history');
    list.replaceChildren();
    for (const c of chats) {
      const button = document.createElement('button');
      button.textContent = c.messages[0]?.text || c.draft || c.attachment || 'Nuevo chat';
      button.setAttribute('aria-current',String(c === current));
      button.onclick = () => select(c);
      list.append(button);
    }
  }
  menu.onclick = () => {
    history();
    drawer.showModal();
    menu.setAttribute('aria-expanded','true');
  };
  drawer.onclose = () => menu.setAttribute('aria-expanded','false');
  drawer.onclick = event => {
    if (event.target === drawer && event.clientX >= drawer.getBoundingClientRect().right) drawer.close();
  };
  el('close').onclick = () => drawer.close();
  el('fresh').onclick = el('new').onclick = fresh;

  async function send(prompt) {
    const c = current;
    const text = (prompt ?? input.value).trim();
    const name = prompt ? '' : c.attachment;
    if (c.pending || (!text && !name)) return;
    c.messages.push({user:true,text:[text,name && '📎 ' + name].filter(Boolean).join('\n')});
    if (!prompt) {
      input.value = c.draft = '';
      attachment('');
      resizeInput();
    }
    const controller = new AbortController();
    c.pending = controller;
    render();
    try {
      const answer = await reply({text,attachment:name,signal:controller.signal});
      if (!controller.signal.aborted) c.messages.push(answer);
    } catch (err) {
      c.messages.push({text:err.name === 'AbortError' ? 'Respuesta detenida.' : 'No se pudo obtener una respuesta.'});
    } finally {
      c.pending = null;
      if (current === c) render();
    }
  }
  el('composer').onsubmit = event => { event.preventDefault(); send(); };
  el('stop').onclick = () => current.pending?.abort();
  input.oninput = () => { current.draft = input.value; resizeInput(); };
  input.onkeydown = event => {
    if (event.key === 'Enter' && !event.shiftKey && !event.isComposing && event.keyCode !== 229) {
      event.preventDefault();
      if (!event.repeat) send();
    }
  };
  root.querySelectorAll('[data-prompt]').forEach(button => {
    button.onclick = () => send(button.dataset.prompt);
  });
  el('attach').onclick = () => el('file').click();
  el('file').onchange = event => {
    const name = event.target.files[0]?.name;
    event.target.value = '';
    if (!name) return;
    attachment(name);
    notice('Archivo seleccionado · Sin subir');
  };
  el('attachment').querySelector('button').onclick = () => attachment('');
  el('mic').onclick = () => {
    const phrase = 'Hola, Omni IA. Crea un gamepad.';
    if (input.value.length + phrase.length + 1 > input.maxLength) return notice('El mensaje es demasiado largo.');
    input.value += (input.value ? ' ' : '') + phrase;
    input.oninput();
    notice('Dictado simulado · Micrófono apagado');
  };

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
    if (atEnd && current.messages.length) chat.scrollTop = chat.scrollHeight;
  }
  function enter() {
    window.addEventListener('resize',fit);
    window.visualViewport?.addEventListener('resize',fit);
    window.visualViewport?.addEventListener('scroll',fit);
    fit();
    select(current);
  }
  function leave() {
    window.removeEventListener('resize',fit);
    window.visualViewport?.removeEventListener('resize',fit);
    window.visualViewport?.removeEventListener('scroll',fit);
    if (drawer.open) drawer.close();
    clearTimeout(toastTimer);
    toast.hidden = true;
  }
  function reset() {
    leave();
    chats.forEach(c => c.pending?.abort());
    chats = [empty()];
    el('history').replaceChildren();
    el('file').value = '';
    select(chats[0]);
  }
  return {enter,leave,reset};
}
