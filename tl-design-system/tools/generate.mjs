// Erzeugt dist/ und src/main/webapp/style/tl-design-system/ aus src/ (beide nicht eingecheckt, beide gleich).
// Was hier nicht herauskommt, gibt es im Design System nicht.
import { resolve, primitives, isTypeRole } from './resolve.mjs';
import { dtcg } from './dtcg.mjs';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join, relative, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

/** Alle CSS-Dateien unter src/components/, rekursiv, sortiert nach Pfad. Name relativ mit '/'. */
export function componentSources(dirUrl) {
  const root = fileURLToPath(dirUrl);
  const files = [];
  (function walk(dir) {
    for (const entry of readdirSync(dir).sort()) {
      const p = join(dir, entry);
      if (statSync(p).isDirectory()) walk(p);
      else if (entry.endsWith('.css')) files.push(p);
    }
  })(root);
  return files.sort().map((p) => ({ name: relative(root, p).split(sep).join('/'), css: readFileSync(p, 'utf8') }));
}

// Rollenregeln: Pill, Avatar, Alert, Chip und Segment lesen je Rolle dieselben zwei Tokens, Fläche und
// Linie. Statt sie in jeder Datei auszuschreiben, steht dort ein Marker-Kommentar
// `/* @tl-roles: <art> <.tl-ziel> */`, und hier entsteht je Rolle aus src/tokens.json eine Regel
// `<ziel>[data-tl-role="<rolle>"]` — die Tönung ist ein Attribut, kein Modifier (3b §11, W7); eine neue
// Kategorie ist eine Zeile in tokens.json, nicht fünf. Ziel ist ein Block (tl-chip), ein Element
// (tl-segmented__segment) oder ein Modifier, der eine Form ist (tl-badge--dot); die Rolle ist nie ein Modifier.
// Kommentar, damit Klassen-Gate und Tests auf src/ ihn überlesen. docs/skalen.md „Gleiches wird zusammengelegt“. In `:where(<ziel>)` gesetzt, erzeugt der Marker
// die Regeln ohne Spezifität: für ein Ablage-Ziel, dessen Fläche das Ablegen übermalt (Tabellenzeile, #29815).
// Je Rolle eine Deklarationsliste: Fläche und Linie für die getönten Arten; die gefüllte Kategorie (5c §4) liest
// ihre Fläche und die gerechnete Schrift darauf (category-surface, gefüllter Termin) oder nur die Fläche
// (category-fill, Punkt ohne Text). Das Badge füllt sich je Bedeutung ebenso: Fläche und gerechnete Schrift
// (status-surface, Zähler); sein Punkt hat keine Schrift und braucht 3:1 zum Grund, er liest den Text der Bedeutung
// (status-mark).
const flaecheLinie = (flaeche, linie) => `background: var(--tl-${flaeche}); border-color: var(--tl-${linie});`;
const gefuellt = (T) => Object.keys(T.color.light).map((n) => /^(category-\d+)-surface$/.exec(n)?.[1])
  .filter((r) => r && `text-on-${r}` in T.derived.light);
