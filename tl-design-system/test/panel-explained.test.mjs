// Ein Panel ohne Titel mit Erklärung legt seinen Körper in eine Zeile (tl-panel__explained), auch wenn das Info-Icon im
// Kopf steht: der Körper und sein Inhalt liegen darin genau so wie unmittelbar im Panel. Gemessen im Browser an
// panel.spec.html, jeweils mit der Zeile und ohne sie.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { specimenServer } from '../tools/serve.mjs';
import { launch } from './lib/browser.mjs';

let server, browser, origin;
before(async () => {
  server = specimenServer();
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  origin = `http://127.0.0.1:${server.address().port}`;
  browser = await launch();
});
after(async () => {
  try {
    await browser?.close();
  } finally {
    await new Promise((resolve) => (server ? server.close(resolve) : resolve()));
  }
});

// Misst das Panel mit der Zeile und, nachdem der Körper an ihre Stelle getreten ist, ohne sie. `einrichten` (eine
// Funktion von Wurzel, Panel und Körper) bringt es vorher in den geprüften Zustand.
async function messen(einrichten) {
  await browser.goto(origin + '/src/components/panel/panel.spec.html');
  return browser.evaluate(`(() => {
    const root = document.querySelector('#explained');
    const panel = root.querySelector('.tl-panel');
    const body = root.querySelector('.tl-panel__body');
    (${einrichten})(root, panel, body);
    const rect = (e) => { const r = e.getBoundingClientRect(); return [r.left, r.top, r.width, r.height]; };
    const lage = () => {
      body.scrollTop = 1000;
      return {
        wurzel: rect(root), panel: rect(panel), koerper: rect(body), inhalt: rect(body.firstElementChild),
        rollbar: [body.scrollWidth, body.clientWidth, body.scrollHeight, body.clientHeight], gerollt: body.scrollTop,
      };
    };
    const mit = lage();
    const zeile = panel.querySelector('.tl-panel__explained');
    zeile.replaceWith(body);
    return { mit, ohne: lage() };
  })()`);
}

const hoehe = (r) => r[3];

test('eingerückter Inhalt im Behälter mit fester Höhe', async () => {
  const { mit, ohne } = await messen(`() => {}`);
  assert.deepEqual(mit, ohne);
  assert.ok(hoehe(mit.koerper) > hoehe(mit.inhalt), 'der Körper nimmt die übrige Höhe');
});

test('ohne feste Höhe ist das Panel so hoch wie sein Inhalt', async () => {
  const { mit, ohne } = await messen(`(root) => { root.className = 'tl-stack tl-stack--column'; root.style.height = 'auto'; }`);
  assert.deepEqual(mit, ohne);
  assert.equal(hoehe(mit.koerper), hoehe(mit.inhalt));
});

test('füllender Inhalt nimmt die Höhe des Körpers', async () => {
  const { mit, ohne } = await messen(`(root, panel, body) => {
    panel.classList.add('tl-fill');
    body.innerHTML = '<div class="tl-fill" style="overflow: auto"><div style="height: 60rem"></div></div>';
  }`);
  assert.deepEqual(mit, ohne);
  assert.equal(hoehe(mit.inhalt), hoehe(mit.koerper));
  assert.equal(mit.gerollt, 0);
});

test('zu großer Inhalt rollt im Körper, in beide Richtungen', async () => {
  const { mit, ohne } = await messen(`(root, panel, body) => {
    body.innerHTML = '<div style="width: 200rem; height: 60rem"></div>';
  }`);
  assert.deepEqual(mit, ohne);
  assert.ok(mit.gerollt > 0, 'der Körper rollt');
  assert.ok(mit.rollbar[0] > mit.rollbar[1], 'der Körper rollt waagrecht');
  assert.equal(hoehe(mit.panel), hoehe(mit.wurzel));
});

test('maximiert deckt das Panel die Wurzel, der Körper nimmt die übrige Höhe', async () => {
  const { mit, ohne } = await messen(`(root, panel, body) => {
    root.setAttribute('data-tl-state', 'maximized');
    panel.setAttribute('data-tl-state', 'maximized');
    body.innerHTML = '<div style="height: 60rem"></div>';
  }`);
  assert.deepEqual(mit, ohne);
  assert.deepEqual(mit.panel, mit.wurzel);
  assert.ok(mit.gerollt > 0, 'der Körper rollt');
});
