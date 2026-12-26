import { $, releaseKeys } from './pulsaciones.js';
import { Link } from './canal.js';
import { settings } from './cuenta.js';
import { keyboard } from './teclado.js';
import { mouse } from './mouse.js';
import { profiles } from './perfiles.js';
import { gamepad } from './mando.js';

const app = $('#app');
let panel = 'inicio', link;
const send = frame => link?.send(frame) || false;
const pad = mouse(send);
const keys = keyboard(send);
const editor = profiles(() => go('mando'));
const control = gamepad(send,editor);
const interactive = () => ['mouse','teclado','mando','remoto'].includes(panel);
function status(element,text,style = '') {
  element.textContent = text;
  element.className = 'status ' + style;
  element.title = text;
}
function header(text,style) {
  if (interactive()) status($('#' + panel + ' .status'),text,style);
}
function release() {
  releaseKeys();
  pad.reset();
  keys.reset();
  control.reset();
}
const portrait = () => panel === 'inicio' || panel === 'ajustes';
const fullscreen = () => !!(document.fullscreenElement || document.webkitFullscreenElement);
const screenButtons = app.querySelectorAll('[data-fullscreen]');

function resize() {
  if (panel === 'ajustes') return; // El formulario fluye en una columna y permite desplazamiento.
  const el = $('#' + panel);
  const w = app.clientWidth, h = app.clientHeight;
  if (!w || !h) return;
  const rotate = !portrait() && w < h;
  el.classList.toggle('rotated',rotate);
  if (panel === 'inicio') el.style.height = Math.max(630,Math.min(730,400*h/w)) + 'px';
  const max = fullscreen() || rotate ? Infinity : panel === 'inicio' ? 1.3 : 1.5;
  const scale = Math.min((rotate ? h : w)/el.offsetWidth,(rotate ? w : h)/el.offsetHeight,max);
  el.style.setProperty('--scale',scale);
}

function orient() {
  // Algunos navegadores solo permiten bloquear el giro en pantalla completa.
  // La rotación CSS sigue funcionando si no se concede ese permiso.
  if (!fullscreen() || !matchMedia('(pointer: coarse)').matches) return;
  try {
    screen.orientation?.lock?.(portrait() ? 'portrait' : 'landscape')?.catch(() => {});
  } catch {}
}
function syncScreen() {
  const full = fullscreen();
  const title = full ? 'Salir de pantalla completa' : 'Pantalla completa';
  for (const button of screenButtons) {
    button.title = title + ' (F11)';
    button.setAttribute('aria-label',title);
    button.setAttribute('aria-pressed',String(full));
    button.querySelector('path').setAttribute('d',full ?
      'M11 5v6H5M23 11h-6V5M5 17h6v6M17 23h6v-6' : 'M5 11V5h6M17 5h6v6M5 17v6h6M17 23h6v-6');
  }
  release();
  orient();
  resize();
}
let noteTimer;
async function toggleScreen() {
  const root = document.documentElement;
  const leave = fullscreen();
  const action = leave ? document.exitFullscreen || document.webkitExitFullscreen
                       : root.requestFullscreen || root.webkitRequestFullscreen;
  try {
    if (!action) throw new Error();
    await action.call(leave ? document : root);
  } catch {
    const note = $('#screen-note');
    note.hidden = false;
    clearTimeout(noteTimer);
    noteTimer = setTimeout(() => { note.hidden = true; },3000);
  }
}
for (const button of screenButtons) button.addEventListener('click',toggleScreen);
for (const type of ['fullscreenchange','webkitfullscreenchange']) document.addEventListener(type,syncScreen);

function start() {
  if (!interactive()) return;
  if (document.hidden) { header('Toca para reanudar'); return; }
  if (link) link.open(panel);
  else header('Conectar AM Link');
}
function go(next) {
  if (next === panel) return;
  release();
  const wasPortrait = portrait();
  $('#' + panel).hidden = true;
  panel = next;
  const page = $('#' + panel);
  page.hidden = false;
  if (next === 'perfiles') editor.edit();
  const form = page.querySelector('.form-body');
  if (form) form.scrollTop = 0;
  if (portrait() !== wasPortrait) orient();
  resize();
  page.querySelector('h1').focus({preventScroll:true});
  if (interactive()) start();
  else link?.close();
}
const account = settings({
  async connect(info,password) {
    link = await Link.pair(info,password,header,release);
    start();
  },
  async disconnect() {
    const previous = link;
    link = null;
    header('Conectar AM Link');
    await previous?.close();
  },
  configure:() => go('ajustes'),
  notify(text,style) {
    status($('#inicio .status'),text,style);
    if (interactive() && !link) header(text,style);
  }
});
app.addEventListener('click',e => {
  const button = e.target.closest('button');
  if (!button) return;
  if (button.dataset.go) go(button.dataset.go);
  else if (button.hasAttribute('data-connect')) {
    if (link && !link.active) start();
    else go('ajustes');
  }
});
app.addEventListener('contextmenu',e => { if (e.target.closest('.board')) e.preventDefault(); });
window.addEventListener('keydown',e => {
  if (e.key === 'F5' && !e.ctrlKey && !e.metaKey) { e.preventDefault(); if (!e.repeat) account.refresh(); }
  else if (e.key === 'F11') { e.preventDefault(); if (!e.repeat) toggleScreen(); }
  else if (panel === 'mouse') pad.key(e);
  // Esc nunca navega. Solo el botón Esc del panel manda esa tecla a Windows.
});
function suspend() {
  release();
  link?.close();
  if (interactive() && link) header('Toca para reanudar');
}
window.addEventListener('blur',release);
window.addEventListener('pagehide',suspend);
document.addEventListener('visibilitychange',() => { if (document.hidden) suspend(); });
new ResizeObserver(() => { release(); resize(); }).observe(app);
resize();
account.start();
