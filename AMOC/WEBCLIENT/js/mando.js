import { $, padButtons } from './pulsaciones.js';

export function gamepad(send,profiles,panel = $('#mando')) {
  const remote = panel.id === 'remoto';
  const cross = panel.querySelector('.remote-cross');
  if (!remote) padButtons(panel,send);
  const fingers = new Map(), arrows = ['arriba','izquierda','abajo','derecha'];
  const buttons = [...panel.querySelectorAll('[data-control]')];
  let last = 0, beat;
  function position(e,area = panel) {
    const box = area.getBoundingClientRect();
    const u = (e.clientX - box.left) / box.width;
    const v = (e.clientY - box.top) / box.height;
    const w = area.offsetWidth, h = area.offsetHeight;
    return panel.classList.contains('rotated') ? [w*v,h*(1-u)] : [w*u,h*v];
  }
  function transmit(mask) {
    return send(Uint8Array.of(0x18,mask >>> 16,mask >>> 8,mask));
  }
  function update() {
    const active = new Set();
    for (const touch of fingers.values()) for (const k of touch.keys) active.add(k);
    for (const b of buttons) b.classList.toggle('down',active.has(b.dataset.control));
    let mask = 0;
    for (const name of active) mask |= profiles.bit(name);
    if (mask === last) return;
    last = mask;
    clearInterval(beat);
    if (transmit(mask) && mask && fingers.size) beat = setInterval(() => transmit(last),150);
  }
  // La cruceta se desplaza al redistribuir los botones en vertical.
  const up = panel.querySelector('[data-control="arriba"]');
  function crossCenter() {
    return [up.offsetLeft + up.offsetWidth/2, up.offsetTop + 88];
  }
  function vector(el,x,y) {
    const stick = el.dataset.stick;
    const dpad = stick === undefined;
    const area = dpad ? cross : el;
    const [cx,cy] = remote ? [area.offsetWidth/2,area.offsetHeight/2] :
      dpad ? crossCenter() : [el.offsetLeft + el.offsetWidth/2,el.offsetTop + el.offsetHeight/2];
    const dx = x - cx, dy = y - cy;
    const ratio = !remote ? 1 : dpad ? .85 : .63;
    const distance = Math.hypot(dx,dy);
    const output = [];
    let prefix = '';
    if (dpad) {
      if (distance < 9*ratio || distance > 99*ratio) return output;
    } else {
      const scale = 23*ratio / Math.max(23*ratio,distance);
      el.firstElementChild.style.transform = 'translate(' + dx*scale + 'px,' + dy*scale + 'px)';
      if (distance <= profiles.zone() * .78 * ratio) return output;
      prefix = stick === '0' ? 'stick_l_' : 'stick_r_';
    }
    if (Math.abs(dx) >= .414214*Math.abs(dy)) output.push(prefix + (dx > 0 ? 'derecha' : 'izquierda'));
    if (Math.abs(dy) >= .414214*Math.abs(dx)) output.push(prefix + (dy > 0 ? 'abajo' : 'arriba'));
    return output;
  }
  function track(e) {
    const touch = fingers.get(e.pointerId);
    if (!touch) return;
    const {el} = touch, key = el.dataset.control;
    const [x,y] = position(e,remote ? (arrows.includes(key) ? cross : el) : panel);
    if (!key || arrows.includes(key)) touch.keys = vector(el,x,y);
    else if (remote) touch.keys = x >= 0 && y >= 0 && x < el.offsetWidth && y < el.offsetHeight ? [key] : [];
    else touch.keys = x >= el.offsetLeft && x < el.offsetLeft + el.offsetWidth &&
      y >= el.offsetTop && y < el.offsetTop + el.offsetHeight ? [key] : [];
    update();
  }
  panel.addEventListener('pointerdown',e => {
    if (e.button !== 0) return;
    let el = e.target.closest('[data-stick],[data-control]');
    if (!el && remote) {
      if (!cross.contains(e.target)) return;
      el = cross.querySelector('[data-control=arriba]');
    }
    if (!el) {
      const [x,y] = position(e);
      const [cx,cy] = crossCenter();
      const dx = Math.abs(x-cx), dy = Math.abs(y-cy);
      if (Math.min(dx,dy) > 29 || Math.max(dx,dy) > 90) return;
      el = panel.querySelector('[data-control=arriba]');
    }
    if (el.hasAttribute('data-stick') && [...fingers.values()].some(v => v.el === el)) return;
    e.preventDefault();
    panel.setPointerCapture(e.pointerId);
    el.classList.add('down');
    fingers.set(e.pointerId,{el,keys:[]});
    track(e);
  });
  panel.addEventListener('pointermove',track);
  function end(id) {
    const touch = fingers.get(id);
    if (!touch) return;
    fingers.delete(id);
    const {el} = touch;
    if (el.hasAttribute('data-stick')) {
      el.classList.remove('down');
      el.firstElementChild.style.transform = '';
    }
    if (panel.hasPointerCapture(id)) panel.releasePointerCapture(id);
    update();
  }
  for (const type of ['pointerup','pointercancel','lostpointercapture']) {
    panel.addEventListener(type,e => end(e.pointerId));
  }
  function reset() {
    clearInterval(beat);
    for (const [id,{el}] of fingers) {
      el.classList.remove('down');
      if (el.hasAttribute('data-stick')) el.firstElementChild.style.transform = '';
      if (panel.hasPointerCapture(id)) panel.releasePointerCapture(id);
    }
    fingers.clear();
    update();
  }
  return {reset};
}