// Die Bedeutungen: je eine gefüllte Fläche status-<s>-surface.
const STATUS = (T) => Object.keys(T.color.light).map((n) => /^status-([a-z]+)-surface$/.exec(n)?.[1]).filter(Boolean);
// Die getönten Arten: je Rolle die Namen ihrer Fläche und ihrer Linie.
const GETOENT = {
  brand: () => [['brand', 'surface-brand-subtle', 'border-interactive']],
  category: (T) => Object.keys(T.color.light).map((n) => /^(category-\d+)-subtle$/.exec(n)?.[1])
    .filter((r) => r && `${r}-border` in T.color.light).map((r) => [r, `${r}-subtle`, `${r}-border`]),
  status: (T) => Object.keys(T.color.light).map((n) => /^status-([a-z]+)-subtle$/.exec(n)?.[1])
    .filter((s) => s && `status-${s}-border` in T.color.light).map((s) => [s, `status-${s}-subtle`, `status-${s}-border`]),
};
const ROLLEN = {
  ...Object.fromEntries(Object.entries(GETOENT).map(([art, rollen]) =>
    [art, (T) => rollen(T).map(([rolle, flaeche, linie]) => [rolle, flaecheLinie(flaeche, linie)])])),
  'category-surface': (T) => gefuellt(T).map((r) => [r, `background: var(--tl-${r}-surface); color: var(--tl-text-on-${r});`]),
  'category-fill': (T) => gefuellt(T).map((r) => [r, `background: var(--tl-${r}-surface);`]),
  'status-surface': (T) => STATUS(T).filter((s) => `text-on-status-${s}` in T.derived.light)
    .map((s) => [s, `background: var(--tl-status-${s}-surface); color: var(--tl-text-on-status-${s});`]),
  'status-mark': (T) => STATUS(T).filter((s) => `status-${s}-text` in T.color.light)
    .map((s) => [s, `background: var(--tl-status-${s}-text);`]),
};
const MARKER = /\/\*\s*@tl-roles:\s*(\S+)\s+(\S+)\s*\*\//g;
const ZIEL = /^\.tl-[a-z0-9]+(-[a-z0-9]+)*(__[a-z0-9]+(-[a-z0-9]+)*)?(--[a-z0-9]+(-[a-z0-9]+)*)?$/;

/** Ersetzt jeden Marker `/* @tl-roles: <art> <.tl-ziel> *\/` durch die Rollenregeln aus T. */
export function expandRoles(css, T) {
  return css.replace(MARKER, (_, art, sel) => {
    if (!ROLLEN[art]) throw new Error(`@tl-roles: unbekannte Rollenart ${art} (bekannt: ${Object.keys(ROLLEN).join(', ')})`);
    const ohne = /^:where\((.*)\)$/.exec(sel);
    const ziel = ohne ? ohne[1] : sel;
    if (!ZIEL.test(ziel)) throw new Error(`@tl-roles: ${sel} ist weder Block-, Element- noch Modifierklasse`);
    return ROLLEN[art](T).map(([rolle, deklarationen]) => {
      const auswahl = `${ziel}[data-tl-role="${rolle}"]`;
      return `${ohne ? `:where(${auswahl})` : auswahl} { ${deklarationen} }`;
    }).join('\n');
  });
}

// Die Fläche jeder getönten Rolle im hellen Modus als Wert: role-fills.properties, Rolle = Farbe. Wer eine Rolle
// nicht zeichnen kann, sondern einen Farbwert braucht (der Excel-Export der Tabelle füllt Zellen, Excel kennt
// keinen Dunkelmodus), liest sie hier, aus derselben Quelle wie die Rollenregeln — keine Abschrift der Werte.
/** Die Flächen der getönten Rollen (brand, Status, Kategorien) im hellen Modus, aufgelöst bis zum Wert. */
export function roleFills(T, R) {
  return Object.values(GETOENT).flatMap((rollen) => rollen(T)).map(([rolle, flaeche]) => [rolle, R.color.light[flaeche]]);
}

function roleFillsProperties(T, R) {
  return `# Generated by tl-design-system (src/tokens.json, tools/generate.mjs) during the build. Do not edit.
# The surface of each tinted color role in the light mode: role = color.
${roleFills(T, R).map(([rolle, farbe]) => `${rolle}=${farbe}`).join('\n')}
`;
}

