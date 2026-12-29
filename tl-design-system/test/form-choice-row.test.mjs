// Ein Kästchen ohne eigene Beschriftung im Formularfeld (#30940): bearbeitbar wie schreibgeschützt (Haken, Strich) steht
// es auf der Mitte des Labels daneben, in einer Zeile so hoch wie ein Feld - wie ein Lesewert. Allein auf einer Textzeile
// stand es 5 px darüber. Mit Maus und auf einem Finger-Gerät, in beiden Dichten; die Zeile wird nicht höher.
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

/** Felder mit seitlichem Label: drei Kästchen (nicht angekreuzt und angekreuzt schreibgeschützt, bearbeitbar), ein Lesewert. */
const MEASURE = (density) => `(() => {
  document.documentElement.dataset.tlDensity = ${JSON.stringify(density)};
  const host = document.createElement('div');
  host.className = 'tl-form-layout';
  host.style.width = '358px';
  const field = (input) => '<div class="tl-form-field tl-form-field--side"><div class="tl-form-field__label tl-type-label">'
    + '<label class="tl-form-field__label-text">Genehmigt</label></div><div class="tl-form-field__input tl-type-body">' + input + '</div></div>';
  host.innerHTML = field('<input type="checkbox" class="tl-checkbox" aria-readonly="true">')
    + field('<input type="checkbox" class="tl-checkbox" aria-readonly="true" checked>')
    + field('<input type="checkbox" class="tl-checkbox">')
    + field('<span class="tl-field-value"><span class="tl-field-value__text">Wert</span></span>');
  document.body.prepend(host);
  const middle = (r) => (r.top + r.bottom) / 2;
  return [...host.children].map((f) => ({
    label: middle(f.querySelector('.tl-form-field__label-text').getBoundingClientRect()),
    input: middle(f.querySelector('.tl-form-field__input > *').getBoundingClientRect()),
    row: f.getBoundingClientRect().height,
  }));
})()`;

for (const touch of [false, true]) {
  for (const density of ['normal', 'compact']) {
    test(`Formularfeld [${touch ? 'Finger' : 'Maus'}, ${density}]: das Kästchen steht auf der Mitte seines Labels`, async () => {
      await browser.emulateTouch(touch);
      try {
        await browser.goto(origin + '/src/components/form/form.spec.html');
        const fields = await browser.evaluate(MEASURE(density));
        const value = fields.at(-1);
        for (const f of fields) {
          assert.ok(Math.abs(f.input - f.label) <= 0.5, `Mitte ${f.input} statt ${f.label}`);
          assert.equal(f.row, value.row, 'die Zeile ist höher als die eines Lesewerts');
        }
      } finally {
        await browser.emulateTouch(false);
      }
    });
  }
}
