import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { readComponent, colorVarsOf, declarationsOf, specimenProblems, missingInContract, componentCssFiles, declarationsOfAll, contrastProblems, rulesOf } from './lib/component.mjs';
import { declarations } from '../tools/lib/css.mjs';
import { resolve } from '../tools/resolve.mjs';
import { lint } from '../tools/lint-css.mjs';

const T = JSON.parse(readFileSync(new URL('../src/tokens.json', import.meta.url)));
const css = readComponent('choice', 'choice.css');

test('drei Maße der Auswahl sind Tokens der Skala und folgen nicht der Dichte', () => {
  assert.equal(T.measure['size-choice'], '{size-4}');
  assert.equal(T.measure['size-switch'], '{size-7}');
  assert.equal(T.measure['size-switch-knob'], '{size-3}');
  for (const d of Object.values(T.density)) for (const k of ['size-choice', 'size-switch', 'size-switch-knob']) assert.ok(!(k in d), k);
});

test('choice.css liest genau diese Farbrollen', () => {
  assert.deepEqual(colorVarsOf(css), [
    'border-control', 'border-disabled', 'border-emphasis', 'border-interactive', 'focus-offset', 'icon-secondary',
    'status-error-border', 'status-warning-border', 'surface-brand', 'surface-brand-active', 'surface-brand-hover', 'surface-brand-subtle',
    'surface-disabled', 'surface-field', 'surface-interactive-active', 'surface-interactive-strong', 'surface-state-active', 'surface-state-hover', 'text-disabled', 'text-on-brand',
    'text-on-brand-active', 'text-on-brand-hover', 'text-primary', 'text-secondary',
  ]);
});

test('wer welchen Hof liest: die Fläche der Option -hover-strong, die Marken -hover', () => {
  const layout = readComponent('layout', 'layout.css');
  assert.deepEqual(layout.match(/var\(--tl-surface-state-[a-z-]+\)/g)?.sort(),
    ['var(--tl-surface-state-hover-strong)'], 'ein Leser, ein Selektor für Eintrag und Spalte');
  assert.doesNotMatch(css, /surface-state-hover-strong/);
  assert.match(css, /var\(--tl-surface-state-hover\)/);
});

test('der Hof der Flächen ist als Hof erlaubt und als Fläche, Rand oder Text verboten', () => {
  const known = new Set(['--tl-surface-state-hover-strong', '--tl-space-2xs', '--tl-border-width-md']);
  const rolle = 'var(--tl-surface-state-hover-strong)';
  assert.deepEqual(lint(`.tl-item:hover { box-shadow: 0 0 0 var(--tl-space-2xs) ${rolle}; }`, { known, file: 'x.css' }), []);
  for (const [p, v] of [['background', rolle], ['border-color', rolle], ['color', rolle],
    ['box-shadow', `inset 0 0 0 var(--tl-border-width-md) ${rolle}`]])
    assert.ok(lint(`.tl-item { ${p}: ${v}; }`, { known, file: 'x.css' }).length >= 1, `${p}: ${v}`);
});