// Trefffläche für Finger (Ticket 30630): ein kleines Bedienelement einer Komponente (Icon-Knopf, Sortierknopf, Glied
// eines Brotkrumenpfads) bekommt seine Fläche über den Marker-Kommentar `/* @tl-touch-target: <selektor> */`, und hier
// entstehen aus touchTarget() die Regeln in TOUCH_MEDIA — die Rechnung steht nur hier, nicht in jeder Komponente, und
// dieselbe Regel trägt die Klasse tl-touch-target in base.css. Ein Element, das sein ::after schon selbst zeichnet,
// nennt `::before` hinter dem Selektor: `/* @tl-touch-target: <selektor> ::before */`. Liegt das Element in einem
// Behälter, dessen Rand die Fläche nicht überschreiten darf (der Entfernen-Knopf im Chip, der Knopf in einer Leiste
// über dem Inhalt), nennt `within` den Abstand zu diesem Rand: `/* @tl-touch-target: <selektor> within <maß>… */`. Die
// Fläche reicht dann nicht weiter; `0` gibt ihr auf dieser Seite keine Vergrößerung, `none` lässt die Seite frei. Ein
// bis vier Maße wie bei `inset`, aber logisch: Blockanfang, Inline-Ende, Blockende, Inline-Anfang. `100%` in einem Maß
// ist die Größe des Elements auf dessen Achse: `calc((var(--tl-size-bar) - 100%) / 2)` hält die Fläche in einer Leiste
// der Höhe size-bar, in der das Element mittig steht. Der Selektor trifft ein Element, keine Liste: an `a, b::after`
// hinge die Fläche nur an b; eine Liste in `:is()` ist ein Selektor.
const TOUCH_MARKER = /\/\*\s*@tl-touch-target:\s*(.+?)(?:\s+(::before|::after))?(?:\s+within\s+(.+?))?\s*\*\//g;

/** Ob ein Selektor auf oberster Ebene ein Komma trägt, also eine Liste ist (Kommas in Klammern zählen nicht). */
function isSelectorList(sel) {
  let rest = sel, prev;
  do { prev = rest; rest = rest.replace(/\([^()]*\)/g, ''); } while (rest !== prev);
  return rest.includes(',');
}

/** Die Maße hinter `within`, getrennt am Leerraum außerhalb von Klammern. */
function reachValues(within) {
  const out = [];
  let depth = 0, cur = '';
  for (const c of within.trim()) {
    if (c === '(') depth++;
    if (c === ')') depth--;
    if (/\s/.test(c) && depth === 0) { if (cur) out.push(cur); cur = ''; } else cur += c;
  }
  if (cur) out.push(cur);
  if (out.length < 1 || out.length > 4) throw new Error(`@tl-touch-target: within ${within} — ein bis vier Maße`);
  return out;
}

/** Ersetzt jeden Marker `/* @tl-touch-target: <selektor> [::before] [within <maß>…] *\/` durch die Regeln der Trefffläche. */
export function expandTouchTargets(css) {
  return css.replace(TOUCH_MARKER, (_, sel, pseudo, reach) => {
    if (isSelectorList(sel)) throw new Error(`@tl-touch-target: ${sel} ist eine Liste; je Marker ein Selektor`);
    return `${TOUCH_MEDIA} {\n${touchTarget(sel, pseudo, reach)}\n}`;
  });
}

/** Ersetzt alle Marker einer Komponentendatei: @tl-roles und @tl-touch-target. */
export function expandMarkers(css, T) {
  return expandTouchTargets(expandRoles(css, T));
}

function componentsCss(components, T) {
  return `${HERKUNFT}/* Components, one section per file under src/components/. */\n\n`
    + components.map((c) => `/* --- ${c.name} --- */\n${expandMarkers(c.css, T).trimEnd()}\n`).join('\n');
}

const REF = /^\{([a-z0-9-]+)\}$/;
const line = (n, v) => `  --tl-${n}: ${v};`;
const asVar = (v) => { const m = REF.exec(String(v)); return m ? `var(--tl-${m[1]})` : v; };
const block = (o) => Object.entries(o).filter(([k]) => !k.startsWith('_')).map(([n, v]) => line(n, asVar(v))).join('\n');
// Jede erzeugte Datei nennt ihre Herkunft: Sie entsteht beim Build und ist nicht eingecheckt, und wer sie in
// target/ oder im Webapp-Ordner findet, soll wissen, wo die Quelle liegt und dass er hier nichts ändert.
const HERKUNFT = `/* Generated by tl-design-system (src/, tools/generate.mjs) during the build.
   Do not edit — edit the source. */\n`;
const HEAD = `${HERKUNFT}\n`;

