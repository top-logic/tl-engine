// Füllender Inhalt auf einem niedrigen Bildschirm (#30940): ein Dokument oder eine Tabelle unter Formularzeilen, im
// Panel einer Region unter der AppBar eines Telefons im Querformat (640 x 360). Der füllende Inhalt behält eine
// brauchbare Höhe, der Körper des Panels scrollt, und nach dem Scrollen steht der Inhalt ganz im Blick. Auf einem hohen
// Bildschirm füllt er wie zuvor den Rest, und nichts scrollt. Gemessen an layout.spec.html.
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

const MESSE = (id) => `(() => {
  const region = document.getElementById('${id}');
  region.scrollIntoView();
  const body = region.querySelector('.tl-panel__body');
  const filling = region.querySelector('.low-filling');
  const rem = parseFloat(getComputedStyle(document.documentElement).fontSize);
  const min = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--tl-size-11')) * rem;
  const before = { height: filling.getBoundingClientRect().height, scrolls: body.scrollHeight > body.clientHeight + 0.5 };
  body.scrollTop = body.scrollHeight;
  const b = body.getBoundingClientRect(), f = filling.getBoundingClientRect();
  const r = region.getBoundingClientRect();
  return { ...before, inView: f.top >= b.top - 0.5 && f.bottom <= b.bottom + 0.5, bodyHeight: b.height,
    inRegion: b.bottom <= r.bottom + 0.5, min,
    crumbs: region.querySelector('.tl-inset:has(> .tl-breadcrumb)')?.getBoundingClientRect().height ?? 0,
    touch: parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--tl-size-touch-target')) * rem,
    ring: ['--tl-focus-width', '--tl-focus-offset'].map((p) => parseFloat(getComputedStyle(document.documentElement).getPropertyValue(p))).reduce((a, b) => a + b) };
})()`;

for (const [id, what] of [['low-document', 'ein Dokument'], ['low-table', 'eine Tabelle']]) {
  test(`Niedriger Bildschirm (640 x 360): ${what} unter Formularzeilen behält eine brauchbare Höhe, der Körper scrollt`, async () => {
    await browser.viewport(640, 360);
    try {
      await browser.goto(origin + '/src/components/layout/layout.spec.html');
      const m = await browser.evaluate(MESSE(id));
      assert.ok(m.height >= m.min - 0.5,
        `${what} ist nur ${m.height} px hoch`);
      assert.ok(m.scrolls, 'der Körper des Panels scrollt nicht');
      assert.ok(m.inRegion, 'das Panel läuft über die Region hinaus');
      assert.ok(m.inView, `nach dem Scrollen steht ${what} nicht ganz im Körper (${m.height} px in ${m.bodyHeight} px)`);
      // Die Zeile mit dem Sprung zurück über dem Panel ist so hoch wie er samt dem Raum seines Fokusrings.
      if (m.crumbs) assert.ok(m.crumbs <= m.touch + 2 * m.ring + 0.5, `die Zeile des Sprungs zurück ist ${m.crumbs} px hoch`);
    } finally {
      await browser.viewport();
    }
  });
}

test('Sehr niedriger Bildschirm (640 x 240): ist der Körper niedriger als das Minimum, ist das Dokument so hoch wie er und steht nach dem Scrollen ganz im Blick', async () => {
  await browser.viewport(640, 240);
  try {
    await browser.goto(origin + '/src/components/layout/layout.spec.html');
    const m = await browser.evaluate(MESSE('low-document'));
    assert.ok(m.bodyHeight < m.min, `das Specimen soll einen Körper unter dem Minimum zeigen: ${m.bodyHeight} px`);
    assert.ok(m.scrolls, 'der Körper des Panels scrollt nicht');
    assert.ok(m.inView, `nach dem Scrollen steht das Dokument nicht ganz im Körper (${m.height} px in ${m.bodyHeight} px)`);
    assert.ok(m.height >= m.bodyHeight - 0.5, `das Dokument ist nur ${m.height} px hoch`);
  } finally {
    await browser.viewport();
  }
});

test('Hoher Bildschirm (1280 x 800): das Dokument füllt den Rest des Körpers, nichts scrollt', async () => {
  await browser.viewport(1280, 800);
  try {
    await browser.goto(origin + '/src/components/layout/layout.spec.html');
    const m = await browser.evaluate(MESSE('low-document'));
    assert.equal(m.scrolls, false, 'der Körper scrollt, obwohl alles hineinpasst');
    assert.ok(m.height > 2 * m.min, `das Dokument füllt nicht: ${m.height} px`);
  } finally {
    await browser.viewport();
  }
});
