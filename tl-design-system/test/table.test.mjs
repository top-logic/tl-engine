// Die Tabelle — 3b §3–§6: Zeile size-row, Kopf size-bar, Lage und Cursor als Attribute.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readComponent, readGenerated, declarationsOf, rulesOf, missingInContract, declarationsOfAll } from './lib/component.mjs';

const css = readGenerated('table', 'table.css');

test('tl-table: Zeile size-row, Kopf size-bar, Zustände als Attribute, keine Literale des Altbestands', () => {
  assert.match(declarationsOf(css, '.tl-table__row') ?? '', /min-height:\s*var\(--tl-size-row\)/);
  // Positioniert: Bezug für den Ring (::after) und die Ziehen-Marke (::before), auch im Specimen.
  assert.match(declarationsOf(css, '.tl-table__row') ?? '', /position:\s*relative/);
  // Jedes Element, das display setzt, setzt auch [hidden] (3a-Regel; hidden.test prüft nur Blöcke).
  for (const el of ['filter-bar', 'save', 'frame', 'grid', 'header-row', 'header-cell', 'sort', 'row', 'cell', 'tree', 'placeholder'])
    assert.match(declarationsOf(css, `.tl-table__${el}[hidden]`) ?? '', /display:\s*none/, el);
  assert.match(declarationsOf(css, '.tl-table__row') ?? '', /border-bottom:\s*var\(--tl-border-width-sm\) solid var\(--tl-border-separator\)/);
  assert.match(declarationsOf(css, ':where(.tl-table__row:not([data-tl-state~="locked"]):hover)') ?? '', /surface-interactive-hover/);
  // Eine Auswahl-Form (UI-Durchgang 1, Prognose 26.10.): Markenton und Kante; Zeigen auf gewählt eine Stufe weiter.
  assert.match(declarationsOf(css, ':where(.tl-table__row[aria-selected="true"])') ?? '', /background:\s*var\(--tl-surface-selected\)/);
  assert.match(declarationsOf(css, ':where(.tl-table__row[aria-selected="true"]:hover)') ?? '', /background:\s*var\(--tl-surface-selected-hover\)/);
  // Die Hover-auf-gewählt-Regel steht nach dem Zeigen und nach der Auswahl (gleiche Spezifität: die Reihenfolge entscheidet).
  assert.ok(css.indexOf(':where(.tl-table__row[aria-selected="true"]:hover)') > css.indexOf(':where(.tl-table__row[aria-selected="true"]) {'));
  assert.ok(css.indexOf(':where(.tl-table__row[aria-selected="true"]) {') > css.indexOf(':where(.tl-table__row:not([data-tl-state~="locked"]):hover)'));
  // U62: Zebra- und Gruppenzeilen liegen auf surface-layer-muted; surface-interactive-hover ist dort im Hellen fast
  // dieselbe Farbe (gray-4 auf gray-3). Sie zeigen eine Stufe kräftiger — nach dem Zeigen, vor der Auswahl.
  const gedaempftZeigen = ':where(.tl-table[data-tl-striped] .tl-table__row[data-tl-state~="even"]:not([data-tl-state~="locked"]):hover, .tl-table__row[data-tl-state~="group"]:hover)';
  assert.match(declarationsOf(css, gedaempftZeigen) ?? '', /background:\s*var\(--tl-surface-interactive-strong\)/);
  assert.ok(css.indexOf(gedaempftZeigen) > css.indexOf(':where(.tl-table__row:not([data-tl-state~="locked"]):hover)'));
  assert.ok(css.indexOf(':where(.tl-table__row[aria-selected="true"]) {') > css.indexOf(gedaempftZeigen));
  assert.match(declarationsOf(css, '.tl-table__row[aria-selected="true"] > .tl-table__cell:first-child') ?? '',
    /box-shadow:\s*inset var\(--tl-border-width-accent\) 0 0 0 var\(--tl-border-selected\)/);
  assert.match(declarationsOf(css, ':where(.tl-table__row)') ?? '', /background:\s*var\(--tl-surface-layer\)/);
  assert.match(declarationsOf(css, '.tl-table__header-row') ?? '', /min-height:\s*var\(--tl-size-bar\)/);
  assert.match(declarationsOf(css, '.tl-table__header') ?? '', /border-bottom:\s*var\(--tl-border-width-sm\) solid var\(--tl-border-emphasis\)/);
  const haftend = declarationsOf(css, '.tl-table__cell[data-tl-state~="frozen"]') ?? '';
  assert.match(haftend, /position:\s*sticky/);
  assert.match(haftend, /z-index:\s*var\(--tl-layer-raised\)/);
  assert.match(haftend, /background:\s*inherit/);
  // Fixierte und angeheftete Zellen erben die Fläche der gewählten Zeile: keine eigene Auswahlregel, die Kante der
  // ersten Zelle bleibt auch an einer haftenden sichtbar (box-shadow liegt auf der Zelle, über ihrer Fläche).
  assert.doesNotMatch(haftend, /surface-selected/);
  assert.match(declarationsOf(css, '.tl-table__cell[data-tl-state~="frozen-last"]') ?? '', /border-emphasis/);
  assert.match(declarationsOf(css, '.tl-table__cell[data-tl-state~="pinned-first"]') ?? '', /border-emphasis/);
  assert.match(declarationsOf(css, '.tl-table__freeze-preview') ?? '', /z-index:\s*var\(--tl-layer-sticky\)/);
  assert.match(declarationsOf(css, '.tl-table__spacer') ?? '', /width:\s*var\(--tl-size-control-sm\)/);
  assert.match(declarationsOf(css, '.tl-table__cell .tl-field[aria-invalid="true"]') ?? '',
    /box-shadow:\s*inset 0 0 0 var\(--tl-border-width-md\) var\(--tl-status-error-border\)/);
  assert.match(declarationsOf(css, '.tl-table__cell .tl-field[data-tl-state~="warning"]') ?? '', /status-warning-border/);
  assert.doesNotMatch(css, /shadow-raised|clip-path|accent-color|outline\s*:|font-weight|--(selected|cursor|group|frozen|pinned|active)\b/);
  // Ein aktiver Filter ist farbig, nicht nur ein dunkleres Grau (#29999: icon-primary neben icon-secondary war nicht zu sehen).
  assert.match(declarationsOf(css, '.tl-table__filter') ?? '', /icon-secondary/);
  assert.match(declarationsOf(css, '.tl-table__header-cell[data-tl-state~="filtered"] .tl-table__filter') ?? '', /text-link/);
});

