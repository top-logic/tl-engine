// Die Zeile mit dem Sprung zurück auf einem Telefon (#30940): die Leiste von <adaptive-detail> und eine Breadcrumb, die
// allein in einem tl-inset über dem Inhalt steht (<tile-breadcrumb> über einem Kachelstapel), haben bei 390 px dieselbe
// Höhe und denselben Rand: gleich hohes Ziel, der Chevron an derselben Stelle, und der Inhalt folgt ohne Abstand. Gemessen an breadcrumb.spec.html mit Finger.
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

const MESSE = (id, row, link) => `(() => {
  const stage = document.getElementById('${id}');
  const left = stage.getBoundingClientRect().left;
  const r = stage.querySelector('${row}').getBoundingClientRect();
  const l = stage.querySelector('${link}').getBoundingClientRect();
  const chevron = stage.querySelector('${link} > .tl-icon-sm').getBoundingClientRect();
  const title = stage.querySelector('.tl-titlebar__title').getBoundingClientRect();
  const rem = parseFloat(getComputedStyle(document.documentElement).fontSize);
  return { row: r.height, link: l.height, chevronLeft: chevron.left - left, titleLeft: title.left - left,
    toContent: stage.querySelector('.tl-panel').getBoundingClientRect().top - r.bottom,
    touch: parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--tl-size-touch-target')) * rem };
})()`;

test('Zeile mit dem Sprung zurück: AdaptiveDetail und Kachel-Breadcrumb haben bei 390 px Höhe und Rand gemeinsam', async () => {
  await browser.goto(origin + '/src/components/breadcrumb/breadcrumb.spec.html');
  const detail = await browser.evaluate(MESSE('back-row-detail', '.tl-adaptive-detail__bar', '.tl-adaptive-detail__back'));
  const tiles = await browser.evaluate(MESSE('back-row-tiles', '.tl-inset:has(> [data-tl-way-back])',
    '.tl-breadcrumb__entry:nth-last-child(2) > .tl-button'));
  assert.deepEqual(tiles, detail, 'die beiden Zeilen unterscheiden sich');
  assert.ok(Math.abs(detail.link - detail.touch) < 0.5, `Link ${detail.link} px hoch`);
  const abstand = detail.chevronLeft - detail.titleLeft;
  assert.ok(abstand >= 0 && abstand <= 4.5, `Chevron bei ${detail.chevronLeft} px, Titel des Panels bei ${detail.titleLeft} px`);
  assert.ok(Math.abs(detail.toContent) < 0.5, `${detail.toContent} px zwischen Zeile und Inhalt`);
});

const ZEILE = (id) => `(() => {
  const stage = document.getElementById('${id}');
  const inset = stage.querySelector('.tl-inset');
  const style = getComputedStyle(inset);
  return { display: style.display, padding: style.paddingBlockStart, border: style.borderBottomStyle, height: inset.getBoundingClientRect().height,
    contentTop: stage.querySelector('.tl-panel').getBoundingClientRect().top - stage.querySelector('.tl-stack').getBoundingClientRect().top };
})()`;

test('Zeile mit dem Sprung zurück: erkannt am Attribut, auch wenn eine eigene Darstellung die Breadcrumb zeichnet', async () => {
  await browser.goto(origin + '/src/components/breadcrumb/breadcrumb.spec.html');
  const m = await browser.evaluate(ZEILE('back-row-foreign'));
  assert.equal(m.padding, '0px');
  assert.equal(m.border, 'solid');
  assert.ok(Math.abs(m.contentTop - m.height) < 0.5, `${m.contentTop - m.height} px zwischen Zeile und Inhalt`);
});

test('Zeile mit dem Sprung zurück: ohne Weg zurück kein leerer Streifen über dem Inhalt, breit bleibt der Pfad', async () => {
  await browser.goto(origin + '/src/components/breadcrumb/breadcrumb.spec.html');
  const kompakt = await browser.evaluate(ZEILE('back-row-none'));
  assert.equal(kompakt.display, 'none');
  assert.equal(kompakt.contentTop, 0);
  await browser.evaluate(`document.getElementById('back-row-none').setAttribute('data-tl-display', 'regular')`);
  const breit = await browser.evaluate(ZEILE('back-row-none'));
  assert.notEqual(breit.display, 'none');
  assert.ok(breit.height > 0);
});
