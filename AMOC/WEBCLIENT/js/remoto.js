import { $, press, releaseKeys } from './pulsaciones.js';
import { gamepad } from './mando.js?v=004r1';
import { mouse } from './mouse.js?v=006a';
import { alphabet } from './teclado.js?v=004r1';

export function remotePanel(send,profiles,switchStream,stopStream) {
  const fss = $('#remote-fss');
  const smart = () => fss.getAttribute('aria-pressed') === 'true';
  function setSmart(active) {
    fss.setAttribute('aria-pressed',String(active));
    fss.title = active ? 'FSS Equilibrado activo · Cambiar a JPEG original'
                       : 'JPEG original activo · Activar FSS Equilibrado';
  }
  fss.addEventListener('click',() => {
    setSmart(!smart());
    switchStream();
  });
  const panel = $('#remoto'), toggle = $('#remote-mode'), screen = $('#remote-screen');
  const canvas = screen.querySelector('canvas'), wait = $('#remote-wait');
  const zoomOut = $('#remote-zoom-out'), zoomIn = $('#remote-zoom-in');
  const monitor = $('#remote-monitor');
  let switching = false;
  monitor.addEventListener('click',() => {
    if (switching || canvas.hidden) return;
    switching = true;
    monitor.disabled = true;
    const queued = send(Uint8Array.of(0x1c), ok => {
      switching = false;
      if (ok) switchStream();
      else clear('No se pudo cambiar la pantalla.');
    });
    if (queued) {
      stopStream();
      clear('Cambiando pantalla…');
    } else {
      switching = false;
      clear('La sesión no está lista.');
    }
  });
  const field = $('#remote-text'), submit = $('#remote-send');
  const ctx = canvas.getContext('2d',{alpha:false});
  const control = gamepad(send,profiles,panel), touch = mouse(send,panel,$('#remote-pad'));
  const modes = ['mouse','teclado','mando'];
  let index = 0, point, sending = false;
  let zoom = 1, focusX = .5, focusY = .5, imageWidth = 0, imageHeight = 0;
  function cancelImageDrag() {
    const id = point?.id;
    point = null;
    screen.classList.remove('dragging');
    if (id !== undefined && canvas.hasPointerCapture(id)) canvas.releasePointerCapture(id);
  }
  function reset() {
    touch.reset();
    control.reset();
    cancelImageDrag();
  }
  function updateZoomButtons() {
    zoomOut.disabled = canvas.hidden || zoom === 1;
    zoomIn.disabled = canvas.hidden || zoom === 4;
  }
  function setZoom(value) {
    cancelImageDrag();
    zoom = Math.max(1,Math.min(4,value));
    updateZoomButtons();
    screen.classList.toggle('zoomed',zoom > 1);
    if (zoom === 1) focusX = focusY = .5;
    resize();
  }
  zoomOut.addEventListener('click',() => setZoom(zoom-.5));
  zoomIn.addEventListener('click',() => setZoom(zoom+.5));
  function mode(i) {
    index = i;
    const current = modes[index];
    panel.dataset.mode = current;
    toggle.querySelector('span').textContent = 'Modo · ' + current[0].toUpperCase() + current.slice(1);
    for (const group of panel.querySelectorAll('[data-remote]')) group.hidden = group.dataset.remote !== current;
  }
  function defaults() {
    switching = false;
    monitor.disabled = true;
    setSmart(false);
    mode(0);
    setZoom(1);
  }
  defaults();
  toggle.addEventListener('click',() => {
    releaseKeys();
    reset();
    field.blur();
    mode((index+1) % modes.length);
  });
  // El origen de las coordenadas es la imagen, excluidas las bandas del monitor.
  function coordinate(e) {
    const rect = canvas.getBoundingClientRect();
    const u = (e.clientX-rect.left)/rect.width, v = (e.clientY-rect.top)/rect.height;
    const [x,y] = panel.classList.contains('rotated') ? [v,1-u] : [u,v];
    return {x,y};
  }
  function aim(e,button = 0) {
    const {x,y} = coordinate(e);
    if (!(x >= 0 && x <= 1 && y >= 0 && y <= 1)) return;
    const frame = Uint8Array.of(0x1b,0,0,0,0,button);
    const view = new DataView(frame.buffer);
    view.setUint16(1,Math.round(x*65535));
    view.setUint16(3,Math.round(y*65535));
    send(frame);
  }
  // Convertir el arrastre del navegador en coordenadas del panel, también rotado.
  function pan(dx,dy) {
    const rect = screen.getBoundingClientRect();
    if (!rect.width || !rect.height || !imageWidth || !imageHeight) return;
    const rotated = panel.classList.contains('rotated');
    const localX = rotated ? dy * screen.clientWidth/rect.height : dx * screen.clientWidth/rect.width;
    const localY = rotated ? -dx * screen.clientHeight/rect.width : dy * screen.clientHeight/rect.height;
    focusX -= localX/imageWidth;
    focusY -= localY/imageHeight;
    resize();
  }
  canvas.addEventListener('pointerdown',e => {
    const mouseMode = panel.dataset.mode === 'mouse';
    const panning = zoom > 1 && e.button === 0;
    if (point || (!panning && (!mouseMode || ![0,2].includes(e.button)))) return;
    e.preventDefault();
    canvas.setPointerCapture(e.pointerId);
    point = {id:e.pointerId,x:e.clientX,y:e.clientY,start:performance.now(),right:e.button === 2,panning,
             lastX:e.clientX,lastY:e.clientY};
  });
  canvas.addEventListener('pointermove',e => {
    if (point?.id !== e.pointerId) return;
    if (!point.moved && Math.hypot(e.clientX-point.x,e.clientY-point.y) < 5) return;
    point.moved = true;
    if (point.panning) {
      screen.classList.add('dragging');
      pan(e.clientX-point.lastX,e.clientY-point.lastY);
      point.lastX = e.clientX;
      point.lastY = e.clientY;
    } else aim(e);
  });
  for (const type of ['pointerup','pointercancel','lostpointercapture']) {
    canvas.addEventListener(type,e => {
      if (point?.id !== e.pointerId) return;
      if (type === 'pointerup' && panel.dataset.mode === 'mouse' && !(point.panning && point.moved)) {
        const right = point.right || performance.now() - point.start >= 550;
        aim(e,point.moved ? 0 : right ? 2 : 1);
      }
      cancelImageDrag();
    });
  }
  for (const button of panel.querySelectorAll('[data-key]')) {
    const name = button.dataset.key, code = alphabet.indexOf(name);
    const mods = button.hasAttribute('data-ctrl') ? 1 : 0;
    press(button,() => code >= 0 && send(Uint8Array.of(0x19,mods,code)),
      ['←','↑','↓','→','⌫','Espacio'].includes(name) ? 100 : 0);
  }
  function enableSend() {
    submit.disabled = sending || canvas.hidden || !field.value.length;
  }
  field.addEventListener('input',enableSend);
  submit.addEventListener('click',() => {
    if (submit.disabled) return;
    const draft = field.value;
    const content = new TextEncoder().encode(draft.replace(/\r\n?/g,'\n').replace(/[\x00-\x08\x0b\x0c\x0e-\x1f]/g,''));
    if (!content.length) return;
    const frame = new Uint8Array(3 + content.length);
    frame[0] = 0x1a;
    new DataView(frame.buffer).setUint16(1,content.length);
    frame.set(content,3);
    sending = true;
    submit.textContent = 'Enviando…';
    enableSend();
    const finish = ok => {
      sending = false;
      if (ok && field.value === draft) field.value = '';
      submit.textContent = ok ? 'Enviar' : 'Reintentar';
      enableSend();
    };
    if (!send(frame,finish)) finish(false);
  });
  function clear(message = '') {
    cancelImageDrag();
    if (!canvas.hidden) {
      canvas.hidden = true;
      ctx.clearRect(0,0,canvas.width,canvas.height);
      screen.classList.remove('live');
    }
    wait.hidden = false;
    wait.querySelector('p').textContent = message;
    updateZoomButtons();
    monitor.disabled = true;
    enableSend();
  }
  function resize() {
    if (canvas.hidden) return;
    const width = screen.clientWidth, height = screen.clientHeight;
    if (!width || !height || !canvas.width || !canvas.height) return;
    const factor = Math.min(width/canvas.width,height/canvas.height)*zoom;
    imageWidth = canvas.width*factor;
    imageHeight = canvas.height*factor;
    function clampFocus(value,viewport,size) {
      const edge = Math.min(.5,viewport/(2*size));
      return Math.min(1-edge,Math.max(edge,value));
    }
    focusX = clampFocus(focusX,width,imageWidth);
    focusY = clampFocus(focusY,height,imageHeight);
    canvas.style.width = imageWidth + 'px';
    canvas.style.height = imageHeight + 'px';
    canvas.style.left = width/2 + (.5-focusX)*imageWidth + 'px';
    canvas.style.top = height/2 + (.5-focusY)*imageHeight + 'px';
  }
  function draw(image) {
    if (canvas.hidden || image.width !== canvas.width || image.height !== canvas.height) {
      canvas.width = image.width;
      canvas.height = image.height;
      canvas.hidden = false;
      wait.hidden = true;
      updateZoomButtons();
      screen.classList.add('live');
      resize();
      enableSend();
    }
    ctx.drawImage(image,0,0);
    monitor.disabled = switching;
  }
  return {reset,resize,draw,clear,smart,defaults};
}
