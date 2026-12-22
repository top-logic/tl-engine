// Treffflächen für Finger überlappen ihre Nachbarn nicht (Ticket #30630, Review !2588): wo die unsichtbare Fläche eines
// kleinen Ziels über ein anderes Bedienelement reicht, gewinnt die Fläche des späteren im DOM, und ein Tipp auf das eine
// löst das andere aus — im Chip eines Auswahlfelds entfernte ein Tipp auf den Text den Wert. Gemessen wird, was ein
// Finger trifft: document.elementFromPoint() mit eingeschalteten Touch-Regeln (emulateTouch: hover none, pointer
// coarse), auf jeder Specimen-Seite in beiden Dichten, dazu die Paare aus dem Review einzeln und von rechts nach links.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync } from 'node:fs';
import { specimenServer } from '../tools/serve.mjs';
import { launch } from './lib/browser.mjs';

const COMPONENTS = new URL('../src/components/', import.meta.url);
const PAGES = readdirSync(COMPONENTS, { withFileTypes: true })
  .filter((d) => d.isDirectory())
  .flatMap((d) => readdirSync(new URL(`${d.name}/`, COMPONENTS)).filter((f) => f.endsWith('.spec.html'))
    .map((f) => `/src/components/${d.name}/${f}`));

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

/** Lädt eine Specimen-Seite mit Dichte und Schreibrichtung und legt die Messhilfen in window.__touch ab. */
async function open(page, { density = 'normal', dir = 'ltr' } = {}) {
  await browser.goto(origin + page);
  await browser.evaluate(`(() => {
    document.documentElement.dataset.tlDensity = ${JSON.stringify(density)};
    document.documentElement.dir = ${JSON.stringify(dir)};
    for (const a of document.getAnimations()) if (a instanceof CSSTransition) a.finish();
    const name = (e) => e.tagName.toLowerCase() + [...e.classList].filter((c) => c.startsWith('tl-')).map((c) => '.' + c).join('')
      + (e.getAttribute('aria-label') ? '[' + e.getAttribute('aria-label') + ']' : '');
    const hits = (t, x, y) => { const e = document.elementFromPoint(x, y); return !!e && (e === t || t.contains(e)); };
    // Die Punkte in der Box von b (bis 30 px um t), die t treffen, ohne t selbst und ohne einen Rand von 1 px um t und
    // in b: die Trefferprüfung rastet gebrochene Kanten auf ganze Pixel ein. Schwebt t auf einer eigenen Fläche
    // (tl-overlay__action) über b, gilt deren Box: was sie verdeckt, ist von b nicht zu sehen und gehört zu t.
    // Der sichtbare Teil der Box von b: ein Rollbereich (overflow) schneidet ab, was aus ihm herausragt - ein Eintrag,
    // der aus der Liste eines gedeckelten Popovers ragt, ist dort nicht zu treffen und kein Nachbar.
    const visible = (b) => {
      const q = b.getBoundingClientRect();
      const r = { left: q.left, top: q.top, right: q.right, bottom: q.bottom };
      for (let a = b.parentElement; a; a = a.parentElement) {
        if (getComputedStyle(a).overflow === 'visible') continue;
        const c = a.getBoundingClientRect();
        r.left = Math.max(r.left, c.left); r.top = Math.max(r.top, c.top);
        r.right = Math.min(r.right, c.right); r.bottom = Math.min(r.bottom, c.bottom);
      }
      return r;
    };
    const over = (t, b) => {
      const tr = (t.closest('.tl-overlay__action') ?? t).getBoundingClientRect(), r = visible(b);
      let n = 0;
      for (let x = Math.max(r.left + 1, tr.left - 30) + 0.5; x < Math.min(r.right - 1, tr.right + 30); x++)
        for (let y = Math.max(r.top + 1, tr.top - 30) + 0.5; y < Math.min(r.bottom - 1, tr.bottom + 30); y++) {
          if (x < 0 || y < 0 || x >= innerWidth || y >= innerHeight) continue;
          if (x > tr.left - 1 && x < tr.right + 1 && y > tr.top - 1 && y < tr.bottom + 1) continue;
          if (hits(t, x, y)) n++;
        }
      return n;
    };
    // Wie weit die Fläche von t je Seite über seine Box reicht, gemessen auf der Mittellinie.
    const reach = (t) => {
      const r = t.getBoundingClientRect(), cx = (r.left + r.right) / 2, cy = (r.top + r.bottom) / 2;
      const walk = (x, y, dx, dy) => { let d = 0; while (d < 40 && hits(t, x + dx * (d + 0.5), y + dy * (d + 0.5))) d++; return d; };
      return { left: walk(r.left, cy, -1, 0), right: walk(r.right, cy, 1, 0), top: walk(cx, r.top, 0, -1), bottom: walk(cx, r.bottom, 0, 1) };
    };
    // Breite und Höhe der Fläche, die t trifft, auf den Mittellinien in Schritten von 0,25 px: genau genug, um 42 von 44
    // zu unterscheiden (die Trefferprüfung rastet Kanten um bis zu 0,5 px ein).
    const extent = (t) => {
      t.scrollIntoView({ block: 'center', inline: 'center' });
      const r = t.getBoundingClientRect(), cx = (r.left + r.right) / 2, cy = (r.top + r.bottom) / 2;
      const walk = (x, y, dx, dy) => { let d = 0; while (d < 40 && hits(t, x + dx * (d + 0.125), y + dy * (d + 0.125))) d += 0.25; return d; };
      return { width: r.width + walk(r.left, cy, -1, 0) + walk(r.right, cy, 1, 0), height: r.height + walk(cx, r.top, 0, -1) + walk(cx, r.bottom, 0, 1) };
    };
    window.__touch = { name, hits, over, reach, extent };
  })()`);
}