test('Auswahlmarken zeigen einen Hof: Zeigen und Drücken, an der Marke und am Label, nie deaktiviert oder schreibgeschützt', () => {
  const W = ':where(:not(:disabled):not([aria-readonly="true"]))';
  const AUSDEHNUNG = 'calc((var(--tl-size-control) - var(--tl-size-choice)) / 2)';
  const regeln = css.replace(/\/\*[\s\S]*?\*\//g, '');
  for (const [zustand, rolle] of [['hover', 'surface-state-hover'], ['active', 'surface-state-active']]) {
    for (const marke of ['.tl-checkbox', '.tl-radio']) {
      for (const s of [`${marke}${W}:${zustand}`, `:where(.tl-choice:${zustand}) ${marke}${W}`]) {
        // Die Marke trägt unter demselben Selektor auch den Rand beim Zeigen: alle Blöcke lesen.
        const d = declarations(css).filter((x) => x.selector.split(',').map((y) => y.trim()).includes(s))
          .map((x) => `${x.property}: ${x.value}`).join(';');
        assert.ok(d, `Hof fehlt: ${s}`);
        assert.ok(d.includes(`box-shadow: 0 0 0 ${AUSDEHNUNG} var(--tl-${rolle})`), `${s}: Hof nicht aus ${rolle}`);
      }
    }
  }
  // Drücken steht nach Zeigen; das Label liegt in :where, damit Drücken an der Marke das Zeigen am Label schlägt.
  assert.ok(regeln.indexOf('var(--tl-surface-state-hover)') < regeln.indexOf('var(--tl-surface-state-active)'));
  const schatten = declarations(css).filter((d) => d.property === 'box-shadow');
  assert.equal(schatten.length, 2, 'genau zwei Hof-Regeln');
  for (const d of schatten) {
    for (const s of d.selector.split(',').map((x) => x.trim())) {
      assert.ok(s.includes(W), `Hof ohne Wächter: ${s}`);
      assert.doesNotMatch(s, /focus|::after|::before|segment|chip/, `Hof an falscher Stelle: ${s}`);
    }
  }
  // Der Schalter trägt den Hof an der Spur (der Marke selbst), nicht am Knopf: der Hof folgt der Form der Marke.
  assert.doesNotMatch(declarationsOfAll(css, '.tl-checkbox--switch:where(:not([aria-readonly="true"]))::after'), /box-shadow/);
  assert.match(declarationsOf(css, '.tl-checkbox') ?? '', /transition:\s*box-shadow var\(--tl-duration-fast\) var\(--tl-easing-standard\)/);
});

test('der Hof gehört nur den Auswahlmarken: kein anderer Block liest ihn', () => {
  const hits = [];
  for (const [name, text] of componentCssFiles())
    for (const d of declarations(text))
      // Ausnahme 07.10.: der Toggle zeigt mit dem Schleier als Fläche (kein Hof, toggle.css; Lint SCHICHT_FLAECHE).
      // Ausnahme 16.10. (Q24): eine auswählbare Option (tl-item, tl-columns__column mit role=option) ist eine
      // Auswahlmarke — sie zeigt beim Zeigen den Hof.
      // Ausnahme 17.10. (Welle 5a): ein Swatch ist eine Auswahlmarke — Feldknopf und Palettenzelle (Option)
      // zeigen beim Zeigen den halo.
      // Ausnahme 17.10. (Welle 5a): der Daumen des Sliders ist eine Marke.
      if (/surface-state-/.test(d.value) && name !== 'choice/choice.css' && name !== 'toggle/toggle.css' && name !== 'layout/layout.css' && name !== 'swatch/swatch.css' && name !== 'slider/slider.css') hits.push(`${name}:${d.line} ${d.selector}`);
  assert.deepEqual(hits, []);
});

test('der Hof reicht über den Fokusring hinaus, in jeder Dichte: der Ring liegt ganz auf dem Hof', () => {
  const P = JSON.parse(readFileSync(new URL('../src/primitives.json', import.meta.url)));
  const R = resolve(P, T);
  const rem = (v) => (v.endsWith('rem') ? parseFloat(v) * 16 : parseFloat(v));
  const choice = rem(R.measure['size-choice']);
  const ring = rem(R.measure['focus-offset']) + rem(R.measure['focus-width']);
  for (const [dichte, d] of Object.entries(R.density)) {
    const hof = (rem(d['size-control']) - choice) / 2;
    assert.ok(hof >= ring, `${dichte}: Hof ${hof} px < Ring ${ring} px`);
  }
});

test('Kästchen und Kreis zeichnen sich selbst, ohne Bild und ohne accent-color', () => {
  assert.match(declarationsOf(css, '.tl-checkbox') ?? '', /appearance:\s*none/);
  assert.doesNotMatch(css, /accent-color|url\(/);
  assert.match(declarationsOf(css, '.tl-checkbox:checked') ?? '', /surface-brand/);
  assert.ok(declarationsOf(css, '.tl-checkbox:indeterminate'), 'gemischter Zustand fehlt');
  assert.ok(declarationsOf(css, '.tl-radio:checked::after'), 'Punkt des Radio fehlt');
});

test('umrandet: angekreuzt und gemischt ohne Fläche, Marke in der Markenfarbe, schreibgeschützt ausgenommen', () => {
  const W = ':where(:not([aria-readonly="true"]))';
  for (const z of [':checked', ':indeterminate'])
    assert.match(declarationsOf(css, `.tl-checkbox--outlined${W}${z}`) ?? '', /background:\s*var\(--tl-surface-field\)/, z);
  assert.match(declarationsOf(css, `.tl-checkbox--outlined${W}:checked::after`) ?? '', /border-color:\s*var\(--tl-surface-brand\)/);
  assert.match(declarationsOf(css, `.tl-checkbox--outlined${W}:indeterminate::after`) ?? '', /background:\s*var\(--tl-surface-brand\)/);
  // Gleiche Spezifität wie die gefüllte Marke: später, damit die Fläche weicht; Deaktiviert steht danach.
  const regeln = css.replace(/\/\*[\s\S]*?\*\//g, '');
  const umrandet = regeln.indexOf(`.tl-checkbox--outlined${W}:checked,`);
  assert.ok(umrandet > regeln.indexOf('.tl-checkbox:checked,'), 'umrandet steht vor angekreuzt');
  assert.ok(umrandet < regeln.indexOf('.tl-checkbox:disabled,'), 'umrandet steht nach deaktiviert');
  for (const z of [':checked', ':indeterminate'])
    assert.match(declarationsOf(css, `.tl-checkbox--outlined:disabled${z}`) ?? '', /background:\s*var\(--tl-surface-disabled\)/, z);
});

test('gewählt ist ein Attribut: aria-checked am Segment, aria-pressed am Chip', () => {
  assert.match(declarationsOf(css, '.tl-segmented__segment[aria-checked="true"]') ?? '', /surface-brand-subtle/);
  assert.match(declarationsOf(css, '.tl-segmented__segment[aria-pressed="true"]') ?? '', /surface-brand-subtle/);
  assert.doesNotMatch(css, /__marker|--selected/);
});

test('ein gewählter Chip sieht aus wie ein angekreuztes Kästchen: die Marke als Fläche', () => {
  const d = declarationsOf(css, '.tl-chip[aria-pressed="true"]') ?? '';
  assert.match(d, /background:\s*var\(--tl-surface-brand\)/);
  assert.match(d, /color:\s*var\(--tl-text-on-brand\)/);
  const zeigen = declarationsOf(css, '.tl-chip[aria-pressed="true"]:where(:not(:disabled)):hover') ?? '';
  assert.match(zeigen, /background:\s*var\(--tl-surface-brand-hover\)/);
  assert.match(zeigen, /color:\s*var\(--tl-text-on-brand-hover\)/);
  assert.match(declarationsOf(css, '.tl-chip:disabled[aria-pressed="true"]') ?? '', /background:\s*var\(--tl-border-disabled\)/);
  // Die Prüfzustände der Gruppe treffen nur ungewählte Chips — ein gewählter trägt die Marke.
  const regeln = css.replace(/\/\*[\s\S]*?\*\//g, '');
  const gruppe = [...regeln.matchAll(/\.tl-chip-group\[data-tl-state[^\]]*\] \.tl-chip[^,{]*/g)].map((m) => m[0].trim());
  assert.equal(gruppe.length, 2, 'Warnung und Fehler der Chip-Gruppe');
  for (const g of gruppe) assert.ok(g.includes(':not([aria-pressed="true"])'), `Gruppenregel trifft gewählte Chips: ${g}`);
  // role="group" erlaubt kein aria-invalid: die Chip-Gruppe liest es nicht.
  assert.doesNotMatch(regeln, /\.tl-chip-group\[aria-invalid/);
});

test('schreibgeschützt ist nicht deaktiviert: aria-readonly, Zeiger default, kein Zeigen', () => {
  assert.match(declarationsOf(css, '.tl-checkbox[aria-readonly="true"]') ?? '', /cursor:\s*default/);
  assert.match(declarationsOf(css, '.tl-radio[aria-readonly="true"]') ?? '', /cursor:\s*default/);
  assert.match(declarationsOf(css, '.tl-choice:has([aria-readonly="true"])') ?? '', /cursor:\s*default/);
  // Kein Deaktiviert-Grau am schreibgeschützten Wert.
  const regeln = rulesOf(css).filter(([s]) => s.includes('aria-readonly="true"]')).map(([, d]) => d).join(';');
  assert.doesNotMatch(regeln, /disabled/);
});

// #29966: ein schreibgeschütztes Boolean-Feld erscheint als Wert wie tl-field-value, nicht als Bedienelement.
const RO = '.tl-checkbox[aria-readonly="true"]';

test('ein schreibgeschütztes Kästchen ist ein Wert: kein Rahmen, keine Fläche, über angekreuzt und gemischt', () => {
  const d = declarationsOf(css, RO) ?? '';
  assert.match(d, /border-color:\s*transparent/);
  assert.match(d, /background:\s*transparent/);
  // Gleiche Spezifität (0,2,0) wie :checked und :indeterminate, die die Marke als Fläche setzen: die Regel
  // muss später stehen, um sie zu schlagen.
  const regeln = css.replace(/\/\*[\s\S]*?\*\//g, '');
  const ro = regeln.indexOf(`${RO} {`);
  assert.ok(ro > regeln.indexOf('.tl-checkbox:checked,'), 'schreibgeschützt steht vor angekreuzt');
  assert.ok(ro > regeln.indexOf('.tl-checkbox[aria-invalid="true"]'), 'schreibgeschützt steht vor dem Fehlerrand');
  // Das Radio bleibt eine Marke: Auswahlfelder zeigen ihren Lesewert als Text.
  assert.doesNotMatch(declarationsOf(css, '.tl-radio[aria-readonly="true"]') ?? '', /border|background/);
});

test('schreibgeschützt: Haken in text-primary, Strich in text-secondary, ohne Wert nichts', () => {
  const haken = declarationsOf(css, `${RO}:checked::after`) ?? '';
  assert.match(haken, /border-color:\s*var\(--tl-text-primary\)/);
  // Der Haken ist der des Kästchens (Bau in behaelter.test.mjs), nur die Farbe wechselt.
  assert.doesNotMatch(haken, /width|height|transform/);
  const strich = declarationsOf(css, `${RO}:not(:checked, :indeterminate)::after`) ?? '';
  assert.match(strich, /content:\s*""/);
  assert.match(strich, /background:\s*var\(--tl-text-secondary\)/);
  assert.match(strich, /height:\s*var\(--tl-border-width-md\)/);
  assert.doesNotMatch(strich, /(^|;)\s*border(-[a-z]+)?:/);
  // Ohne Wert (gemischt, triState) kein Strich und keine Marke: wie ein leerer Lesewert.
  assert.match(declarationsOf(css, `${RO}:indeterminate::after`) ?? '', /content:\s*none/);
  // Spezifität (0,3,1) über :indeterminate::after (0,2,1): der gemischte Balken der Marke verschwindet.
  assert.ok(css.indexOf(`${RO}:indeterminate::after`) > css.indexOf('.tl-checkbox:indeterminate::after'));
});

test('ein schreibgeschützter Schalter ist ein Wert wie das Kästchen: Spur und Knopf nur bedienbar', () => {
  const W = ':where(:not([aria-readonly="true"]))';
  for (const s of [`.tl-checkbox--switch${W}`, `.tl-checkbox--switch${W}::after`, `.tl-checkbox--switch${W}:checked::after`])
    assert.ok(declarationsOf(css, s), `Schalterregel ohne Wächter: ${s}`);
  // Keine Regel zeichnet den Schalter ohne den Wächter.
  for (const [sel] of rulesOf(css))
    for (const s of sel.split(/,(?![^(]*\))/).map((x) => x.trim()))
      if (s.startsWith('.tl-checkbox--switch')) assert.ok(s.startsWith(`.tl-checkbox--switch${W}`), `Schalter ohne Wächter: ${s}`);
});

test('Haken und Strich halten auf jedem Grund eines Lesewerts den Kontrast, hell und dunkel', () => {
  const P = JSON.parse(readFileSync(new URL('../src/primitives.json', import.meta.url)));
  const R = resolve(P, T);
  // Der Lesewert steht im Formular auf dem Grund, auf Panels, verschachtelt, im Dialog, und in der Zelle einer
  // gezeigten oder gewählten Zeile. Haken und Strich sind Grafik: 3:1 (WCAG 1.4.11).
  const gruende = ['surface-base', 'surface-layer', 'surface-layer-nested', 'surface-overlay',
    'surface-interactive-hover', 'surface-selected', 'surface-selected-hover'];
  const paare = ['text-primary', 'text-secondary'].flatMap((fg) => gruende.map((bg) => ({ fg, bg, soll: 3.0 })));
  for (const mode of ['light', 'dark']) assert.deepEqual(contrastProblems(R, mode, paare), []);
});

test('Fehler an Gruppen: aria-invalid an radiogroup, data-tl-state an group', () => {
  assert.ok(declarationsOf(css, '.tl-choice-group[aria-invalid="true"] .tl-radio:not(:disabled)'), 'radiogroup-Fehler fehlt');
  assert.ok(declarationsOf(css, '.tl-segmented[aria-invalid="true"]'), 'Segmente als radiogroup');
  assert.ok(declarationsOf(css, '.tl-chip-group[data-tl-state~="error"] .tl-chip:not(:disabled):not([aria-pressed="true"])'), 'Chip-Gruppe (role=group) fehlt');
  // Ohne Kommentare vergleichen; je Block steht die Warnung vor dem Fehler, damit der Fehler gewinnt.
  const regeln = css.replace(/\/\*[\s\S]*?\*\//g, '');
  for (const [b, f] of [['.tl-checkbox', 'aria-invalid="true"'], ['.tl-choice-group', 'aria-invalid="true"'],
    ['.tl-segmented', 'aria-invalid="true"'], ['.tl-chip-group', 'data-tl-state~="error"']]) {
    const warnung = regeln.indexOf(`${b}[data-tl-state~="warning"]`);
    const fehler = regeln.indexOf(`${b}[${f}]`);
    assert.ok(warnung >= 0, `${b}[data-tl-state~="warning"] fehlt`);
    assert.ok(fehler >= 0, `${b}[${f}] fehlt`);
    assert.ok(warnung < fehler, `${b}: Warnung muss vor dem Fehler stehen, damit der Fehler gewinnt`);
  }
});

test('Deaktiviert schlägt Fehler und Warnung, und Deaktiviertes zeigt kein Zeigen', () => {
  for (const s of ['.tl-choice-group[data-tl-state~="warning"] .tl-radio:not(:disabled)',
    '.tl-choice-group[aria-invalid="true"] .tl-radio:not(:disabled)',
    '.tl-chip-group[data-tl-state~="warning"] .tl-chip:not(:disabled):not([aria-pressed="true"])',
    '.tl-chip-group[data-tl-state~="error"] .tl-chip:not(:disabled):not([aria-pressed="true"])'])
    assert.ok(declarationsOf(css, s), `Gruppenregel ohne :not(:disabled): ${s}`);
  // Keine Gruppenregel eines Prüfzustands trifft ein Kind ohne Wächter.
  const regeln = css.replace(/\/\*[\s\S]*?\*\//g, '');
  for (const m of regeln.matchAll(/\.tl-(choice|chip)-group\[(aria-invalid|data-tl-state)[^\]]*\] \.tl-[a-z-]+[^,{]*/g))
    assert.match(m[0].trim(), /:not\(:disabled\)(:not\(\[aria-pressed="true"\]\))?$/, `Gruppenregel ohne :not(:disabled): ${m[0].trim()}`);
  for (const s of ['.tl-checkbox:where(:not(:disabled):not([aria-readonly="true"])):hover', '.tl-radio:where(:not(:disabled):not([aria-readonly="true"])):hover',
    '.tl-segmented__segment:where(:not(:disabled)):hover', '.tl-chip:where(:not(:disabled)):hover'])
    assert.ok(declarationsOf(css, s), `Zeigen ohne Wächter: ${s}`);
  assert.doesNotMatch(regeln, /(checkbox|radio|segment|chip):hover/, 'ungeschütztes :hover');
});

test('Segment- und Chip-Label enden mit Ellipse, in einem eigenen Element', () => {
  for (const s of ['.tl-segmented__label', '.tl-chip__label']) {
    const d = declarationsOf(css, s) ?? '';
    assert.match(d, /overflow:\s*hidden/, s);
    assert.match(d, /text-overflow:\s*ellipsis/, s);
    assert.match(d, /white-space:\s*nowrap/, s);
  }
  assert.match(declarationsOf(css, '.tl-chip') ?? '', /min-width:\s*0/);
  assert.match(declarationsOf(css, '.tl-segmented__segment') ?? '', /min-width:\s*0/);
});

test('die Trefferfläche ist eine Control-Höhe und folgt der Dichte', () => {
  assert.match(declarationsOf(css, '.tl-choice') ?? '', /min-height:\s*var\(--tl-size-control\)/);
});

test('eine Beschriftung mit --wrap bricht um, das Kästchen steht an ihrer ersten Zeile', () => {
  const wrap = declarationsOf(css, '.tl-choice--wrap') ?? '';
  assert.match(wrap, /overflow-wrap:\s*anywhere/);
  assert.match(wrap, /max-width:\s*100%/);
  assert.match(declarationsOf(css, '.tl-choice--wrap > :not(input)') ?? '', /min-width:\s*0/);
  assert.match(wrap, /align-items:\s*flex-start/);
  assert.match(declarationsOf(css, '.tl-choice--wrap:has(.tl-pill) > input') ?? '', /--tl-size-control-sm/);
  assert.match(declarationsOf(css, '.tl-choice--wrap .tl-field-value__text') ?? '', /white-space:\s*normal/);
});

test('das Auswahl-Specimen zeigt jede Form in jedem Zustand', () => {
  const html = readComponent('choice', 'choice.spec.html');
  assert.deepEqual(specimenProblems(html), []);
  for (const s of ['tl-checkbox', 'tl-checkbox--switch', 'role="switch"', 'tl-radio', 'role="radiogroup"', 'checked',
    'indeterminate', 'aria-invalid="true"', 'data-tl-state="warning"', 'disabled', 'tl-segmented', 'aria-checked="true"',
    'tl-chip', 'aria-pressed="true"', 'data-tl-state="error"', 'aria-readonly="true"', 'tl-field-value'])
    assert.ok(html.includes(s), `Specimen zeigt ${s} nicht`);
  // Schreibgeschützt jeder Wert in beiden Formen: angekreuzt, nicht angekreuzt, ohne Wert; Schalter an und aus.
  const ro = [...html.matchAll(/<input [^>]*aria-readonly="true"[^>]*>/g)].map((m) => m[0]);
  const hat = (pred) => ro.some(pred);
  const sw = (i) => i.includes('tl-checkbox--switch');
  assert.ok(hat((i) => !sw(i) && / checked/.test(i)), 'schreibgeschützt angekreuzt');
  assert.ok(hat((i) => !sw(i) && !/ checked|data-indeterminate/.test(i) && i.includes('tl-checkbox')), 'schreibgeschützt nicht angekreuzt');
  assert.ok(hat((i) => !sw(i) && i.includes('data-indeterminate')), 'schreibgeschützt ohne Wert');
  assert.ok(hat((i) => sw(i) && / checked/.test(i)), 'schreibgeschützter Schalter an');
  assert.ok(hat((i) => sw(i) && !/ checked/.test(i)), 'schreibgeschützter Schalter aus');
});

test('der Auswahl-Vertrag nennt jede Klasse und jedes Attribut', () => {
  const md = readComponent('choice', 'choice.contract.md');
  const names = ['tl-checkbox', 'tl-checkbox--switch', 'tl-checkbox--outlined', 'tl-radio', 'tl-choice', 'tl-choice--wrap', 'tl-choice-group',
    'tl-segmented', 'tl-segmented__label', 'tl-chip', 'tl-chip__label', 'tl-chip__toggle', 'tl-chip__remove', 'data-tl-role', 'tl-choice-group--vertical', 'aria-checked', 'aria-pressed', 'aria-invalid', 'data-tl-state', 'role="switch"', 'role="radiogroup"'];
  assert.deepEqual(missingInContract(md, names), []);
});

test('entfernbare Kapsel: umschalten und entfernen in einem span.tl-chip, gedrückt wie ein gedrückter Chip', () => {
  assert.match(declarationsOf(css, '.tl-chip:has(> .tl-chip__toggle)') ?? '', /padding:\s*0/);
  assert.match(declarationsOf(css, '.tl-chip__toggle') ?? '', /border-radius:\s*var\(--tl-radius-full\)/);
  // Der Knopf setzt display: [hidden] des Browsers verlöre sonst (3a-Regel, auch am Element).
  assert.match(declarationsOf(css, '.tl-chip__toggle[hidden]') ?? '', /display:\s*none/);
  // Folgt das Entfernen, endet der Umschalt-Knopf am Label: der Abstand zum Kreis ist der gap der Kapsel.
  assert.match(declarationsOf(css, '.tl-chip__toggle:has(+ .tl-chip__remove)') ?? '', /padding-inline-end:\s*0/);
  const gedrueckt = declarationsOf(css, '.tl-chip:has(> .tl-chip__toggle[aria-pressed="true"])') ?? '';
  assert.match(gedrueckt, /background:\s*var\(--tl-surface-brand\)/);
  assert.match(gedrueckt, /color:\s*var\(--tl-text-on-brand\)/);
  assert.match(declarationsOf(css, '.tl-chip:has(> .tl-chip__toggle[aria-pressed="true"]) > .tl-chip__remove') ?? '', /color:\s*inherit/);
});

// Entscheidung 07.10.: Filterkapsel und Select-Chip teilen ein Modell für das Entfernen (Bernhards Kreis,
// select.css) — eine Regel, zwei Selektoren, keine zweite Fassung in choice.css.
test('Entfernen in der Kapsel ist derselbe Kreis wie im Select-Chip: eine Regel für beide', () => {
  const select = readComponent('select', 'select.css');
  const kreis = declarationsOf(select, '.tl-chip > .tl-chip__remove') ?? '';
  assert.equal(kreis, declarationsOf(select, '.tl-select__chip > .tl-button'), 'dieselbe Regel');
  assert.match(kreis, /border-radius:\s*var\(--tl-radius-round\)/);
  assert.doesNotMatch(kreis, /margin/);
  assert.equal(declarationsOf(select, '.tl-chip:has(> .tl-chip__remove)'), declarationsOf(select, '.tl-select__chip:has(> .tl-button)'));
  assert.equal(declarationsOf(select, '.tl-chip > .tl-chip__remove:not(:disabled):hover'),
    declarationsOf(select, '.tl-select__chip > .tl-button--ghost:not(:disabled):hover'));
  // Spezifität: .tl-button--icon.tl-button--sm (button.css, 0,2,0) setzt Größe und min-height; der Kreis muss
  // mindestens gleich stark sein, darum der Kind-Kombinator statt des bloßen .tl-chip__remove (0,1,0).
  assert.equal(declarationsOf(select, '.tl-chip__remove'), null, 'bloßes .tl-chip__remove (0,1,0) verlöre gegen button.css');
  assert.match(kreis, /width:\s*calc\(/);
  assert.match(kreis, /min-height:\s*0/);
  assert.equal(declarationsOf(css, '.tl-chip__remove'), null, 'keine zweite Fassung in choice.css');
});

// master #29654 (TLChoiceGroup) definierte den Modifier im TLTableView-Block des alten Stylesheets;
// E7 löscht diesen Bereich, das Paket trägt ihn (neu verankert 07.10.).
test('eine Auswahlgruppe steht untereinander mit --vertical', () => {
  const v = declarationsOf(css, '.tl-choice-group--vertical') ?? '';
  assert.match(v, /flex-direction:\s*column/);
  assert.match(v, /align-items:\s*flex-start/);
});

test('Kapsel und Segment zeigen auf der Feldfläche eine Stufe kräftiger: -selected, Drücken -active (12.10.)', () => {
  // Sichtprüfung 12.10.: surface-interactive-hover auf surface-field hielt hell 1,01 — kein sichtbares Zeigen.
  // Dieselbe Regel wie die Knöpfe im Feld (06.10.); der Kontrast der Stufen steht in tokens.test.mjs.
  for (const sel of ['.tl-chip', '.tl-segmented__segment']) {
    assert.match(declarationsOf(css, `${sel}:where(:not(:disabled)):hover`) ?? '', /background:\s*var\(--tl-surface-interactive-strong\)/, `${sel} Zeigen`);
    assert.match(declarationsOf(css, `${sel}:where(:not(:disabled)):active`) ?? '', /background:\s*var\(--tl-surface-interactive-active\)/, `${sel} Drücken`);
  }
});

test('Kästchen und Kreis springen beim Ankreuzen nicht: mittig statt auf der Grundlinie (12.10.)', () => {
  // inline-grid nimmt die Grundlinie vom ersten Kind; das ist erst mit Haken das ::after. In der Eingabezeile
  // des Formularfelds rutschte das Kästchen dadurch um 2,6 px (Sichtprüfung 12.10., „Felder gesperrt“).
  for (const sel of ['.tl-checkbox', '.tl-radio']) {
    assert.match(declarationsOf(css, sel) ?? '', /vertical-align:\s*middle/, sel);
  }
});

test('das Kästchen liest radius-mark auf eigener Stufe bevel-1, das Radio bleibt rund (#30502, U69)', () => {
  assert.equal(T.measure['radius-mark'], '{bevel-1}');
  const kaestchen = declarationsOfAll(css, '.tl-checkbox');
  // Nie runder als die Felder, nie runder als die Kappe: eckige Themes bleiben eckig, weiche kippen nicht zum Kreis.
  assert.match(kaestchen, /border-radius:\s*min\(var\(--tl-radius-sm\),\s*var\(--tl-radius-mark\)\)/);
  assert.match(declarationsOfAll(css, '.tl-radio'), /border-radius:\s*var\(--tl-radius-round\)/);
  // Nur das Kästchen ist eine Auswahlmarke: kein anderes Bedienteil liest die Rolle.
  const leser = [];
  for (const [name, text] of componentCssFiles())
    for (const [sel, d] of rulesOf(text)) if (d.includes('--tl-radius-mark')) leser.push(`${name}: ${sel}`);
  assert.deepEqual(leser, ['choice/choice.css: .tl-checkbox']);
});

test('#30590: auf reinen Finger-Geräten schrumpfen die Segmente nicht, die Leiste scrollt waagerecht ohne Balken', () => {
  // Dieselbe Geräte-Regel wie die 16-px-Felder (#30477): mit Maus oder Trackpad bleibt die Leiste, wie sie war.
  const ohne = css.replace(/\/\*[\s\S]*?\*\//g, '');
  const m = /@media \(hover: none\) and \(pointer: coarse\) \{([\s\S]*?)\n\}/.exec(ohne);
  assert.ok(m, 'Finger-Regel fehlt in choice.css');
  const leiste = declarationsOf(m[1], '.tl-segmented') ?? '';
  for (const r of [/max-width:\s*100%/, /overflow-x:\s*auto/, /overflow-y:\s*hidden/, /scrollbar-width:\s*none/,
    /overscroll-behavior-x:\s*contain/]) assert.match(leiste, r);
  assert.match(declarationsOf(m[1], '.tl-segmented__segment') ?? '', /flex-shrink:\s*0/);
  // Die Leiste schneidet: der Fokusring liegt innen.
  assert.match(declarationsOf(m[1], '.tl-segmented__segment:focus-visible') ?? '',
    /outline-offset:\s*calc\(-1 \* var\(--tl-focus-offset\)\)/);
  // Außerhalb der Regel scrollt die Leiste nicht, und die Segmente schrumpfen.
  const sonst = ohne.replace(m[0], '');
  assert.doesNotMatch(declarationsOf(sonst, '.tl-segmented') ?? '', /overflow/);
  assert.match(declarationsOf(sonst, '.tl-segmented__segment') ?? '', /flex:\s*1 1 auto/);
});
