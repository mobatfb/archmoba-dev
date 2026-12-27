import { $, releaseKeys } from './pulsaciones.js';
import { Link } from './canal.js?v=020a';
import { settings } from './cuenta.js?v=020a';
import { keyboard } from './teclado.js?v=004r1';
import { mouse } from './mouse.js?v=006a';
import { profiles } from './perfiles.js';
import { gamepad } from './mando.js?v=011a';
import { remotePanel } from './remoto.js?v=008b';

import { explorer } from './archivos.js?v=008a';

import { cameraPanel } from './camara.js?v=010a';

import { omniPanel } from './omni-ia.js?v=023b';

const app = $('#app');
const omni = omniPanel($('#omni-ia'));
const files = explorer();
const camera = cameraPanel(() => {
  if (!link) { go('ajustes'); return false; }
  link.open('camara');
  return true;
},() => { if (link?.active?.panel === 'camara') link.close(); });
const orientationKey = 'amoc.orientacion.' + new URL('.',location.href).pathname;
// Inicio y Archivos comparten la preferencia original. Cada control guarda la suya.
const controls = new Set(['mouse','teclado','mando','camara','remoto']);
const orientationFor = id => controls.has(id) ? orientationKey + '.' + id : orientationKey;
const orientations = new Map();
for (const key of [orientationKey,...Array.from(controls,orientationFor)]) {
  try {
    const saved = localStorage.getItem(key);
    if (saved) orientations.set(key,saved === 'horizontal');
  } catch {}
}
const horizontal = () => orientations.get(orientationFor(panel)) ?? (app.clientWidth > app.clientHeight);
for (const button of document.querySelectorAll('.orientation')) button.addEventListener('click',() => {
  const key = orientationFor(panel), wide = !horizontal();
  orientations.set(key,wide);
  try { localStorage.setItem(key,wide ? 'horizontal' : 'vertical'); } catch {}
  if (controls.has(panel) && panel !== 'camara') release();
  resize();
});
let panel = 'cargando', link;
const menuButton = $('#menu-button'), options = $('#options');
function showOptions(open) {
  if (open === options.hasAttribute('open')) return;
  if (open) {
    if (options.showModal) options.showModal();
    else options.setAttribute('open','');
    options.querySelector('.options-list').scrollTop = 0;
  } else {
    if (options.close) options.close();
    else options.removeAttribute('open');
    menuButton.focus({preventScroll:true});
  }
  menuButton.setAttribute('aria-expanded',String(open));
}
menuButton.addEventListener('click',() => showOptions(true));
$('#options-close').addEventListener('click',() => showOptions(false));
options.addEventListener('click',e => { if (e.target === options) showOptions(false); });
options.addEventListener('close',() => menuButton.setAttribute('aria-expanded','false'));
const send = (frame,ack) => link?.send(frame,ack) || false;
const pad = mouse(send);
const keys = keyboard(send);
const editor = profiles(() => go('mando'));
const control = gamepad(send,editor);
const remote = remotePanel(send,editor,() => link?.active?.restartVideo(),() => link?.active?.stopVideo?.());
const interactive = () => ['mouse','teclado','mando','remoto','archivos','omni-ia'].includes(panel);
function status(element,text,style = '') {
  element.textContent = text;
  element.className = 'status ' + style;
  element.title = text;
}
function header(text,style) {
  if (panel === 'omni-ia') {
    omni.session(style === 'ready' ? link?.active : null,text,style);
    return;
  }
  if (panel === 'camara') camera.status(link?.active,text,style);
  if (panel === 'archivos') files.session(style === 'ready' ? link?.active : null,text);
  if (panel === 'remoto' && style !== 'ready') remote.clear(text);
  if (interactive()) status($('#' + panel + ' .status'),text,style);
}
function release() {
  releaseKeys();
  pad.reset();
  keys.reset();
  control.reset();
  remote.reset();
}
// La pantalla completa pertenece al documento y se conserva al cambiar de panel.
const expand = $('#expand');
const inFullscreen = () => !!(document.fullscreenElement || document.webkitFullscreenElement);
let noteTimer;
function showNote(message) {
  const note = $('#screen-note');
  note.textContent = message;
  note.hidden = false;
  clearTimeout(noteTimer);
  noteTimer = setTimeout(() => { note.hidden = true; },3000);
}
function updateFullscreen() {
  const active = inFullscreen();
  const label = active ? 'Salir de pantalla completa' : 'Pantalla completa';
  expand.querySelector('span').textContent = label;
  expand.title = label + ' (F11)';
  expand.setAttribute('aria-label',label);
  expand.setAttribute('aria-pressed',String(active));
  expand.querySelector('path').setAttribute('d',active ?
    'M11 5v6H5M23 11h-6V5M5 17h6v6M17 23h6v-6' : 'M5 11V5h6M17 5h6v6M5 17v6h6M17 23h6v-6');
  resize();
}
async function toggleFullscreen() {
  release();
  const root = document.documentElement;
  const leave = inFullscreen();
  const change = leave ? document.exitFullscreen || document.webkitExitFullscreen
                       : root.requestFullscreen || root.webkitRequestFullscreen;
  try {
    if (!change) throw new Error();
    await change.call(leave ? document : root);
  } catch {
    showNote('Este navegador no permite la pantalla completa.');
  }
}
expand.addEventListener('click',toggleFullscreen);
document.addEventListener('fullscreenchange',updateFullscreen);
document.addEventListener('webkitfullscreenchange',updateFullscreen);

