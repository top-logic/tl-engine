// Ein Feld mit geerbtem Wert in der Tabellenzelle (#31050): mit Zurücksetzknopf so hoch wie ohne, die Werkzeuge der Eingabe
// beim Zeigen und mit Fokus, auf einem Gerät ohne Zeigen erst mit dem Fokus — der erste Tipp trifft die Eingabe.
// Gemessen im Browser an table.spec.html, Panel „Geerbte Werte in der bearbeiteten Zeile“.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { specimenServer } from '../tools/serve.mjs';
import { launch } from './lib/browser.mjs';

const KINDS = ['text', 'select', 'date', 'compact'];

let server, browser, origin;
before(async () => {
  server = specimenServer();
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  origin = `http://127.0.0.1:${server.address().port}`;
  browser = await launch();
});
after(async () => {
  // Der Server schließt auch, wenn der Browser beim Beenden scheitert; offen hielte er den Prozess am Leben.
  try {
    await browser?.close();
  } finally {
    await new Promise((resolve) => (server ? server.close(resolve) : resolve()));
  }
});

/** Lädt das Specimen, zeigt das Panel und merkt sich in window.__clicks, was ein Klick trifft. */
async function open(density) {
  await browser.goto(origin + '/src/components/table/table.spec.html');
  await browser.evaluate(`(() => {
    document.documentElement.dataset.tlDensity = '${density}';
    document.querySelector('#rs-panel').scrollIntoView({ block: 'center' });
    window.__clicks = [];
    document.addEventListener('click', (e) => window.__clicks.push(
      e.target.closest('.tl-button') ? 'button' : e.target.closest('.tl-field') ? 'field' : e.target.className), true);
  })()`);
  await browser.hover(0, 0);
}

/** Tippt und wartet, bis der Browser das Drücken (:active) auch in der Darstellung beendet hat. */
async function tap(x, y) {
  await browser.tap(x, y);
  await browser.evaluate(`(async () => { while (document.querySelector(':active')) await new Promise((r) => setTimeout(r, 20)); })()`);
}

/** Maße einer Zelle: das Feld, sein Behälter und die Breite jedes Werkzeugs. */
const measure = (cell) => browser.evaluate(`(() => {
  const c = document.querySelector('[data-test="${cell}"]');
  const px = (v) => { const e = document.createElement('i'); e.style.cssText = 'position:absolute;width:var(' + v + ')'; document.body.append(e);
    const w = e.getBoundingClientRect().width; e.remove(); return w; };
  const field = c.querySelector('.tl-field').getBoundingClientRect(), cr = c.getBoundingClientRect();
  return { soll: px('--tl-size-row') - 2 * px('--tl-space-cell-inset'), height: field.height, top: field.top, bottom: field.bottom,
    right: field.right, left: field.left, cellRight: cr.right, row: c.closest('.tl-table__row').getBoundingClientRect().height,
    focus: c.contains(document.activeElement) && document.activeElement.closest('.tl-field') !== null,
    tools: [...c.querySelectorAll('.tl-button, .tl-select__controls')].map((t) => {
      const r = t.getBoundingClientRect(); return { width: r.width, top: r.top, bottom: r.bottom }; }) };
})()`);

/** Wie viel von der Beschriftung der Auswahl in der 120 px breiten Zelle zu sehen ist, und wie breit sie wäre. */
const label = () => browser.evaluate(`(() => {
  const t = document.querySelector('[data-test="rs-own-select"] .tl-field-value__text');
  const range = document.createRange(); range.selectNodeContents(t);
  const values = t.closest('.tl-select__values').getBoundingClientRect(), text = range.getBoundingClientRect();
  return { cell: t.closest('.tl-table__cell').getBoundingClientRect().width, shown: Math.min(values.right, text.right) - text.left, full: text.width };
})()`);

