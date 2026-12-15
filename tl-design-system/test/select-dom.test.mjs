// Mehrere Werte im schmalen Platz: die Lesewert-Liste in der Tabellenzelle endet mit Ellipse, gleich ob Text, Link oder
// Pill, und die Wert-Chips im Popup des kompakten Felds stehen in ganzen Reihen oder rollen sichtbar.
// Gemessen in table.spec.html und select.spec.html.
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

const ZEILE = (density, name) => `(() => {
  document.documentElement.dataset.tlDensity = '${density}';
  const cell = document.querySelector('[data-test="${name}"]');
  const values = cell.firstElementChild;
  const style = getComputedStyle(values);
  const last = values.lastElementChild.getBoundingClientRect();
  return {
    ellipse: style.display === 'block' && style.textOverflow === 'ellipsis' && style.overflowX === 'hidden',
    abgeschnitten: values.scrollWidth > values.clientWidth,
    inDerZelle: values.getBoundingClientRect().right <= cell.getBoundingClientRect().right
      && values.getBoundingClientRect().height <= cell.getBoundingClientRect().height,
    flex: [...values.children].filter((c) => !c.querySelector('.tl-pill')).some((c) => getComputedStyle(c).display !== 'inline'),
    ende: values.getBoundingClientRect().right - last.right,
  };
})()`;

/** Wie viel von der letzten Reihe der Chips zu sehen ist (1: ganz), mit den ersten n Chips, und ob der Bereich rollt. */
const CHIPS = (density, n) => `(() => {
  document.documentElement.dataset.tlDensity = '${density}';
  const chosen = document.querySelector('[data-test="kompakt"] .tl-select__chosen');
  const chips = [...chosen.children];
  chips.forEach((chip, i) => { chip.style.display = i < ${n} ? '' : 'none'; });
  const box = chosen.getBoundingClientRect();
  const last = chips[${n} - 1].getBoundingClientRect();
  return {
    reihen: new Set(chips.slice(0, ${n}).map((chip) => chip.getBoundingClientRect().top)).size,
    sichtbar: Math.min(1, (box.bottom - last.top) / last.height),
    rollt: chosen.scrollHeight > chosen.clientHeight,
  };
})()`;

for (const density of ['normal', 'compact']) {
  for (const art of ['text', 'link', 'pill'])
    test(`Mehrere Werte in der Zelle [${density}, ${art}]: eine Zeile mit Ellipse`, async () => {
      await browser.goto(origin + '/src/components/table/table.spec.html');
      const z = await browser.evaluate(ZEILE(density, `ed-values-${art}`));
      assert.deepEqual({ ...z, ende: 0 }, { ellipse: true, abgeschnitten: true, inDerZelle: true, flex: false, ende: 0 });
    });

  test(`Zahl aus einer Auswahl [${density}]: steht am Ende der Zelle`, async () => {
    await browser.goto(origin + '/src/components/table/table.spec.html');
    const z = await browser.evaluate(ZEILE(density, 'ed-values-number'));
    assert.ok(Math.abs(z.ende) < 1, `endet ${z.ende} px vor dem Ende`);
  });

  test(`Wert-Chips im Popup [${density}]: vier Reihen stehen ganz, die fünfte zeigt sich halb und rollt`, async () => {
    await browser.goto(origin + '/src/components/select/select.spec.html');
    assert.deepEqual(await browser.evaluate(CHIPS(density, 4)), { reihen: 4, sichtbar: 1, rollt: false });
    const fuenf = await browser.evaluate(CHIPS(density, 5));
    assert.equal(fuenf.reihen, 5);
    assert.equal(fuenf.rollt, true);
    assert.ok(fuenf.sichtbar > 0.3 && fuenf.sichtbar < 0.7, `zu ${fuenf.sichtbar} sichtbar`);
  });
}
