// Die Leiste des Kalenders richtet sich nach der Breite des Kalenders, nicht nach der des Fensters (#30940, #31022): der
// Titel und alle Ansichten zeigen in jeder Breite ihren ganzen Text, ohne zu rollen; die Beschriftung der Ganztagszeile bleibt in der Spalte der Uhrzeiten.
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
  await browser.emulateTouch(true);
});
after(async () => {
  try {
    await browser?.close();
  } finally {
    await new Promise((resolve) => (server ? server.close(resolve) : resolve()));
  }
});

/** Die Leiste eines Kalenders der gegebenen Breite, in einem Fenster ohne Darstellungsklasse. */
function measure(width) {
  return browser.evaluate(`(() => {
    const calendar = document.querySelector('.tl-calendar');
    calendar.style.width = '${width}px';
    const bar = calendar.querySelector('.tl-calendar__toolbar');
    const choice = bar.querySelector('.tl-segmented');
    const title = bar.querySelector('.tl-calendar__title');
    title.textContent = '21. Dez. – 27. Dez. 2026';
    const add = bar.querySelector('.tl-segmented ~ .tl-toolbar__group');
    const box = (e) => { const r = e.getBoundingClientRect(); return { left: r.left, right: r.right, top: r.top, bottom: r.bottom }; };
    const cut = (e) => e.scrollWidth > e.clientWidth + 0.5;
    const labels = [...choice.querySelectorAll('.tl-segmented__label')];
    return {
      scrolls: cut(choice), cut: labels.filter(cut).length, count: labels.length, titleCut: cut(title),
      bar: box(bar), buttons: box(bar.querySelector('.tl-toolbar__group')), title: box(title), choice: box(choice), add: box(add),
    };
  })()`);
}

/** Ob die eine Box über der anderen endet. */
const above = (a, b) => a.bottom <= b.top + 0.5;

for (const width of [240, 320, 390, 500, 732, 960]) {
  test(`Kalender, ${width} px breit: der Titel und jede Ansicht zeigen ihren ganzen Text, nichts überdeckt sich`, async () => {
    await browser.goto(origin + '/src/components/calendar/calendar.spec.html');
    const m = await measure(width);
    assert.ok(m.count > 1, `nur ${m.count} Ansichten`);
    assert.equal(m.scrolls, false, 'die Wahl der Ansicht rollt');
    assert.equal(m.cut, 0, `${m.cut} Ansichten gekürzt`);
    assert.equal(m.titleCut, false, 'der Zeitraum im Titel ist gekürzt');
    const parts = [m.buttons, m.title, m.choice, m.add];
    parts.forEach((a, i) => {
      assert.ok(a.left >= m.bar.left - 0.5 && a.right <= m.bar.right + 0.5, `Teil ${i} außerhalb der Leiste`);
      parts.slice(i + 1).forEach((b, j) => {
        const apart = above(a, b) || above(b, a) || a.right <= b.left + 0.5 || b.right <= a.left + 0.5;
        assert.ok(apart, `Teil ${i} und ${i + 1 + j} überdecken sich`);
      });
    });
    if (width <= 390) {
      assert.ok(above(m.buttons, m.title) && above(m.title, m.choice), 'Knöpfe, Titel und Wahl stehen nicht untereinander');
      assert.ok(above(m.add, m.title), 'das Anlegen steht nicht in der ersten Zeile');
    }
    if (width === 960) assert.ok(!above(m.buttons, m.choice), 'die Leiste bricht um, obwohl alles in eine Zeile passt');
  });
}

test('Kalender: die Beschriftung der Ganztagszeile hält Abstand zum Rand, läuft nicht über ihre Spalte und bricht nur an der Trennstelle um', async () => {
  await browser.goto(origin + '/src/components/calendar/calendar.spec.html');
  const m = await browser.evaluate(`(() => {
    const label = document.querySelector('.tl-calendar__all-day-label');
    // Die deutsche Übersetzung trägt einen weichen Trennstrich: die Trennstelle, an der das Wort umbrechen darf.
    label.textContent = 'Ganz\u00ADtägig';
    // Rechtsbündig läuft ein zu langer Text nach links über, das zählt scrollWidth nicht: gemessen wird der Text selbst.
    const range = document.createRange();
    range.selectNodeContents(label);
    const text = range.getBoundingClientRect();
    // Der Text hält Abstand zum Rand der Spalte, die am Rand des Kalenders steht: er bleibt in ihrem Inhaltsbereich.
    const box = label.getBoundingClientRect();
    const style = getComputedStyle(label);
    const left = box.left + parseFloat(style.paddingLeft);
    const right = box.right - parseFloat(style.paddingRight);
    // Umbrechen darf das Wort nur an der Trennstelle: die erste Zeile endet mit „Ganz“.
    const lines = [...range.getClientRects()].map((r) => Math.round(r.top));
    const tops = [...new Set(lines)];
    let firstLine = '';
    if (tops.length > 1) {
      const text = label.firstChild;
      for (let i = 0; i < text.length; i++) {
        const r = document.createRange();
        r.setStart(text, i);
        r.setEnd(text, i + 1);
        // Ein Zeichen am Umbruch hat auch ein Rechteck am Ende der Zeile davor: es zählt sein letztes.
        const rect = [...r.getClientRects()].pop();
        if (rect && Math.round(rect.top) === tops[0]) firstLine += text.data[i];
      }
    }
    return { overflow: text.left < left - 0.5 || text.right > right + 0.5, inset: parseFloat(style.paddingLeft),
      lines: tops.length, firstLine: firstLine.replace('\u00AD', ''), wrap: style.overflowWrap };
  })()`);
  assert.ok(m.inset > 0, 'die Beschriftung hat links keinen Abstand zum Rand');
  assert.equal(m.overflow, false, '„Ganztägig“ läuft über den Rand der Spalte');
  assert.equal(m.wrap, 'normal', `overflow-wrap: ${m.wrap} bräche ein Wort ohne Trennstelle mitten in der Silbe`);
  assert.ok(m.lines <= 2, `${m.lines} Zeilen`);
  if (m.lines === 2) assert.equal(m.firstLine, 'Ganz', `Umbruch mitten in der Silbe: „${m.firstLine}“`);
});
