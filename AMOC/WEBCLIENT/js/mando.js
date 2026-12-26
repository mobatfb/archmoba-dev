import { $, padButtons } from './pulsaciones.js';

export function gamepad(send,profiles) {
  const panel = $('#mando');
  padButtons(panel,send);
  const fingers = new Map(), arrows = ['arriba','izquierda','abajo','derecha'];
  const buttons = [...panel.querySelectorAll('[data-control]')];
  let last = 0, beat;
  function position(e) {
    const box = panel.getBoundingClientRect();
    const u = (e.clientX - box.left) / box.width;
    const v = (e.clientY - box.top) / box.height;
    return panel.classList.contains('rotated') ? [800*v,450*(1-u)] : [800*u,450*v];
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
  function vector(el,x,y) {
    const stick = el.dataset.stick;
    const dpad = stick === undefined;
    const dx = x - (dpad ? 135 : stick === '0' ? 291 : 509);
    const dy = y - (dpad ? 249 : 331);
    const distance = Math.hypot(dx,dy);
    const output = [];
    let prefix = '';
    if (dpad) {
      if (distance < 9 || distance > 99) return output;
    } else {
      const scale = 23 / Math.max(23,distance);
      el.firstElementChild.style.transform = 'translate(' + dx*scale + 'px,' + dy*scale + 'px)';
      if (distance <= profiles.zone() * .78) return output;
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
    const [x,y] = position(e);
    if (!key || arrows.includes(key)) touch.keys = vector(el,x,y);
    else touch.keys = x >= el.offsetLeft && x < el.offsetLeft + el.offsetWidth &&
      y >= el.offsetTop && y < el.offsetTop + el.offsetHeight ? [key] : [];
    update();
  }
  panel.addEventListener('pointerdown',e => {
    if (e.button !== 0) return;
    let el = e.target.closest('[data-stick],[data-control]');
    if (!el) {
      const [x,y] = position(e);
      const dx = Math.abs(x-135), dy = Math.abs(y-249);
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
  const expand = $('#expand');
  async function fullscreen() {
    reset();
    try {
      if (document.fullscreenElement) await document.exitFullscreen();
      else await document.documentElement.requestFullscreen();
    } catch { panel.querySelector('.status').textContent = 'Pantalla completa no disponible'; }
  }
  expand.onclick = fullscreen;
  document.addEventListener('fullscreenchange',() => {
    expand.setAttribute('aria-pressed',String(!!document.fullscreenElement));
    expand.querySelector('path').setAttribute('d', document.fullscreenElement ?
      'M11 5v6H5M23 11h-6V5M5 17h6v6M17 23v-6h6' : 'M5 11V5h6M17 5h6v6M5 17v6h6M17 23h6v-6');
  });
  return {reset,fullscreen};
}
