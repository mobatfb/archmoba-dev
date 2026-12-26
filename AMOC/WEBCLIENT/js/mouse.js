import { $, command, padButtons } from './pulsaciones.js';

const speeds = new Set();

export function mouse(send,panel = $('#mouse'),pad = $('#pad')) {
  const dot = pad.querySelector('i'), remote = panel.id === 'remoto';
  padButtons(panel,send);
  let point, hold;
  const [slower,value,faster] = remote ? panel.querySelector('.remote-speed').children :
    [$('#speed-down'),$('#speed-value strong'),$('#speed-up')];
  const storageKey = 'amoc.mouse.speed.' + new URL('.',location.href).pathname;
  let speed = 60, remainderX = 0, remainderY = 0;
  function paint(percent) {
    speed = Math.max(10,Math.min(100,percent));
    remainderX = remainderY = 0;
    value.textContent = speed + ' %';
    slower.disabled = speed === 10;
    faster.disabled = speed === 100;
  }
  speeds.add(paint);
  function setSpeed(percent) {
    for (const update of speeds) update(percent);
    try { localStorage.setItem(storageKey,String(speed)); } catch {}
  }
  try {
    const stored = Number(localStorage.getItem(storageKey));
    if (stored >= 10 && stored <= 100 && stored % 10 === 0) speed = stored;
  } catch {}
  paint(speed);
  slower.addEventListener('click',() => setSpeed(speed - 10));
  faster.addEventListener('click',() => setSpeed(speed + 10));

  const action = name => {
    if (name === 'izquierdo' || name === 'derecho') {
      pad.dispatchEvent(new Event('amoc:tap',{bubbles:true}));
    }
    return send(command(name));
  };
  const move = (x,y) => {
    // Conservar las fracciones en centésimas para registrar también los movimientos lentos.
    const totalX = x * speed + remainderX, totalY = y * speed + remainderY;
    const dx = Math.round(totalX / 100), dy = Math.round(totalY / 100);
    remainderX = totalX - dx * 100;
    remainderY = totalY - dy * 100;
    if (!dx && !dy) return;
    const frame = Uint8Array.of(0x10,0,0,0,0);
    const view = new DataView(frame.buffer);
    const clamp = n => Math.max(-2048,Math.min(2048,n));
    view.setInt16(1,clamp(dx));
    view.setInt16(3,clamp(dy));
    send(frame);
  };
  function position(e) {
    const r = pad.getBoundingClientRect();
    const u = (e.clientX-r.left) / r.width;
    const v = (e.clientY-r.top) / r.height;
    // Deshacer el giro de 90° antes de calcular el movimiento relativo.
    const rotated = panel.classList.contains('rotated');
    const x = Math.round((rotated ? v : u) * pad.offsetWidth);
    const y = Math.round((rotated ? 1-u : v) * pad.offsetHeight);
    dot.style.left = x + 'px';
    dot.style.top = y + 'px';
    return {x,y};
  }
  function reset() {
    clearTimeout(hold);
    if (point && pad.hasPointerCapture(point.id)) pad.releasePointerCapture(point.id);
    point = null;
    remainderX = remainderY = 0;
    dot.hidden = true;
    dot.classList.remove('long');
  }
  pad.addEventListener('pointerdown',e => {
    e.preventDefault();
    if (e.button === 2) { action('derecho'); return; }
    if (e.button !== 0 || point) return;
    pad.setPointerCapture(e.pointerId);
    point = {...position(e),id:e.pointerId};
    dot.hidden = false;
    hold = setTimeout(() => {
      point.long = true;
      dot.classList.add('long');
      action('derecho');
    },550);
  });
  pad.addEventListener('pointermove',e => {
    if (e.pointerId !== point?.id) return;
    const {x,y} = position(e);
    const dx = x-point.x, dy = y-point.y;
    if (!point.moved && dx*dx+dy*dy <= 16) return;
    clearTimeout(hold);
    Object.assign(point,{x,y,moved:true});
    move(dx,dy);
  });
  for (const type of ['pointerup','pointercancel','lostpointercapture']) pad.addEventListener(type,e => {
    if (point?.id !== e.pointerId) return;
    const tap = type === 'pointerup' && !point.moved && !point.long && pad.contains(document.elementFromPoint(e.clientX,e.clientY));
    reset();
    if (tap) action('izquierdo');
  });
  panel.addEventListener('wheel',e => {
    if (remote && panel.dataset.mode !== 'mouse') return;
    e.preventDefault();
    if (e.deltaY) action(e.deltaY < 0 ? 'arriba' : 'abajo');
  },{passive:false});
  const arrows = {ArrowLeft:[-10,0],ArrowRight:[10,0],ArrowUp:[0,-10],ArrowDown:[0,10]};
  const shortcuts = {' ':'izquierdo',Enter:'izquierdo',ContextMenu:'derecho',PageUp:'arriba',PageDown:'abajo',
                     '-':'bajar','+':'subir',m:'silencio',M:'silencio'};
  function key(e) {
    if (e.altKey || e.ctrlKey || e.metaKey || (e.target.closest('button') && [' ','Enter'].includes(e.key))) return;
    if (Object.hasOwn(arrows,e.key)) move(...arrows[e.key]);
    else if (Object.hasOwn(shortcuts,e.key)) action(shortcuts[e.key]);
    else return;
    e.preventDefault();
  }
  return {key,reset};
}