test('Test-Browser: Touch-Regeln aktiv', async () => {
  await open('/src/components/button/button.spec.html');
  assert.equal(await browser.evaluate(`matchMedia('(hover: none) and (pointer: coarse)').matches`), true);
});

// Jedes Ziel mit einer Trefffläche gegen jedes Bedienelement in seiner Nähe, das es nicht umschließt: kein Punkt eines
// Nachbarn trifft die Fläche eines anderen. Ein Element, das das Ziel umschließt (das Feld unter seinem Löschknopf),
// zählt nicht: das Ziel liegt auf ihm, nicht neben ihm.
const SWEEP = `(() => {
  const { name, over } = window.__touch;
  const targets = [...document.querySelectorAll('*')].filter((t) => t.getClientRects().length
    && ['::after', '::before'].some((p) => { const s = getComputedStyle(t, p); return s.content !== 'none' && s.position === 'absolute'
      && t.matches('button, a[href], [role=button], input, .tl-touch-target'); }));
  const NEIGHBOURS = 'button, a[href], input, select, textarea, [role=separator], [role=tab], [role=option], [role=menuitem], [role=treeitem] > :not(.tl-toggle), .tl-pill__label';
  const findings = [];
  let measured = 0;
  for (const t of targets) {
    t.scrollIntoView({ block: 'center', inline: 'center' });
    const tr = t.getBoundingClientRect();
    for (const b of document.querySelectorAll(NEIGHBOURS)) {
      if (b === t || b.contains(t) || t.contains(b) || !b.getClientRects().length) continue;
      const r = b.getBoundingClientRect();
      if (r.left <= tr.left && r.right >= tr.right && r.top <= tr.top && r.bottom >= tr.bottom) continue;
      if (r.right < tr.left - 30 || r.left > tr.right + 30 || r.bottom < tr.top - 30 || r.top > tr.bottom + 30) continue;
      measured++;
      const n = over(t, b);
      if (n) findings.push(name(t) + ' über ' + name(b) + ': ' + n + ' Punkte');
    }
  }
  return { targets: targets.length, measured, findings: [...new Set(findings)] };
})()`;

for (const density of ['normal', 'compact'])
  test(`Keine Trefffläche reicht über einen Nachbarn [${density}]`, async () => {
    const findings = [];
    let measured = 0;
    for (const page of PAGES) {
      await open(page, { density });
      const r = await browser.evaluate(SWEEP);
      measured += r.measured;
      findings.push(...r.findings.map((f) => `${page}: ${f}`));
    }
    assert.ok(measured > 100, `nur ${measured} Nachbarpaare gemessen`);
    assert.deepEqual(findings, []);
  });

