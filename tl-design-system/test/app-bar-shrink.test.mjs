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

test('AppBar kompakt: ein Knopf am Ende ohne Bild behält sein Label', async () => {
  await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
  const m = await browser.evaluate(`(() => {
    const labels = [...document.querySelectorAll('#compact-no-icon .tl-app-bar__trailing .tl-button__label')];
    return Object.fromEntries(labels.map((l) => [l.textContent, l.getBoundingClientRect().width]));
  })()`);
  assert.ok(m.Hilfe <= 1, `Label neben dem Bild sichtbar: ${m.Hilfe} px`);
  assert.ok(m.Anmelden > 20, `Knopf ohne Bild zeigt nichts: ${m.Anmelden} px`);
  assert.ok(m.Sprache > 20, `Auslöser ohne Bild zeigt nur seinen Pfeil: ${m.Sprache} px`);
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
// Fenster, jeder Knopf am Ende steht ganz darin und trifft; bei 390 px bleibt der Titel lesbar.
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
    readable: parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--tl-size-app-bar-title-readable')) * rem,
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
      // Die Knöpfe am Ende sind auf einem Finger-Gerät size-touch-target breit; der Titel bleibt bei 390 px lesbar.
      assert.ok(breit.title >= Math.min(breit.titleText, breit.readable) - 1,
        `bei 390 px ist der Titel nicht mehr lesbar: ${breit.title} px`);
    } finally {
      await browser.emulateTouch(false);
    }
  });
}

// Ein leerer Slot der Kinder (#30940), wie ihn die Anwendungshülle immer trägt: er nimmt keinen Platz, und der Titel hält
// sein Minimum gegen niemanden. Bei 320 px kürzt er mit sichtbarer Ellipse auf den Platz, den die Leiste hat, und das Ende
// steht innerhalb des Innenabstands; über mehrere Frames ändert sich weder ein Attribut noch ein Maß.
const EMPTY_FITS = (width) => `new Promise((resolve) => {
  const stage = document.querySelector('#empty-children');
  stage.style.width = '${width}px';
  const bar = stage.querySelector('.tl-app-bar');
  bar.scrollIntoView();
  let mutations = 0;
  const observer = new MutationObserver((records) => { mutations += records.length; });
  observer.observe(bar, { attributes: true, childList: true, subtree: true });
  const measure = () => {
    const b = bar.getBoundingClientRect();
    const title = bar.querySelector('.tl-app-bar__title');
    const children = bar.querySelector('.tl-app-bar__children');
    return {
      end: b.right - parseFloat(getComputedStyle(bar).paddingRight),
      last: Math.max(...[...bar.querySelectorAll('.tl-app-bar__trailing .tl-button')].map((e) => e.getBoundingClientRect().right)),
      trailing: bar.querySelector('.tl-app-bar__trailing').getBoundingClientRect().right,
      title: title.getBoundingClientRect().width, titleText: title.scrollWidth,
      children: children.getBoundingClientRect().width,
    };
  };
  const frames = [];
  const next = () => {
    frames.push(JSON.stringify(measure()));
    if (frames.length < 6) return requestAnimationFrame(next);
    observer.disconnect();
    resolve({ ...measure(), mutations, stable: new Set(frames).size === 1 });
  };
  requestAnimationFrame(next);
})`;

