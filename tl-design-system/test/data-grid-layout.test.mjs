// Lage im Raster (#31002), gemessen in data-grid.spec.html: Die Beschriftung einer Zeile bleibt am linken Rand stehen,
// während ihre Zeile waagerecht rollt, und eine Spalte nach Inhalt lässt links und rechts der Karten gleich viel frei.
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

const SPECIMEN = '/src/components/data-grid/data-grid.spec.html';

/** Das Raster von Eingaben in einem schmalen Behälter, waagerecht gerollt; die Beschriftung der ersten Zeile. */
const zeile = (beschriftung) => `(() => {
  const label = document.getElementById('p1-flow');
  ${beschriftung ? `label.textContent = ${JSON.stringify(beschriftung)};` : ''}
  const rows = label.closest('.tl-data-grid__rows');
  rows.parentElement.style.width = '320px';
  const kopf = label.closest('.tl-data-grid__row-header'), spalte = document.getElementById('p1-name').closest('header');
  const lage = () => {
    const r = rows.getBoundingClientRect(), k = kopf.getBoundingClientRect(), l = label.getBoundingClientRect();
    return { links: l.left - r.left, ende: l.right - r.right, kopfLinks: k.left - r.left, kopfBreite: k.width,
      spalte: spalte.getBoundingClientRect().left - r.left };
  };
  const vorher = lage();
  rows.scrollLeft = 120;
  const gerollt = lage();
  rows.scrollLeft = rows.scrollWidth;
  return { vorher, gerollt, amEnde: lage(), breite: rows.clientWidth, inhalt: rows.scrollWidth };
})()`;

test('Zeilenkopf: die Beschriftung bleibt beim waagerechten Rollen am linken Rand, die Linie behält die volle Breite', async () => {
  await browser.goto(origin + SPECIMEN);
  const { vorher, gerollt, amEnde, breite, inhalt } = await browser.evaluate(zeile());
  assert.ok(inhalt > breite + 120, `das Specimen soll rollen (${inhalt} in ${breite} px)`);
  assert.ok(vorher.links >= 0, 'die Beschriftung beginnt im Sichtfeld');
  for (const lage of [gerollt, amEnde])
    assert.ok(Math.abs(lage.links - vorher.links) < 0.5, `Beschriftung bei ${lage.links} px statt ${vorher.links}`);
  assert.ok(Math.abs(gerollt.kopfLinks - vorher.kopfLinks + 120) < 0.5, 'der Kopf mit der Linie rollt mit der Zeile');
  assert.ok(Math.abs(vorher.kopfBreite - inhalt) < 1, `Linie ${vorher.kopfBreite} px breit, der Inhalt ${inhalt}`);
  assert.ok(Math.abs(gerollt.spalte - vorher.spalte + 120) < 0.5, 'der Kopf einer Spalte rollt mit seiner Spalte');
});

test('Zeilenkopf: das Ende einer Beschriftung, die breiter ist als das Sichtfeld, lässt sich herrollen', async () => {
  await browser.goto(origin + SPECIMEN);
  const { vorher, amEnde } = await browser.evaluate(zeile('Vorlauftemperatur im Heizbetrieb bei Außentemperatur unter null'));
  assert.ok(vorher.ende > 0, 'das Specimen soll eine zu lange Beschriftung zeigen');
  assert.ok(amEnde.ende <= 0.5, `das Ende steht ${amEnde.ende} px außerhalb`);
});

/** Freier Platz links und rechts der ersten Karte einer Spalte nach Inhalt, und die Breite ihres Rollbalkens. */
const spalte = (hoehe) => `(() => {
  const list = document.querySelector('.tl-data-grid__column--content > .tl-data-grid__cards');
  ${hoehe ? `list.closest('.tl-data-grid').style.height = '${hoehe}';` : ''}
  const card = list.firstElementChild, text = card.firstElementChild;
  const l = list.getBoundingClientRect(), k = card.getBoundingClientRect();
  return { links: k.left - l.left, rechts: l.right - k.right, rollt: list.scrollHeight > list.clientHeight,
    balken: l.right - l.left - list.clientWidth, breite: k.width, zeilen: text.getClientRects().length,
    hoehe: text.getBoundingClientRect().height };
})()`;

test('Spalte nach Inhalt: links und rechts der Karten bleibt gleich viel frei', async () => {
  await browser.goto(origin + SPECIMEN);
  const { links, rechts, rollt } = await browser.evaluate(spalte());
  assert.ok(!rollt, 'das Specimen soll nicht rollen');
  assert.ok(Math.abs(links - rechts) < 0.5, `links ${links} px, rechts ${rechts} px frei`);
});

test('Spalte nach Inhalt: der Rollbalken nimmt der Karte weder Breite, noch deckt er sie', async () => {
  await browser.goto(origin + SPECIMEN);
  const ohne = await browser.evaluate(spalte());
  const mit = await browser.evaluate(spalte('5rem'));
  assert.ok(mit.rollt, 'die Liste soll rollen');
  assert.ok(mit.balken > 0, 'der Test-Browser soll einen Rollbalken mit eigener Breite zeigen');
  assert.ok(Math.abs(mit.breite - ohne.breite) < 0.5, `Karte ${mit.breite} px breit statt ${ohne.breite}`);
  assert.equal(mit.hoehe, ohne.hoehe, 'der Text der Karte bricht nicht um');
  // An beiden Rändern ist der Platz eines Rollbalkens frei.
  assert.ok(mit.rechts > mit.balken / 2, `rechts ${mit.rechts} px frei, der Rollbalken braucht ${mit.balken / 2} px`);
});
