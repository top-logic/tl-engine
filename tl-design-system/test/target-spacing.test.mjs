// Abstand kleiner Trefferflächen in der Dichte kompakt (#30935, WCAG 2.5.8). Kompakt ist size-control-sm 20 px, unter
// den 24 px der Regel; dann gilt ihre Ausnahme für den Abstand: um die Mitte jedes zu kleinen Ziels liegt ein Kreis von
// 24 px, und er schneidet weder den Kreis eines anderen zu kleinen Ziels noch ein anderes Ziel. Gemessen im Browser an
// jeder Specimen-Seite, an den kleinen Bedienelementen (tl-button--sm, tl-toggle, Entfernen der Kapsel) gegen jeden
// Knopf daneben. Ein Knopf, der in einem anderen liegt (Entfernen im Chip, dessen Hülle selbst kein Knopf ist), zählt
// nicht als Nachbar seines Vorfahren.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync } from 'node:fs';
import { specimenServer } from '../tools/serve.mjs';
import { launch } from './lib/browser.mjs';

const COMPONENTS = new URL('../src/components/', import.meta.url);
const PAGES = readdirSync(COMPONENTS, { withFileTypes: true })
  .filter((d) => d.isDirectory())
  .flatMap((d) => readdirSync(new URL(`${d.name}/`, COMPONENTS)).filter((f) => f.endsWith('.spec.html'))
    .map((f) => `/src/components/${d.name}/${f}`));

/** Durchmesser des Kreises aus WCAG 2.5.8. */
const CIRCLE = 24;

const MEASURE = `(() => {
  document.documentElement.dataset.tlDensity = 'compact';
  for (const a of document.getAnimations()) if (a instanceof CSSTransition) a.finish();
  const SMALL = '.tl-button--sm, .tl-toggle, .tl-chip__remove';
  const TARGET = SMALL + ', .tl-button';
  const name = (e) => e.tagName.toLowerCase() + [...e.classList].filter((c) => c.startsWith('tl-')).map((c) => '.' + c).join('')
    + (e.getAttribute('aria-label') ? '[' + e.getAttribute('aria-label') + ']' : '');
  const visible = (e) => { const r = e.getBoundingClientRect(); const s = getComputedStyle(e);
    return r.width >= 1 && r.height >= 1 && s.visibility !== 'hidden' && !e.closest('[hidden], [inert]'); };
  const targets = [...document.querySelectorAll(TARGET)].filter(visible).map((e) => ({ e, r: e.getBoundingClientRect() }));
  const R = ${CIRCLE} / 2;
  const findings = [];
  let small = 0;
  for (const u of targets) {
    if (!u.e.matches(SMALL) || (u.r.width >= ${CIRCLE} - 0.5 && u.r.height >= ${CIRCLE} - 0.5)) continue;
    small++;
    const cx = u.r.left + u.r.width / 2, cy = u.r.top + u.r.height / 2;
    for (const v of targets) {
      if (v.e === u.e || v.e.contains(u.e) || u.e.contains(v.e)) continue;
      const vSmall = v.e.matches(SMALL) && (v.r.width < ${CIRCLE} - 0.5 || v.r.height < ${CIRCLE} - 0.5);
      let d;
      if (vSmall) {
        // Kreis gegen Kreis: die Mitten liegen mindestens einen Durchmesser auseinander.
        d = Math.hypot(cx - (v.r.left + v.r.width / 2), cy - (v.r.top + v.r.height / 2)) - 2 * R;
      } else {
        // Kreis gegen Ziel: der nächste Punkt des Ziels liegt mindestens einen Radius von der Mitte.
        const nx = Math.max(v.r.left, Math.min(cx, v.r.right)), ny = Math.max(v.r.top, Math.min(cy, v.r.bottom));
        d = Math.hypot(cx - nx, cy - ny) - R;
      }
      if (d < -0.5) findings.push(name(u.e) + ' gegen ' + name(v.e) + ': ' + (-d).toFixed(1) + ' px zu nah');
    }
  }
  return { small, findings: [...new Set(findings)] };
})()`;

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

test('kompakt: die Kreise von 24 px um kleine Ziele schneiden weder einander noch einen Knopf daneben', async () => {
  const findings = [];
  let small = 0;
  for (const page of PAGES) {
    await browser.goto(origin + page);
    const r = await browser.evaluate(MEASURE);
    small += r.small;
    findings.push(...r.findings.map((f) => `${page}: ${f}`));
  }
  // Misst der Test kein kleines Ziel, prüft er nichts.
  assert.ok(small > 50, `nur ${small} kleine Ziele gemessen`);
  assert.deepEqual(findings, []);
});
