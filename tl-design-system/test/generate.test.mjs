import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { generate, componentSources, expandTouchTargets, touchTarget } from '../tools/generate.mjs';
import { rulesOf, aufgeloest } from './lib/component.mjs';

const P = JSON.parse(readFileSync(new URL('../src/primitives.json', import.meta.url)));
const T = JSON.parse(readFileSync(new URL('../src/tokens.json', import.meta.url)));
const out = generate(P, T);
const prim = out['primitives.css'], tok = out['tokens.css'], base = out['base.css'];

test('primitives.css trägt jede Primitive als --tl-Variable mit ihrem Wert', () => {
  for (const g of Object.values(P)) if (typeof g === 'object')
    for (const [n, v] of Object.entries(g)) assert.ok(prim.includes(`--tl-${n}: ${v};`), n);
});

test('tokens.css enthält keinen Wert, nur var()-Referenzen', () => {
  const decls = tok.match(/--tl-[a-z0-9-]+:\s*[^;]+;/g);
  for (const d of decls) {
    if (/^--tl-(text|icon)-on-/.test(d)) continue; // erzeugte Beschriftungen tragen Hex
    assert.match(d, /:\s*var\(--tl-[a-z0-9-]+\);$/, d);
  }
});

test('jede Farbrolle steht in beiden Modi', () => {
  const light = tok.slice(0, tok.indexOf('[data-tl-mode="dark"]'));
  const dark = tok.slice(tok.indexOf('[data-tl-mode="dark"]'));
  for (const n of Object.keys(T.color.light)) {
    assert.ok(light.includes(`--tl-${n}:`), `${n} fehlt hell`);
    assert.ok(dark.includes(`--tl-${n}:`), `${n} fehlt dunkel`);
  }
});

test('die erzeugten Beschriftungen stehen als Hex in beiden Modi', () => {
  for (const mode of ['light', 'dark']) {
    const block = mode === 'light' ? tok.slice(0, tok.indexOf('[data-tl-mode="dark"]')) : tok.slice(tok.indexOf('[data-tl-mode="dark"]'));
    for (const n of Object.keys(T.derived[mode]))
      assert.match(block, new RegExp(`--tl-${n}: #[0-9A-F]{6};`), `${n} ${mode}`);
  }
});

test('hell ist der Standard, dunkel und kompakt sind Attribute', () => {
  assert.ok(tok.includes(':root,\n[data-tl-mode="light"]'));
  assert.ok(tok.includes('[data-tl-mode="dark"] {'));
  assert.ok(tok.includes('[data-tl-density="compact"] {'));
  assert.ok(!tok.includes('data-modus'), 'alte Attribute');
});

test('Dichte: der Block normal steht vor dem Block kompakt und setzt --tl-size-row', () => {
  const i = tok.indexOf('[data-tl-density="normal"] {'), j = tok.indexOf('[data-tl-density="compact"] {');
  assert.ok(i > 0 && j > i, 'normal-Block steht vor dem kompakt-Block');
  assert.match(tok.slice(i, j), /--tl-size-row:/);
});

test('color-scheme folgt dem Modus', () => {
  assert.ok(tok.includes('color-scheme: light;'));
  assert.ok(tok.includes('color-scheme: dark;'));
});

test('base.css: jede Typo-Klasse setzt fünf Eigenschaften aus Variablen', () => {
  for (const [n, k] of Object.entries(T.type)) {
    if (n.startsWith('_')) continue;
    const i = base.indexOf(`.tl-type-${n} {`);
    assert.ok(i >= 0, `.tl-type-${n} fehlt`);
    const rule = base.slice(i, base.indexOf('}', i));
    assert.ok(rule.includes(`font-family: var(--tl-font-family-${k.family})`), n);
    assert.ok(rule.includes(`font-size: var(--tl-font-size-${k.size})`), n);
    assert.ok(rule.includes(`font-weight: var(--tl-font-weight-${k.weight})`), n);
    assert.ok(rule.includes(`line-height: var(--tl-font-line-height-${k.lineHeight})`), n);
    assert.ok(rule.includes(`letter-spacing: var(--tl-font-letter-spacing-${k.tracking})`), n);
  }
});