test('AppBar kompakt mit leerem Slot der Kinder: der Slot nimmt keinen Platz, der Titel kürzt sichtbar, das Ende bleibt im Innenabstand', async () => {
  await browser.emulateTouch(true);
  try {
    await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
    for (const width of [320, 390]) {
      const m = await browser.evaluate(EMPTY_FITS(width));
      assert.equal(m.mutations, 0, `bei ${width} px ändert sich die Leiste ohne Anlass`);
      assert.ok(m.stable, `bei ${width} px wechseln die Maße von Frame zu Frame`);
      assert.equal(m.children, 0, `bei ${width} px nimmt der leere Slot ${m.children} px`);
      assert.ok(m.trailing <= m.end + 0.5 && m.last <= m.end + 0.5,
        `bei ${width} px endet das Ende bei ${m.last} px, der Innenabstand beginnt bei ${m.end} px`);
    }
    const schmal = await browser.evaluate(EMPTY_FITS(320));
    assert.ok(schmal.title < schmal.titleText, 'das Specimen soll einen Titel zeigen, der bei 320 px kürzt');
    // Der Titel nimmt den ganzen Rest bis zum Ende, sichtbar gekürzt statt auf nichts.
    assert.ok(schmal.title > 48, `Titel nur ${schmal.title} px breit`);
  } finally {
    await browser.emulateTouch(false);
  }
});

test('AppBar: ein Beitrag im Slot zeigt die Kinder wieder mit ihrem Minimum', async () => {
  await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
  const m = await browser.evaluate(`(() => {
    const stage = document.querySelector('#empty-children');
    stage.style.width = '640px';
    const slot = stage.querySelector('#appbar-slot');
    slot.innerHTML = '<input class="tl-input" aria-label="Suche">';
    const children = stage.querySelector('.tl-app-bar__children');
    const rem = parseFloat(getComputedStyle(document.documentElement).fontSize);
    return { slot: slot.getBoundingClientRect().width, display: getComputedStyle(children).display,
      min: parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--tl-size-app-bar-content-min')) * rem };
  })()`);
  assert.notEqual(m.display, 'none');
  assert.ok(m.slot >= m.min - 0.5, `Slot ${m.slot} px statt mindestens ${m.min} px`);
});

// Die Kachel-Breadcrumb in der Leiste eines Telefons (#30940). Oben verbirgt sie ihren einzigen Eintrag: dann nehmen
// die Kinder keinen Platz, und der Titel hat den Rest. Eine Stufe tiefer steht der Sprung zurück; der Titel ist lesbar
// (mindestens size-app-bar-title-readable) oder, von TLAppBar verborgen, ganz weg, und das Ende bleibt im Innenabstand.
const TILES = (id, width) => `(() => {
  const stage = document.getElementById('${id}');
  stage.style.width = '${width}px';
  const bar = stage.querySelector('.tl-app-bar');
  bar.scrollIntoView();
  const rem = parseFloat(getComputedStyle(document.documentElement).fontSize);
  const token = (name) => parseFloat(getComputedStyle(document.documentElement).getPropertyValue(name)) * rem;
  const box = (s) => bar.querySelector(s).getBoundingClientRect();
  const title = bar.querySelector('.tl-app-bar__title');
  const back = bar.querySelector('.tl-breadcrumb__entry:nth-last-child(2) > .tl-button');
  return {
    end: bar.getBoundingClientRect().right - parseFloat(getComputedStyle(bar).paddingRight),
    trailing: box('.tl-app-bar__trailing').right, children: box('.tl-app-bar__children').width,
    title: title.getBoundingClientRect().width, titleText: title.scrollWidth, readable: token('--tl-size-app-bar-title-readable'),
    back: back ? back.getBoundingClientRect().width : 0, touch: token('--tl-size-touch-target'),
  };
})()`;

