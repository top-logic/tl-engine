// Rollposition der Auswahl eines `<adaptive-detail>` in einem Panel: solange das Detail sie verdeckt und nicht füllt, ist
// das Panel nur so hoch wie das Detail und die Liste darin fast ohne Höhe. Ihre Rollposition übersteht das, wenn die
// Behälter in demselben Schritt wieder füllen, in dem die Region aufgedeckt wird. Gemessen im Browser an list.spec.html,
// dessen erste Liste vielfach verlängert in das Markup gestellt wird, das TLAdaptiveDetail.tsx zeichnet.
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

const MARKUP = `<div class="tl-region" style="height: 600px"><div class="tl-panel tl-fill"><div class="tl-panel__body">
  <div class="tl-stack tl-stack--column tl-fill"><p>Hinweis</p>
    <div class="tl-adaptive-detail"><div class="tl-adaptive-detail__content tl-region">
      <div class="tl-adaptive-detail__pane tl-region" id="auswahl"><div id="hier"></div></div>
    </div></div></div></div></div></div>`;

const ROLLPOSITION = 1200;

// Rollt die Liste, öffnet das Detail und kehrt zurück; `zurueck` nennt die Schritte, zwischen denen der Browser das
// Layout berechnet. Liefert Höhe und Rollposition der Liste vorher, hinter dem Detail und danach.
async function wechseln(...zurueck) {
  await browser.goto(origin + '/src/components/list/list.spec.html');
  return browser.evaluate(`(() => {
    const liste = document.querySelector('.tl-list').cloneNode(true);
    liste.classList.add('tl-fill');
    liste.removeAttribute('style');
    const items = liste.querySelector('.tl-list__items');
    const eintrag = items.querySelector('.tl-list__item');
    items.replaceChildren(...Array.from({ length: 200 }, () => eintrag.cloneNode(true)));
    document.body.innerHTML = ${JSON.stringify(MARKUP)};
    document.querySelector('#hier').replaceWith(liste);
    const auswahl = document.querySelector('#auswahl');
    const behaelter = document.querySelectorAll('.tl-panel, .tl-stack');
    const koerper = liste.querySelector('.tl-list__body');
    const messen = () => ({ hoehe: koerper.clientHeight, rollposition: koerper.scrollTop });
    const schritte = {
      fuellen: () => behaelter.forEach((e) => e.classList.add('tl-fill')),
      aufdecken: () => { document.querySelector('#detail').remove(); auswahl.removeAttribute('data-tl-state'); },
    };

    koerper.scrollTop = ${ROLLPOSITION};
    const vorher = messen();
    auswahl.dataset.tlState = 'covered';
    behaelter.forEach((e) => e.classList.remove('tl-fill'));
    auswahl.insertAdjacentHTML('afterend',
      '<div class="tl-adaptive-detail__pane tl-region" id="detail"><div style="height: 150px"></div></div>');
    const verdeckt = messen();
    for (const schritt of ${JSON.stringify(zurueck)}) {
      schritt.split(' ').forEach((name) => schritte[name]());
      messen();
    }
    return { vorher, verdeckt, danach: messen() };
  })()`);
}

test('die verdeckte Auswahl behält ihre Rollposition, auch wenn das Detail nicht füllt', async () => {
  const m = await wechseln('aufdecken fuellen');
  assert.equal(m.vorher.rollposition, ROLLPOSITION);
  assert.ok(m.verdeckt.hoehe < m.vorher.hoehe, `${m.verdeckt.hoehe} < ${m.vorher.hoehe}`);
  assert.equal(m.verdeckt.rollposition, ROLLPOSITION);
});

test('füllen die Behälter in dem Schritt, der die Auswahl aufdeckt, bleibt ihre Rollposition', async () => {
  const m = await wechseln('aufdecken fuellen');
  assert.deepEqual(m.danach, m.vorher);
});

test('aufgedeckt, bevor die Behälter füllen, verliert die Auswahl ihre Rollposition', async () => {
  const m = await wechseln('aufdecken', 'fuellen');
  assert.equal(m.danach.hoehe, m.vorher.hoehe);
  assert.equal(m.danach.rollposition, 0);
});
