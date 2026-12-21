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

// Ein Feld in den Kindern (#30940): freier Platz geht erst an den Titel. Wird die Leiste schmaler, gibt erst das Feld
// nach, bis auf size-app-bar-content-min, dann der Titel bis auf size-app-bar-title-min, dann das Feld unter sein Minimum. Darunter läuft sein Inhalt über die Hülle - das Zeichen, an dem TLAppBar die Kinder ganz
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
    fieldNatural: children.firstElementChild.scrollWidth,
    clipped: children.scrollWidth > children.clientWidth + 0.5,
  };
})()`;

test('AppBar mit Feld: freier Platz geht an den Titel, dann gibt das Feld bis auf sein Minimum nach, dann der Titel', async () => {
  await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
  const breit = await browser.evaluate(JUMP(560));
  assert.ok(Math.abs(breit.title - breit.titleText) < 1, `Titel ${breit.title} px statt ganz (${breit.titleText} px), obwohl das Feld über seinem Minimum steht`);
  assert.ok(breit.field > breit.fieldMin + 1, `Feld ${breit.field} px schon am Minimum ${breit.fieldMin} px`);
  assert.equal(breit.clipped, false);
  const mittel = await browser.evaluate(JUMP(430));
  assert.ok(Math.abs(mittel.field - mittel.fieldMin) < 1, `Feld ${mittel.field} px statt ${mittel.fieldMin} px`);
  assert.ok(mittel.title < mittel.titleText - 1 && mittel.title > mittel.titleMin + 1, `Titel ${mittel.title} px`);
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

// Eine Breadcrumb in der Leiste eines Telefons (#30940): sie zeigt nur den Sprung zurück zur Stufe davor, mit Pfeil
// zurück darin; er bleibt sichtbar, wird nicht verborgen und ist mindestens size-touch-target groß zu treffen - mit kurzem
// und mit langem Namen, neben kurzem und langem Titel, auch bei 320 px.
const BREADCRUMB = (label, title, width) => `(() => {
  const stage = document.querySelector('#breadcrumb');
  stage.style.width = '${width}px';
  const bar = stage.querySelector('.tl-app-bar');
  bar.querySelector('.tl-app-bar__title').textContent = ${JSON.stringify(title)};
  bar.scrollIntoView();
  const children = bar.querySelector('.tl-app-bar__children');
  const shown = [...bar.querySelectorAll('.tl-breadcrumb__entry')].filter((e) => e.getClientRects().length > 0);
  const link = shown[0].querySelector('.tl-button');
  link.querySelector('.tl-button__label').textContent = ${JSON.stringify(label)};
  const back = link.querySelector('.tl-breadcrumb__back');
  const sep = shown[0].querySelector('.tl-breadcrumb__separator');
  const rem = parseFloat(getComputedStyle(document.documentElement).fontSize);
  const touch = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--tl-size-touch-target')) * rem;
  const r = link.getBoundingClientRect();
  let minX = Infinity, maxX = -Infinity, minY = Infinity, maxY = -Infinity;
  for (let x = Math.floor(r.left) - 30; x < r.right + 30; x++) {
    for (let y = Math.floor(r.top) - 30; y < r.bottom + 30; y++) {
      const e = document.elementFromPoint(x + 0.5, y + 0.5);
      if (e && link.contains(e)) { minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y); }
    }
  }
  return {
    shown: shown.length, back: !!back && back.getClientRects().length > 0, sep: !!sep && sep.getClientRects().length > 0,
    current: bar.querySelector('.tl-breadcrumb__current').getClientRects().length,
    clipped: children.scrollWidth > children.clientWidth + 0.5, touch,
    hitWidth: maxX - minX + 1, hitHeight: maxY - minY + 1,
  };
})()`;

for (const [label, title, width] of [['P1', 'Projekte', 390], ['P1', 'Objektliste der offenen Aufträge', 390],
  ['Erneuerung des Kundenportals', 'Objektliste der offenen Aufträge', 390],
  ['Erneuerung des Kundenportals', 'Objektliste der offenen Aufträge', 320]]) {
  test(`AppBar kompakt bei ${width} px mit Breadcrumb „${label}“ neben „${title}“: nur der Sprung zurück, nie verborgen, groß genug`, async () => {
    await browser.emulateTouch(true);
    try {
      await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
      const m = await browser.evaluate(BREADCRUMB(label, title, width));
      assert.equal(m.shown, 1, `${m.shown} Stufen sichtbar statt nur der davor`);
      assert.equal(m.back, true, 'kein Pfeil zurück');
      assert.equal(m.sep, false, 'Trenner sichtbar');
      assert.equal(m.current, 0, 'die aktuelle Seite ist sichtbar');
      assert.equal(m.clipped, false, 'die Kinder laufen über, TLAppBar verbärge sie');
      assert.ok(m.hitWidth >= m.touch - 1 && m.hitHeight >= m.touch - 1,
        `Trefffläche ${m.hitWidth} x ${m.hitHeight} px statt mindestens ${m.touch} px`);
    } finally {
      await browser.emulateTouch(false);
    }
  });
}

// Der Platz des Sprungs zurück kommt aus dem Anteil des Titels (#30940): bei 320 px bleibt die Leiste so breit wie das
// Fenster, jeder Knopf am Ende steht ganz darin und trifft; bei 390 px hält der Titel weiter sein Minimum.
const BAR_FITS = (width, title) => `(() => {
  const stage = document.querySelector('#breadcrumb');
  stage.style.width = '${width}px';
  const bar = stage.querySelector('.tl-app-bar');
  bar.querySelector('.tl-app-bar__title').textContent = ${JSON.stringify(title)};
  bar.querySelector('.tl-breadcrumb__entry:nth-child(2) .tl-button__label').textContent = 'P1';
  bar.scrollIntoView();
  const b = bar.getBoundingClientRect();
  const trailing = [...bar.querySelectorAll('.tl-app-bar__trailing .tl-button')].map((button) => {
    const r = button.getBoundingClientRect();
    const hit = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
    return { inside: r.left >= b.left - 0.5 && r.right <= b.right + 0.5, hit: !!hit && button.contains(hit) };
  });
  const children = bar.querySelector('.tl-app-bar__children');
  const rem = parseFloat(getComputedStyle(document.documentElement).fontSize);
  const titleMin = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--tl-size-app-bar-title-min')) * rem;
  const titleEl = bar.querySelector('.tl-app-bar__title');
  return {
    overflow: bar.scrollWidth > bar.clientWidth + 0.5 || b.width > ${width} + 0.5, trailing,
    clipped: children.scrollWidth > children.clientWidth + 0.5,
    title: titleEl.clientWidth, titleText: titleEl.scrollWidth, titleMin,
  };
})()`;

for (const title of ['Projekte', 'Objektliste der offenen Aufträge']) {
  test(`AppBar kompakt mit Sprung zurück und „${title}“: bei 320 px passt die Leiste, das Ende ist ganz zu treffen`, async () => {
    await browser.emulateTouch(true);
    try {
      await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
      const m = await browser.evaluate(BAR_FITS(320, title));
      assert.equal(m.overflow, false, 'die Leiste ist breiter als das Fenster');
      assert.ok(m.trailing.length > 0);
      assert.deepEqual(m.trailing.filter((t) => !t.inside || !t.hit), [], 'ein Knopf am Ende steht nicht ganz in der Leiste');
      assert.equal(m.clipped, false, 'der Sprung zurück ist verborgen');
      const breit = await browser.evaluate(BAR_FITS(390, title));
      assert.equal(breit.overflow, false);
      assert.ok(breit.title >= Math.min(breit.titleText, breit.titleMin) - 1,
        `bei 390 px gibt der Titel unter sein Minimum nach: ${breit.title} px`);
    } finally {
      await browser.emulateTouch(false);
    }
  });
}
