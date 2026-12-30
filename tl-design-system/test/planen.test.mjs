// Welle 5c (Spec 2026-10-19 Planen und Ziehen §4, §8): gefüllte Kategorien für Termine und die beiden
// Kandidaten der Beschriftung als Rollen. Was derive daraus rechnet, prüft derive.test.mjs.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { readComponent, readGenerated, declarationsOf, declarationsOfAll, rulesOf, namedInContract } from './lib/component.mjs';

const T = JSON.parse(readFileSync(new URL('../src/tokens.json', import.meta.url)));
const P = JSON.parse(readFileSync(new URL('../src/primitives.json', import.meta.url)));
const TOKENS_CSS = readFileSync(new URL('../dist/tokens.css', import.meta.url), 'utf8');
const MODES = ['light', 'dark'];
const KATEGORIEN = [1, 2, 3, 4, 5, 6, 7, 8];

/** Der Block eines Modus in dist/tokens.css: von seinem Selektor bis zur schließenden Klammer. */
const blockVon = (selektor) => {
  const start = TOKENS_CSS.indexOf(selektor);
  assert.ok(start >= 0, `${selektor} fehlt in dist/tokens.css`);
  return TOKENS_CSS.slice(start, TOKENS_CSS.indexOf('\n}', start));
};

test('kategorie: gefüllte Fläche je Kategorie in beiden Modi', () => {
  // Die dunklen -border-Stufen, nach der Rechnung der Diagrammfarben nummeriert (Töne 238°, 186°, 2°, 285°, 56°,
  // 311°, 123°, 337°): weiße Schrift hält dort 5,3–5,4:1 (Spec 5c §4).
  const soll = ['{blue-48}', '{red-46}', '{blue-46}', '{teal-48}', '{amber-47}', '{magenta-46}', '{green-48}', '{magenta-47}'];
  for (const m of MODES) for (const k of KATEGORIEN)
    assert.equal(T.color[m][`category-${k}-surface`], soll[k - 1], `${m}: category-${k}-surface`);
});

test('kategorie: Schrift gerechnet', () => {
  for (const m of MODES) for (const k of KATEGORIEN)
    assert.deepEqual(T.derived[m][`text-on-category-${k}`], { surface: `category-${k}-surface` }, `${m}: text-on-category-${k}`);
  // Helle Schrift in beiden Modi, wie heute (Spec 5c §4).
  for (const sel of ['[data-tl-mode="light"] {', '[data-tl-mode="dark"] {'])
    assert.match(blockVon(sel), new RegExp(`--tl-text-on-category-1: ${P.color['gray-0']};`), sel);
});

test('kandidaten: als Rollen', () => {
  for (const m of MODES) {
    assert.equal(T.color[m]['text-contrast-light'], T.derived.candidates.light, `${m}: text-contrast-light`);
    assert.equal(T.color[m]['text-contrast-dark'], T.derived.candidates.dark, `${m}: text-contrast-dark`);
  }
  assert.equal(T.derived.candidates.light, '{gray-0}');
  assert.equal(T.derived.candidates.dark, '{gray-77}');
});

// --- tl-calendar (Spec 5c §3) -------------------------------------------------------------------------
// Der Block liest nur Tokens; die Kategorie-Regeln schreibt der Generator (Marker in calendar.css).

const KALENDER = (() => { try { return readGenerated('calendar', 'calendar.css'); } catch { return ''; } })();
const kalenderQuelle = () => readComponent('calendar', 'calendar.css');
const kalenderRegel = (sel) => declarationsOfAll(KALENDER, sel);

test('calendar: ein gesperrter Termin zeigt keine Hand und als Chip kein Zeigen, ein verschiebbarer den Griff', () => {
  for (const termin of ['.tl-calendar__event', '.tl-calendar__chip']) {
    assert.match(declarationsOfAll(KALENDER, termin), /cursor:\s*pointer/, termin);
    assert.match(kalenderRegel(`${termin}[data-tl-state~="locked"]`), /cursor:\s*default/, termin);
    assert.match(kalenderRegel(`${termin}[data-tl-state~="locked"][data-tl-state~="movable"]`), /cursor:\s*grab/, termin);
  }
  assert.equal(declarationsOf(KALENDER, '.tl-calendar__chip:hover') ?? '', '');
  assert.match(kalenderRegel('.tl-calendar__chip:not([data-tl-state~="locked"]):hover'), /surface-interactive-hover/);
  const md = readComponent('calendar', 'calendar.contract.md');
  for (const n of ['events[].locked', 'data-tl-state~="locked"', 'data-tl-state~="movable"']) {
    assert.ok(md.includes(n), `calendar.contract.md nennt ${n}`);
  }
});