function primitivesCss(P) {
  return `${HEAD}/* Schicht 1: Primitive. Reine Werte ohne Bedeutung — die Stelle, an der ein
   Kundenprojekt eingreift. Wer hier einen Wert überschreibt, ändert jede Rolle mit. */
:root {
${block(primitives(P))}
}
`;
}

function tokensCss(P, T, R) {
  const derived = (mode) => Object.entries(R.derived[mode]).map(([n, v]) => line(n, v)).join('\n');
  return `${HEAD}/* Schicht 2: Rollen. Jede verweist auf eine Primitive, keine trägt einen Wert.
   Ausnahme: Beschriftungen auf Flächen (--tl-text-on-*, --tl-icon-on-*) sind gerechnet. */
:root,
[data-tl-mode="light"] {
  color-scheme: light;
${block(T.measure)}
${block(T.layer)}

${block(T.color.light)}
${derived('light')}

${block(T.effect.light)}

${block(T.density.normal)}
}

[data-tl-density="normal"] {
${block(T.density.normal)}
}

[data-tl-mode="dark"] {
  color-scheme: dark;
${block(T.color.dark)}
${derived('dark')}

${block(T.effect.dark)}
}

[data-tl-density="compact"] {
${block(T.density.compact)}
}
`;
}

// Reine Finger-Geräte: kein Zeigen, grober Zeiger. Desktop und Laptop, auch mit Touchscreen, haben ein Trackpad oder
// eine Maus als Hauptgerät und fallen nicht darunter.
const TOUCH_MEDIA = '@media (hover: none) and (pointer: coarse)';

/**
 * Die Regeln der Trefffläche für Finger an `sel`, eingerückt für den Rumpf von TOUCH_MEDIA. Das Pseudo-Element
 * `pseudo` liegt über dem Element und wächst je Achse um die Hälfte dessen, was dem Element zu size-touch-target
 * fehlt; ein größeres Element behält seine Fläche (min(0px, …)). Ein Treffer auf dem Pseudo-Element trifft das
 * Element. Die Lage setzt die Regel ohne Spezifität: ein Element, das schon positioniert ist, bleibt es und trägt
 * die Fläche ebenso.
 *
 * Nachbarn überlappen nicht (Review !2588): wo die Fläche über einen Nachbarn wüchse, träfe ein Tipp auf ihn das
 * spätere Element im DOM. Zur Seite eines Nachbarn wächst die Fläche darum nicht: nicht zum Anfang, wenn vor dem
 * Element oder einem Vorfahren bis NEIGHBOUR_LEVELS etwas steht (nicht :first-child), nicht zum Ende, wenn danach etwas
 * steht (nicht :last-child). Sie bleibt so unter dem halben Abstand, gleich wie groß der ist. Ein Geschwister, das
 * darüber oder darunter steht, zählt mit: CSS kennt die Richtung nicht, die Fläche wird eher kleiner als überlappend.
 * Die Seiten sind logisch, von rechts nach links gilt dasselbe. `within` (Marker) begrenzt das Wachsen je Seite auf den
 * Abstand zum Rand des Behälters (Blockanfang, Inline-Ende, Blockende, Inline-Anfang wie bei `inset`); `0` nimmt es,
 * `none` begrenzt nicht.
 */
export function touchTarget(sel, pseudo = '::after', within) {
  const grow = 'min(0px, calc((100% - var(--tl-size-touch-target)) / 2))';
  const side = (reach) => (reach === 'none' ? grow : reach === '0' ? '0' : `max(${grow}, calc(-1 * ${reach}))`);
  const [bs, ie = bs, be = bs, is = ie] = within === undefined ? ['none'] : reachValues(within);
  const insets = bs === ie && ie === be && be === is ? `inset: ${side(bs)};`
    : `inset-block: ${side(bs)} ${side(be)};\n    inset-inline: ${side(is)} ${side(ie)};`;
  return `  :where(${sel}) {
    position: relative;
  }
  ${sel}${pseudo} {
    content: "";
    position: absolute;
    ${insets}
  }
${neighbours(sel, pseudo, 'first')} {
    inset-inline-start: 0;
  }
${neighbours(sel, pseudo, 'last')} {
    inset-inline-end: 0;
  }`;
}

