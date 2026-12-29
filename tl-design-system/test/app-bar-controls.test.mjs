// Die Bedienelemente der AppBar sind so hoch wie ein Bedienelement (size-control), in jeder Dichte, auch der
// Menüauslöser des Kontos mit seinem Avatar (#30935): der Avatar im Button ist size-control-sm groß. Gemessen im
// Browser an app-bar.spec.html. Links (Breadcrumb) stehen als Text in der Zeile und zählen nicht.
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

const HOEHEN = (density) => `(() => {
  document.documentElement.dataset.tlDensity = '${density}';
  const px = (name) => {
    const e = document.createElement('i');
    e.style.display = 'block';
    e.style.width = 'var(' + name + ')';
    document.body.append(e);
    const w = e.getBoundingClientRect().width;
    e.remove();
    return w;
  };
  const name = (b) => b.getAttribute('aria-label') ?? b.textContent.trim();
  const knoepfe = [...document.querySelectorAll('.tl-app-bar .tl-button:not(.tl-button--link)')]
    .filter((b) => b.getClientRects().length)
    .map((b) => [name(b), b.getBoundingClientRect().height]);
  const avatare = [...document.querySelectorAll('.tl-app-bar .tl-button .tl-avatar')]
    .map((a) => [a.textContent.trim(), a.getBoundingClientRect().height]);
  return { control: px('--tl-size-control'), sm: px('--tl-size-control-sm'), knoepfe, avatare };
})()`;

for (const density of ['normal', 'compact'])
  test(`app-bar.spec.html [${density}]: jeder Knopf ist size-control hoch, ein Avatar darin size-control-sm`, async () => {
    await browser.goto(origin + '/src/components/app-bar/app-bar.spec.html');
    const { control, sm, knoepfe, avatare } = await browser.evaluate(HOEHEN(density));
    assert.ok(knoepfe.length > 0, 'kein Knopf gefunden');
    assert.ok(avatare.length > 0, 'kein Avatar im Knopf gefunden');
    assert.deepEqual(knoepfe.filter(([, h]) => Math.abs(h - control) > 0.5).map(([n, h]) => `${n}: ${h} px statt ${control}`), []);
    assert.deepEqual(avatare.filter(([, h]) => Math.abs(h - sm) > 0.5).map(([n, h]) => `${n}: ${h} px statt ${sm}`), []);
  });