function resize() {
  const el = $('#' + panel);
  const custom = panel === 'inicio' || panel === 'archivos' || controls.has(panel);
  if (!custom && !el.classList.contains('board')) return;
  const w = app.clientWidth, h = app.clientHeight;
  if (!w || !h) return;
  const vertical = custom && !horizontal();
  const rotate = !vertical && w < h;
  if (custom) {
    const hint = vertical ? 'Cambiar a horizontal' : 'Cambiar a vertical';
    for (const button of el.querySelectorAll('.orientation')) {
      button.title = hint;
      button.setAttribute('aria-label',hint);
    }
    if (panel === 'camara') {
      const width = rotate ? h : w, height = rotate ? w : h;
      const scale = Math.min(1,width/(vertical ? 320 : 610),height/(vertical ? 450 : 330));
      el.classList.toggle('wide',!vertical);
      el.classList.toggle('compact',height/scale < 500);
      el.style.width = Math.min(vertical ? 500 : 1160,width/scale) + 'px';
      el.style.height = Math.min(vertical ? 820 : 720,height/scale) + 'px';
      el.style.transform = 'translate(-50%,-50%) ' + (rotate ? 'rotate(90deg) ' : '') + 'scale(' + scale + ')';
      return;
    }
    if (panel === 'archivos') {
      const width = rotate ? h : w, height = rotate ? w : h;
      const scale = Math.min(1,width/(vertical ? 320 : 730),height/(vertical ? 400 : 320));
      el.classList.toggle('wide',!vertical);
      el.style.width = (vertical ? Math.min(520,width/scale) : width/scale) + 'px';
      el.style.height = height/scale + 'px';
      el.style.transform = 'translate(-50%,-50%) ' + (rotate ? 'rotate(90deg) ' : '') + 'scale(' + scale + ')';
      return;
    }
  }
  el.classList.toggle('rotated',rotate);
  el.classList.toggle('portrait',vertical);
  if (vertical && controls.has(panel)) {
    el.style.setProperty('--fit-height',Math.floor(h / Math.min(w/el.offsetWidth,1.5)) + 'px');
  }
  if (panel === 'teclado') keys.resize(vertical);
  if (panel === 'remoto') {
    if (!vertical) {
      const ratio = Math.max(w,h)/Math.max(1,Math.min(w,h));
      el.style.setProperty('--ancho-remoto',Math.max(916,Math.min(1030,Math.round(450*ratio))) + 'px');
    }
    remote.resize();
  }
  const scale = Math.min((rotate ? h : w)/el.offsetWidth,(rotate ? w : h)/el.offsetHeight,
                          inFullscreen() || rotate ? Infinity : 1.5);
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
  if (panel === 'omni-ia') omni.leave();
  if (next === 'acceso') omni.reset();
  if (panel === 'camara') camera.stop();
  showOptions(false);
  release();
  if (panel === 'archivos') files.session(null,'');
  $('#' + panel).hidden = true;
  panel = next;
  const page = $('#' + panel);
  page.hidden = false;
  if (next === 'omni-ia') omni.enter();
  if (next === 'remoto') remote.defaults();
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
    link.remote = remote;
    start();
  },
  async probe(signal) {
    if (!link) throw new Error('Sin enlace');
    await link.heartbeat(signal);
  },
  async disconnect() {
    if (panel === 'camara') camera.stop();
    if (panel === 'omni-ia') omni.reset();
    const previous = link;
    link = null;
    header('Conectar AM Link');
    await previous?.close();
  },
  signIn:() => go('acceso'),
  signedIn() {
    if (panel === 'acceso' || panel === 'cargando') go('inicio');
  },
  notify(text,style) {
    status($('#inicio .status'),text,style);
    if (interactive() && !link) header(text,style);
  }
});
// Un toque nuevo después de un cierre solo reabre la sesión, sin mandar la pulsación.
$('#mouse').addEventListener('pointerdown',e => {
  if (panel !== 'mouse' || !link?.resumeOnTouch || !e.isPrimary || !e.target.closest('#pad,[data-action]')) return;
  e.preventDefault();
  e.stopPropagation();
  start();
},true);
app.addEventListener('click',e => {
  const button = e.target.closest('button');
  if (!button) return;
  if (button.dataset.go) go(button.dataset.go);
  else if (button.hasAttribute('data-connect')) {
    if (link && !link.active) start();
    else go('ajustes');
  }
});
app.addEventListener('contextmenu',e => { if (e.target.closest('.board') && !e.target.closest('textarea')) e.preventDefault(); });
window.addEventListener('keydown',e => {
  if (panel === 'cargando' || panel === 'acceso') return;
  if (e.key === 'Escape' && options.hasAttribute('open')) {
    e.preventDefault();
    showOptions(false);
    return;
  }
  if (panel === 'archivos' && e.key === 'F5' && !e.ctrlKey && !e.metaKey) {
    e.preventDefault();
    if (!e.repeat) $('#files-reload').click();
    return;
  }
  if (e.key === 'F5' && !e.ctrlKey && !e.metaKey) { e.preventDefault(); if (!e.repeat) account.refresh(); }
  else if (e.key === 'F11') { e.preventDefault(); if (!e.repeat) toggleFullscreen(); }
  else if (panel === 'mouse') pad.key(e);
  // Esc nunca navega. Solo el botón Esc del panel manda esa tecla a Windows.
});
function suspend() {
  if (panel === 'omni-ia') omni.reset();
  if (panel === 'camara') camera.stop();
  release();
  link?.close();
  if (interactive() && link) header('Toca para reanudar');
}
window.addEventListener('blur',release);
window.addEventListener('pagehide',suspend);
window.addEventListener('pageshow',e => {
  if (e.persisted && panel === 'omni-ia' && link && !link.active && !document.hidden) start();
});
document.addEventListener('visibilitychange',() => {
  if (document.hidden) suspend();
  else if (['archivos','omni-ia'].includes(panel) && link && !link.active) start();
});
new ResizeObserver(() => { release(); resize(); }).observe(app);
updateFullscreen();
account.start();
