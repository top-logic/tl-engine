// TSX-Lint nach Spec §5: in den React-Quellen der Engine kein Hex, kein `style={{ color }}`, keine Klasse ohne `tl-`,
// keine Größe am SVG außer über eine Klasse. Geprüft werden `com.top_logic.layout.react` und seine Satelliten;
// die MUI-Module folgen nur dem Vertrag (state.proto), nicht diesen Konventionen. Eine Ausnahme steht unten mit Grund —
// die Liste darf nur schrumpfen.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const WT = resolve(process.env.TL_WORKTREE ?? fileURLToPath(new URL('../../', import.meta.url)));

const ROOTS = readdirSync(WT)
  .filter((d) => /^com\.top_logic\.layout\.react(\.|$)/.test(d) && !/\.mui$/.test(d))
  .map((d) => join(WT, d, 'react-src'))
  .filter((p) => existsSync(p));

function* sources(dir) {
  for (const f of readdirSync(dir)) {
    const p = join(dir, f);
    if (statSync(p).isDirectory()) { if (f !== 'node_modules') yield* sources(p); }
    else if (/\.tsx?$/.test(f) && !/\.(test|d)\.tsx?$/.test(f)) yield p;
  }
}

// Kommentare zählen nicht; Zeilen bleiben erhalten, damit die Fundstelle stimmt. `//` nach `:` ist eine URL.
const stripComments = (t) => t
  .replace(/\/\*[\s\S]*?\*\//g, (m) => m.replace(/[^\n]/g, ' '))
  .replace(/(^|[^:\\])\/\/.*$/gm, '$1');

const lineOf = (text, index) => text.slice(0, index).split('\n').length;

// Fundstelle → Grund. Der Schlüssel ist `<Pfad ab Repo-Wurzel>:<Regel>`.
const AUSNAHMEN = {
  'com.top_logic.layout.react/react-src/controls/color/colorUtils.ts:hex':
    'Farben sind hier Daten des Farbfelds, keine Gestaltung (Startwert des Mischers)',
  'com.top_logic.layout.react/react-src/controls/color/ColorMixer.tsx:hex':
    'Verläufe des HSV-Mischers: Schwarz und Weiß sind Achsen des Farbraums, keine Rolle',
  'com.top_logic.layout.react/react-src/controls/color/ColorMixer.tsx:style':
    'Verläufe des HSV-Mischers zeigen die gewählte Farbe (Daten)',
  'com.top_logic.layout.react/react-src/controls/color/ColorPalette.tsx:style':
    'die Palettenzelle zeigt ihre Farbe (Daten)',
  'com.top_logic.layout.react.codeedit/react-src/controls/CodeEditor.tsx:class':
    'tlCodeEditor.css liegt noch im Modul codeedit, nicht im Paket (U18)',
};

// Was ein Fund verlangt — die Meldung soll ohne Rückfrage weiterhelfen.
const HILFE = {
  hex: 'Farbe über eine Rolle lesen (var(--tl-…), Klasse des Pakets). Ist die Farbe ein Datum (Farbfeld), Datei mit Grund in AUSNAHMEN eintragen.',
  style: 'Farbe über eine Klasse oder data-tl-role setzen, nicht über style. Ist die Farbe ein Datum, Datei mit Grund in AUSNAHMEN eintragen.',
  class: 'Klassen tragen das Präfix tl- und stehen im Paket tl-design-system (src/components). Alte Namen (tlFoo) umbenennen.',
  svg: 'Größe eines SVG über eine Klasse des Pakets setzen (z. B. tl-icon), nicht über width/height.',
};

const RULES = {
  // Ein Farbliteral #rgb … #rrggbbaa, nicht `&#…` und nicht Teil eines Namens.
  hex: (t) => [...t.matchAll(/(?<![&\w])#(?:[0-9a-fA-F]{8}|[0-9a-fA-F]{6}|[0-9a-fA-F]{3,4})\b/g)],
  style: (t) => [...t.matchAll(/style=\{\{[^}]*?\b(?:color|background|backgroundColor|borderColor|outlineColor|fill|stroke)\s*:/g)],
  // shortcut: prüft Klassen in className="…" ganz, in className={…}/rootClassName(…) nur Literale in alter Form
  // (tlFoo, foo__bar, foo--bar); Vergleichswerte wie 'link' bleiben unerkannt. Reicht, solange niemand neue
  // Klassen ohne Präfix in Ausdrücken baut — sonst auf einen TS-Parser umstellen.
  class: (t) => [
    ...[...t.matchAll(/className="([^"]*)"/g)].filter((m) => m[1].split(/\s+/).some((c) => c && !c.startsWith('tl-'))),
    ...[...t.matchAll(/(?:className=\{|rootClassName\()[^\n]*/g)].flatMap((m) =>
      [...m[0].matchAll(/'([^']*)'/g)]
        .filter((s) => s[1].split(/\s+/).some((c) => /^tl[A-Z]|^(?!tl-)[a-zA-Z][\w-]*(__|--)/.test(c)))
        .map((s) => Object.assign([s[0]], { index: m.index + s.index }))),
  ],
  svg: (t) => [...t.matchAll(/<svg\b[^>]*\s(?:width|height)=/g)],
};

test('TSX-Lint: die React-Module der Engine liegen dort, wo das Gate sucht', () => {
  assert.ok(ROOTS.some((p) => p.endsWith(join('com.top_logic.layout.react', 'react-src'))), `kein react-src unter ${WT} (TL_WORKTREE)`);
});

for (const [rule, find] of Object.entries(RULES)) {
  test(`TSX-Lint: ${rule}`, () => {
    const hits = [];
    const used = new Set();
    for (const root of ROOTS) {
      for (const p of sources(root)) {
        const rel = p.slice(WT.length + 1);
        const text = stripComments(readFileSync(p, 'utf8'));
        const found = find(text);
        if (!found.length) continue;
        if (AUSNAHMEN[`${rel}:${rule}`]) { used.add(`${rel}:${rule}`); continue; }
        for (const m of found) hits.push(`${rel}:${lineOf(text, m.index)} ${m[0].trim()}`);
      }
    }
    assert.deepEqual(hits, [], HILFE[rule]);
    const stale = Object.keys(AUSNAHMEN).filter((k) => k.endsWith(`:${rule}`) && !used.has(k));
    assert.deepEqual(stale, [], 'Ausnahme ohne Fund: streichen');
  });
}

// Ein Serverwert kommt nur geprüft in einen Klassennamen: jede Stufe hat eine Regel im Paket (layout.css).
test('TSX-Lint: der Abstand von Stack, Grid und Spalten ist eine bekannte Stufe, bevor er Klasse wird', () => {
  for (const n of ['TLStack', 'TLGrid', 'TLColumns']) {
    const tsx = readFileSync(join(WT, 'com.top_logic.layout.react/react-src/controls', `${n}.tsx`), 'utf8');
    assert.match(tsx, /const gap = GAPS\.has\(state\.gap as string\) \? \(state\.gap as string\) : 'default';/, n);
  }
});