test('#30383: ein bearbeitbares Feld in der Zelle hat Fläche und Rahmen wie im Formular, eine Stufe niedriger', () => {
  // Gemessen 17.11.: border-control hält hell 3,42 weiß / 3,10 Zebra, dunkel 3,69 / 3,29; auf gezeigter und
  // gewählter Zeile trägt border-emphasis (dunkel gray-36: 3,16–4,27). Das Blau bleibt Auswahl und Fokusring.
  const zelle = declarationsOf(css, '.tl-table__cell:has(.tl-field)') ?? '';
  assert.match(zelle, /padding:\s*calc\(var\(--tl-space-cell-inset\) - var\(--tl-border-width-sm\)\) var\(--tl-space-cell-inset\) 0/);
  assert.match(zelle, /align-items:\s*flex-start/);
  assert.match(declarationsOf(css, '.tl-table__cell:has(.tl-field) > :not([hidden])') ?? '',
    /height:\s*calc\(var\(--tl-size-row\) - 2 \* var\(--tl-space-cell-inset\)\)/);
  // Innenabstand an (0,2,0), damit field.css Platz für Endknopf und Icon behält (Plan-Review B1).
  assert.match(declarationsOf(css, '.tl-table__cell .tl-field') ?? '',
    /padding-inline:\s*calc\(var\(--tl-space-control-x\) - var\(--tl-space-cell-inset\)\)/);
  assert.match(declarationsOf(css, '.tl-table__cell .tl-select') ?? '', /padding-block:\s*0/);
  const feld = '.tl-table__cell .tl-field:not(:disabled, [readonly], [aria-disabled="true"])';
  const d = declarationsOf(css, feld) ?? '';
  assert.match(d, /background:\s*var\(--tl-surface-field\)/);
  assert.match(d, /box-shadow:\s*inset 0 0 0 var\(--tl-border-width-sm\) var\(--tl-border-control\)/);
  assert.doesNotMatch(d, /padding/);
  assert.match(declarationsOf(css, `:where(.tl-table__row:hover, .tl-table__row[aria-selected="true"]) ${feld}`) ?? '',
    /box-shadow:\s*inset 0 0 0 var\(--tl-border-width-sm\) var\(--tl-border-emphasis\)/);
  // Kein Blau am Feldrahmen der Zelle: der Fokusring hätte sonst dieselbe Farbe (Kontrast 1,00).
  for (const [sel, decl] of rulesOf(css))
    if (sel.includes('.tl-table__cell') && sel.includes('.tl-field')) assert.doesNotMatch(decl, /border-interactive/, sel);
  // Warnung und Fehler stehen danach und gewinnen.
  assert.ok(css.indexOf(`:where(.tl-table__row:hover, .tl-table__row[aria-selected="true"]) ${feld}`)
    < css.indexOf('.tl-table__cell .tl-field[data-tl-state~="warning"]'));
});

