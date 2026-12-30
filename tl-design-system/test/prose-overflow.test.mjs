// Fließtext, in dem etwas breiter ist als der Text (#31022): eine Tabelle und ein Code-Block rollen in sich, der Text
// und die Seite bleiben stehen.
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

test('Prose, 360 px breit: eine breite Tabelle und ein breiter Code-Block rollen in sich', async () => {
  await browser.goto(origin + '/src/components/prose/prose.spec.html');
  const m = await browser.evaluate(`(() => {
    const prose = document.querySelector('.tl-prose');
    prose.style.width = '360px';
    const word = 'einSehrLangerNameOhneTrennstelle';
    prose.innerHTML = '<p>Text</p><table><tr>' + ('<td>' + word + '</td>').repeat(5) + '</tr></table>'
      + '<pre><code>' + word.repeat(5) + '</code></pre><table id="small"><tr><td>a</td><td>b</td></tr></table>';
    const [wide, small] = prose.querySelectorAll('table');
    const pre = prose.querySelector('pre');
    const scrolls = (e) => e.scrollWidth > e.clientWidth && getComputedStyle(e).overflowX === 'auto';
    const right = prose.getBoundingClientRect().right;
    return {
      prose: prose.scrollWidth - prose.clientWidth, table: scrolls(wide), pre: scrolls(pre), small: scrolls(small),
      outside: [wide, pre].filter((e) => e.getBoundingClientRect().right > right + 0.5).length,
      smallWidth: small.getBoundingClientRect().width,
    };
  })()`);
  assert.equal(m.prose, 0, `der Text ist ${m.prose} px breiter als sein Behälter`);
  assert.equal(m.outside, 0, 'Tabelle oder Code-Block ragt über den Text hinaus');
  assert.equal(m.table, true, 'die breite Tabelle rollt nicht in sich');
  assert.equal(m.pre, true, 'der breite Code-Block rollt nicht in sich');
  assert.equal(m.small, false, 'eine schmale Tabelle rollt');
  assert.ok(m.smallWidth < 180, 'eine schmale Tabelle ist breiter als ihr Inhalt');
});
