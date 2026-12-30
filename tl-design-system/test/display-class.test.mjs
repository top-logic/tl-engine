// Die Darstellungsklasse steht an <html>, für jede Seite mit und ohne Shell; darin gilt der nächste Vorfahre mit
// data-tl-display (#31022). Gemessen an der Kachel-Breadcrumb in breadcrumb.spec.html: kompakt zeigt sie den Pfeil zurück
// und nicht die aktuelle Seite.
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

/** Zeigt die Breadcrumb unter den Klassen von außen nach innen, die erste an <html>; null setzt keine. */
const zeigt = (klassen) => browser.evaluate(`(() => {
  const klassen = ${JSON.stringify(klassen)};
  const stage = document.getElementById('back-row-tiles');
  const setze = (e, k) => { if (k === null) e.removeAttribute('data-tl-display'); else e.setAttribute('data-tl-display', k); };
  setze(document.documentElement, klassen[0]);
  setze(stage.parentElement, klassen[1] ?? null);
  setze(stage, klassen[2] ?? null);
  const da = (s) => getComputedStyle(stage.querySelector(s)).display !== 'none';
  const entry = stage.querySelector('.tl-breadcrumb__entry:last-child');
  const linie = parseFloat(getComputedStyle(stage.querySelector('.tl-inset')).borderBottomWidth) > 0;
  return { zurueck: da('.tl-breadcrumb__back'), aktuelle: getComputedStyle(entry).display !== 'none', linie };
})()`);

const KOMPAKT = { zurueck: true, aktuelle: false, linie: true };
const BREIT = { zurueck: false, aktuelle: true, linie: false };

for (const [klassen, soll] of [
  [[null], BREIT],
  [['regular'], BREIT],
  [['compact'], KOMPAKT],
  [['compact', 'compact'], KOMPAKT],
  [['compact', 'regular'], BREIT],
  [['regular', 'compact'], KOMPAKT],
  [['regular', 'regular', 'compact'], KOMPAKT],
  [['compact', 'compact', 'regular'], BREIT],
  [['regular', 'compact', 'regular'], BREIT],
])
  test(`${klassen.join(' > ') || 'ohne Klasse'}: ${soll === KOMPAKT ? 'kompakt' : 'breit'}`, async () => {
    await browser.goto(origin + '/src/components/breadcrumb/breadcrumb.spec.html');
    assert.deepEqual(await zeigt(klassen), soll);
  });