test('#30821: ein Werkzeug der Eingabe nimmt dem Wert in der Zelle in Ruhe keinen Platz, mit Zeiger oder Fokus steht es am Ende', () => {
  const offen = ':focus-within, :has(:is(.tl-field, .tl-field-group > .tl-button)[aria-expanded="true"]))';
  const immer = ['.tl-field-group > .tl-button', '.tl-select__controls', '.tl-form-field__reset'];
  // Ohne Zeigen zählt :hover nicht (der Tipp löst es aus, bevor er trifft), und die Werkzeuge des kompakten Felds
  // bleiben stehen, weil kein Fokus sie brächte; was der Tipp trifft, misst inherited-cell.test.mjs.
  for (const [media, ruhe, werkzeuge] of [
    ['hover', `.tl-table__cell:not(:hover, ${offen}`, [...immer, '.tl-compact-field__opener']],
    ['none', `.tl-table__cell:is(:not(${offen}`, immer],
  ]) {
    const regel = (teil) => rulesOf(css).filter(([sels]) => sels.startsWith(ruhe) && sels.includes(teil)).map(([, body]) => body).join(';');
    for (const werkzeug of werkzeuge) {
      assert.match(regel(werkzeug), /(?<![-\w])width:\s*0/, `${media}: ${werkzeug}`);
      // Mit Tab erreichbar: verborgen ist die Breite, nicht das Element.
      assert.doesNotMatch(regel(werkzeug), /display|visibility/, `${media}: ${werkzeug}`);
    }
    const vor = ohneKommentar(css).slice(0, ohneKommentar(css).indexOf(ruhe));
    assert.equal(/@media \(hover: (\w+)\) \{\s*$/.exec(vor)?.[1], media, `${ruhe} steht in @media (hover: ${media})`);
  }
  // Die Regel gilt in der Zelle: keine nennt ein Werkzeug ohne sie.
  for (const [sels] of rulesOf(css))
    if (/tl-select__controls|tl-compact-field__opener/.test(sels)) assert.match(sels, /^\.tl-table__cell/, sels);
});

test('#30383: der Pflichtstern im Kopf und die Pflichtecke im Feld lesen status-error-text, die Ecke steht nicht an read-only', () => {
  const stern = declarationsOf(css, '.tl-table__required') ?? '';
  assert.match(stern, /color:\s*var\(--tl-status-error-text\)/);
  assert.match(stern, /flex:\s*none/);
  assert.match(declarationsOf(css, '.tl-table__header-cell[data-tl-align="end"] .tl-table__required') ?? '', /order:\s*-1/);
  // #30391: das kompakte Feld (role=group, kein aria-required erlaubt) trägt die Pflicht als data-tl-state~="required".
  const ecke = declarationsOf(css, '.tl-table__cell .tl-field:is([aria-required="true"], [data-tl-state~="required"]):not(:disabled, [readonly], [aria-disabled="true"])') ?? '';
  assert.match(ecke, /var\(--tl-status-error-text\)/);
  assert.match(ecke, /background-size:\s*var\(--tl-space-xs\) var\(--tl-space-xs\)/);
  assert.doesNotMatch(ecke, /background:/, 'nur Longhands: das background-Shorthand der Feldfläche bleibt unberührt');
});

test('der Körper isoliert seinen Stapel, Spaltenwahl und Fixiergrenze sind so hoch wie die Kopfzeile', () => {
  // Fix-Welle 3b (7): die Wurzel isoliert ebenso — ihre Ablage-Marke (layer-sticky) bleibt in der Tabelle.
  assert.match(declarationsOf(css, '.tl-table') ?? '', /isolation:\s*isolate/);
  assert.match(declarationsOf(css, '.tl-table__body') ?? '', /isolation:\s*isolate/);
  // Der Rahmen isoliert die Ebenen von Kopf, Griff und Vorschau: eine haftende Kopfzelle (layer-raised)
  // liegt nie über einem Popover oder einem Nachbarn der Seite (E7, Orchestrator-Entscheid 6).
  assert.match(declarationsOf(css, '.tl-table__frame') ?? '', /isolation:\s*isolate/);
  // Der Kopf steht außerhalb des Rollbehälters: der Körper schneidet Ring (::after) und Marke (::before) seiner
  // Zeilen ab, die unter den Kopf rollen. Darum braucht der Kopf keine eigene Ebene (table.contract.md „Stapel“).
  assert.match(declarationsOf(css, '.tl-table__body') ?? '', /overflow:\s*auto/);
  assert.doesNotMatch(declarationsOfAll(css, '.tl-table__header'), /z-index|position/);
  // Der Ring des Rasters ohne Cursor liegt über Kopfzellen, fixierten Zellen und Spaltenwahl (#31058).
  const ring = declarationsOf(css, '.tl-table__frame:has(> .tl-table__grid:not([aria-activedescendant]):focus-visible)::after') ?? '';
  assert.match(ring, /z-index:\s*var\(--tl-layer-sticky\)/);
  assert.match(ring, /pointer-events:\s*none/);
  assert.match(declarationsOf(css, '.tl-table__columns') ?? '', /height:\s*var\(--tl-size-bar\)/);
  assert.match(declarationsOf(css, '.tl-table__freeze') ?? '', /height:\s*var\(--tl-size-bar\)/);
  assert.match(declarationsOf(readGenerated('drag', 'drag.css'), '.tl-popover.tl-drop-hint') ?? '', /status-error-border/);
});

// E8 (08.10.): fixierte und angeheftete Kopfzellen sind deckend — sie erben die Fläche der Kopfzeile, über die
// scrollende Überschriften laufen. Jede Kopfzelle isoliert ihren Stapel: die Einfügemarke eines Spaltenzugs
// (::before, layer-sticky) einer Überschrift, die unter die fixierten rollt, malt nicht über deren Zellen.
test('Kopf: haftende Zellen deckend, Einfügemarke einer Überschrift bleibt in ihrer Zelle', () => {
  assert.match(declarationsOf(css, '.tl-table__header-row') ?? '', /background:\s*var\(--tl-surface-layer-muted\)/);
  for (const lage of ['frozen', 'pinned']) {
    const d = declarationsOf(css, `.tl-table__header-cell[data-tl-state~="${lage}"]`) ?? '';
    assert.match(d, /position:\s*sticky/, lage);
    assert.match(d, /z-index:\s*var\(--tl-layer-raised\)/, lage);
    assert.match(d, /background:\s*inherit/, lage);
  }
  assert.match(declarationsOf(css, '.tl-table__header-cell') ?? '', /isolation:\s*isolate/);
});

// Fix-Runde 1 (07.10.): Füllen ist für Lesewerte ohne eigene Form. Eine Kapsel (Pill — seit P6 die Wurzel eines
// TLText als Pill —, Badge, Chip) direkt in der Zelle würde sonst zum Block über die ganze Zellbreite.
test('der Lesewert füllt die Zelle: nur span ohne Klasse und tl-text, keine Kapsel', () => {
  assert.equal(declarationsOf(css, '.tl-table__cell > span'), null, 'keine Füll-Regel für jeden span');
  for (const sel of ['.tl-table__cell > :where(span):not([class])', '.tl-table__cell > .tl-text']) {
    const d = declarationsOf(css, sel) ?? '';
    for (const re of [/display:\s*block/, /width:\s*100%/, /text-overflow:\s*ellipsis/, /white-space:\s*nowrap/]) assert.match(d, re, sel);
  }
  for (const [sels, body] of rulesOf(css))
    if (/\.tl-(pill|badge|chip)\b/.test(sels)) assert.doesNotMatch(body, /display\s*:|(^|[^-])width\s*:\s*100%/, sels);
});

test('Kapseln in der Zelle behalten ihre Form und bleiben in der Zelle (max-width), die Pill kürzt mit Ellipse', () => {
  const kapsel = declarationsOf(css, '.tl-table__cell > .tl-pill') ?? '';
  assert.match(kapsel, /max-width:\s*100%/);
  for (const k of ['.tl-table__cell > .tl-badge', '.tl-table__cell > .tl-chip']) assert.equal(declarationsOf(css, k), kapsel, k);
  assert.match(declarationsOf(css, '.tl-table__cell > .tl-pill > .tl-pill__label') ?? '', /min-width:\s*0/);
});


test('die Leerzeile klebt am linken Rand des Körpers, auch waagerecht gescrollt (Sichtprüfung 12.10.)', () => {
  // Befund: Filter nimmt die letzte Zeile, der Körper steht bei scrollLeft 500 — „Keine Einträge" lag links
  // außerhalb des Bildes. Die Zeile ist der einzige Block im Körper, der nicht mit den Spalten wandern soll.
  const d = declarationsOf(css, '.tl-table__body > [role="row"]:has(> .tl-status)') ?? '';
  assert.match(d, /position:\s*sticky/);
  assert.match(d, /inset-inline-start:\s*0/);
  const md = readComponent('table', 'table.contract.md');
  assert.match(md, /klebt am linken Rand des Körpers/);
});

test('der Kopf scrollt waagerecht ohne eigenen Balken (Hendrik 12.10.)', () => {
  // Vorher overflow: hidden — Mausrad und Trackpad über dem Kopf taten nichts; seit der Körper dem Kopf folgt,
  // darf der Kopf selbst scrollen.
  const d = declarationsOf(css, '.tl-table__header') ?? '';
  assert.match(d, /overflow-x:\s*auto/);
  assert.match(d, /overflow-y:\s*hidden/);
  assert.match(d, /scrollbar-width:\s*none/);
});


// --- UI-Durchgang 1, Task 4: Tabelle mit Tiefe (Spec §1) ---------------------------------------------------------

test('Tiefe: die Tabelle steht auf einer abgesetzten Fläche mit Rundung und Rand, ohne Schatten', () => {
  // Weder die füllende Tabelle noch die im Fließbereich (#30650), die statt zu füllen so hoch wie ihre Zeilen ist.
  const d = declarationsOf(css, '.tl-table:not(.tl-fill, [data-tl-state~="flowing"])') ?? '';
  assert.match(d, /background:\s*var\(--tl-surface-layer\)/);
  assert.match(d, /border-radius:\s*var\(--tl-radius-md\)/);
  assert.match(d, /border:\s*var\(--tl-border-width-sm\) solid var\(--tl-border-separator\)/);
  // Die Tabelle schwebt nicht (skalen.md „Schatten bekommt nur, was wirklich schwebt“): kein Schatten, auch kein
  // Primitiv, das am Modus vorbei die Regel umginge. Die füllende trägt ebenfalls keinen.
  assert.doesNotMatch(d, /shadow/);
  assert.doesNotMatch(css, /var\(--tl-shadow-/);
  assert.doesNotMatch(declarationsOfAll(css, '.tl-table.tl-fill'), /shadow/);
  assert.doesNotMatch(declarationsOfAll(css, '.tl-table'), /shadow/);
});

test('Tiefe: leiser Kopf — surface-layer-muted, Titel text-secondary in Großbuchstaben, auch unter der Spaltenwahl', () => {
  assert.match(declarationsOf(css, '.tl-table__header-row') ?? '', /background:\s*var\(--tl-surface-layer-muted\)/);
  const label = declarationsOf(css, '.tl-table__label') ?? '';
  assert.match(label, /(^|;)\s*color:\s*var\(--tl-text-secondary\)/);
  assert.match(label, /text-transform:\s*uppercase/);
  // Das Zahnrad deckt die Überschriften unter sich: es trägt die Fläche des Kopfes, ebenso der Verlauf davor.
  assert.match(declarationsOf(css, '.tl-table__columns') ?? '', /background:\s*var\(--tl-surface-layer-muted\)/);
  const verlauf = declarationsOf(css, '.tl-table__frame:has(.tl-table__header[data-tl-state~="covered"]) > .tl-table__columns::before') ?? '';
  assert.match(verlauf, /var\(--tl-surface-layer-muted\)/);
  assert.doesNotMatch(verlauf, /var\(--tl-surface-layer\)/);
});

// Alle Deklarationen, die ein Selektor in der Datei bekommt (declarationsOf liefert nur den ersten Block).
const alleDeklarationen = (css, selector) => rulesOf(css)
  .filter(([sels]) => sels.split(/,(?![^(]*\))/).map((x) => x.trim()).includes(selector)).map(([, d]) => d).join(';');
const ohneKommentar = (t) => t.replace(/\/\*[\s\S]*?\*\//g, '');

test('Tiefe: der Trichter ist ein tl-reveal-on-hover (layout.css), nur eine gefilterte Spalte zeigt ihn immer; Sortierpfeil und Gruppenmarke bleiben', () => {
  // Keine eigene Reveal-Regel in table.css: opacity, :focus-within und @media (hover: none) kommen aus layout.css;
  // table.css regelt nur die Breite des verborgenen Trichters (unten).
  assert.doesNotMatch(alleDeklarationen(css, '.tl-table__filter'), /opacity|transition/);
  for (const [sels] of rulesOf(css))
    if (/tl-table__filter/.test(sels)) assert.doesNotMatch(sels, /focus-within/, sels);
  // Ohne Zeigen regelt table.css nur Treffflächen (#30630), nie das Einblenden.
  for (const m of ohneKommentar(css).matchAll(/@media [^{]*hover: none[^{]*\{([\s\S]*?)\n\}/g))
    assert.doesNotMatch(m[1], /opacity|tl-table__filter(?![-\w])/);
  const gefiltert = alleDeklarationen(css, '.tl-table__header-cell[data-tl-state~="filtered"] .tl-table__filter');
  assert.match(gefiltert, /opacity:\s*1/);
  assert.match(gefiltert, /color:\s*var\(--tl-text-link\)/); // Markenblau seit #29999
  // Die Regel schlägt .tl-reveal-on-hover (0,1,0) und sein @media (hover: none) durch Spezifität (0,3,0).
  const layout = readGenerated('layout', 'layout.css');
  assert.match(alleDeklarationen(layout, '.tl-reveal-on-hover'), /opacity:\s*0/);
  assert.match(alleDeklarationen(layout, ':hover > .tl-reveal-on-hover'), /opacity:\s*1/);
  // Im Specimen trägt jeder Trichter die Klasse und steht direkt in der Kopfzelle (:hover > .tl-reveal-on-hover).
  const html = readComponent('table', 'table.spec.html');
  const trichter = [...html.matchAll(/<button[^>]*class="[^"]*\btl-table__filter\b[^"]*"/g)].map((m) => m[0]);
  assert.ok(trichter.length >= 4);
  for (const t of trichter) assert.match(t, /\btl-reveal-on-hover\b/);
  assert.match(html, /<\/button>\s*<button[^>]*tl-table__filter/, 'der Trichter steht neben dem Sortierknopf in der Kopfzelle');
  // Review !2206: verborgen hält der Trichter keine Breite, sonst endet der Titel einer Zahlenspalte vor den Ziffern.
  // Nur mit Zeiger (Touch zeigt ihn immer), und nicht beim Zeigen, bei Fokus in der Zelle oder mit aktivem Filter.
  const verborgen = '.tl-table__header-cell:not(:hover, :has(:focus-visible), [data-tl-state~="filtered"]) > .tl-table__filter';
  assert.match(rulesOf(css).find(([sels]) => sels === verborgen)?.[1] ?? '', /(?<![-\w])width:\s*0/);
  assert.match(ohneKommentar(css), /@media \(hover: hover\) \{\s*\.tl-table__header-cell:not\(:hover, :has\(:focus-visible\), \[data-tl-state~="filtered"\]\) > \.tl-table__filter/);
  // Was in Kraft ist, bleibt zu sehen: Sortierpfeil (im Sortierknopf) und Gruppenmarke haben keine Verbergen-Regel.
  for (const [sels, body] of rulesOf(css))
    if (/\.tl-table__mark/.test(sels)) assert.doesNotMatch(body, /opacity\s*:\s*0|visibility/, sels);
});

test('Tiefe: Spaltenlinien sind ab Werk aus und kommen mit data-tl-column-lines, ohne die Kante fixierter Spalten zu überstimmen', () => {
  assert.doesNotMatch(declarationsOfAll(css, '.tl-table__cell'), /border-right/);
  assert.doesNotMatch(declarationsOfAll(css, '.tl-table__header-cell'), /border-right/);
  const linie = /border-right:\s*var\(--tl-border-width-sm\) solid var\(--tl-border-separator\)/;
  for (const el of ['cell', 'header-cell'])
    assert.match(declarationsOf(css, `:where(.tl-table[data-tl-column-lines]) .tl-table__${el}`) ?? '', linie, el);
  // Die Linien stehen in :where (Spezifität (0,1,0)): frozen-last (0,2,0) behält border-emphasis, die letzte Zelle bleibt ohne.
  assert.match(declarationsOf(css, '.tl-table__cell:last-child') ?? '', /border-right:\s*0/);
  assert.match(declarationsOf(css, '.tl-table__cell[data-tl-state~="frozen-last"]') ?? '', /border-emphasis/);
});

test('Tiefe: der Trenner im Kopf steht immer, leise in Ruhe, unter dem Zeiger in voller Höhe (Review !2014)', () => {
  const ruhe = alleDeklarationen(css, '.tl-table__resize::after');
  assert.match(ruhe, /background:\s*var\(--tl-border-separator\)/);
  assert.match(ruhe, /width:\s*var\(--tl-border-width-sm\)/);
  assert.match(ruhe, /top:\s*var\(--tl-space-sm\)/);
  const zeiger = alleDeklarationen(css, '.tl-table__resize:hover::after');
  assert.match(zeiger, /background:\s*var\(--tl-border-interactive\)/);
  assert.match(zeiger, /width:\s*var\(--tl-border-width-md\)/);
  assert.match(zeiger, /top:\s*0/);
  // Wo die Zelle ihre Kante selbst zeichnet, keine zweite Linie daneben — aber der Griff zeigt sich unter dem Zeiger.
  for (const sel of [
    ':where(.tl-table[data-tl-column-lines]) .tl-table__resize:not(:hover, :active, :focus-visible)::after',
    '.tl-table__header-cell[data-tl-state~="frozen-last"] > .tl-table__resize:not(:hover, :active, :focus-visible)::after',
  ]) assert.match(alleDeklarationen(css, sel), /background:\s*transparent/, sel);
  // Die ganze Kopfzelle zeigt die Fläche unter dem Zeiger, sobald sie sortiert oder einen Griff trägt; eine getönte
  // Kopfzelle (data-tl-role) behält ihre Tönung.
  assert.match(alleDeklarationen(css, ".tl-table__header-cell:not([data-tl-role]):has(> .tl-table__sort, > .tl-table__resize):hover"),
    /background:\s*var\(--tl-surface-interactive-strong\)/);
  assert.doesNotMatch(ohneKommentar(css), /\.tl-table__header-cell:has\(> \.tl-table__sort, > \.tl-table__resize\):hover/);
  assert.match(alleDeklarationen(css, ".tl-table__columns:hover"), /background:\s*var\(--tl-surface-interactive-strong\)/);
  assert.doesNotMatch(ohneKommentar(css), /\.tl-table__sort:hover\)/);
});

test('Tiefe: Zebra als Attribut über das Zustandswort even — nie nth-child, und Auswahl und Zeigen gewinnen', () => {
  const zebra = ':where(.tl-table[data-tl-striped] .tl-table__row[data-tl-state~="even"])';
  assert.match(declarationsOf(css, zebra) ?? '', /background:\s*var\(--tl-surface-layer-muted\)/);
  assert.doesNotMatch(ohneKommentar(css), /nth-child|nth-of-type|:nth-/);
  // Gleiche Spezifität (0,0,0) wie Zeigen und Auswahl: die Reihenfolge entscheidet. Zebra nach der Grundfläche, vor beiden.
  const i = (t) => css.indexOf(t);
  assert.ok(i(':where(.tl-table__row) {') < i(zebra));
  assert.ok(i(zebra) < i(':where(.tl-table__row:not([data-tl-state~="locked"]):hover)'));
  assert.ok(i(zebra) < i(':where(.tl-table__row[aria-selected="true"]) {'));
  assert.ok(i(zebra) < i(':where(.tl-table__row[aria-selected="true"]:hover)'));
  // Alle drei in :where: eine Klasse stark (Ablegen, drag.css) übermalt sie weiterhin ohne Spezifitätskampf.
  assert.doesNotMatch(css, /(^|\n)\.tl-table\[data-tl-striped\]/);
});

test('Tiefe: Zahlen rechtsbündig mit tabular-nums, Kopf mit ausgerichtet', () => {
  for (const el of ['cell', 'header-cell']) {
    const d = declarationsOf(css, `.tl-table__${el}[data-tl-align="end"]`) ?? '';
    assert.match(d, /text-align:\s*end/, el);
    assert.match(d, /justify-content:\s*flex-end/, el);
    assert.match(d, /font-variant-numeric:\s*tabular-nums/, el);
  }
  // Ein Eingabefeld erbt text-align nicht: die Zahl, die man in der Zeile bearbeitet, steht sonst am Anfang.
  const feld = declarationsOf(css, '.tl-table__cell[data-tl-align="end"] .tl-field') ?? '';
  assert.match(feld, /text-align:\s*end/);
});

test('Tiefe: keine Spiegelung per row-reverse — sie dreht nur das Bild, der Fokus springt gegen die Leserichtung', () => {
  // Der Kopf einer Zahlenspalte behält die Folge jeder Spalte (TLTableView); nur sein Inhalt rückt ans Ende der Zelle.
  for (const [sel, d] of rulesOf(css)) assert.doesNotMatch(d, /row-reverse/, sel);
});

test('Tiefe: die Gruppenzeile ist eine eigene Zeilenform, ihre Anzahl eine Kapsel', () => {
  assert.match(declarationsOf(css, ':where(.tl-table__row[data-tl-state~="group"])') ?? '', /background:\s*var\(--tl-surface-layer-muted\)/);
  const i = (t) => css.indexOf(t);
  assert.ok(i(':where(.tl-table__row[data-tl-state~="group"])') < i(':where(.tl-table__row:not([data-tl-state~="locked"]):hover)'), 'Zeigen und Auswahl gewinnen');
  const k = declarationsOf(css, '.tl-table__count') ?? '';
  assert.match(k, /border-radius:\s*var\(--tl-radius-full\)/);
  assert.match(k, /background:\s*var\(--tl-surface-interactive-strong\)/);
  // text-secondary hielte auf der Kapsel dunkel nur 4,27: text-primary, Paar steht in pairs.mjs.
  assert.match(k, /(^|;)\s*color:\s*var\(--tl-text-primary\)/);
  assert.doesNotMatch(k, /text-secondary/);
});

test('Tiefe: „+ n weitere“ ist ein Element der Filterleiste, das nur sein Layout braucht (Chip liefert die Form)', () => {
  assert.match(declarationsOf(css, '.tl-table__more') ?? '', /flex:\s*none/);
});

test('#30643: ein benannter Filter ist höchstens size-filter-preset-max breit, das Entfernen schrumpft nicht', () => {
  assert.match(declarationsOf(css, '.tl-table__preset') ?? '', /max-width:\s*var\(--tl-size-filter-preset-max\)/);
  assert.match(declarationsOf(css, '.tl-table__preset > .tl-menu__item') ?? '', /min-width:\s*0/);
  assert.match(declarationsOf(css, '.tl-table__preset > .tl-button') ?? '', /flex-shrink:\s*0/);
  assert.deepEqual(missingInContract(readComponent('table', 'table.contract.md'),
    ['tl-table__preset', '--tl-size-filter-preset-max']), []);
  assert.ok(readComponent('table', 'table.spec.html').includes('tl-table__preset'), 'Specimen zeigt tl-table__preset');
});

test('Tiefe: Vertrag und Specimen nennen die neuen Attribute und Klassen', () => {
  const md = readComponent('table', 'table.contract.md');
  assert.deepEqual(missingInContract(md, ['data-tl-striped', 'data-tl-column-lines', 'data-tl-align="end"',
    'data-tl-state~="group"', 'data-tl-state~="even"', 'tl-table__more', 'tl-type-overline', '--tl-surface-layer-muted', 'tl-reveal-on-hover']), []);
  // Die Tabelle hat keine eigene Dichte: sie erbt die der Seite (#30233).
  assert.doesNotMatch(md, /data-tl-density="/, 'der Vertrag kennt kein Dichte-Attribut an der Tabelle');
  const html = readComponent('table', 'table.spec.html');
  for (const t of ['data-tl-striped', 'data-tl-column-lines', 'data-tl-align="end"', 'tl-table__more', 'tl-type-overline',
    'data-tl-state="filtered"', 'aria-sort="ascending"'])
    assert.ok(html.includes(t), `Specimen zeigt ${t}`);
  for (const wort of ['group', 'even']) assert.match(html, new RegExp(`data-tl-state="[^"]*\\b${wort}\\b`), `Specimen zeigt das Zustandswort ${wort}`);
});

test('der Knopf im Streifen der Spaltenwahl trägt den Ring innen: tl-table schneidet, rechts bündig wäre er weg (Hendrik 27.10.)', () => {
  assert.match(declarationsOf(css, '.tl-table__columns > .tl-button:focus-visible') ?? '', /outline-offset:\s*calc\(-1 \* var\(--tl-focus-offset\)\)/);
});

// Z10 (Nachtrag 3): beim Ziehen einer Spalte trägt der Zielblock im Kopf drop-target. Fixierte Kopfzellen
// erben die Fläche (table.css, (0,2,0)); die Regel steht in drag.css (der Ziehen-Block zeichnet die Zustände) mit (0,3,0).
test('Kopf: drop-target färbt auch fixierte Kopfzellen, Spezifität schlägt die Lage-Regel', () => {
  const drag = readGenerated('drag', 'drag.css');
  const regeln = rulesOf(drag);
  for (const lage of ['frozen']) {
    const sel = `.tl-table__header-cell[data-tl-state~="${lage}"][data-tl-state~="drop-target"]`;
    const r = regeln.find(([s]) => s.split(',').map((x) => x.trim()).includes(sel));
    assert.ok(r, `Regel für ${lage} + drop-target fehlt in drag.css`);
    assert.match(r[1], /background:\s*var\(--tl-surface-interactive-strong\)/);
    // (0,3,0): Klasse + zwei Attribute > Klasse + ein Attribut der Lage-Regel (0,2,0).
    assert.equal((sel.match(/\[/g) ?? []).length + (sel.match(/\.[a-z]/g) ?? []).length, 3);
  }
  assert.doesNotMatch(css, /drop-target/, 'table.css zeichnet kein drop-target');
});