for (const density of ['normal', 'compact']) {
  test(`Geerbter Wert [${density}]: die schmale Auswahl behält beim Zeigen den größeren Teil ihrer Beschriftung`, async () => {
    await open(density);
    const m = await measure('rs-own-select');
    await browser.hover((m.left + m.right) / 2, (m.top + m.bottom) / 2);
    const l = await label();
    assert.equal(l.cell, 120);
    assert.ok(l.shown >= l.full / 2, `${l.shown} von ${l.full} px`);
  });

  test(`Geerbter Wert [${density}]: das Feld ist mit Zurücksetzknopf so hoch und breit wie ohne`, async () => {
    await open(density);
    for (const kind of KINDS) {
      const inherited = await measure(`rs-inherited-${kind}`), own = await measure(`rs-own-${kind}`);
      for (const [name, m] of Object.entries({ inherited, own }))
        assert.ok(Math.abs(m.height - m.soll) <= 0.5, `${name}/${kind}: Feld ${m.height} px statt ${m.soll}`);
      assert.equal(own.row, inherited.row, `${kind}: Zeilenhöhe`);
      assert.ok(Math.abs(own.right - inherited.right) <= 0.5, `${kind}: in Ruhe endet das Feld bei ${own.right} px statt ${inherited.right}`);
    }
  });

  test(`Geerbter Wert [${density}]: beim Zeigen stehen die Werkzeuge in der Zelle, das Feld behält Höhe und Anfang`, async () => {
    for (const kind of KINDS) {
      await open(density);
      const rest = await measure(`rs-own-${kind}`);
      assert.deepEqual(rest.tools.map((t) => t.width), rest.tools.map(() => 0), `${kind}: in Ruhe ohne Werkzeug`);
      await browser.hover((rest.left + rest.right) / 2, (rest.top + rest.bottom) / 2);
      const m = await measure(`rs-own-${kind}`);
      assert.ok(m.tools.every((t) => t.width > 0), `${kind}: beim Zeigen sichtbar`);
      assert.ok(Math.abs(m.height - m.soll) <= 0.5, `${kind}: Feld ${m.height} px statt ${m.soll}`);
      assert.equal(m.left, rest.left, `${kind}: Anfang des Felds`);
      for (const t of m.tools) assert.ok(t.top >= m.top && t.bottom <= m.bottom, `${kind}: Werkzeug nicht höher als das Feld`);
    }
  });

  test(`Geerbter Wert [${density}]: ohne Zeigen trifft der erste Tipp am Ende des Felds die Eingabe`, async () => {
    await browser.emulateTouch(true);
    try {
      for (const row of ['rs-inherited', 'rs-own'])
        for (const kind of KINDS)
          for (const fromEnd of [6, 20]) {
            await open(density);
            const cell = `${row}-${kind}`, rest = await measure(cell);
            // Die Werkzeuge des kompakten Felds stehen ohne Zeigen immer: es nimmt keinen Fokus, der sie brächte.
            assert.ok(rest.tools.every((t) => (t.width > 0) === (kind === 'compact')), `${cell}: Werkzeuge in Ruhe`);
            await tap(rest.right - fromEnd, (rest.top + rest.bottom) / 2);
            assert.deepEqual(await browser.evaluate('window.__clicks'), [kind === 'compact' ? 'button' : 'field'], `${cell}: Tipp ${fromEnd} px vor dem Ende`);
            const m = await measure(cell);
            // Das kompakte Feld selbst nimmt keinen Fokus.
            if (kind !== 'compact') {
              assert.ok(m.focus, `${cell}: die Eingabe hat den Fokus`);
              assert.ok(m.tools.every((t) => t.width > 0), `${cell}: der Fokus bringt die Werkzeuge`);
            }
          }
      // Ein zweiter Tipp trifft das Werkzeug, das der Fokus gebracht hat.
      for (const kind of ['text', 'select', 'date']) {
        await open(density);
        const cell = `rs-own-${kind}`, rest = await measure(cell);
        await tap(rest.left + 10, (rest.top + rest.bottom) / 2);
        await tap(rest.cellRight - 16, (rest.top + rest.bottom) / 2);
        assert.deepEqual(await browser.evaluate('window.__clicks'), ['field', 'button'], `${cell}: der Zurücksetzknopf`);
      }
    } finally {
      await browser.emulateTouch(false);
    }
  });
}
