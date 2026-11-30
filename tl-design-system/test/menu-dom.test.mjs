// Wahlzeile und Seite des Benutzermenüs (U88), gemessen im Browser: Wert und Chevron stehen auf einer Linie mit der
// Beschriftung, die lange Beschriftung gibt nach (Ellipse), Wert und Chevron behalten ihre Breite, die Seite schiebt
// keine Scrollleiste herein; der leere Icon-Platz einer Wahlzeile lässt ihre Beschriftung bündig mit der eines Eintrags mit
// Icon beginnen.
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

const ZEILEN = `(() => {
  const mitte = (el) => { const r = el.getBoundingClientRect(); return r.top + r.height / 2; };
  const messe = (zeile) => {
    const l = zeile.querySelector('.tl-menu__label'), v = zeile.querySelector('.tl-menu__value'), c = zeile.querySelector('.tl-menu__chevron');
    return { l: mitte(l), v: mitte(v), c: mitte(c), abgeschnitten: l.scrollWidth > l.clientWidth,
      vBreite: v.getBoundingClientRect().width, vNat: v.scrollWidth, cBreite: c.getBoundingClientRect().width,
      vEnde: v.getBoundingClientRect().right <= c.getBoundingClientRect().left + 0.5,
      cEnde: c.getBoundingClientRect().right <= zeile.getBoundingClientRect().right + 0.5 };
  };
  const wahl = [...document.querySelectorAll('#on-layer .tl-menu__item--nav')].filter((z) => z.querySelector('.tl-menu__value'));
  const schmal = document.querySelector('#on-layer .specimen__narrow .tl-menu__item--nav');
  const seite = document.querySelector('#on-layer .tl-menu__page');
  const menue = seite.parentElement, rueck = seite.querySelector('.tl-menu__item--back');
  return { normal: messe(wahl[0]), lang: messe(schmal),
    rueck: { c: mitte(rueck.querySelector('.tl-menu__chevron')), l: mitte(rueck.querySelector('.tl-menu__label')),
      davor: rueck.querySelector('.tl-menu__chevron').getBoundingClientRect().right <= rueck.querySelector('.tl-menu__label').getBoundingClientRect().left + 0.5 },
    rollt: menue.scrollWidth > menue.clientWidth + 1 || seite.scrollWidth > seite.clientWidth + 1,
    // Während die Seite gleitet, ragt sie über; dann verhindert nur overflow-x die Scrollleiste.
    gleitetVerdeckt: getComputedStyle(menue).overflowX === 'hidden' };
})()`;
// Erst messen, wenn die Seite angekommen ist: während des Gleitens zählt scrollWidth den Überhang mit.
const ANGEKOMMEN = `Promise.all(document.getAnimations().map((a) => a.finished)).then(() => true)`;

test('Wahlzeile: Beschriftung, Wert und Chevron auf einer Linie; lange Beschriftung wird abgeschnitten, Wert und Chevron nicht', async () => {
  await browser.goto(origin + '/src/components/menu/menu.spec.html');
  const r = await browser.evaluate(ZEILEN);
  for (const [name, m] of [['normal', r.normal], ['lang', r.lang]]) {
    assert.ok(Math.abs(m.l - m.v) < 1 && Math.abs(m.l - m.c) < 1, `${name}: Linie ${m.l} / ${m.v} / ${m.c}`);
    assert.equal(m.vEnde, true, `${name}: Wert vor dem Chevron`);
    assert.equal(m.cEnde, true, `${name}: Chevron in der Zeile`);
    assert.ok(m.vBreite >= m.vNat - 0.5, `${name}: Wert behält seine Breite`);
    assert.ok(m.cBreite > 0, `${name}: Chevron behält seine Breite`);
  }
  assert.equal(r.normal.abgeschnitten, false);
  assert.equal(r.lang.abgeschnitten, true, 'die lange Beschriftung gibt nach');
});

test('Seite: Rückweg mit Chevron vor dem Titel auf einer Linie, keine waagrechte Scrollleiste', async () => {
  await browser.goto(origin + '/src/components/menu/menu.spec.html');
  await browser.evaluate(ANGEKOMMEN);
  const r = await browser.evaluate(ZEILEN);
  assert.ok(Math.abs(r.rueck.c - r.rueck.l) < 1);
  assert.equal(r.rueck.davor, true);
  assert.equal(r.rollt, false, 'angekommen ragt nichts über');
  assert.equal(r.gleitetVerdeckt, true, 'während des Gleitens keine Scrollleiste');
});

test('Wahlzeile: die Beschriftung beginnt bündig mit der eines Eintrags mit Icon (leerer Icon-Platz)', async () => {
  await browser.goto(origin + '/src/components/menu/menu.spec.html');
  const r = await browser.evaluate(`(() => {
    const links = (zeile) => zeile.querySelector('.tl-menu__label').getBoundingClientRect().left;
    const menue = document.querySelector('#on-layer .tl-menu__item--nav').parentElement;
    const mitIcon = [...menue.querySelectorAll('.tl-menu__item:not(.tl-menu__item--nav)')].filter((z) => z.querySelector('i.tl-menu__icon'));
    const wahl = [...menue.querySelectorAll('.tl-menu__item--nav')];
    return { icon: mitIcon.map(links), wahl: wahl.map(links), platz: wahl.map((z) => z.querySelector('.tl-menu__icon').getBoundingClientRect().width) };
  })()`);
  assert.ok(r.icon.length >= 2 && r.wahl.length >= 3, 'das Specimen zeigt Einträge mit Icon und Wahlzeilen');
  for (const x of [...r.icon, ...r.wahl]) {
    assert.ok(Math.abs(x - r.icon[0]) <= 0.5, `Beschriftung bei ${x}, erwartet ${r.icon[0]}`);
  }
  assert.ok(r.platz.every((w) => w > 0), 'der leere Icon-Platz hat Breite');
});