test('AppBar kompakt mit Kachel-Breadcrumb: oben nimmt sie keinen Platz, eine Stufe tiefer ist der Titel lesbar oder weg', async () => {
  await browser.emulateTouch(true);
  try {
    await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
    for (const width of [320, 390]) {
      const top = await browser.evaluate(TILES('tiles-top', width));
      assert.equal(top.children, 0, `bei ${width} px nimmt die Breadcrumb ohne Stufe davor ${top.children} px`);
      assert.ok(top.title >= Math.min(top.readable, top.titleText) - 0.5, `bei ${width} px Titel nur ${top.title} px`);
      assert.ok(top.trailing <= top.end + 0.5, `bei ${width} px endet das Ende bei ${top.trailing} px`);

      const shown = await browser.evaluate(TILES('tiles-person', width));
      const hidden = await browser.evaluate(TILES('tiles-person-hidden', width));
      assert.ok(shown.back >= shown.touch - 0.5, `bei ${width} px Sprung zurück ${shown.back} px`);
      // Wo der Platz nicht reicht, verbirgt TLAppBar den Titel: verborgen nimmt er nichts, und das Ende bleibt drin.
      if (shown.title < Math.min(shown.readable, shown.titleText) - 0.5) {
        assert.ok(hidden.title <= 1, `bei ${width} px verborgener Titel ${hidden.title} px breit`);
        assert.ok(hidden.trailing <= hidden.end + 0.5, `bei ${width} px endet das Ende bei ${hidden.trailing} px`);
      }
      assert.ok(shown.trailing <= shown.end + 0.5 || hidden.trailing <= hidden.end + 0.5);
    }
    // Bei 320 px reicht der Platz eine Stufe tiefer nicht: das Specimen zeigt den Fall, den TLAppBar verbirgt.
    const schmal = await browser.evaluate(TILES('tiles-person', 320));
    assert.ok(schmal.title < schmal.readable, `bei 320 px hat der Titel ${schmal.title} px: das Specimen zeigt den Fall nicht`);
  } finally {
    await browser.emulateTouch(false);
  }
});

test('AppBar ohne Menüknopf: der leere Anfang nimmt keinen Platz, der Titel beginnt am Innenabstand', async () => {
  await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
  const m = await browser.evaluate(`(() => {
    const bar = document.querySelector('#no-leading .tl-app-bar');
    return { start: bar.getBoundingClientRect().left + parseFloat(getComputedStyle(bar).paddingLeft),
      title: bar.querySelector('.tl-app-bar__title').getBoundingClientRect().left,
      leading: getComputedStyle(bar.querySelector('.tl-app-bar__leading')).display };
  })()`);
  assert.equal(m.leading, 'none');
  assert.ok(Math.abs(m.title - m.start) < 0.5, `Titel ab ${m.title} px, Innenabstand endet bei ${m.start} px`);
});

test('AppBar auf einem Finger-Gerät: Menü, Hilfe, Entwicklung, Konto und Sprung zurück sind mindestens 44 px breit und hoch', async () => {
  await browser.emulateTouch(true);
  try {
    await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
    const m = await browser.evaluate(`(() => {
      const stage = document.getElementById('tiles-person');
      stage.style.width = '390px';
      const hits = (t, x, y) => { const e = document.elementFromPoint(x, y); return !!e && (e === t || t.contains(e)); };
      const extent = (t) => { t.scrollIntoView({ block: 'center', inline: 'center' }); const r = t.getBoundingClientRect(), cx = (r.left + r.right) / 2, cy = (r.top + r.bottom) / 2;
        const walk = (x, y, dx, dy) => { let d = 0; while (d < 40 && hits(t, x + dx * (d + 0.125), y + dy * (d + 0.125))) d += 0.25; return d; };
        return [r.width + walk(r.left, cy, -1, 0) + walk(r.right, cy, 1, 0), r.height + walk(cx, r.top, 0, -1) + walk(cx, r.bottom, 0, 1)]; };
      return [...stage.querySelectorAll('.tl-app-bar__leading .tl-button, .tl-app-bar__trailing .tl-button, .tl-breadcrumb__entry:nth-last-child(2) > .tl-button')]
        .map((b) => ({ name: b.getAttribute('aria-label') || b.textContent.trim(), size: extent(b) }));
    })()`);
    assert.equal(m.length, 5);
    assert.deepEqual(m.filter((b) => b.size[0] < 43.5 || b.size[1] < 43.5), []);
  } finally {
    await browser.emulateTouch(false);
  }
});
