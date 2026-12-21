// Wer in der AppBar nachgibt (Spec 2026-10-16 Welle 4b §5): erst die überlaufende Toolbar bis zu ihrem Überlaufknopf,
// dann der Titel. Gemessen im Browser an app-bar.spec.html, Abschnitt #shrink, bei zwei Breiten.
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
  // Der Server schließt auch, wenn der Browser beim Beenden scheitert; offen hielte er den Prozess am Leben.
  try {
    await browser?.close();
  } finally {
    await new Promise((resolve) => (server ? server.close(resolve) : resolve()));
  }
});

const MESSE = (px) => `(() => {
  const stage = document.querySelector('#shrink');
  stage.style.width = '${px}px';
  const bar = stage.querySelector('.tl-app-bar');
  const title = bar.querySelector('.tl-app-bar__title');
  const actions = bar.querySelector('.tl-app-bar__actions');
  const control = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--tl-size-control')) * 16;
  return { titelGekuerzt: title.scrollWidth > title.clientWidth + 0.5, aktionen: actions.getBoundingClientRect().width, control };
})()`;

test('AppBar: bei 640 px ist der Titel ganz und die Toolbar breiter als ihr Knopf; bei 300 px hält die Toolbar am Knopf, der Titel kürzt', async () => {
  await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
  const breit = await browser.evaluate(MESSE(640));
  assert.equal(breit.titelGekuerzt, false, 'Titel gekürzt, obwohl die Toolbar noch Platz hergeben kann');
  assert.ok(breit.aktionen > breit.control + 1, `Aktionen ${breit.aktionen} px, Knopf ${breit.control} px`);
  const schmal = await browser.evaluate(MESSE(300));
  assert.ok(Math.abs(schmal.aktionen - schmal.control) < 1, `Aktionen ${schmal.aktionen} px statt ${schmal.control} px`);
  assert.equal(schmal.titelGekuerzt, true, 'bei 300 px muss der Titel kürzen');
});

// Kompakt (ein Telefon, #30940): das Ende zeigt nur Bilder; ein kurzer Titel bleibt ganz, die Kinder schneiden ab, was
// nicht hineinpasst - nichts liegt über einem Nachbarn.
test('AppBar kompakt: Ende ohne Labels, kurzer Titel ganz, Kinder abgeschnitten statt über dem Ende', async () => {
  await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
  const m = await browser.evaluate(`(() => {
    const bar = document.querySelector('#compact .tl-app-bar');
    const box = (e) => e.getBoundingClientRect();
    const title = bar.querySelector('.tl-app-bar__title');
    const children = bar.querySelector('.tl-app-bar__children');
    const trailing = bar.querySelector('.tl-app-bar__trailing');
    const labels = [...trailing.querySelectorAll('.tl-button__label')].map((l) => box(l).width);
    // Der rechteste Punkt, den ein Kind sichtbar zeichnet: die Hülle schneidet an ihrer Kante.
    const clip = getComputedStyle(children).overflowX;
    const overflowing = children.scrollWidth > children.clientWidth + 0.5;
    return {
      titleCut: title.scrollWidth > title.clientWidth + 0.5,
      childrenRight: box(children).right, trailingLeft: box(trailing).left,
      clip, overflowing, barRight: box(bar).right, trailingRight: box(trailing).right, labels,
    };
  })()`);
  assert.ok(m.labels.every((w) => w <= 1), `Labels am Ende sichtbar: ${m.labels}`);
  assert.equal(m.titleCut, false, 'Titel gekürzt, obwohl die Kinder noch nachgeben können');
  assert.equal(m.overflowing, true, 'das Specimen soll Kinder zeigen, die nicht hineinpassen');
  assert.equal(m.clip, 'clip', 'Kinder schneiden nicht ab');
  assert.ok(m.childrenRight <= m.trailingLeft + 0.5, `Kinder bis ${m.childrenRight}, Ende ab ${m.trailingLeft}`);
  assert.ok(m.trailingRight <= m.barRight + 0.5, `Ende läuft über die Leiste: ${m.trailingRight} > ${m.barRight}`);
});

