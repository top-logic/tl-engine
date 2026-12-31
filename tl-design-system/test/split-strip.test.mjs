// Ein senkrechter Split, dessen Panels alle minimiert sind, ist in der Fläche des waagrechten Splits um ihn
// eingeklappt: eine schmale Leiste, in der die Panels untereinander stehen, jedes mit gedrehtem Titel und nur dem
// Knopf zum Wiederherstellen. Gemessen im Browser an split.spec.html.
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
  await browser.goto(origin + '/src/components/split/split.spec.html');
});
after(async () => {
  try {
    await browser?.close();
  } finally {
    await new Promise((resolve) => (server ? server.close(resolve) : resolve()));
  }
});

const MESSEN = `(() => {
  const strip = document.querySelector('#s4-strip');
  const rect = (e) => { const r = e.getBoundingClientRect(); return { left: r.left, top: r.top, width: r.width, height: r.height }; };
  const parts = [...strip.querySelectorAll('.tl-split__pane')].map((pane) => {
    const title = pane.querySelector('.tl-titlebar__title');
    const visible = (e) => !!e && getComputedStyle(e).display !== 'none' && e.getBoundingClientRect().width > 0;
    return {
      rect: rect(pane),
      title: rect(title),
      writingMode: getComputedStyle(title).writingMode,
      actions: visible(pane.querySelector('.tl-titlebar__actions')),
      trailing: visible(pane.querySelector('.tl-titlebar__trailing')),
      restore: visible(pane.querySelector('.tl-titlebar__buttons [aria-label="Wiederherstellen"]')),
    };
  });
  // Die Höhe eines Kopfs (size-bar), am offenen Panel daneben.
  const bar = document.querySelector('#s4 > .tl-split__pane:last-child .tl-titlebar').getBoundingClientRect().height;
  return { strip: rect(strip), split: rect(document.querySelector('#s4')), parts, bar };
})()`;

test('die Leiste ist schmal, ihre Teile stehen untereinander und teilen sich die Höhe', async () => {
  const m = await browser.evaluate(MESSEN);
  assert.ok(m.strip.width <= m.bar * 1.5, `Leiste ${m.strip.width} px breit`);
  assert.equal(m.parts.length, 2);
  const [a, b] = m.parts;
  assert.ok(Math.abs(a.rect.left - b.rect.left) < 0.5, 'Teile nebeneinander statt untereinander');
  assert.ok(b.rect.top >= a.rect.top + a.rect.height - 0.5, 'zweiter Teil nicht unter dem ersten');
  assert.ok(Math.abs(a.rect.height - b.rect.height) < 2, `Höhen ${a.rect.height} und ${b.rect.height} px`);
  assert.ok(a.rect.height + b.rect.height >= m.split.height - 2, 'die Teile füllen die Leiste nicht');
});

test('jeder Teil zeigt den gedrehten Titel und den Knopf zum Wiederherstellen, keine Werkzeuge', async () => {
  const m = await browser.evaluate(MESSEN);
  for (const part of m.parts) {
    assert.equal(part.writingMode, 'vertical-rl');
    assert.ok(part.title.height > part.title.width, 'Titel nicht gedreht');
    assert.ok(part.restore, 'kein Knopf zum Wiederherstellen');
    assert.equal(part.actions, false, 'Werkzeuge in der Leiste');
    assert.equal(part.trailing, false, 'freier Inhalt in der Leiste');
  }
});

/** Fläche und Kopf jeder eingeklappten Fläche des Splits mit der gegebenen ID. */
const KOEPFE = (id) => `[...document.querySelectorAll('#${id} > .tl-split__pane:not(:last-child)')].map((pane) => {
  const p = pane.getBoundingClientRect(), h = pane.querySelector('.tl-titlebar').getBoundingClientRect();
  return { titel: pane.querySelector('.tl-titlebar__title').textContent,
    links: h.left - p.left, oben: h.top - p.top, breite: pane.clientWidth - h.width, hoehe: pane.clientHeight - h.height };
})`;

// #31085: der Klick, der ein minimiertes Panel öffnet, liegt auf dem Kopf — er muss die ganze Fläche decken.
for (const [id, name] of [['s6', 'Leiste'], ['s7', 'Zeile']])
  test(`der Kopf eines minimierten Panels füllt die ${name}, auch hinter Stack, Inset, Formular und Anker`, async () => {
    const koepfe = await browser.evaluate(KOEPFE(id));
    assert.equal(koepfe.length, 4);
    for (const { titel, ...abstand } of koepfe)
      for (const [seite, wert] of Object.entries(abstand)) assert.ok(Math.abs(wert) < 1, `${titel}: ${seite} ${wert} px`);
  });