// Regressionstest U66 (#30322): das gerechnete Ergebnis jeder Typo- und Druckklasse bleibt gleich, egal ob die Werte
// in tokens.json, in Rollen oder in Primitiven stehen. Gelesen wird dist/base.css, jedes var() bis zum Literal verfolgt.
const gerechnet = (selektor, eigenschaften) => {
  const regel = rulesOf(readFileSync(new URL('../dist/base.css', import.meta.url), 'utf8'))
    .find(([sel]) => sel.split(',').map((x) => x.trim()).includes(selektor));
  assert.ok(regel, `${selektor} fehlt in dist/base.css`);
  return Object.fromEntries(eigenschaften.map((e) => {
    const m = new RegExp(`(?:^|;|\\s)${e}:\\s*([^;]+)`).exec(regel[1]);
    assert.ok(m, `${selektor} setzt ${e} nicht`);
    return [e, aufgeloest(m[1])];
  }));
};

test('U66: Typo-Klassen rechnen weiter auf Stärke, Zeilenhöhe und Laufweite von vorher', () => {
  const soll = {
    'display': ['600', '1.25', '-0.01em'], 'heading-lg': ['600', '1.3333', '-0.005em'],
    'heading-md': ['600', '1.4', '0'], 'heading-sm': ['600', '1.5', '0'],
    'body': ['400', '1.4286', '0'], 'body-strong': ['600', '1.4286', '0'],
    'label': ['400', '1.3333', '0.01em'], 'label-strong': ['600', '1.3333', '0.01em'],
    'overline': ['400', '1.3333', '0.04em'], 'code': ['400', '1.4286', '0'],
  };
  for (const [n, [weight, lineHeight, tracking]] of Object.entries(soll))
    assert.deepEqual(gerechnet(`.tl-type-${n}`, ['font-weight', 'line-height', 'letter-spacing']),
      { 'font-weight': weight, 'line-height': lineHeight, 'letter-spacing': tracking }, n);
});

test('U66: Druckklassen rechnen weiter auf Größe, Stärke und Zeilenhöhe von vorher', () => {
  const soll = {
    title: ['18pt', '600', '1.25'], heading: ['12pt', '600', '1.35'],
    body: ['10pt', '400', '1.4'], caption: ['8pt', '400', '1.35'],
  };
  for (const [n, [size, weight, lineHeight]] of Object.entries(soll))
    assert.deepEqual(gerechnet(`.tl-print-${n}`, ['font-size', 'font-weight', 'line-height']),
      { 'font-size': size, 'font-weight': weight, 'line-height': lineHeight }, n);
});

test('U66: eine unbekannte Rolle in type oder print bricht die Erzeugung ab und nennt Klasse, Feld und Rolle', () => {
  const kopie = () => JSON.parse(JSON.stringify(T));
  const t1 = kopie(); t1.type.body.weight = 'bold';
  assert.throws(() => generate(P, t1), /type\.body.*weight.*font-weight-bold/);
  const t2 = kopie(); t2.print.title.size = 'print-huge';
  assert.throws(() => generate(P, t2), /print\.title.*size.*font-size-print-huge/);
});

test('base.css: Zahlenklasse, Fokusring, Reduced Motion, Druckklassen', () => {
  assert.ok(base.includes('.tl-nums {'));
  assert.ok(base.includes('font-variant-numeric: tabular-nums slashed-zero'));
  // Sieben Selektoren, eine Regel: der Ring am fokussierten Element, am Cursor-Element eines Behälters
  // mit aria-activedescendant (3b §3), an der Dashboard-Kachel, deren verborgener Knopf den Fokus hat (5c §6), an
  // der Fläche eines Bildfelds, deren verborgenes Dateifeld den Fokus hat, an der Hülle des scrollenden
  // Tabellenkörpers, der den Fokus hat (#30129), am Rahmen einer Tabelle, deren Raster ohne Cursor den Fokus hat, und
  // am Inhalt von tl-adaptive-detail, dessen Region den Fokus hat (#31058).
  // Die Deklaration steht genau einmal (focus.test.mjs). Dazu die eine Ausnahme: der Behälter mit Cursor zeichnet
  // kein Browser-Outline.
  assert.equal((base.match(/:focus-visible/g) ?? []).length, 8, 'ein Fokusring, sieben Selektoren, eine Ausnahme');
  assert.ok(base.includes('outline: var(--tl-focus-width) solid var(--tl-focus-ring)'));
  assert.ok(base.includes('outline-offset: var(--tl-focus-offset)'));
  assert.ok(!/:focus\b(?!-visible)/.test(base), 'kein :focus ohne -visible');
  assert.ok(base.includes('@media (prefers-reduced-motion: reduce)'));
  assert.ok(base.includes('transition-duration: 0.01ms !important'));
  assert.ok(base.includes('@media print'));
  for (const n of Object.keys(T.print).filter((k) => !k.startsWith('_'))) assert.ok(base.includes(`.tl-print-${n} {`), n);
});