// Review !2588, der kritische Fall: der Entfernen-Knopf im Chip. Seine Fläche bleibt in der Pille; ein Tipp auf den
// Text oder ins Feld daneben entfernt den Wert nicht.
for (const dir of ['ltr', 'rtl'])
  test(`Auswahlfeld [${dir}]: die Fläche des Entfernen-Knopfs bleibt im Chip`, async () => {
    await open('/src/components/select/select.spec.html', { dir });
    const m = await browser.evaluate(`(() => {
      const { hits, over } = window.__touch;
      const chip = document.querySelector('.tl-select__chip');
      chip.scrollIntoView({ block: 'center' });
      const x = chip.querySelector('[aria-label$="entfernen"]'), label = chip.querySelector('.tl-pill__label');
      const field = chip.closest('.tl-select'), c = chip.getBoundingClientRect(), xr = x.getBoundingClientRect();
      // Rund um die Pille, 12 px weit: kein Punkt trifft den Knopf.
      let aussen = 0;
      for (let px = c.left - 12 + 0.5; px < c.right + 12; px++) for (let py = c.top - 12 + 0.5; py < c.bottom + 12; py++)
        if ((px < c.left - 1 || px > c.right + 1 || py < c.top - 1 || py > c.bottom + 1) && hits(x, px, py)) aussen++;
      return { label: over(x, label), aussen, mitte: hits(x, (xr.left + xr.right) / 2, (xr.top + xr.bottom) / 2) };
    })()`);
    assert.ok(m.mitte, 'der Knopf selbst trifft');
    assert.equal(m.label, 0, `${m.label} Punkte der Beschriftung entfernen den Wert`);
    assert.equal(m.aussen, 0, `${m.aussen} Punkte neben der Pille entfernen den Wert`);
  });

// Im Baum: der Auf-/Zuklapper reicht nicht in die Beschriftung und nicht in die Nachbarzeile, in beiden Dichten und
// Richtungen; nach außen (Blockrichtung bis zum Zeilenrand) bleibt er größer als sein Knopf.
for (const density of ['normal', 'compact'])
  for (const dir of ['ltr', 'rtl'])
    test(`Baum [${density}, ${dir}]: der Auf-/Zuklapper reicht nicht in Beschriftung und Nachbarzeile`, async () => {
      await open('/src/components/tree/tree.spec.html', { density, dir });
      const m = await browser.evaluate(`(() => {
        const { over, reach } = window.__touch;
        const toggles = [...document.querySelectorAll('#tree .tl-tree__node > .tl-toggle')];
        toggles[0].scrollIntoView({ block: 'center' });
        const nodes = [...document.querySelectorAll('#tree .tl-tree__node')];
        let label = 0, zeile = 0;
        for (const t of toggles) {
          label += over(t, t.parentElement.querySelector('.tl-tree__content'));
          for (const n of nodes) if (n !== t.parentElement) zeile += over(t, n);
        }
        const t = toggles[0], row = t.parentElement.getBoundingClientRect(), r = t.getBoundingClientRect();
        return { label, zeile, reach: reach(t), slack: Math.floor((row.height - r.height) / 2) };
      })()`);
      assert.equal(m.label, 0, `${m.label} Punkte der Beschriftung klappen auf`);
      assert.equal(m.zeile, 0, `${m.zeile} Punkte einer Nachbarzeile klappen auf`);
      assert.ok(m.reach.top >= m.slack - 1 && m.reach.bottom >= m.slack - 1, `Fläche oben/unten ${m.reach.top}/${m.reach.bottom} statt ${m.slack}`);
    });

// Im Dialogkopf: Maximieren und Schließen überlappen nicht, in keiner Richtung; Schließen reicht nach unten bis an den
// Rand des Kopfs, nach oben über sich hinaus (am oberen Rand des Dialogs liegt darüber der Griff der Größe).
for (const dir of ['ltr', 'rtl'])
  test(`Dialogkopf [${dir}]: Maximieren und Schließen überlappen nicht`, async () => {
    await open('/src/components/dialog/dialog.spec.html', { dir });
    const m = await browser.evaluate(`(() => {
      const { over, reach } = window.__touch;
      const max = document.querySelector('.tl-titlebar > [aria-label="Maximieren"]'), close = max.nextElementSibling;
      max.scrollIntoView({ block: 'center' });
      const bar = max.parentElement.getBoundingClientRect(), r = close.getBoundingClientRect();
      return { a: over(close, max), b: over(max, close), reach: reach(close), oben: Math.round(r.top - bar.top), unten: Math.round(bar.bottom - r.bottom) };
    })()`);
    assert.equal(m.a, 0, `${m.a} Punkte von Maximieren schließen`);
    assert.equal(m.b, 0, `${m.b} Punkte von Schließen maximieren`);
    assert.ok(m.reach.top >= 1 && m.reach.top <= m.oben + 1 && Math.abs(m.reach.bottom - m.unten) <= 1,
      `Schließen reicht ${m.reach.top}/${m.reach.bottom} über sich hinaus statt bis an den Kopf (${m.oben}/${m.unten})`);
  });

