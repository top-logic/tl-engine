// Jedes Bedienelement mit Text trägt die Schrift einer Typo-Rolle, nie die Vorgabe des Browsers (#30935). Chrome gibt
// button, input, select und textarea 13.333px; ein Element ohne Typo-Klasse und ohne Reset fiele darauf zurück und
// folgte weder der Dichte noch dem Theme. Gemessen im Browser an jeder Specimen-Seite, in beiden Dichten: die berechnete
// Schriftgröße des Texts in jedem sichtbaren Bedienelement ist eine der Größen, die die Tokens --tl-font-size-* in
// dieser Dichte ergeben. Das Gerüst der Specimen-Seite (ohne tl-Klasse im Vorfahren) gehört nicht zum Paket.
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

const MEASURE = (density) => `(() => {
  document.documentElement.dataset.tlDensity = ${JSON.stringify(density)};
  // Die Größen der Rollen in dieser Dichte, über ein Probe-Element gerechnet.
  const sizes = new Set();
  const root = getComputedStyle(document.documentElement);
  for (const sheet of document.styleSheets) {
    let rules; try { rules = sheet.cssRules; } catch { continue; }
    for (const r of rules) for (const p of (r.style ?? [])) {
      // Die Druckrollen stehen in pt; 10pt sind genau die 13.333px des Browsers, und ein Bedienelement druckt man nicht.
      if (!p.startsWith('--tl-font-size-') || p.startsWith('--tl-font-size-print-')) continue;
      const e = document.createElement('i'); e.style.fontSize = 'var(' + p + ')'; document.body.append(e);
      sizes.add(getComputedStyle(e).fontSize); e.remove();
    }
  }
  const CONTROLS = 'button, input:not([type=checkbox], [type=radio], [type=range], [type=color], [type=file], [type=hidden]), select, textarea, '
    + 'a[href], [role=button], [role=tab], [role=option], [role=menuitem], [role=menuitemradio], [role=menuitemcheckbox], [role=treeitem], [role=combobox]';
  const name = (e) => e.tagName.toLowerCase() + [...e.classList].filter((c) => c.startsWith('tl-')).map((c) => '.' + c).join('');
  const findings = [];
  let measured = 0;
  // Gemessen wird, was als Text erscheint: am Eingabefeld das Feld, sonst das Element um jeden Textknoten im
  // Bedienelement (eine Typo-Klasse an einem Kind gilt). Verborgen für das Auge (tl-visually-hidden) ist kein Text.
  const check = (e) => {
    measured++;
    const fs = getComputedStyle(e).fontSize;
    if (!sizes.has(fs)) findings.push(name(e) + ': ' + fs + ' (Rollen: ' + [...sizes].sort().join(', ') + ')');
  };
  for (const e of document.querySelectorAll(CONTROLS)) {
    if (!e.getClientRects().length || !e.parentElement?.closest('[class*="tl-"]') || e.closest('.tl-visually-hidden')) continue;
    if (/^(input|select|textarea)$/i.test(e.tagName)) { check(e); continue; }
    const walk = document.createTreeWalker(e, NodeFilter.SHOW_TEXT);
    const parents = new Set();
    for (let t = walk.nextNode(); t; t = walk.nextNode())
      if (t.textContent.trim() && t.parentElement.getClientRects().length && !t.parentElement.closest('.tl-visually-hidden'))
        parents.add(t.parentElement);
    parents.forEach(check);
  }
  return { measured, findings: [...new Set(findings)] };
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

test('jedes Bedienelement mit Text hat die Schrift einer Typo-Rolle, nie die des Browsers — jede Specimen-Seite, beide Dichten', async () => {
  const findings = [];
  let measured = 0;
  for (const page of PAGES) {
    await browser.goto(origin + page);
    for (const density of ['normal', 'compact']) {
      const r = await browser.evaluate(MEASURE(density));
      measured += r.measured;
      findings.push(...r.findings.map((f) => `${page} [${density}] ${f}`));
    }
  }
  assert.ok(measured > 500, `nur ${measured} Bedienelemente gemessen`);
  assert.deepEqual(findings, []);
});
