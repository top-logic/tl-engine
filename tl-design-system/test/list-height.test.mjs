// Höhe und Rollen der Liste (`<data-list>`): sie füllt (tl-fill), was ihr Behälter übrig lässt, und rollt in sich; Kopf,
// Befehle und Suche bleiben stehen. Gemessen im Browser an list.spec.html, dessen erste Liste vielfach verlängert in
// den geprüften Behälter gestellt wird.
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

// Stellt eine Liste mit `eintraege` Einträgen an die Stelle LISTE im Markup und misst sie und ihre Umgebung.
async function messen(markup, { eintraege = 60, fuellt = true } = {}) {
  await browser.goto(origin + '/src/components/list/list.spec.html');
  return browser.evaluate(`(() => {
    const vorlage = document.querySelector('.tl-list');
    const liste = vorlage.cloneNode(true);
    liste.classList.toggle('tl-fill', ${fuellt});
    liste.removeAttribute('style');
    const items = liste.querySelector('.tl-list__items');
    const eintrag = items.querySelector('.tl-list__item');
    items.replaceChildren(...Array.from({ length: ${eintraege} }, () => eintrag.cloneNode(true)));
    document.body.innerHTML = ${JSON.stringify(markup)};
    document.querySelector('#hier').replaceWith(liste);
    const rollt = (e) => e.scrollHeight > e.clientHeight;
    return {
      liste: liste.getBoundingClientRect().height,
      koerperRollt: rollt(liste.querySelector('.tl-list__body')),
      umgebungRollt: rollt(document.querySelector('#umgebung')),
      rem: parseFloat(getComputedStyle(document.documentElement).fontSize),
    };
  })()`);
}

const panel = (hoehe, davor) => `<div class="tl-panel tl-fill" style="height: ${hoehe}px">
  <div class="tl-panel__body" id="umgebung"><div style="height: ${davor}px"></div><div id="hier"></div></div></div>`;

const abschnitt = `<div class="tl-side-rail__sections" style="height: 600px">
  <div class="tl-side-rail__section" style="flex: 0 1 auto; max-height: 240px">
    <button class="tl-side-rail__header">Dokumente</button>
    <div class="tl-side-rail__body" id="umgebung"><div id="hier"></div></div></div></div>`;

test('unter anderem Inhalt eines Panels nimmt die Liste die übrige Höhe und rollt in sich', async () => {
  const m = await messen(panel(500, 100));
  assert.equal(m.liste, 400);
  assert.equal(m.koerperRollt, true);
  assert.equal(m.umgebungRollt, false, 'das Panel rollt nicht daneben');
});

test('ist zu wenig Höhe übrig, behält die Liste eine brauchbare, und das Panel rollt', async () => {
  const m = await messen(panel(300, 280));
  assert.equal(m.liste, 10 * m.rem);
  assert.equal(m.umgebungRollt, true);
});

test('in einem Abschnitt mit größter Höhe rollt eine lange Liste in sich, eine kurze ist so hoch wie ihre Einträge', async () => {
  const lang = await messen(abschnitt);
  assert.ok(lang.liste < 240, String(lang.liste));
  assert.equal(lang.koerperRollt, true);
  assert.equal(lang.umgebungRollt, false, 'die Suche bleibt stehen');
  const kurz = await messen(abschnitt, { eintraege: 1 });
  assert.equal(kurz.koerperRollt, false);
  assert.ok(kurz.liste < lang.liste, `${kurz.liste} < ${lang.liste}`);
});

test('ohne tl-fill, in einem Fließbereich, ist die Liste so hoch wie ihre Einträge', async () => {
  const m = await messen('<div class="tl-stack tl-stack--column" id="umgebung"><div id="hier"></div></div>', { fuellt: false });
  assert.equal(m.koerperRollt, false);
  assert.ok(m.liste > 1000, String(m.liste));
});

test('auf Finger-Geräten rollt die Liste nicht zur Seite: die Trefffläche des Auslösers bleibt im Körper', async () => {
  await browser.emulateTouch(true);
  try {
    for (const density of ['normal', 'compact']) {
      for (const dir of ['ltr', 'rtl']) {
        await browser.goto(origin + '/src/components/list/list.spec.html');
        const koerper = await browser.evaluate(`(() => {
          document.documentElement.dataset.tlDensity = '${density}';
          document.documentElement.dir = '${dir}';
          return [...document.querySelectorAll('.tl-list__body')]
            .filter((e) => e.clientWidth > 0 && e.querySelector('.tl-list__item > .tl-button'))
            .map((e) => ({ inhalt: e.scrollWidth, sichtbar: e.clientWidth }));
        })()`);
        assert.ok(koerper.length > 0, 'das Specimen zeigt Listen mit Auslöser');
        assert.deepEqual(koerper.filter((k) => k.inhalt > k.sichtbar), [], `${density}, ${dir}`);
      }
    }
  } finally {
    await browser.emulateTouch(false);
  }
});
