// Die Suche der Filterleiste und ihr Speichern-Knopf brechen nur zusammen um (#30935): ist die Leiste so schmal, dass
// Filter und Suche in eine Zeile passen, der Knopf aber nicht mehr, steht die Suche mit dem Knopf in der zweiten Zeile.
// Gemessen im Browser an table.spec.html, beide Dichten.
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

const ZEILEN = (density) => `(() => {
  document.documentElement.dataset.tlDensity = '${density}';
  const bar = document.querySelector('.tl-table__filter-bar:has(.tl-table__save)');
  const chips = bar.querySelector('.tl-chip-group');
  const search = bar.querySelector('.tl-table__search');
  const save = bar.querySelector('.tl-table__save');
  const s = getComputedStyle(bar);
  const gap = parseFloat(s.columnGap);
  const rand = parseFloat(s.paddingLeft) + parseFloat(s.paddingRight) + parseFloat(s.borderLeftWidth) + parseFloat(s.borderRightWidth);
  const w = (e) => e.getBoundingClientRect().width;
  // Filter, Lücke und Suche passen, der Knopf dahinter nicht mehr.
  bar.style.boxSizing = 'border-box';
  bar.style.width = (rand + w(chips) + gap + w(search) + gap + w(save) / 2) + 'px';
  // Die Mitte einer Zeile: Suche und Knopf sind verschieden hoch und stehen mittig in ihrer Zeile.
  const mitte = (e) => { const r = e.getBoundingClientRect(); return (r.top + r.bottom) / 2; };
  return { chips: mitte(chips), search: mitte(search), save: mitte(save), chipsUnten: chips.getBoundingClientRect().bottom };
})()`;

for (const density of ['normal', 'compact'])
  test(`table.spec.html [${density}]: Suche und Speichern brechen nur zusammen um`, async () => {
    await browser.goto(origin + '/src/components/table/table.spec.html');
    const { search, save, chipsUnten } = await browser.evaluate(ZEILEN(density));
    assert.ok(Math.abs(save - search) < 1, `der Knopf steht in der Zeile der Suche (Mitte ${save} statt ${search})`);
    assert.ok(search > chipsUnten, 'die Suche ist mit dem Knopf in die nächste Zeile umgebrochen');
  });