// Ein Feld in den Kindern (#30940): erst gibt der Titel nach, bis auf size-app-bar-title-min; dann das Feld, bis auf
// size-app-bar-content-min. Darunter läuft sein Inhalt über die Hülle - das Zeichen, an dem TLAppBar die Kinder ganz
// verbirgt (data-tl-state="clipped"): unsichtbar, und kein Punkt der Leiste trifft das Feld.
const JUMP = (px) => `(() => {
  const stage = document.querySelector('#jump');
  stage.style.width = '${px}px';
  const bar = stage.querySelector('.tl-app-bar');
  const title = bar.querySelector('.tl-app-bar__title');
  const children = bar.querySelector('.tl-app-bar__children');
  const rem = parseFloat(getComputedStyle(document.documentElement).fontSize);
  const token = (name) => parseFloat(getComputedStyle(document.documentElement).getPropertyValue(name)) * rem;
  return {
    title: title.clientWidth, titleText: title.scrollWidth, titleMin: token('--tl-size-app-bar-title-min'),
    field: children.firstElementChild.getBoundingClientRect().width, fieldMin: token('--tl-size-app-bar-content-min'),
    clipped: children.scrollWidth > children.clientWidth + 0.5,
  };
})()`;

test('AppBar mit Feld: der Titel gibt bis auf sein Minimum nach, dann das Feld bis auf seins, darunter läuft es über', async () => {
  await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
  const breit = await browser.evaluate(JUMP(560));
  assert.ok(breit.title < breit.titleText - 1, `Titel ganz (${breit.title} px), obwohl er vor dem Feld nachgibt`);
  assert.ok(breit.title > breit.titleMin + 1, `Titel ${breit.title} px schon am Minimum ${breit.titleMin} px`);
  assert.equal(breit.clipped, false);
  const mittel = await browser.evaluate(JUMP(430));
  assert.ok(Math.abs(mittel.title - mittel.titleMin) < 1, `Titel ${mittel.title} px statt ${mittel.titleMin} px`);
  assert.ok(mittel.field >= mittel.fieldMin - 0.5, `Feld ${mittel.field} px unter ${mittel.fieldMin} px`);
  assert.equal(mittel.clipped, false, 'das Feld hat noch sein Minimum, die Kinder laufen nicht über');
  const schmal = await browser.evaluate(JUMP(320));
  assert.ok(Math.abs(schmal.title - schmal.titleMin) < 1, `Titel ${schmal.title} px statt ${schmal.titleMin} px`);
  assert.ok(Math.abs(schmal.field - schmal.fieldMin) < 1, `Feld ${schmal.field} px statt ${schmal.fieldMin} px: es schrumpft unter sein Minimum`);
  assert.equal(schmal.clipped, true, 'ohne Platz für das Minimum muss der Inhalt über die Hülle laufen');
});

test('AppBar: verborgene Kinder sind unsichtbar und von keinem Punkt der Leiste zu treffen', async () => {
  await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
  const m = await browser.evaluate(`(() => {
    const bar = document.querySelector('#jump-clipped .tl-app-bar');
    const children = bar.querySelector('.tl-app-bar__children');
    const field = children.querySelector('input');
    const r = bar.getBoundingClientRect();
    let hits = 0;
    for (let x = r.left + 1; x < r.right; x += 2) {
      const e = document.elementFromPoint(x, (r.top + r.bottom) / 2);
      if (e && children.contains(e)) hits++;
    }
    return { visibility: getComputedStyle(field).visibility, hits };
  })()`);
  assert.equal(m.visibility, 'hidden');
  assert.equal(m.hits, 0, 'ein Punkt der Leiste trifft die verborgenen Kinder');
});
