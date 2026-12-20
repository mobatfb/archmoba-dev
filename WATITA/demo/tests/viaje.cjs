// Prueba en un perfil aislado. No utiliza la cámara ni se conecta a servicios externos.
const assert = require('node:assert/strict');
const { chromium } = require('playwright');
const { pathToFileURL } = require('node:url');
const path = require('node:path');

async function probar(browser, archivo, ancho) {
  const page = await browser.newPage({
    viewport: { width: ancho, height: 844 },
    reducedMotion: 'reduce',
    offline: true,
  });
  const errores = [];
  page.on('pageerror', (err) => errores.push(err.message));
  page.on('request', (req) => {
    if (/^https?:/.test(req.url())) errores.push('Recurso externo: ' + req.url());
  });
  page.setDefaultTimeout(15000);
  const boton = (id) => page.locator('[data-do="' + id + '"]').last();
  const pulsar = (id) => boton(id).click();
  const ver = (txt) => page.getByText(txt, { exact: true }).first().waitFor();
  const estado = () => page.evaluate(() => JSON.parse(localStorage.getItem('watita-viaje-demo-1')));
  const sinDesborde = async () => {
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    assert.ok(
      await page
        .locator('canvas')
        .first()
        .evaluate((c) => c.width > 300),
    );
    assert.equal((await page.locator('svg.lucide').count()) > 0, true);
    assert.deepEqual(errores, []);
  };
  try {
    await page.goto(pathToFileURL(path.join(__dirname, '..', archivo)).href);
    await ver('¿Cómo te llamamos?');
    await sinDesborde();
    assert.ok(await page.locator('.hero-logo').evaluate((img) => img.naturalWidth > 0));
    await page.fill('#wt-name', 'watita');
    await pulsar('enter');
    await page.waitForSelector('#wt-problem:not([hidden])');
    await pulsar('pick');
    await pulsar('enter');
    await boton('go-plan').waitFor();
    const nombre = (await estado()).name;
    assert.ok(nombre);
    await page.reload();
    await ver('@' + nombre);
    await sinDesborde();

    await pulsar('tab-all');
    await pulsar('next');
    await ver('Un cable hasta Saturno');
    await pulsar('prev');
    await pulsar('tab-favorites');
    await ver('Tus favoritas');
    await pulsar('tab-activity');
    await ver('Tu actividad');
    await pulsar('tab-profile');
    await pulsar('go-plan');
    for (const h of [6, 3, 1]) {
      await pulsar('hours-' + h);
      assert.equal(await boton('hours-' + h).getAttribute('aria-pressed'), 'true');
    }
    await pulsar('begin');
    await ver('Graba tu primer momento');
    const viaje = (await estado()).trips[0];
    assert.equal(viaje.end - viaje.start, 3600);
    assert.equal(viaje.times.length, 3);
    await pulsar('ok');
    await ver('3');
    await pulsar('cancel');
    assert.equal((await estado()).trips[0].turn, 0);
    await pulsar('ok');
    await boton('blocked').waitFor();
    await pulsar('blocked');
    await ver('Todavía no es tu momento. La cámara solo se abre con un aviso.');
    assert.equal(await boton('ok').count(), 0);
    assert.equal((await estado()).trips[0].count, 1);
    await pulsar('jump');
    await ver('Graba algo diferente');
    await pulsar('ok');
    await ver('Tu toma anterior');
    await ver('El callejón que volaba');
    await sinDesborde();
    assert.equal(await boton('publish').count(), 0);
    await pulsar('love');
    await pulsar('private');
    assert.deepEqual((await estado()).shared, []);
    await pulsar('ask-share');
    await pulsar('publish');
    assert.deepEqual((await estado()).shared, ['m0']);
    await pulsar('go-wait');
    await pulsar('end');
    await pulsar('finish');
    await ver('Tu última mezcla');
    await ver('Globos sobre el agua');
    await pulsar('go-complete');
    await boton('go-plan').waitFor();
    await pulsar('go-profile');
    await boton('go-plan').waitFor();
    assert.equal(await boton('check-lock').count(), 0);
    assert.equal(await page.locator('.profile canvas').first().getAttribute('data-sec'), '3');
    await page.reload();
    await boton('go-plan').waitFor();
    assert.equal((await estado()).trips[0].closed, true);
    await pulsar('go-plan');
    await pulsar('hours-3');
    await pulsar('begin');
    await ver('Graba tu primer momento');
    const [primero, segundo] = (await estado()).trips;
    assert.ok(segundo.start < primero.end);
    assert.equal(segundo.first, 2);
    assert.equal(segundo.times.length, 4);
    assert.equal(segundo.end - segundo.start, 3 * 3600);
    for (let turno = 0; turno < segundo.times.length; turno++) {
      await pulsar('skip');
      await pulsar('jump');
    }
    await ver('No se guardaron tomas.');
    await pulsar('go-plan');
    await pulsar('hours-6');
    await pulsar('begin');
    await ver('Graba tu primer momento');
    const tercero = (await estado()).trips[2];
    assert.ok(tercero.start >= segundo.end && tercero.start < segundo.end + 60);
    assert.equal(tercero.end - tercero.start, 6 * 3600);
    await pulsar('go-profile');
    assert.equal(await boton('go-plan').count(), 0);
    await boton('resume').waitFor();
    await boton('archive-2').waitFor();
    await pulsar('tab-favorites');
    await ver('El callejón que volaba');
    await pulsar('tab-activity');
    await ver('Compartidas');
    await ver('Me gusta');
    assert.deepEqual(errores, []);
    console.log(archivo + ' · ' + ancho + ' px · tres viajes consecutivos, avisos e historial verificados');
  } catch (error) {
    console.error(archivo, errores, (await page.locator('body').innerText()).slice(0, 400));
    throw error;
  } finally {
    await page.close();
  }
}
(async () => {
  const browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH || undefined });
  try {
    await Promise.all([probar(browser, 'index.html', 360), probar(browser, 'watita.html', 412)]);
  } finally {
    await browser.close();
  }
})().catch((e) => {
  console.error(e);
  process.exitCode = 1;
});