// Die Spaltenwahl über dem Ende des Kopfes wächst nicht zu ihrem Anfang, wo der Griff der Breite der letzten Spalte liegt
// — im Specimen (der Knopf trägt tl-table__columns) und im Streifen der Engine (div.tl-table__columns > Knopf).
for (const dir of ['ltr', 'rtl'])
  for (const engine of [false, true])
    test(`Tabelle [${dir}${engine ? ', Streifen der Engine' : ''}]: die Spaltenwahl wächst nicht in den Kopf`, async () => {
      await open('/src/components/table/table.spec.html', { dir });
      const m = await browser.evaluate(`(() => {
        const { reach } = window.__touch;
        let gear = [...document.querySelectorAll('.tl-table__frame > .tl-table__columns')].at(-1);
        if (${engine}) {
          const strip = document.createElement('div');
          strip.className = 'tl-table__columns';
          gear.replaceWith(strip);
          gear.classList.remove('tl-table__columns');
          strip.append(gear);
        }
        gear.scrollIntoView({ block: 'center' });
        const r = reach(gear);
        return { start: document.documentElement.dir === 'rtl' ? r.right : r.left, r };
      })()`);
      assert.ok(m.start <= 1, `die Spaltenwahl reicht ${m.start} px in den Kopf (${JSON.stringify(m.r)})`);
    });

// Review !2588, Punkt 2: die Scrollknöpfe der Reiterleiste liegen von rechts nach links an den gespiegelten Enden, der
// Chevron zeigt dorthin, wohin der Knopf scrollt.
test('Reiterleiste von rechts nach links: der Knopf des Anfangs liegt rechts, gespiegelt', async () => {
  await open('/src/components/tabs/tabs.spec.html', { dir: 'rtl' });
  const m = await browser.evaluate(`(async () => {
    const list = [...document.querySelectorAll('.tl-tabs__list')].find((l) => l.scrollWidth > l.clientWidth + 1);
    const strip = list.parentElement;
    strip.scrollIntoView({ block: 'center' });
    list.scrollLeft = -(list.scrollWidth - list.clientWidth);
    await new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)));
    const start = strip.querySelector('[data-tl-edge="start"]'), end = strip.querySelector('[data-tl-edge="end"]');
    const s = strip.getBoundingClientRect(), b = start.getBoundingClientRect();
    return { startHidden: start.hidden, endHidden: end.hidden, rechts: s.right - b.right, links: b.left - s.left,
      scale: getComputedStyle(start.querySelector('.tl-icon-sm')).scale };
  })()`);
  assert.equal(m.startHidden, false, 'am Ende der Reiter fehlt der Knopf des Anfangs');
  assert.equal(m.endHidden, true, 'am Ende der Reiter steht der Knopf des Endes');
  assert.ok(m.rechts < m.links, `der Knopf des Anfangs liegt links (${m.links} px vom linken, ${m.rechts} px vom rechten Rand)`);
  assert.equal(m.scale, '-1 1');
});

// #30940: was ein Finger in Leisten, Köpfen und Feldern trifft. Jede Messung gilt der Fläche, die der Knopf selbst
// trifft (elementFromPoint), nicht seiner Box.
const TOUCH = 44;
const EXTENTS = (selector) => `(() => {
  const { name, extent } = window.__touch;
  return [...document.querySelectorAll(${JSON.stringify(selector)})].filter((t) => t.getClientRects().length)
    .map((t) => ({ name: name(t), ...extent(t) }));
})()`;
const LABELLED = ':is(.tl-toolbar, .tl-titlebar, .tl-button-bar) .tl-button:not(.tl-button--icon, .tl-button--link)';

