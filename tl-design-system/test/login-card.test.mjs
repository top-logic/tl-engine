// Die Karte der Login-Seite: ihr Rand gewinnt gegen den Abstand, den ein Inset in jedem Panel hat. Gemessen im Browser
// an login-form.spec.html.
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

test('Anmeldekarte: Inhalt mit space-sm oben, space-xl seitlich und unten, bündig unter dem Titel', async () => {
  await browser.goto(origin + '/src/components/login-form/login-form.spec.html');
  const m = await browser.evaluate(`(() => {
    const px = (name) => parseFloat(getComputedStyle(document.documentElement).getPropertyValue(name)) * 16;
    const style = getComputedStyle(document.querySelector('.tl-login-card .tl-inset'));
    const left = (sel) => document.querySelector('.tl-login-card ' + sel).getBoundingClientRect().left;
    return {
      ist: [style.paddingTop, style.paddingRight, style.paddingBottom, style.paddingLeft].map(parseFloat),
      soll: [px('--tl-space-sm'), px('--tl-space-xl'), px('--tl-space-xl'), px('--tl-space-xl')],
      titel: left('.tl-titlebar__title'), inhalt: left('.tl-form-layout'),
    };
  })()`);
  assert.deepEqual(m.ist, m.soll);
  assert.equal(m.inhalt, m.titel);
});