// Wie viele Ebenen über dem Element ein Nachbar noch zählt: der Knopf einer Toolbar steht in Gruppe, Toolbar und
// Aktionen eines Kopfes, sein Nachbar ist der Auslöser neben den Aktionen.
const NEIGHBOUR_LEVELS = 3;

/**
 * Die Selektorliste des Pseudo-Elements, wenn vor (`first`) bzw. nach (`last`) dem Element oder einem seiner Vorfahren
 * bis NEIGHBOUR_LEVELS etwas steht.
 */
function neighbours(sel, pseudo, edge) {
  const not = `:not(:${edge}-child)`;
  const list = [`${sel}${not}${pseudo}`];
  for (let level = 1; level <= NEIGHBOUR_LEVELS; level++) list.push(`${not} > ${'* > '.repeat(level - 1)}${sel}${pseudo}`);
  return list.map((s) => `  ${s}`).join(',\n');
}

// Die Felder einer Typo-Klasse, die ein Prose-Element erben kann (tokens.json „prose-inherit“), mit ihrer Eigenschaft.
const INHERITABLE = { weight: 'font-weight' };

function baseCss(T) {
  // Fließtext vom Server (tl-prose, Spec 5b §5) bekommt seine Schrift aus den Typo-Klassen: die Prose-Selektoren
  // stehen vor der Klasse in derselben Regel, je auf eigener Zeile. Vorangestellt, nicht angehängt — die Regel
  // endet weiter mit `.tl-type-<n> {`.
  const prose = (n) => ((T.prose ?? {})[n] ?? []).map((el) => `.tl-prose ${el},\n`).join('');
  // Jedes Feld nennt eine Rolle aus T.measure oder eine, die jede Dichte belegt (Schrift des Fließtexts); eine
  // unbekannte Rolle bricht die Erzeugung ab, statt eine var() auf eine nicht definierte Variable zu schreiben.
  const rolle = (klasse, feld, name) => {
    if (!isTypeRole(T, name)) throw new Error(`${klasse}: ${feld} nennt die Rolle ${name}, die in tokens.json weder measure noch jede Dichte belegt`);
    return `var(--tl-${name})`;
  };
  const type = Object.entries(T.type).filter(([k]) => !k.startsWith('_')).map(([n, k]) => {
    const c = `type.${n}`;
    return `${prose(n)}.tl-type-${n} {
  font-family: ${rolle(c, 'family', `font-family-${k.family}`)};
  font-size: ${rolle(c, 'size', `font-size-${k.size}`)};
  font-weight: ${rolle(c, 'weight', `font-weight-${k.weight}`)};
  line-height: ${rolle(c, 'lineHeight', `font-line-height-${k.lineHeight}`)};
  letter-spacing: ${rolle(c, 'tracking', `font-letter-spacing-${k.tracking}`)};
}`;
  }).join('\n\n');
  // Ein Feld, das Prose-Elemente vom Text ringsum erben statt es aus ihrer Typo-Klasse zu nehmen: nach den Klassen, bei
  // gleicher Spezifität.
  const inherit = Object.entries(T['prose-inherit'] ?? {}).filter(([k]) => !k.startsWith('_')).map(([feld, els]) => {
    if (!Object.hasOwn(INHERITABLE, feld)) throw new Error(`prose-inherit.${feld}: kein Feld, das ein Element erben kann`);
    return `\n\n${els.map((el) => `.tl-prose ${el}`).join(',\n')} {\n  ${INHERITABLE[feld]}: inherit;\n}`;
  }).join('');
  const print = Object.entries(T.print).filter(([k]) => !k.startsWith('_')).map(([n, k]) => {
    const c = `print.${n}`;
    return `  .tl-print-${n} {
    font-size: ${rolle(c, 'size', `font-size-${k.size}`)};
    font-weight: ${rolle(c, 'weight', `font-weight-${k.weight}`)};
    line-height: ${rolle(c, 'lineHeight', `font-line-height-${k.lineHeight}`)};
  }`;
  }).join('\n');
  return `${HEAD}/* Grundklassen. Jede liest nur Variablen. */
html {
  -webkit-text-size-adjust: 100%;
}

body {
  margin: 0;
  background: var(--tl-surface-base);
  color: var(--tl-text-primary);
  font-family: var(--tl-font-family-sans);
}

*, *::before, *::after {
  box-sizing: border-box;
}

/* Typografie: eine Größe ist keine Klasse. Die Klasse legt alles fest. */
${type}${inherit}

/* Auf dem iPhone zoomt Safari in jedes Feld mit weniger als 16 px Schrift hinein (Ticket 30477). Reine Finger-Geräte
   (Handy, Tablet, in jeder Lage) bekommen font-size-field-touch; Desktop und Laptop, auch mit Touchscreen, haben ein
   Trackpad oder eine Maus als Hauptgerät und behalten die Größe ihrer Typo-Klasse. :is() nimmt
   die Spezifität seines stärksten Arguments (.tl-field), so schlägt die Regel die Typo-Klasse am Feld, die vor ihr
   steht. Den Zoom per Viewport zu sperren sperrte auch das Zoomen mit zwei Fingern. */
${TOUCH_MEDIA} {
  :is(input, textarea, select, [contenteditable]:not([contenteditable="false"]), .tl-field) {
    font-size: var(--tl-font-size-field-touch);
  }
}

/* Trefffläche für Finger (Ticket 30630): auf reinen Finger-Geräten (dieselbe Regel wie oben) trägt ein kleines
   Bedienelement eine unsichtbare Fläche von mindestens size-touch-target je Achse um seine Mitte (WCAG 2.5.5).
   Sichtbares und Layout bleiben, mit Maus und Trackpad gilt die Regel nicht. Ein Element ohne eigene Komponente
   bekommt die Fläche über die Klasse tl-touch-target, eines einer Komponente über den Marker @tl-touch-target. */
${TOUCH_MEDIA} {
${touchTarget('.tl-touch-target')}
}

/* Zahlen in Spalten fluchten nur mit tabellarischen Ziffern. Pflicht, nicht Option. */
.tl-nums {
  font-feature-settings: "tnum" 1, "zero" 1;
  font-variant-numeric: tabular-nums slashed-zero;
}

/* Sichtbar nur für Screenreader: das Clipping verbirgt das Element, die absolute Lage nimmt es aus
   dem Fluss, die Box von size-hidden hält einen langen Text davon ab, einen Rollbalken zu erzeugen —
   1 px statt 0, damit Screenreader das Element nicht als leer überspringen. inset(50%) ist ein
   Anteil, kein Maß, und darum kein Versehen. Ersetzt tlVisuallyHidden des Altbestands. */
.tl-visually-hidden {
  position: absolute;
  width: var(--tl-size-hidden);
  height: var(--tl-size-hidden);
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
  margin: 0;
  padding: 0;
  border: 0;
}

/* Der Ring gehört der Tastatur. Ein Mechanismus, außen, nur beim Tastaturfokus.
   Ein Behälter mit virtuellem Cursor (Tabelle, Baum: aria-activedescendant, 3a §5.4, 3b §3) trägt ihn
   nicht selbst: der Ring liegt innen am Element mit data-tl-state~="cursor". Gezeichnet wird er von
   dessen ::after, einer Fläche über dem Element — haftende Zellen überdecken den eigenen Umriss einer
   Zeile. Ein Feld mit aria-activedescendant ist kein Behälter und behält den Ring: das Suchfeld eines
   Select (input) und das Select ohne Suchfeld (role=combobox) — ihr Cursor steht im Popup.
   Ein aktivierbares Element (tl-activatable: eine Dashboard-Kachel mit Aktion, ein Eintrag, den ein Klick öffnet)
   trägt den Ring, wenn sein verborgener Knopf (tl-activatable__action, tl-visually-hidden) den Tastaturfokus hat: der
   Knopf ist unsichtbar, das Element ist, was der Nutzer drückt (Spec 5c §6). Ebenso die Fläche eines Bildfelds,
   die ein Bild aufnimmt (tl-image-field__drop): ihr verborgenes Dateifeld hat den Fokus, die Fläche wird gedrückt.
   Die hervorgehobene Option einer Select-Liste ist die Tastaturposition (der Fokus bleibt im Feld, aria-activedescendant):
   ihr ::after trägt den Ring, innen, wie das Cursor-Element — kein zweiter Ring in der Komponente.
   Der Körper einer Tabelle, solange er scrollt und selbst den Tastaturfokus hat: seine positionierten Zeilen decken
   seinen eigenen Ring, darum trägt ihn das ::after seiner Hülle (tl-table__viewport), eine Fläche über den Zeilen.
   Ebenso das Raster einer Tabelle ohne Cursor, der leeren zumal: Kopfzellen, fixierte Zellen und die Spaltenwahl
   deckten seinen Ring, darum trägt ihn das ::after des Rahmens (tl-table__frame), eine Fläche über allem darin.
   Ebenso die Region einer Auswahl (tl-adaptive-detail__pane), deren Inhalt sie ganz bedeckt: der Ring liegt am ::after
   der Hülle tl-adaptive-detail__content. */
:where(a, button, input, select, textarea, summary, [tabindex], [contenteditable]):where(:not(:not(input, textarea, [role="combobox"])[aria-activedescendant])):focus-visible,
:where(:not(input, textarea, [role="combobox"])[aria-activedescendant]:focus-visible [data-tl-state~="cursor"])::after,
.tl-activatable:has(> .tl-activatable__action:focus-visible),
.tl-image-field__drop:has(> input:focus-visible),
.tl-table__viewport:has(> .tl-table__body:focus-visible)::after,
.tl-table__frame:has(> .tl-table__grid:not([aria-activedescendant]):focus-visible)::after,
.tl-adaptive-detail__content:has(> .tl-adaptive-detail__pane:focus-visible)::after,
.tl-select__option[data-tl-state~="highlighted"]::after {
  outline: var(--tl-focus-width) solid var(--tl-focus-ring);
  outline-offset: var(--tl-focus-offset);
}

/* Die Fläche des Cursor-Rings: deckungsgleich mit dem Element, über seinen haftenden Zellen
   (layer-sticky; der Behälter isoliert den Stapel), für den Zeiger durchlässig, der Ring nach innen. */
:where(:not(input, textarea, [role="combobox"])[aria-activedescendant] [data-tl-state~="cursor"])::after {
  content: "";
  position: absolute;
  inset: 0;
  z-index: var(--tl-layer-sticky);
  outline-offset: calc(-1 * var(--tl-focus-offset));
  pointer-events: none;
}

/* Dieselbe Fläche an der hervorgehobenen Option der Select-Liste (position: relative setzt select.css); abgerundet wie die Option. */
.tl-select__option[data-tl-state~="highlighted"]::after {
  content: "";
  position: absolute;
  inset: 0;
  border-radius: inherit;
  outline-offset: calc(-1 * var(--tl-focus-offset));
  pointer-events: none;
}

/* Der Behälter mit virtuellem Cursor zeichnet kein Browser-Outline (Spec 3b §3): der Ring liegt am
   Cursor-Element. Die einzige Ausnahme vom Ring, nur dieser Selektor. Ohne Cursor-Element setzt die
   Engine kein aria-activedescendant (WCAG 2.4.7) — dann gilt der normale Ring. */
:where(:not(input, textarea, [role="combobox"])[aria-activedescendant]):focus-visible {
  outline-style: none;
}

/* Icons: drei Stufen nach Rolle plus Glyph im Control — siehe skalen.md „Icons“.
   line-height 1, sonst erbt der Glyph die Zeilenhöhe des Fließtexts; das 1em-Quadrat hält
   Menü- und Baumspalten in Flucht. Die Fläche einer Icon-Schaltfläche ist Sache des Controls. */
.tl-icon-glyph, .tl-icon-sm, .tl-icon-md, .tl-icon-lg {
  line-height: 1;
  width: 1em;
  height: 1em;
  display: inline-block;
  text-align: center;
  flex-shrink: 0;
}
.tl-icon-glyph { font-size: var(--tl-size-icon-glyph); }
.tl-icon-sm { font-size: var(--tl-size-icon-sm); }
.tl-icon-md { font-size: var(--tl-size-icon-md); }
.tl-icon-lg { font-size: var(--tl-size-icon-lg); }

/* Sprungziel (<anchor>, scroll.ts): nach einem Sprung blitzt das Ziel kurz auf, damit der Sprung zu sehen ist — auch
   wenn nichts scrollt, weil das Ziel schon sichtbar war. Ein Zustand, keine Klasse; scroll.ts setzt und entfernt ihn.
   Das Bild ist der halo des Pakets (focus-width in surface-state-hover-strong), kein Ring: der Ring gehört der Tastatur
   (Spec 5d §3, Plan-Review K2). Der halo klingt zum eigenen Schatten des Ziels aus — ein Endbild „transparent“ wäre
   kein halo und bräche das Klassen-Gate. Reduced Motion regelt die Grundregel unten. */
[data-tl-anchor][data-tl-state~="flash"] {
  border-radius: var(--tl-radius-sm);
  animation: tl-anchor-flash var(--tl-duration-loop) var(--tl-easing-exit);
}

@keyframes tl-anchor-flash {
  from { box-shadow: 0 0 0 var(--tl-focus-width) var(--tl-surface-state-hover-strong); }
}

/* Wer Bewegung abbestellt hat, hat sie abbestellt. 0.01ms statt 0, sonst feuert transitionend nie. */
@media (prefers-reduced-motion: reduce) {
  *, *::before, *::after {
    animation-duration: 0.01ms !important;
    animation-iteration-count: 1 !important;
    transition-duration: 0.01ms !important;
    scroll-behavior: auto !important;
  }
}

/* Druck: rem hat im Druck keine Wurzel. Eigene Leiter in pt. */
@media print {
${print}
  .tl-print-title, .tl-print-heading, .tl-print-body, .tl-print-caption {
    font-variant-numeric: tabular-nums;
  }
}
`;
}

