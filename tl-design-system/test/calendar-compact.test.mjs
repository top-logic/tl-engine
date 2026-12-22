// Der Kalender auf einem Telefon (#30940): die Wahl der Ansicht steht in einer Zeile für sich und zeigt alle Ansichten,
// ohne zu rollen; die Beschriftung der Ganztagszeile bleibt in der Spalte der Uhrzeiten.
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

test('Kalender kompakt bei 390 px: der ganze Zeitraum und alle Ansichten in Zeilen für sich, ohne Kürzen und Rollen', async () => {
  await browser.goto(origin + '/src/components/calendar/calendar.spec.html');
  const m = await browser.evaluate(`(() => {
    document.documentElement.dataset.tlDisplay = 'compact';
    const calendar = document.querySelector('.tl-calendar');
    calendar.style.width = '390px';
    const bar = calendar.querySelector('.tl-calendar__toolbar > .tl-segmented');
    const title = calendar.querySelector('.tl-calendar__title');
    title.textContent = '21. Dez. – 27. Dez. 2026';
    const segments = [...bar.querySelectorAll('.tl-segmented__segment')];
    const b = bar.getBoundingClientRect();
    return {
      scrolls: bar.scrollWidth > bar.clientWidth + 0.5,
      hidden: segments.filter((s) => { const r = s.getBoundingClientRect(); return r.left < b.left - 0.5 || r.right > b.right + 0.5; }).length,
      below: b.top >= title.getBoundingClientRect().bottom - 0.5,
      titleCut: title.scrollWidth > title.clientWidth + 0.5,
      titleRow: title.getBoundingClientRect().top >= calendar.querySelector('.tl-calendar__toolbar > .tl-toolbar__group').getBoundingClientRect().bottom - 0.5,
      count: segments.length,
    };
  })()`);
  assert.ok(m.count > 1, `nur ${m.count} Segmente`);
  assert.equal(m.scrolls, false, 'die Wahl der Ansicht rollt');
  assert.equal(m.hidden, 0, `${m.hidden} Ansichten außerhalb der Leiste`);
  assert.equal(m.below, true, 'die Wahl der Ansicht steht nicht in einer Zeile unter dem Titel');
  assert.equal(m.titleRow, true, 'der Titel steht nicht in einer Zeile unter den Knöpfen');
  assert.equal(m.titleCut, false, 'der Zeitraum im Titel ist gekürzt');
});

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
