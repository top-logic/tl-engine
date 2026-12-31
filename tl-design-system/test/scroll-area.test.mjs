// Ein Rollbereich zeigt, dass sein Inhalt über eine Kante hinaus weitergeht. Gemessen im Browser an
// scroll-area.spec.html: was der Benutzer sieht, nicht, was im CSS steht.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { setTimeout as sleep } from 'node:timers/promises';
import { specimenServer } from '../tools/serve.mjs';
import { launch } from './lib/browser.mjs';

let server, browser, origin;
before(async () => {
  server = specimenServer();
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  origin = `http://127.0.0.1:${server.address().port}`;
  browser = await launch();
  await browser.viewport(1200, 900);
  await browser.goto(origin + '/src/components/scroll-area/scroll-area.spec.html');
});
after(async () => {
  try {
    await browser?.close();
  } finally {
    await new Promise((resolve) => (server ? server.close(resolve) : resolve()));
  }
});

/** Die Beispiele auf einer Fläche, je mit ihrem Rahmen im Fenster; `at` rollt das Beispiel erst ins Bild. */
const box = (surface, at) => browser.evaluate(`(() => {
  const el = document.querySelector('#${surface} [data-at="${at}"]');
  el.scrollIntoView({ block: 'center' });
  const r = el.getBoundingClientRect();
  return { x: Math.ceil(r.left), y: Math.ceil(r.top), width: 300, height: Math.floor(r.height), top: el.scrollTop, max: el.scrollHeight - el.clientHeight };
})()`);

/** Der größte Unterschied der Helligkeit zum Grund in einem Streifen von `rows` Pixeln: 0 heißt nichts zu sehen. */
async function ink(clip) {
  const png = await browser.screenshot(clip);
  return browser.evaluate(`(async () => {
    const image = new Image();
    image.src = 'data:image/png;base64,${png}';
    await image.decode();
    const canvas = Object.assign(document.createElement('canvas'), { width: image.width, height: image.height });
    const context = canvas.getContext('2d');
    context.drawImage(image, 0, 0);
    const { data } = context.getImageData(0, 0, image.width, image.height);
    let min = 255, max = 0;
    for (let i = 0; i < data.length; i += 4) { min = Math.min(min, data[i]); max = Math.max(max, data[i]); }
    return max - min;
  })()`);
}

/**
 * Wie ink(), wartet aber, bis mehr als `level` zu sehen ist, höchstens zwei Sekunden: Ein eben ins Bild gerollter
 * Bereich ist auf einem ausgelasteten Rechner in der ersten Aufnahme noch leer.
 */
async function inkAbove(level, clip) {
  const deadline = Date.now() + 2000;
  let seen = await ink(clip);
  while (seen <= level && Date.now() < deadline) {
    await sleep(50);
    seen = await ink(clip);
  }
  return seen;
}

for (const mode of ['light', 'dark']) {
  test(`der Inhalt blendet zu der Kante aus, hinter der er weitergeht (${mode})`, async () => {
    await browser.evaluate(`document.documentElement.setAttribute('data-tl-mode', '${mode}')`);
    for (const surface of ['on-layer', 'on-base', 'on-overlay']) {
      const middle = await box(surface, 'middle');
      assert.ok(middle.top > 0 && middle.top < middle.max, 'das Beispiel steht nicht in der Mitte');
      const edge = { x: middle.x, width: middle.width, height: 2 };
      // Zuerst der Inhalt: erst wenn er gezeichnet ist, sagt eine leere Kante etwas aus.
      const inside = await inkAbove(100, { ...edge, y: middle.y + Math.round(middle.height / 3), height: Math.round(middle.height / 3) });
      const above = await ink({ ...edge, y: middle.y });
      const below = await ink({ ...edge, y: middle.y + middle.height - 2 });
      assert.ok(above < 25, `${surface}: an der oberen Kante steht Inhalt (${above})`);
      assert.ok(below < 25, `${surface}: an der unteren Kante steht Inhalt (${below})`);
      assert.ok(inside > 100, `${surface}: der Inhalt dazwischen ist blass (${inside})`);
    }
  });
}

test('am Ende steht die letzte Zeile frei', async () => {
  await browser.evaluate(`document.documentElement.setAttribute('data-tl-mode', 'light')`);
  const end = await box('on-layer', 'end');
  assert.ok(end.top >= end.max - 1);
  const line = await browser.evaluate(`(() => {
    const r = document.querySelector('#on-layer [data-at="end"] p:last-child').getBoundingClientRect();
    return { y: Math.floor(r.top), height: Math.ceil(r.height) };
  })()`);
  const free = await inkAbove(150, { x: end.x, width: end.width, ...line });
  assert.ok(free > 150, `die letzte Zeile ist blass (${free})`);
});

test('die Blende fängt keinen Zeiger', async () => {
  const start = await box('on-layer', 'start');
  const hit = await browser.evaluate(`(() => {
    const el = document.querySelector('#on-layer [data-at="start"]');
    const at = document.elementFromPoint(${start.x + 20}, ${start.y + start.height - 3});
    return el.contains(at);
  })()`);
  assert.ok(hit, 'an der Kante liegt etwas über dem Inhalt');
});

test('was den Fokus erhält, rollt bis vor die Blende', async () => {
  const gap = await browser.evaluate(`(() => {
    const el = document.querySelector('#on-layer [data-at="start"]');
    const link = Object.assign(document.createElement('a'), { href: '#', textContent: 'Ein Link' });
    el.querySelector('.example__box p:last-child').append(link);
    el.scrollTop = 0;
    link.focus();
    const gap = el.getBoundingClientRect().bottom - link.getBoundingClientRect().bottom;
    link.remove();
    el.scrollTop = 0;
    return gap;
  })()`);
  assert.ok(gap >= 20, `der Link steht ${gap} px vor der Kante`);
});

test('mit erzwungenen Farben steht eine Linie an der Kante, der Text bleibt voll', async () => {
  await browser.forcedColors(true);
  try {
    const styles = await browser.evaluate(`['start', 'middle', 'end'].map((at) => {
      const el = document.querySelector('#on-layer [data-at="' + at + '"]');
      const s = getComputedStyle(el);
      const probe = document.createElement('i');
      probe.style.color = 'CanvasText';
      el.append(probe);
      const text = getComputedStyle(probe).color;
      probe.remove();
      return { mask: s.maskImage, above: s.borderTopColor === text, below: s.borderBottomColor === text, width: s.borderBottomWidth };
    })`);
    assert.deepEqual(styles.map((s) => s.mask), ['none', 'none', 'none']);
    assert.deepEqual(styles.map((s) => [s.above, s.below]), [[false, true], [true, true], [true, false]]);
    assert.deepEqual(new Set(styles.map((s) => s.width)).size, 1, 'der Platz der Linie hängt am Zustand');
  } finally {
    await browser.forcedColors(false);
  }
});
