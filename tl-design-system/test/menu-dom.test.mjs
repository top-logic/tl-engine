// Wahlzeile und Seite des Benutzermenüs (U88), gemessen im Browser: Wert und Chevron stehen auf einer Linie mit der
// Beschriftung, die lange Beschriftung gibt nach (Ellipse), Wert und Chevron behalten ihre Breite, die Seite schiebt
// keine Scrollleiste herein; eine Wahlzeile trägt ihr Icon, ihre Beschriftung beginnt bündig mit der eines Eintrags mit
// Icon. Kopf mit Identität (U90): der Avatar beginnt auf der Kante der Icons, kein Fokusziel; die Beschreibung steht unter
// ihrem Label, bündig, und der Eintrag wächst mit ihr.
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

test('Wahlzeile: trägt ihr Icon, die Beschriftung beginnt bündig mit der eines Eintrags mit Icon', async () => {
  await browser.goto(origin + '/src/components/menu/menu.spec.html');
  const r = await browser.evaluate(`(() => {
    const links = (zeile) => zeile.querySelector('.tl-menu__label').getBoundingClientRect().left;
    const menue = document.querySelector('#on-layer .tl-menu__item--nav').parentElement;
    const mitIcon = [...menue.querySelectorAll('.tl-menu__item:not(.tl-menu__item--nav)')].filter((z) => z.querySelector('i.tl-menu__icon'));
    const wahl = [...menue.querySelectorAll('.tl-menu__item--nav')];
    return { icon: mitIcon.map(links), wahl: wahl.map(links), platz: wahl.map((z) => z.querySelector('i.tl-menu__icon')?.getBoundingClientRect().width ?? 0) };
  })()`);
  assert.ok(r.icon.length >= 2 && r.wahl.length >= 3, 'das Specimen zeigt Einträge mit Icon und Wahlzeilen');
  for (const x of [...r.icon, ...r.wahl]) {
    assert.ok(Math.abs(x - r.icon[0]) <= 0.5, `Beschriftung bei ${x}, erwartet ${r.icon[0]}`);
  }
  assert.ok(r.platz.every((w) => w > 0), 'jede Wahlzeile zeigt ihr Icon');
});

test('Kopf: der Avatar beginnt auf der Kante der Icons, Name und Login stehen untereinander neben ihm, kein Fokusziel', async () => {
  await browser.goto(origin + '/src/components/menu/menu.spec.html');
  const r = await browser.evaluate(`(() => {
    const kopf = document.querySelector('#on-layer .tl-menu__identity');
    const menue = kopf.parentElement;
    const avatar = kopf.querySelector('.tl-avatar'), name = kopf.querySelector('.tl-menu__name'), login = kopf.querySelector('.tl-menu__description');
    const icon = menue.querySelector('i.tl-menu__icon').getBoundingClientRect();
    const a = avatar.getBoundingClientRect(), n = name.getBoundingClientRect(), l = login.getBoundingClientRect(), k = kopf.getBoundingClientRect();
    return { avatarLinks: a.left, iconLinks: icon.left, avatarRund: Math.abs(a.width - a.height) < 0.5,
      nameNeben: n.left >= a.right - 0.5, loginUnter: l.top >= n.bottom - 0.5, loginBuendig: Math.abs(l.left - n.left) < 0.5,
      mitte: Math.abs((a.top + a.height / 2) - (k.top + k.height / 2)) < 1,
      kopfErster: menue.firstElementChild === kopf, fokus: kopf.matches('[role^="menuitem"], [tabindex]') || !!kopf.querySelector('[tabindex]'),
      breite: menue.scrollWidth <= menue.clientWidth + 1 };
  })()`);
  assert.ok(Math.abs(r.avatarLinks - r.iconLinks) <= 0.5, `Avatar bei ${r.avatarLinks}, Icons bei ${r.iconLinks}`);
  assert.equal(r.avatarRund, true);
  assert.equal(r.nameNeben, true, 'der Name steht neben dem Avatar');
  assert.equal(r.loginUnter, true, 'der Login steht unter dem Namen');
  assert.equal(r.loginBuendig, true, 'Name und Login beginnen auf einer Kante');
  assert.equal(r.mitte, true, 'der Avatar steht mittig zum Textblock');
  assert.equal(r.kopfErster, true, 'der Kopf steht vor allen Einträgen');
  assert.equal(r.fokus, false, 'der Kopf ist kein Fokusziel');
  assert.equal(r.breite, true, 'keine waagrechte Scrollleiste');
});

test('Beschreibung: steht unter dem Label, bündig mit ihm, in Sekundärtext; der Eintrag wächst, die Beschriftungen fluchten', async () => {
  await browser.goto(origin + '/src/components/menu/menu.spec.html');
  await browser.evaluate(ANGEKOMMEN);
  const r = await browser.evaluate(`(() => {
    const seite = [...document.querySelectorAll('#on-layer .tl-menu__page')].find((p) => p.querySelector('.tl-menu__description'));
    const mitText = seite.querySelector('.tl-menu__text').closest('.tl-menu__item');
    const label = mitText.querySelector('.tl-menu__label').getBoundingClientRect(), beschr = mitText.querySelector('.tl-menu__description');
    const b = beschr.getBoundingClientRect();
    const ohne = [...seite.querySelectorAll('.tl-menu__item')].filter((e) => !e.querySelector('.tl-menu__description') && e.querySelector('i.tl-menu__icon') && !e.matches('.tl-menu__item--back'));
    const links = (e) => e.querySelector('.tl-menu__label').getBoundingClientRect().left;
    const aus = seite.querySelector('.tl-menu__item:disabled .tl-menu__description');
    return { unter: b.top >= label.bottom - 0.5, buendig: Math.abs(b.left - label.left) < 0.5,
      farbe: getComputedStyle(beschr).color, labelFarbe: getComputedStyle(mitText.querySelector('.tl-menu__label')).color,
      hoeher: mitText.getBoundingClientRect().height > ohne[0].getBoundingClientRect().height + 1,
      fluchten: ohne.map((e) => Math.abs(links(e) - links(mitText)) <= 0.5), farbeAus: getComputedStyle(aus).color,
      abgeschnitten: beschr.scrollWidth > beschr.clientWidth,
      rolltNicht: seite.parentElement.scrollWidth <= seite.parentElement.clientWidth + 1 };
  })()`);
  assert.equal(r.unter, true, 'die Beschreibung steht unter dem Label');
  assert.equal(r.buendig, true, 'die Beschreibung beginnt auf der Kante des Labels');
  assert.notEqual(r.farbe, r.labelFarbe, 'die Beschreibung ist Sekundärtext');
  assert.equal(r.hoeher, true, 'der Eintrag wächst mit der zweiten Zeile');
  assert.ok(r.fluchten.length >= 2 && r.fluchten.every(Boolean), 'die Beschriftungen aller Einträge fluchten');
  assert.notEqual(r.farbeAus, r.farbe, 'deaktiviert wechselt die Beschreibung auf die Farbe für Deaktiviertes');
  assert.equal(r.abgeschnitten, false);
  assert.equal(r.rolltNicht, true, 'keine waagrechte Scrollleiste');
});
