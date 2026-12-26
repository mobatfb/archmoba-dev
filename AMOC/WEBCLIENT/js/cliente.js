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
function resize() {
  const el = $('#' + panel);
  if (!el.classList.contains('board')) return;
  const w = app.clientWidth, h = app.clientHeight;
  const vertical = w < h && w < 900;
  const rotate = vertical && panel === 'mando';
  el.classList.toggle('rotated',rotate);
  el.classList.toggle('portrait',vertical && !rotate);
  if (panel === 'teclado') keys.resize(vertical);
  const scale = Math.min((rotate ? h : w)/el.offsetWidth,(rotate ? w : h)/el.offsetHeight,
                          document.fullscreenElement || rotate ? Infinity : 1.5);
  el.style.setProperty('--scale',scale);
}
function start() {
  if (!interactive()) return;
  if (document.hidden) { header('Toca para reanudar'); return; }
  if (link) link.open(panel);
  else header('Conectar AM Link');
}
function go(next) {
  if (next === panel) return;
  release();
  if (panel === 'mando' && document.fullscreenElement) document.exitFullscreen().catch(() => {});
  $('#' + panel).hidden = true;
  panel = next;
  const page = $('#' + panel);
  page.hidden = false;
  if (next === 'perfiles') editor.edit();
  const form = page.querySelector('.form-body');
  if (form) form.scrollTop = 0;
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
  else if (panel === 'mando' && e.key === 'F11') { e.preventDefault(); if (!e.repeat) control.fullscreen(); }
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
