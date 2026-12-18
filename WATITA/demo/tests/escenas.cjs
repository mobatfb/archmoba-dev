// Genera una hoja de revisión para comparar el arte sin tener que completar el viaje.
const { createCanvas, loadImage } = require('@napi-rs/canvas');
const { readFileSync, writeFileSync } = require('node:fs');
const { join } = require('node:path');
const { runInNewContext } = require('node:vm');
const assert = require('node:assert/strict');

const ruta = (f) => join(__dirname, '..', f);
const dibujar = runInNewContext(readFileSync(ruta('src/escenas.js'), 'utf8') + '\npaint');
const render = (modo, variante, s = 3) => {
  const canvas = createCanvas(400, 500);
  canvas.clientWidth = 400;
  canvas.clientHeight = modo === 'intro' ? 646 : ['gate', 'locked'].includes(modo) ? 310 : 500;
  dibujar(canvas, variante, s, modo);
  return canvas;
};

async function main() {
  const out = createCanvas(980, 716);
  const ctx = out.getContext('2d');
  const logo = await loadImage(ruta('assets/watita.png'));
  const vistas = ['intro', 'gate', 'locked', 'raw', 'mix', 'mix', 'mix', 'mix'];
  const mezclas = new Set();
  for (const [n, modo] of vistas.entries()) {
    const variante = n < 4 ? 0 : n - 4;
    const scene = render(modo, variante);
    if (modo === 'mix') {
      const frame = scene.toDataURL();
      assert.notEqual(frame, render(modo, variante, 0).toDataURL(), 'No avanza la animación');
      mezclas.add(frame);
    }
    ctx.drawImage(scene, 245 * (n % 4), n < 4 ? 0 : 400, 240, (240 * scene.height) / scene.width);
    if (n === 0) ctx.drawImage(logo, 47, 43, 146, 146);
  }
  assert.equal(mezclas.size, 4, 'Se repite una mezcla');
  if (process.argv[2]) writeFileSync(process.argv[2], out.toBuffer('image/png'));
  console.log('Portada, portal, bloqueo, cámara y cuatro mezclas verificados.');
}
main().catch((err) => {
  console.error(err);
  process.exitCode = 1;
});
