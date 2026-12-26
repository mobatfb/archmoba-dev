import { $, press, releaseKeys } from './pulsaciones.js';
import { gamepad } from './mando.js?v=004r1';
import { mouse } from './mouse.js?v=004r1';
import { alphabet } from './teclado.js?v=004r1';

export function remotePanel(send,profiles,switchStream) {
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
  const field = $('#remote-text'), submit = $('#remote-send');
  const ctx = canvas.getContext('2d',{alpha:false});
  const control = gamepad(send,profiles,panel), touch = mouse(send,panel,$('#remote-pad'));
  const modes = ['mouse','teclado','mando'];
  let index = 0, point, sending = false;
  function reset() {
    touch.reset();
    control.reset();
    if (point && canvas.hasPointerCapture(point.id)) canvas.releasePointerCapture(point.id);
    point = null;
  }
  function mode(i) {
    index = i;
    const current = modes[index];
    panel.dataset.mode = current;
    toggle.querySelector('span').textContent = 'Modo · ' + current[0].toUpperCase() + current.slice(1);
    for (const group of panel.querySelectorAll('[data-remote]')) group.hidden = group.dataset.remote !== current;
  }
  function defaults() {
    setSmart(false);
    mode(0);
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
  canvas.addEventListener('pointerdown',e => {
    if (panel.dataset.mode !== 'mouse' || point || ![0,2].includes(e.button)) return;
    e.preventDefault();
    canvas.setPointerCapture(e.pointerId);
    point = {id:e.pointerId,x:e.clientX,y:e.clientY,start:performance.now(),right:e.button === 2};
  });
  canvas.addEventListener('pointermove',e => {
    if (point?.id !== e.pointerId) return;
    if (!point.moved && Math.hypot(e.clientX-point.x,e.clientY-point.y) < 5) return;
    point.moved = true;
    aim(e);
  });
  for (const type of ['pointerup','pointercancel','lostpointercapture']) {
    canvas.addEventListener(type,e => {
      if (point?.id !== e.pointerId) return;
      if (type === 'pointerup') {
        const right = point.right || performance.now() - point.start >= 550;
        aim(e,point.moved ? 0 : right ? 2 : 1);
      }
      point = null;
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
    if (!canvas.hidden) {
      canvas.hidden = true;
      ctx.clearRect(0,0,canvas.width,canvas.height);
      screen.classList.remove('live');
    }
    wait.hidden = false;
    wait.querySelector('p').textContent = message;
    enableSend();
  }
  function resize() {
    if (canvas.hidden) return;
    const factor = Math.min(screen.clientWidth/canvas.width,screen.clientHeight/canvas.height);
    canvas.style.width = canvas.width*factor + 'px';
    canvas.style.height = canvas.height*factor + 'px';
  }
  function draw(image) {
    if (canvas.hidden || image.width !== canvas.width || image.height !== canvas.height) {
      canvas.width = image.width;
      canvas.height = image.height;
      canvas.hidden = false;
      wait.hidden = true;
      screen.classList.add('live');
      resize();
      enableSend();
    }
    ctx.drawImage(image,0,0);
  }
  return {reset,resize,draw,clear,smart,defaults};
}