for (const page of ['toolbar/toolbar', 'panel/panel', 'dialog/dialog'])
  test(`Knöpfe mit Beschriftung in Toolbar, Titelleiste und Fuß eines Dialogs [${page}]: ${TOUCH} px hoch`, async () => {
    await open(`/src/components/${page}.spec.html`);
    const m = await browser.evaluate(EXTENTS(LABELLED));
    assert.ok(m.length > 1, `nur ${m.length} Knöpfe mit Beschriftung gefunden`);
    assert.deepEqual(m.filter((t) => t.height < TOUCH - 0.5).map((t) => `${t.name}: ${t.height} px`), []);
  });

test('Benannter Filter als Knopf (button.tl-chip.tl-table__preset, wie ihn die Tabelle rendert): 44 px hoch', async () => {
  await open('/src/components/table/table.spec.html');
  const m = await browser.evaluate(EXTENTS('button.tl-chip.tl-table__preset'));
  assert.ok(m.length > 0, 'kein benannter Filter als Knopf im Specimen');
  assert.deepEqual(m.filter((t) => t.height < TOUCH - 0.5).map((t) => `${t.name}: ${t.height} px`), []);
});

test('Hilfe am Feld: in Ansicht (span) und Bearbeiten (Knopf) dieselbe Höhe der Trefffläche, 44 px', async () => {
  await open('/src/components/form/form.spec.html');
  const ansicht = await browser.evaluate(EXTENTS('[id^="help-view"] span.tl-form-field__help'));
  const knopf = await browser.evaluate(EXTENTS('button.tl-form-field__help'));
  assert.ok(ansicht.length > 0, 'das Specimen zeigt die Hilfe der Ansicht nicht');
  assert.ok(knopf.length > 0, 'das Specimen zeigt den Hilfeknopf nicht');
  for (const t of [...ansicht, ...knopf]) assert.ok(t.height >= TOUCH - 0.5, `${t.name}: ${t.height} px hoch`);
});

test('Scrollknopf der Reiterleiste: 44 px je Achse, so groß wie seine Fläche', async () => {
  await open('/src/components/tabs/tabs.spec.html');
  const m = await browser.evaluate(EXTENTS('.tl-tabs__scroll:not([hidden]) > .tl-button'));
  assert.ok(m.length > 0, 'kein sichtbarer Scrollknopf');
  assert.deepEqual(m.filter((t) => t.width < TOUCH - 0.5 || t.height < TOUCH - 0.5).map((t) => `${t.name}: ${t.width}x${t.height}`), []);
});

// Der Scrollknopf schwebt über den Reitern: jeder Punkt seiner sichtbaren Fläche scrollt, jeder daneben trifft, was dort
// zu sehen ist, den Reiter. Beide Knöpfe werden dafür gezeigt, die Reihe steht in der Mitte ihres Rollwegs.
for (const density of ['normal', 'compact'])
  for (const dir of ['ltr', 'rtl'])
    test(`Scrollknopf der Reiterleiste [${density}, ${dir}]: die Trefffläche ist die sichtbare Fläche, daneben trifft ein Tipp den Reiter`, async () => {
      await open('/src/components/tabs/tabs.spec.html', { density, dir });
      const m = await browser.evaluate(`(async () => {
        const { hits } = window.__touch;
        const list = [...document.querySelectorAll('.tl-tabs__list')].find((l) => l.scrollWidth > l.clientWidth + 1);
        const strip = list.parentElement;
        strip.scrollIntoView({ block: 'center' });
        list.scrollLeft = (${JSON.stringify(dir)} === 'rtl' ? -1 : 1) * (list.scrollWidth - list.clientWidth) / 2;
        await new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)));
        return [...strip.querySelectorAll('.tl-tabs__scroll')].map((face) => {
          face.hidden = false;
          const button = face.querySelector('.tl-button'), f = face.getBoundingClientRect();
          let tot = 0, aussen = 0, reiter = 0;
          // Die Ecken sind gerundet: die Fläche wird auf ihren Mittellinien gemessen, 1 px für gebrochene Kanten.
          const cx = (f.left + f.right) / 2, cy = (f.top + f.bottom) / 2;
          for (let x = f.left + 1; x < f.right - 1; x++) if (!hits(button, x, cy)) tot++;
          for (let y = f.top + 1; y < f.bottom - 1; y++) if (!hits(button, cx, y)) tot++;
          for (let x = f.left - 20.5; x < f.right + 20; x++) for (let y = f.top - 20.5; y < f.bottom + 20; y++) {
            if (x > f.left - 1 && x < f.right + 1 && y > f.top - 1 && y < f.bottom + 1) continue;
            if (hits(button, x, y)) aussen++;
            if (document.elementFromPoint(x, y)?.closest('.tl-tabs__tab')) reiter++;
          }
          return { edge: face.dataset.tlEdge, width: f.width, height: f.height, tot, aussen, reiter };
        });
      })()`);
      assert.deepEqual(m.map((f) => f.edge), ['start', 'end']);
      for (const f of m) {
        assert.ok(f.width >= TOUCH - 0.5 && f.height >= TOUCH - 0.5, `${f.edge}: Fläche ${f.width}x${f.height}`);
        assert.equal(f.tot, 0, `${f.edge}: ${f.tot} Punkte der Fläche treffen den Knopf nicht`);
        assert.equal(f.aussen, 0, `${f.edge}: ${f.aussen} Punkte neben der Fläche scrollen`);
        assert.ok(f.reiter > 100, `${f.edge}: nur ${f.reiter} Punkte daneben treffen einen Reiter`);
      }
    });