test('calendar: Termin gefüllt in der Kategorie', () => {
  for (const k of KATEGORIEN) {
    const d = kalenderRegel(`.tl-calendar__event[data-tl-role="category-${k}"]`);
    assert.match(d, new RegExp(`background:\\s*var\\(--tl-category-${k}-surface\\)`), `Fläche category-${k}`);
    assert.match(d, new RegExp(`color:\\s*var\\(--tl-text-on-category-${k}\\)`), `Schrift category-${k}`);
    const punkt = kalenderRegel(`.tl-calendar__chip-dot[data-tl-role="category-${k}"]`);
    assert.match(punkt, new RegExp(`background:\\s*var\\(--tl-category-${k}-surface\\)`), `Punkt category-${k}`);
  }
  const ohne = declarationsOf(KALENDER, '.tl-calendar__event') ?? '';
  assert.match(ohne, /background:\s*var\(--tl-surface-brand\)/);
  assert.match(ohne, /color:\s*var\(--tl-text-on-brand\)/);
  assert.match(declarationsOf(KALENDER, '.tl-calendar__chip-dot') ?? '', /background:\s*var\(--tl-surface-brand\)/);
  // Die 16 + 8 Regeln stehen nicht von Hand in der Quelle, sondern als Marker.
  assert.doesNotMatch(kalenderQuelle().replace(/\/\*[\s\S]*?\*\//g, ''), /--tl-(category-\d+-surface|text-on-category-\d+)/);
});

test('calendar: ausgewählt ist ein Ring', () => {
  const d = kalenderRegel('.tl-calendar__event[aria-selected="true"]::after');
  for (const r of [/content:\s*""/, /position:\s*absolute/, /inset:\s*0/,
    /border:\s*var\(--tl-border-width-md\) solid var\(--tl-border-selected\)/, /border-radius:\s*inherit/,
    /pointer-events:\s*none/]) assert.match(d, r);
  // Auf der Füllung trägt der Ring die Schriftfarbe (hält gegen jede Fläche), am Chip bleibt border-selected.
  assert.match(d, /border-color:\s*currentColor/);
  assert.doesNotMatch(kalenderRegel('.tl-calendar__chip[aria-selected="true"]::after'), /currentColor/);
  assert.doesNotMatch(kalenderQuelle().replace(/\/\*[\s\S]*?\*\//g, ''), /(^|[\s;{])outline\s*:/);
});

test('calendar: das Anlegen-Feld ist nicht blass', () => {
  assert.match(kalenderRegel('.tl-calendar__event[data-tl-state~="preview"]'), /opacity:\s*0\.4/);
  assert.match(kalenderRegel('.tl-calendar__event[data-tl-state~="preview"]:has(.tl-calendar__create)'), /opacity:\s*1\b/);
});

test('calendar: das Anlegen-Feld bricht um und wächst, der Titel im Zeitraster bricht um', () => {
  const feld = kalenderRegel('.tl-calendar__event .tl-calendar__create');
  assert.match(feld, /(^|[\s;])flex:\s*1\b/);
  assert.match(feld, /field-sizing:\s*content/);
  assert.match(feld, /max-block-size:\s*100%/);
  assert.match(feld, /resize:\s*none/);
  assert.match(kalenderRegel('.tl-calendar__column .tl-calendar__event-title'), /white-space:\s*normal/);
  // An Wortgrenzen und nach Silben, nicht an jeder Stelle (anywhere brach „Quartalsplanun/g“).
  assert.match(kalenderRegel('.tl-calendar__column .tl-calendar__event-title'), /overflow-wrap:\s*break-word/);
  assert.match(kalenderRegel('.tl-calendar__column .tl-calendar__event-title'), /hyphens:\s*auto/);
  assert.doesNotMatch(kalenderRegel('.tl-calendar__event .tl-calendar__create'), /overflow-wrap:\s*anywhere/);
  assert.match(kalenderRegel('.tl-calendar__column .tl-calendar__event-time'), /flex:\s*none/);
  assert.match(kalenderRegel('.tl-calendar__column .tl-calendar__event[data-tl-state~="narrow"] .tl-calendar__event-title'), /white-space:\s*nowrap/);
  // U94: the title ends on a whole line with an ellipsis (line-clamp on a vertical box); a narrow one stays one line
  // in a block, where text-overflow works.
  const titel = kalenderRegel('.tl-calendar__column .tl-calendar__event-title');
  assert.match(titel, /display:\s*-webkit-box/);
  assert.match(titel, /-webkit-box-orient:\s*vertical/);
  assert.match(kalenderRegel('.tl-calendar__column .tl-calendar__event[data-tl-state~="narrow"] .tl-calendar__event-title'), /display:\s*block/);
  // A narrow event shows only its title, as macOS: the clock and the time would only show cut.
  assert.match(kalenderRegel('.tl-calendar__column .tl-calendar__event[data-tl-state~="narrow"] .tl-calendar__event-time'), /display:\s*none/);
});

test('calendar: der Ring des Anlegen-Felds liegt im Innenabstand, nicht auf der Schrift', () => {
  // Der Ring liegt nach innen (outline-offset negativ, Liste der schneidenden Behälter); den Abstand zur Schrift trägt
  // darum das Feld selbst, der Platzhalter keinen.
  assert.match(kalenderRegel('.tl-calendar__event:has(> .tl-calendar__create)'), /padding:\s*0\b/);
  assert.match(kalenderRegel('.tl-calendar__event .tl-calendar__create'), /padding:\s*var\(--tl-space-2xs\) var\(--tl-space-xs\)/);
});

test('calendar: ein Balken im Monat bleibt in seiner Zeile', () => {
  // Ein Balken ist Schrift (label, 16 px) und Innenabstand 2xs oben und unten: 24 px = size-6. Eine kleinere Zeile ließe
  // ihn herausragen und den Balken darunter berühren, ohne Innenabstand läge der Auswahlring auf der Schrift.
  assert.match(kalenderRegel('.tl-calendar__overlay'), /grid-auto-rows:\s*var\(--tl-size-6\)/);
  assert.match(kalenderRegel('.tl-calendar__event'), /padding:\s*var\(--tl-space-2xs\) var\(--tl-space-xs\)/);
  assert.doesNotMatch(kalenderRegel('.tl-calendar__overlay .tl-calendar__event'), /padding/);
});

test('calendar: heute überall derselbe Kreis', () => {
  for (const sel of ['.tl-calendar__day-head[aria-current="date"] .tl-calendar__day-number',
    '.tl-calendar__day > .tl-calendar__day-number[aria-current="date"]',
    '.tl-calendar__mini-day[aria-current="date"]:not([aria-pressed])']) {
    const d = kalenderRegel(sel);
    assert.match(d, /background:\s*var\(--tl-surface-brand\)/, sel);
    assert.match(d, /color:\s*var\(--tl-text-on-brand\)/, sel);
    assert.match(d, /border-radius:\s*var\(--tl-radius-full\)/, sel);
  }
});

test('calendar: wo ein Tag gewählt wird, gehört die volle Fläche dem gewählten, heute ist ein Ring', () => {
  const gewaehlt = kalenderRegel('.tl-calendar__mini-day[aria-pressed="true"]');
  assert.match(gewaehlt, /background:\s*var\(--tl-surface-brand\)/);
  assert.match(gewaehlt, /color:\s*var\(--tl-text-on-brand\)/);
  const heute = kalenderRegel('.tl-calendar__mini-day[aria-current="date"][aria-pressed="false"]');
  assert.match(heute, /box-shadow:\s*inset 0 0 0 var\(--tl-border-width-md\) var\(--tl-border-selected\)/);
  // Keine Regel füllt heute, solange ein anderer oder kein Tag gewählt ist.
  for (const [sel, d] of rulesOf(KALENDER).filter(([s]) => /mini-day[^,]*aria-current="date"/.test(s)))
    if (/background:\s*var\(--tl-surface-brand\)/.test(d)) assert.match(sel, /mini-day\[aria-current="date"\]:not\(\[aria-pressed\]\)/, sel);
  // Heute gewählt: ein Ring in der Schriftfarbe auf der Fläche der Wahl.
  assert.match(kalenderRegel('.tl-calendar__mini-day[aria-pressed="true"][aria-current="date"]'), /box-shadow:[^;]*var\(--tl-text-on-brand\)/);
});

test('calendar: Flächen', () => {
  assert.match(kalenderRegel('.tl-calendar__column'), /background:\s*var\(--tl-surface-base\)/);
  assert.match(kalenderRegel('.tl-calendar__work'), /background:\s*var\(--tl-surface-layer\)/);
  const jetzt = kalenderRegel('.tl-calendar__now');
  assert.match(jetzt, /var\(--tl-status-error-border\)/);
  assert.match(jetzt, /var\(--tl-border-width-md\)/);
  assert.match(kalenderRegel('.tl-calendar__hour-line'), /var\(--tl-border-separator\)/);
  const mit = (zustand) => rulesOf(KALENDER).filter(([s]) => s.includes(`[data-tl-state~="${zustand}"]`)).map(([, d]) => d).join(';');
  assert.match(mit('nonworking'), /background:\s*var\(--tl-surface-base\)/);
  assert.match(mit('other'), /color:\s*var\(--tl-text-secondary\)/);
  // U93: the year marks no weekend.
  assert.equal(rulesOf(KALENDER).filter(([s]) => /mini-day\[data-tl-state~="nonworking"\]/.test(s)).length, 0);
});

test('calendar: keine Literale', () => {
  const ohne = kalenderQuelle().replace(/\/\*[\s\S]*?\*\//g, '');
  assert.doesNotMatch(ohne, /#[0-9a-f]{3,6}\b/i);
  assert.doesNotMatch(ohne, /rgba\(/);
  assert.doesNotMatch(ohne, /\d+px/);
  assert.doesNotMatch(ohne, /z-index:\s*\d/);
  assert.doesNotMatch(ohne, /font-size/);
  assert.doesNotMatch(ohne, /data-tl-state~="(drop-|dragging)/);
});

// --- tl-data-grid (Spec 5c §5) ----------------------------------------------------------------------------
// Spalten und Karten aus Tokens; Einfügelinie, Ablegen und Ablehnung zeichnet allein drag.css.

const leseOder = (dir, file) => { try { return readGenerated(dir, file); } catch { return ''; } };
const ohneKommentar = (css) => css.replace(/\/\*[\s\S]*?\*\//g, '');
const vertrag = (dir) => { try { return readComponent(dir, `${dir}.contract.md`); } catch { return ''; } };
const regel = declarationsOfAll;

const DATA_GRID = leseOder('data-grid', 'data-grid.css');

test('data-grid: Spalten und Karten aus Tokens', () => {
  const spalte = regel(DATA_GRID, '.tl-data-grid__column');
  assert.match(spalte, /var\(--tl-size-12\)/, 'Breite size-12');
  assert.match(spalte, /max-width:\s*var\(--tl-size-13\)/, 'Höchstbreite size-13');
  assert.match(spalte, /background:\s*var\(--tl-surface-base\)/);
  assert.match(spalte, /border-radius:\s*var\(--tl-radius-md\)/);
  assert.match(regel(DATA_GRID, '.tl-data-grid__label'), /text-overflow:\s*ellipsis/);
  const karte = regel(DATA_GRID, '.tl-data-grid__card');
  assert.match(karte, /border:\s*var\(--tl-border-width-sm\) solid var\(--tl-border-separator\)/);
  assert.doesNotMatch(karte, /box-shadow/, 'eine Karte schwebt nicht (tl-item, Q24)');
  assert.match(karte, /padding:[^;]*calc\(var\(--tl-space-xs\) \+ var\(--tl-size-icon-md\) \+ var\(--tl-space-xs\)\)/,
    'die Karte hält die Ecke des Auswahlhakens frei');
  assert.match(karte, /flex-shrink:\s*0/,
    'die Karten-Liste rollt, statt ihre Karten unter den Text zu stauchen (tl-item setzt min-height: 0; Sichtprüfung 23.10.)');
  const ohne = ohneKommentar(DATA_GRID);
  assert.ok(ohne.trim(), 'data-grid.css fehlt');
  assert.doesNotMatch(ohne, /999px/);
  assert.doesNotMatch(ohne, /z-index/);
  assert.doesNotMatch(ohne, /#[0-9a-f]{3,8}\b/i);
});

test('data-grid: mit Zeilen teilen sich Köpfe und Zellen aller Zeilen die Spalten eines Rasters', () => {
  const rows = regel(DATA_GRID, '.tl-data-grid__rows');
  assert.match(rows, /display:\s*grid/);
  assert.match(rows, /align-content:\s*start/, 'die Zeilen strecken sich nicht über die Höhe des Rollbereichs');
  assert.doesNotMatch(rows, /column-gap|[^-]gap:/, 'der Abstand der Spalten ist eine Spur der inline gesetzten Vorlage');
  for (const sel of ['.tl-data-grid__heads', '.tl-data-grid__row', '.tl-data-grid__cells']) {
    const r = regel(DATA_GRID, sel);
    assert.match(r, /grid-template-columns:\s*subgrid/, `${sel}: die Spalten des gemeinsamen Rasters`);
    assert.match(r, /grid-column:\s*1 \/ -1/, `${sel}: über alle Spalten`);
  }
  assert.match(regel(DATA_GRID, '.tl-data-grid__row-header'), /grid-column:\s*1 \/ -1/);
});

test('data-grid: eine eigene Breite gilt genau, ohne die Grenzen der übrigen Spalten', () => {
  for (const sel of ['.tl-data-grid__column--fixed', '.tl-data-grid__column--content']) {
    const r = regel(DATA_GRID, sel);
    assert.match(r, /flex:\s*none/, sel);
    assert.match(r, /min-width:\s*0/, sel);
    assert.match(r, /max-width:\s*none/, sel);
  }
});

test('data-grid: verborgene Beschriftungen liegen im Rollbereich', () => {
  for (const sel of ['.tl-data-grid__column', '.tl-data-grid__rows'])
    assert.match(regel(DATA_GRID, sel), /position:\s*relative/, sel);
  assert.ok(namedInContract(vertrag('data-grid'), 'tl-visually-hidden'));
});

test('data-grid: die Rollbereiche halten den Ring einer fokussierten Karte im Sichtfeld', () => {
  for (const sel of ['.tl-data-grid', '.tl-data-grid__rows', '.tl-data-grid__cards'])
    assert.match(regel(DATA_GRID, sel), /scroll-padding:\s*var\(--tl-space-xs\)/, `${sel}: scroll-padding space-xs`);
  assert.match(vertrag('data-grid'), /scrollIntoView/, 'der Vertrag nennt das Rollen zur fokussierten Karte');
});

test('data-grid: Ziehen nur über drag.css', () => {
  assert.doesNotMatch(ohneKommentar(DATA_GRID), /drop-before|drop-after|drop-onto|drop-refused|dragging/);
  const md = vertrag('data-grid');
  for (const n of ['data-tl-state', 'tl-drop-hint', 'tl-item', 'tl-badge'])
    assert.ok(namedInContract(md, n), `data-grid.contract.md nennt ${n}`);
});

// --- tl-dashboard (Spec 5c §6) ------------------------------------------------------------------------

const DASHBOARD = leseOder('dashboard', 'dashboard.css');
const BASE = readFileSync(new URL('../dist/base.css', import.meta.url), 'utf8');

test('dashboard: Kachel ist eine Karte', () => {
  const md = vertrag('dashboard');
  for (const n of ['tl-card', 'tl-overlay__action', 'tl-overlay__layer--top-right', 'tl-visually-hidden', 'data-tl-axis="horizontal"'])
    assert.ok(namedInContract(md, n), `dashboard.contract.md nennt ${n}`);
  assert.ok(ohneKommentar(DASHBOARD).trim(), 'dashboard.css fehlt');
  assert.doesNotMatch(regel(DASHBOARD, '.tl-dashboard__tile'), /box-shadow/);
  assert.doesNotMatch(ohneKommentar(DASHBOARD), /box-shadow/, 'kein Schatten, auch nicht beim Zeigen');
  assert.match(regel(DASHBOARD, '.tl-dashboard__cover'), /cursor:\s*move/);
  // Eine Kachel mit Aktion ist aktivierbar (tl-activatable, layout.css): die eine allgemeine Regel, kein Zeiger, kein
  // Rand und kein Knopf der Kachel im Dashboard selbst (#30569).
  assert.doesNotMatch(ohneKommentar(DASHBOARD), /cursor:\s*pointer|border-interactive|tl-dashboard__action/);
  assert.match(vertrag('dashboard'), /tl-activatable/);
});

// --- tl-activatable (#30569): das Element, das ein Klick öffnet — Kachel und Eintrag ------------------------------

const LAYOUT = leseOder('layout', 'layout.css');

test('activatable: Zeiger, Rand beim Zeigen, Fokusring, verborgener Knopf', () => {
  const OFFEN = '.tl-activatable:has(> .tl-activatable__action:not(:disabled, [aria-disabled="true"]))';
  assert.match(regel(LAYOUT, OFFEN), /cursor:\s*pointer/);
  // Zeigen — wie die Kachel: border-interactive am Element und an der Karte darin, kein Schatten.
  const zeigen = rulesOf(LAYOUT).filter(([s]) => s.includes(`${OFFEN}:hover`));
  assert.equal(zeigen.length, 1, 'eine Regel für das gezeigte aktivierbare Element');
  assert.ok(zeigen[0][0].includes(`${OFFEN}:hover .tl-card:not(.tl-card .tl-card)`),
    'die äußerste Karte in der Hülle eines Eintrags trägt den Rand');
  assert.match(zeigen[0][1], /border-color:\s*var\(--tl-border-interactive\)/);
  assert.doesNotMatch(zeigen[0][1], /box-shadow/);
  assert.doesNotMatch(LAYOUT.slice(LAYOUT.indexOf('.tl-activatable')), /--tl-focus-ring/);
  // Der Fokusring kommt aus base.css: die eine Ring-Regel trägt das Element als Alternative.
  const ring = /([^{}]+)\{\s*outline:\s*var\(--tl-focus-width\) solid var\(--tl-focus-ring\);/.exec(BASE);
  assert.ok(ring, 'Ring-Regel fehlt');
  assert.ok(ring[1].split(/,\n/).map((s) => s.trim()).includes('.tl-activatable:has(> .tl-activatable__action:focus-visible)'),
    'das Element trägt den Ring, wenn sein verborgener Knopf den Fokus hat');
  // Der verborgene Knopf steht mit Abstand space-sm zur Kante: sein Ring liegt im Element (focus-clip).
  const knopf = regel(LAYOUT, '.tl-activatable__action');
  assert.match(knopf, /position:\s*absolute/);
  assert.match(knopf, /inset-block-start:\s*var\(--tl-space-sm\)/);
  assert.match(knopf, /inset-inline-start:\s*var\(--tl-space-sm\)/);
});

// --- tl-value-list (Spec 5c §7) und die Zellregeln -----------------------------------------------------

const WERTELISTE = leseOder('value-list', 'value-list.css');
const TABELLE = readGenerated('table', 'table.css');

test('value-list: Block und Zelle', () => {
  assert.match(regel(WERTELISTE, '.tl-value-list--block'), /flex-direction:\s*column/);
  const zelle = regel(TABELLE, '.tl-table__cell > .tl-value-list:where(span)');
  for (const r of [/text-overflow:\s*ellipsis/, /overflow:\s*hidden/, /white-space:\s*nowrap/, /display:\s*block/])
    assert.match(zelle, r, 'Lesewert in der Zelle: ganze Breite, Ellipse');
  const eintraege = rulesOf(TABELLE).filter(([s]) => s.includes('.tl-table__cell .tl-value-list--block')).map(([, d]) => d).join(';');
  assert.match(eintraege, /display:\s*inline/, 'die Einträge der Variante --block stehen in der Zelle in einer Zeile');
  assert.match(regel(TABELLE, '.tl-table__cell > .tl-stack--row'), /inline-size:\s*100%/);
  const befehl = regel(TABELLE, '.tl-table__cell--command');
  assert.match(befehl, /padding:\s*0/);
  assert.match(befehl, /justify-content:\s*center/);
  assert.match(regel(TABELLE, '.tl-table__header-cell.tl-table__cell--command'), /padding:\s*0/);
  assert.doesNotMatch(ohneKommentar(TABELLE), /tlValueList|tlRowCommandCell|tlStack/);
  // Der Griff ist ein Part Button: kein eigener Block.
  assert.doesNotMatch(ohneKommentar(WERTELISTE), /__handle/);
});

test('drop-hint: im Block drag', () => {
  const drag = readGenerated('drag', 'drag.css');
  assert.match(regel(drag, '.tl-popover.tl-drop-hint'), /border-color:\s*var\(--tl-status-error-border\)/);
  assert.doesNotMatch(TABELLE, /tl-table__hint/);
});
