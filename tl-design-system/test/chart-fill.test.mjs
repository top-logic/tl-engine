// Ein füllendes Diagramm in Reihen: auf einer Seite, die höher ist als ihre Region, behält es seine Mindesthöhe und liegt
// nicht über dem, was folgt; in einer hohen Region nimmt es, was übrig ist, und seine Zeichnung hält keine Höhe fest.
// Gemessen im Browser an chart.spec.html.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { specimenServer } from '../tools/serve.mjs';
import { launch } from './lib/browser.mjs';

let server, browser;
before(async () => {
  server = specimenServer();
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  browser = await launch();
  await browser.goto(`http://127.0.0.1:${server.address().port}/src/components/chart/chart.spec.html`);
});
after(async () => {
  try {
    await browser?.close();
  } finally {
    await new Promise((resolve) => (server ? server.close(resolve) : resolve()));
  }
});

// Lage des Diagramms, der Reihe darum und des Folgenden; `min` ist die Mindesthöhe des Diagramms in Pixeln.
const messen = (id) => browser.evaluate(`(() => {
  const region = document.querySelector('#${id}');
  const rect = (e) => { if (!e) return null; const r = e.getBoundingClientRect(); return { top: r.top, bottom: r.bottom, height: r.height }; };
  const chart = region.querySelector('.tl-chart');
  return { region: rect(region), chart: rect(chart), min: parseFloat(getComputedStyle(chart).minHeight),
    around: rect(region.querySelector('[data-around]')), next: rect(region.querySelector('[data-next]')),
    scroller: rect(region.querySelector('[data-scroller]')), scrollHeight: region.scrollHeight, clientHeight: region.clientHeight };
})()`);

for (const id of ['fill-nested', 'fill-deep', 'fill-boxless'])
  test(`${id}: das Diagramm behält seine Mindesthöhe und der folgende Block steht darunter`, async () => {
    const m = await messen(id);
    assert.ok(Math.abs(m.chart.height - m.min) < 0.5, `Diagramm ${m.chart.height} px, Mindesthöhe ${m.min} px`);
    assert.ok(m.around.bottom >= m.chart.bottom - 0.5, `Reihe endet bei ${m.around.bottom}, Diagramm bei ${m.chart.bottom}`);
    assert.ok(m.next.top >= m.chart.bottom - 0.5, `Folgendes beginnt bei ${m.next.top}, Diagramm endet bei ${m.chart.bottom}`);
    assert.ok(m.scrollHeight > m.clientHeight, 'die Region scrollt nicht');
  });

test('fill-high: das Diagramm nimmt die übrige Höhe, unabhängig von der Höhe seiner Zeichnung', async () => {
  const m = await messen('fill-high');
  assert.ok(m.chart.height > m.min + 1 && m.next.bottom <= m.region.bottom, JSON.stringify(m));
  assert.ok(m.region.bottom - m.next.bottom < 3, `unter der letzten Zeile bleiben ${m.region.bottom - m.next.bottom} px`);
});

test('fill-scroller: neben einem scrollenden Inhalt bleibt die Reihe so hoch wie ihre Region', async () => {
  const m = await messen('fill-scroller');
  assert.ok(Math.abs(m.around.height - m.clientHeight) < 0.5, `Reihe ${m.around.height} px, Region ${m.clientHeight} px`);
  assert.ok(Math.abs(m.scroller.height - m.chart.height) < 0.5, JSON.stringify(m));
});
