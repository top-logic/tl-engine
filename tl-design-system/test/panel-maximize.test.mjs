// Ein maximiertes Panel deckt genau die Fläche seiner Maximierungswurzel (tl-maximize-root), wie tief es auch in ihr
// steht — aus dem Körper eines anderen Panels heraus, der selbst positioniert, auch wenn dieser gerollt ist —,
// und in der nächsten Wurzel um es, nicht in einer äußeren: die Leiste neben der inneren Wurzel bleibt frei.
// Gemessen im Browser an panel.spec.html.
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
  await browser.goto(origin + '/src/components/panel/panel.spec.html');
});
after(async () => {
  try {
    await browser?.close();
  } finally {
    await new Promise((resolve) => (server ? server.close(resolve) : resolve()));
  }
});

// Die Fläche der Wurzel und die des maximierten Panels darin (das innerste, falls Panels ineinander stehen), nachdem
// jeder Behälter in der Wurzel, der rollt, um `scroll` Pixel gerollt ist; `gerollt` ist der weiteste Rollstand.
const MESSEN = (root, scroll) => `(() => {
  const root = document.querySelector('#${root}');
  let gerollt = 0;
  for (const e of root.querySelectorAll('*')) {
    e.scrollTop = ${scroll};
    gerollt = Math.max(gerollt, e.scrollTop);
  }
  const panels = root.querySelectorAll('.tl-panel[data-tl-state~="maximized"]');
  const rect = (e) => { const r = e.getBoundingClientRect(); return { left: r.left, top: r.top, width: r.width, height: r.height }; };
  return { root: rect(root), panel: rect(panels[panels.length - 1]), gerollt };
})()`;

function assertDeckt(gemessen) {
  for (const k of ['left', 'top', 'width', 'height'])
    assert.ok(Math.abs(gemessen.panel[k] - gemessen.root[k]) < 0.5,
      `${k}: Panel ${gemessen.panel[k]} px, Wurzel ${gemessen.root[k]} px`);
}

test('ein Panel im Körper eines anderen Panels deckt maximiert die ganze Wurzel', async () => {
  assertDeckt(await browser.evaluate(MESSEN('max-nested', 0)));
});

test('ein maximiertes Panel deckt die Wurzel auch, wenn ein Behälter um es gerollt ist', async () => {
  const gemessen = await browser.evaluate(MESSEN('max-nested', 200));
  assert.ok(gemessen.gerollt > 0, 'kein Behälter in der Wurzel rollt');
  assertDeckt(gemessen);
});

test('ein Panel maximiert in die nächste Wurzel, die Leiste daneben bleibt frei', async () => {
  const gemessen = await browser.evaluate(MESSEN('max-inner', 0));
  assertDeckt(gemessen);
  const aussen = await browser.evaluate(`(() => document.querySelector('#max-outer').getBoundingClientRect().left)()`);
  assert.ok(gemessen.panel.left > aussen + 1, `Panel beginnt bei ${gemessen.panel.left} px, die äußere Wurzel bei ${aussen} px`);
});
