export const $ = selector => document.querySelector(selector);
export const actions = {izquierdo:0x11,derecho:0x12,arriba:0x13,abajo:0x14,subir:0x15,bajar:0x16,silencio:0x17};
export const command = name => Uint8Array.of(actions[name]);
const held = new Map();

// Invertir la rotación y la escala con las coordenadas locales de cada control.
export function localPoint(el,e) {
  const rect = el.getBoundingClientRect();
  const u = (e.clientX - rect.left) / rect.width;
  const v = (e.clientY - rect.top) / rect.height;
  return el.closest('.rotated')
    ? [el.offsetWidth * v, el.offsetHeight * (1 - u)]
    : [el.offsetWidth * u, el.offsetHeight * v];
}

export function releaseKeys() {
  for (const stop of [...held.values()]) stop();
}

// Cada dedo conserva su propia captura. Levantar fuera de la tecla cancela el clic.
export function press(button, fire, repeat = 0, delay = 420) {
  button.addEventListener('pointerdown', e => {
    if (e.button !== 0 || button.disabled) return;
    e.preventDefault();
    const id = e.pointerId;
    held.get(id)?.();
    button.setPointerCapture(id);
    button.classList.add('down');
    let timer, inside = true;
    const tick = () => {
      if (inside && fire() !== false && held.has(id)) timer = setTimeout(tick,repeat);
    };
    const move = ev => {
      if (ev.pointerId !== id) return;
      const box = button.getBoundingClientRect();
      inside = ev.clientX >= box.left && ev.clientX < box.right && ev.clientY >= box.top && ev.clientY < box.bottom;
      button.classList.toggle('down',inside);
    };
    const stop = ev => {
      if (ev && ev.pointerId !== id) return;
      clearTimeout(timer);
      held.delete(id);
      button.classList.remove('down');
      for (const type of ['pointerup','pointercancel','lostpointercapture']) button.removeEventListener(type,stop);
      button.removeEventListener('pointermove',move);
      if (ev?.type === 'pointerup' && inside && !repeat) fire();
    };
    held.set(id,stop);
    button.addEventListener('pointermove',move);
    for (const type of ['pointerup','pointercancel','lostpointercapture']) button.addEventListener(type,stop);
    if (repeat && fire() !== false && held.has(id)) timer = setTimeout(tick,delay);
  });
  button.addEventListener('click', e => { if (!e.detail) fire(); });
}

export function padButtons(panel,send) {
  for (const el of panel.querySelectorAll('[data-action]')) {
    const name = el.dataset.action;
    const interval = {arriba:100,abajo:100,bajar:145,subir:145}[name] || 0;
    press(el,() => send(command(name)),interval,380);
  }
}