test('base.css: der Body liest Grund, Text und Schrift aus Tokens', () => {
  assert.ok(base.includes('background: var(--tl-surface-base)'));
  assert.ok(base.includes('color: var(--tl-text-primary)'));
  assert.ok(base.includes('font-family: var(--tl-font-family-sans)'));
});

test('außerhalb von primitives.css steht keine Farbe und keine Dauer als Literal', () => {
  const text = tok.replace(/--tl-(text|icon)-on-[a-z0-9-]+: #[0-9A-F]{6};/g, '') + base;
  assert.equal((text.match(/#[0-9a-fA-F]{3,8}\b|\brgba?\(|\bhsla?\(/g) ?? []).length, 0, 'Farbliteral');
  assert.equal((text.replace(/0\.01ms/g, '').match(/\b\d+m?s\b/g) ?? []).length, 0, 'Dauer-Literal');
});

test('base.css führt vier Icon-Klassen mit Größe aus size-icon-*, line-height 1, quadratisch', () => {
  const base = generate(P, T)['base.css'];
  for (const s of ['glyph', 'sm', 'md', 'lg']) {
    const re = new RegExp(`\\.tl-icon-${s}\\s*\\{[^}]*font-size:\\s*var\\(--tl-size-icon-${s}\\)[^}]*\\}`);
    assert.ok(re.test(base), `.tl-icon-${s} liest nicht --tl-size-icon-${s}`);
  }
  assert.ok(/\.tl-icon-glyph, \.tl-icon-sm, \.tl-icon-md, \.tl-icon-lg\s*\{[^}]*line-height:\s*1;[^}]*width:\s*1em;[^}]*height:\s*1em;[^}]*display:\s*inline-block;/.test(base),
    'gemeinsame Regel fehlt (line-height 1, 1em-Quadrat, inline-block)');
});

test('components.css hängt jede Komponente unter src/components/**/ in Pfadreihenfolge zusammen', () => {
  const comps = componentSources(new URL('../src/components/', import.meta.url));
  assert.ok(comps.some((c) => c.name === 'button/button.css'), 'button.css fehlt');
  const out = generate(P, T, comps)['components.css'];
  assert.ok(out.startsWith('/* Generated by tl-design-system'), 'Herkunftszeile fehlt');
  assert.ok(out.includes('/* Components, one section per file under src/components/. */'), 'Kopfzeile fehlt');
  assert.ok(out.includes('/* --- button/button.css --- */'), 'Abschnittsmarke fehlt');
  assert.ok(out.includes('.tl-button {'), 'Inhalt fehlt');
  const names = comps.map((c) => c.name);
  assert.deepEqual(names, [...names].sort(), 'nicht nach Pfad sortiert');
});

test('#30477: auf dem Handy haben Felder 16 px Schrift, sonst zoomt iOS-Safari beim Antippen hinein', () => {
  // 16 px ist die Schwelle von WebKit; text-3 ist 1rem.
  assert.equal(T.measure['font-size-field-touch'], '{text-3}');
  assert.equal(parseFloat(P.measure['text-3']), 1);
  // Nach Gerät, nicht nach Maß: nur reine Finger-Geräte, in jeder Lage; Laptops mit Touchscreen haben ein Trackpad.
  const m = /@media \(hover: none\) and \(pointer: coarse\) \{\n([\s\S]*?)\n\}/.exec(base);
  assert.ok(m, 'Handy-Regel fehlt in base.css');
  // :is() nimmt die Spezifität seines stärksten Arguments (.tl-field): die Regel schlägt die Typo-Klasse am Feld,
  // die vor ihr steht.
  assert.match(m[1], /:is\(input, textarea, select, \[contenteditable\]:not\(\[contenteditable="false"\]\), \.tl-field\) \{\s*font-size: var\(--tl-font-size-field-touch\);\s*\}/);
  assert.ok(base.indexOf(m[0]) > base.indexOf('.tl-type-body {'), 'Handy-Regel muss nach den Typo-Klassen stehen');
});

test('#30630: auf reinen Finger-Geräten trägt tl-touch-target eine Trefffläche von mindestens 44 px', () => {
  // 44 px nach WCAG 2.5.5, 24 px nach WCAG 2.5.8 als untere Grenze; beide aus Primitiven.
  assert.equal(T.measure['size-touch-target'], '{height-6}');
  assert.equal(parseFloat(P.measure['height-6']) * 16, 44);
  assert.equal(T.measure['size-touch-target-min'], '{height-1}');
  assert.equal(parseFloat(P.measure['height-1']) * 16, 24);
  assert.match(tok, /--tl-size-touch-target: var\(--tl-height-6\);/);
  assert.match(tok, /--tl-size-touch-target-min: var\(--tl-height-1\);/);
  // Nur reine Finger-Geräte, wie #30477: die Klasse steht in der Handy-Regel und nirgends außerhalb.
  const touch = [...base.matchAll(/@media \(hover: none\) and \(pointer: coarse\) \{\n([\s\S]*?)\n\}/g)].map((m) => m[0]);
  const regel = touch.find((t) => t.includes('.tl-touch-target'));
  assert.ok(regel, 'Trefffläche fehlt in der Handy-Regel von base.css');
  const aussen = touch.reduce((css, t) => css.replace(t, ''), base).replace(/\/\*[\s\S]*?\*\//g, '');
  assert.ok(!aussen.includes('.tl-touch-target'), 'tl-touch-target steht außerhalb der Handy-Regel');
  // Die Lage ohne Spezifität: ein schon positioniertes Element bleibt es.
  assert.match(regel, /:where\(\.tl-touch-target\) \{\s*position: relative;\s*\}/);
  // Unsichtbar, über dem Element, je Achse um die fehlende Hälfte gewachsen; ein größeres Element wächst nicht.
  assert.match(regel, /\.tl-touch-target::after \{\s*content: "";\s*position: absolute;\s*inset: min\(0px, calc\(\(100% - var\(--tl-size-touch-target\)\) \/ 2\)\);\s*\}/);
});

test('#30630: der Marker @tl-touch-target erzeugt die Trefffläche nur in der Handy-Regel', () => {
  const css = expandTouchTargets('.tl-x { }\n/* @tl-touch-target: .tl-x__y > .tl-button */\n/* @tl-touch-target: .tl-z ::before */\n');
  const touch = [...css.matchAll(/@media \(hover: none\) and \(pointer: coarse\) \{\n([\s\S]*?)\n\}/g)];
  assert.equal(touch.length, 2, css);
  assert.match(touch[0][1], /^  :where\(\.tl-x__y > \.tl-button\) \{\s*position: relative;\s*\}\s*\.tl-x__y > \.tl-button::after \{\s*content: "";\s*position: absolute;\s*inset: min\(0px, calc\(\(100% - var\(--tl-size-touch-target\)\) \/ 2\)\);\s*\}/);
  assert.match(touch[1][1], /\.tl-z::before \{\s*content: "";/, 'ein Element mit eigenem ::after nennt ::before');
  // Außerhalb der Handy-Regel bleibt nur, was vorher dort stand.
  assert.equal(touch.reduce((rest, m) => rest.replace(m[0], ''), css), '.tl-x { }\n\n\n');
  assert.throws(() => expandTouchTargets('/* @tl-touch-target: .tl-a, .tl-b */'), /Liste/);
  // Eine Liste in :is() ist ein Selektor.
  assert.doesNotThrow(() => expandTouchTargets('/* @tl-touch-target: :is(.tl-a > .tl-button, .tl-b) */'));
});

// Review !2588: Nachbarn überlappen nicht. Zur Seite eines Geschwisters des Elements oder eines seiner Vorfahren bis drei
// Ebenen hinauf wächst die Fläche nicht; die Seiten sind logisch.
test('#30630: die Trefffläche wächst nicht zur Seite eines Nachbarn', () => {
  const regel = touchTarget('.tl-q');
  const seite = (kante) => {
    const m = new RegExp(`((?:  [^\\n]+,\\n)*  [^\\n]+) \\{\\s*inset-inline-${kante}: 0;\\s*\\}`).exec(regel);
    assert.ok(m, `keine Regel für inset-inline-${kante}: ${regel}`);
    return m[1].split(',\n').map((x) => x.trim());
  };
  assert.deepEqual(seite('start'), ['.tl-q:not(:first-child)::after', ':not(:first-child) > .tl-q::after',
    ':not(:first-child) > * > .tl-q::after', ':not(:first-child) > * > * > .tl-q::after']);
  assert.deepEqual(seite('end'), ['.tl-q:not(:last-child)::after', ':not(:last-child) > .tl-q::after',
    ':not(:last-child) > * > .tl-q::after', ':not(:last-child) > * > * > .tl-q::after']);
  assert.doesNotMatch(regel, /\b(left|right|top|bottom):/);
});

// Review !2588: ein Behälter, dessen Rand die Fläche nicht überschreiten darf, nennt den Abstand mit `within`: ein bis
// vier Maße wie bei inset (Blockanfang, Inline-Ende, Blockende, Inline-Anfang), `none` lässt eine Seite frei, `0`
// nimmt ihr das Wachsen.
test('#30630: within begrenzt die Trefffläche je Seite', () => {
  const grow = 'min(0px, calc((100% - var(--tl-size-touch-target)) / 2))';
  const max = (r) => `max(${grow}, calc(-1 * ${r}))`;
  const insets = (marker) => {
    const css = expandTouchTargets(`/* @tl-touch-target: .tl-q ${marker} */`);
    return /\.tl-q::after \{\s*content: "";\s*position: absolute;\s*([\s\S]*?)\s*\}/.exec(css)[1];
  };
  const r = 'calc(var(--tl-space-2xs) + var(--tl-border-width-sm))';
  assert.equal(insets(`within ${r}`), `inset: ${max(r)};`);
  assert.equal(insets('within 0'), 'inset: 0;');
  const bar = 'calc((var(--tl-size-bar) - 100%) / 2)';
  assert.equal(insets(`within ${bar} none`), `inset-block: ${max(bar)} ${max(bar)};\n    inset-inline: ${grow} ${grow};`);
  assert.equal(insets(`within ${bar} none ${bar} 0`), `inset-block: ${max(bar)} ${max(bar)};\n    inset-inline: 0 ${grow};`);
  assert.equal(insets('within var(--tl-space-xs) none none'), `inset-block: ${max('var(--tl-space-xs)')} ${grow};\n    inset-inline: ${grow} ${grow};`);
  assert.throws(() => expandTouchTargets('/* @tl-touch-target: .tl-q within 1 2 3 4 5 */'), /ein bis vier/);
});

test('#30630: Icon-Knopf, Toggle, sortierbare Spaltenbeschriftung und Brotkrumenglied tragen die Trefffläche', () => {
  const comps = generate(P, T, componentSources(new URL('../src/components/', import.meta.url)))['components.css'];
  for (const sel of ['.tl-button--icon', '.tl-toggle', '.tl-table__sort', '.tl-breadcrumb__entry > .tl-button']) {
    const regel = `@media (hover: none) and (pointer: coarse) {\n  :where(${sel}) {\n    position: relative;\n  }\n  ${sel}::after {`;
    assert.ok(comps.includes(regel), `${sel}: Trefffläche fehlt`);
  }
  // Der Griff der Spaltenbreite: 44 px über die volle Höhe, nur auf Finger-Geräten (#30940).
  assert.match(comps, /@media \(hover: none\) and \(pointer: coarse\) \{\s*\.tl-table__resize \{\s*width: var\(--tl-size-touch-target\);\s*\}/);
  // Kein Marker bleibt stehen.
  assert.ok(!comps.includes('@tl-touch-target:'), 'Marker nicht ersetzt');
});