for (const density of ['normal', 'compact'])
  test(`Fuß der Werteliste [${density}]: die Aktionen sind ${TOUCH} px hoch`, async () => {
    await open('/src/components/filter-list/filter-list.spec.html', { density });
    const m = await browser.evaluate(EXTENTS('.tl-filter-list__footer > .tl-button'));
    assert.ok(m.length > 1, `nur ${m.length} Aktionen im Fuß`);
    assert.deepEqual(m.filter((t) => t.height < TOUCH - 0.5).map((t) => `${t.name}: ${t.height} px`), []);
  });

for (const density of ['normal', 'compact'])
  test(`Aktion im Feld [${density}]: so hoch wie das Feld, der letzte Knopf bis an dessen Ende`, async () => {
    await open('/src/components/field/field.spec.html', { density });
    const m = await browser.evaluate(`(() => {
      const { extent } = window.__touch;
      return [...document.querySelectorAll('.tl-field-group')].filter((g) => g.querySelector(':scope > .tl-button')).map((g) => {
        const field = g.querySelector('.tl-field').getBoundingClientRect();
        return [...g.querySelectorAll(':scope > .tl-button')].map((b) => {
          const e = extent(b), r = b.getBoundingClientRect();
          return { name: b.getAttribute('aria-label'), last: !b.nextElementSibling, ...e,
            field: field.height, end: field.right - r.left, box: r.width };
        });
      }).flat();
    })()`);
    assert.ok(m.some((t) => t.name === 'Datum auswählen'), 'kein Datumsknopf im Specimen');
    for (const t of m) {
      // Die Kanten des Felds liegen auf gebrochenen Pixeln; die Trefferprüfung rastet bis zu 1 px weiter ein.
      assert.ok(Math.abs(t.height - t.field) <= 1, `${t.name}: ${t.height} px hoch, Feld ${t.field} px`);
      const width = t.last ? t.end : t.box;
      assert.ok(Math.abs(t.width - width) <= 1, `${t.name}: ${t.width} px breit statt ${width} px`);
    }
  });

test('Kopf der Tabelle: Sortierknopf und Trichter 44 px hoch, der Griff der Breite liegt nicht über dem Trichter', async () => {
  await open('/src/components/table/table.spec.html');
  const m = await browser.evaluate(EXTENTS('.tl-table__header-row :is(.tl-table__sort, .tl-table__filter)'));
  assert.ok(m.length > 4, `nur ${m.length} Ziele im Kopf`);
  assert.deepEqual(m.filter((t) => t.height < TOUCH - 0.5).map((t) => `${t.name}: ${t.height} px`), []);
  const verdeckt = await browser.evaluate(`(() => {
    const { hits } = window.__touch;
    return [...document.querySelectorAll('.tl-table__header-row .tl-table__filter')].filter((f) => {
      f.scrollIntoView({ block: 'center', inline: 'center' });
      const r = f.getBoundingClientRect();
      for (let x = r.left + 1; x < r.right - 1; x += 2) if (!hits(f, x, (r.top + r.bottom) / 2)) return true;
      return false;
    }).length;
  })()`);
  assert.equal(verdeckt, 0, `${verdeckt} Trichter liegen zum Teil unter dem Griff der Breite`);
});