export function generate(P, T, components = []) {
  const R = resolve(P, T);
  return {
    'primitives.css': primitivesCss(P),
    'tokens.css': tokensCss(P, T, R),
    'base.css': baseCss(T),
    'components.css': componentsCss(components, T),
    'role-fills.properties': roleFillsProperties(T, R),
  };
}

if (typeof process !== 'undefined' && import.meta.url === `file://${process.argv[1]}`) {
  const { writeFileSync, mkdirSync } = await import('node:fs');
  const P = JSON.parse(readFileSync(new URL('../src/primitives.json', import.meta.url)));
  const T = JSON.parse(readFileSync(new URL('../src/tokens.json', import.meta.url)));
  // Zwei Ziele, derselbe Text: dist/ für Tests, Specimen und derive; der Webapp-Ordner des Moduls für die
  // Engine, die ihn als web-fragment.war packt (die Controls laden /style/tl-design-system/*.css von dort).
  const targets = [new URL('../dist/', import.meta.url), new URL('../src/main/webapp/style/tl-design-system/', import.meta.url)];
  for (const dir of targets) mkdirSync(dir, { recursive: true });
  const css = generate(P, T, componentSources(new URL('../src/components/', import.meta.url)));
  for (const [name, text] of Object.entries(css)) {
    for (const dir of targets) writeFileSync(new URL(name, dir), text);
    console.log(`geschrieben: dist/${name}, src/main/webapp/style/tl-design-system/${name}`);
  }
  writeFileSync(new URL('tokens.dtcg.json', targets[0]), JSON.stringify(dtcg(P, T), null, 2) + '\n');
  console.log('geschrieben: dist/tokens.dtcg.json');
}
