// Ein Inhalt, der höher ist als seine Region: ans Ende gescrollt steht der Abstand des Insets unter der letzten Zeile,
// so breit wie über der ersten. Gemessen im Browser an layout.spec.html.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { specimenServer } from '../tools/serve.mjs';
import { launch } from './lib/browser.mjs';

let server, browser;
before(async () => {
  server = specimenServer();
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  browser = await launch();
  await browser.goto(`http://127.0.0.1:${server.address().port}/src/components/layout/layout.spec.html`);
});
after(async () => {
  try {
    await browser?.close();
  } finally {
    await new Promise((resolve) => (server ? server.close(resolve) : resolve()));
  }
});

// Die Region ans Ende gescrollt: Platz unter der letzten Zeile, Abstand des Insets, Höhen.
const messen = (id) => browser.evaluate(`(() => {
  const region = document.querySelector('#${id}');
  region.scrollTop = region.scrollHeight;
  const inset = region.querySelector('.tl-inset');
  const end = region.getBoundingClientRect().top + region.clientTop + region.clientHeight;
  return { free: end - region.querySelector('p').getBoundingClientRect().bottom,
    padding: parseFloat(getComputedStyle(inset).paddingBottom), inset: inset.getBoundingClientRect().height,
    scrollHeight: region.scrollHeight, clientHeight: region.clientHeight };
})()`);

for (const id of ['end-long', 'end-deck'])
  test(`${id}: unter der letzten Zeile steht der Abstand des Insets`, async () => {
    const m = await messen(id);
    assert.ok(m.scrollHeight > m.clientHeight, 'die Region scrollt nicht');
    assert.ok(m.padding > 0 && Math.abs(m.free - m.padding) < 1, JSON.stringify(m));
  });

for (const id of ['end-short', 'end-fill'])
  test(`${id}: der Inset ist so hoch wie die Region, und sie scrollt nicht`, async () => {
    const m = await messen(id);
    assert.ok(Math.abs(m.inset - m.clientHeight) < 1 && m.scrollHeight === m.clientHeight, JSON.stringify(m));
  });