for (const page of ['choice/choice', 'calendar/calendar'])
  test(`Segmente [${page}]: ${TOUCH} px hoch`, async () => {
    await open(`/src/components/${page}.spec.html`);
    const m = await browser.evaluate(EXTENTS('.tl-segmented__segment'));
    assert.ok(m.length > 1, `nur ${m.length} Segmente gefunden`);
    assert.deepEqual(m.filter((t) => t.height < TOUCH - 0.5).map((t) => `${t.name}: ${t.height} px`), []);
  });

// Der Griff der Breite (#30940): ein Finger trifft ihn auf 44 px und zieht ihn, statt die Tabelle zu rollen; die Mitte der
// Beschriftung und der Trichter bleiben dabei ihre eigenen Ziele.
test('Kopf der Tabelle: der Griff der Breite ist 44 px breit, zieht mit dem Finger und lässt Beschriftung und Trichter frei', async () => {
  await open('/src/components/table/table.spec.html');
  const m = await browser.evaluate(`(() => {
    const { hits } = window.__touch;
    // Sortierknopf und Trichter einer Kopfzelle sind an Anfang und Ende tippbar.
    const free = (cell) => [cell.querySelector('.tl-table__sort'), cell.querySelector('.tl-table__filter')]
      .filter((c) => c && c.getClientRects().length).every((c) => {
        const r = c.getBoundingClientRect(), y = (r.top + r.bottom) / 2;
        return hits(c, r.left + 2, y) && hits(c, r.right - 2, y);
      });
    return [...document.querySelectorAll('.tl-table__header-cell > .tl-table__resize')].filter((g) => g.getClientRects().length)
      .map((g) => {
        const cell = g.parentElement, next = cell.nextElementSibling;
        const lead = next?.querySelector(':scope > .tl-table__resize-lead');
        cell.scrollIntoView({ block: 'center', inline: 'center' });
        const r = g.getBoundingClientRect(), y = (r.top + r.bottom) / 2;
        const l = lead?.getBoundingClientRect();
        const table = cell.closest('.tl-table').getBoundingClientRect();
        return {
          label: cell.textContent.trim().slice(0, 12), lead: !!l,
          // Ende und Anfang aneinander: ein Griff über die Spaltengrenze.
          width: l ? l.right - r.left : r.width, joined: !l || Math.abs(l.left - r.right) < 0.5,
          touchAction: [g, lead].filter(Boolean).every((e) => getComputedStyle(e).touchAction === 'none'),
          grip: hits(g, r.left + 1, y) && hits(g, r.right - 1, y) && (!l || hits(lead, l.left + 1, y) && hits(lead, l.right - 1, y)),
          free: free(cell) && (!next || free(next)),
          inside: (l ?? r).right <= table.right + 0.5,
        };
      });
  })()`);
  assert.ok(m.length > 2, `nur ${m.length} Griffe`);
  assert.ok(m.filter((g) => g.lead).length > 1, 'kein Griff über eine Spaltengrenze');
  assert.deepEqual(m.filter((g) => g.width < 43.5 || !g.joined || !g.touchAction || !g.grip || !g.free || !g.inside), []);
  const freeze = await browser.evaluate(`[...document.querySelectorAll('.tl-table__freeze')].map((f) => getComputedStyle(f).touchAction)`);
  assert.ok(freeze.every((t) => t === 'none'), `Fixiergrenze: ${freeze}`);
});

test('Kopf der Tabelle: der Griff nimmt einer Beschriftung nur den Teil, der in der eigenen Kopfzelle liegt', async () => {
  await open('/src/components/table/table.spec.html');
  const m = await browser.evaluate(`(() => [...document.querySelectorAll('.tl-table__header-cell:has(+ .tl-table__header-cell > .tl-table__resize-lead)')]
    .filter((c) => c.getClientRects().length).map((c) => {
      const s = getComputedStyle(c);
      return { pad: parseFloat(s.paddingRight), grip: c.querySelector(':scope > .tl-table__resize').getBoundingClientRect().width };
    }))()`);
  assert.ok(m.length > 1, `nur ${m.length} Kopfzellen mit Griff über die Grenze`);
  // Freigehalten wird nur der Teil des Griffs am Ende, 44 px abzüglich des Innenabstands der folgenden Kopfzelle.
  assert.deepEqual(m.filter((c) => c.pad > c.grip + 0.5 || c.grip > 44 - 8 + 0.5), []);
});
