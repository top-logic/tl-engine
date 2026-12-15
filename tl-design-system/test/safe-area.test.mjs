// #30588: die sicheren Bereiche des Handys (viewport-fit=cover). Jede Regel hält eine Fläche bis an den Rand und
// ihren Inhalt aus Notch, Dynamic Island und Home-Balken; ohne sichere Bereiche ist env() 0 und nichts ändert sich.
// Die Höhen von AppBar und BottomBar, die Grenzen der Fensterfläche, den Abstand des Snackbars und den Rand des
// Anmeldehintergrunds prüfen navigation.test.mjs, overlays.test.mjs und login-backdrop.test.mjs.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readGenerated, declarationsOfAll } from './lib/component.mjs';

/** Die Deklarationen aller Regeln mit genau diesem Selektor, Leerraum zu einem Zeichen zusammengezogen. */
const decl = (dir, sel) => declarationsOfAll(readGenerated(dir, `${dir}.css`), sel).replace(/\s+/g, ' ');

/** Prüft, dass jede der Deklarationen in der Regel steht. */
function has(dir, sel, ...declarations) {
  const d = decl(dir, sel);
  for (const x of declarations) assert.ok(d.includes(x), `${sel}: ${x} fehlt in ${d}`);
}

const SIDES = 'env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)';

test('#30588 AppBar und BottomBar: Fläche bis an den Rand, Inhalt im freien Bereich', () => {
  has('app-bar', '.tl-app-bar', 'padding: env(safe-area-inset-top) max(var(--tl-space-sm), env(safe-area-inset-right)) 0'
    + ' max(var(--tl-space-sm), env(safe-area-inset-left));');
  has('bottom-bar', '.tl-bottom-bar',
    'padding: 0 env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left);');
});

test('#30588 Shell: ohne Kopf oben frei, der Inhalt seitlich, ohne Fuß unten', () => {
  has('app-shell', '.tl-app-shell:not(:has(> .tl-app-shell__header))', 'padding-top: env(safe-area-inset-top);');
  has('app-shell', '.tl-app-shell__content',
    'padding-right: env(safe-area-inset-right);', 'padding-left: env(safe-area-inset-left);');
  has('app-shell', '.tl-app-shell:not(:has(> .tl-app-shell__footer)) > .tl-app-shell__content',
    'padding-bottom: env(safe-area-inset-bottom);');
});

test('#30588 Rail: reicht mit ihrer Fläche in den freien Rand der Shell, ihre Einträge nicht', () => {
  const nav = '.tl-app-shell__content > .tl-sidebar > .tl-sidebar__nav';
  has('sidebar', nav, 'width: calc(var(--tl-size-sidebar) + env(safe-area-inset-left));',
    'margin-left: calc(-1 * env(safe-area-inset-left));', 'padding-left: env(safe-area-inset-left);');
  has('sidebar', '.tl-app-shell__content > .tl-sidebar[data-tl-state~="collapsed"] > .tl-sidebar__nav',
    'width: calc(var(--tl-size-row) + 2 * var(--tl-space-2xs) + env(safe-area-inset-left));');
  has('sidebar', `${nav}:dir(rtl)`, 'width: calc(var(--tl-size-sidebar) + env(safe-area-inset-right));',
    'margin-right: calc(-1 * env(safe-area-inset-right));', 'margin-left: 0;',
    'padding-right: env(safe-area-inset-right);', 'padding-left: 0;');
  has('sidebar', `.tl-app-shell:not(:has(> .tl-app-shell__footer)) > ${nav}`,
    'margin-bottom: calc(-1 * env(safe-area-inset-bottom));', 'padding-bottom: env(safe-area-inset-bottom);');
});

test('#30588 Drawer am Viewport: hält die Bereiche seiner Ränder frei, im Behälter nicht', () => {
  for (const side of ['start', 'end']) {
    has('drawer', `.tl-drawer--${side}:not(.tl-drawer--container)`,
      'padding-top: env(safe-area-inset-top);', 'padding-bottom: env(safe-area-inset-bottom);');
  }
  has('drawer', '.tl-drawer--start:not(.tl-drawer--container)', 'padding-left: env(safe-area-inset-left);');
  has('drawer', '.tl-drawer--end:not(.tl-drawer--container)', 'padding-right: env(safe-area-inset-right);');
  has('drawer', '.tl-drawer--start:not(.tl-drawer--container):dir(rtl)',
    'padding-right: env(safe-area-inset-right);', 'padding-left: 0;');
  has('drawer', '.tl-drawer--end:not(.tl-drawer--container):dir(rtl)',
    'padding-right: 0;', 'padding-left: env(safe-area-inset-left);');
  has('drawer', '.tl-drawer--bottom:not(.tl-drawer--container)',
    'padding: 0 env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left);');
});

test('#30588 FAB am Viewport: der Abstand gilt ab den sicheren Bereichen', () => {
  const fab = (pos) => `.tl-fab[data-tl-anchor="viewport"][data-tl-position${pos}]`;
  has('floating-action', fab('|="bottom"'), 'bottom: calc(var(--tl-space-md) + env(safe-area-inset-bottom));');
  has('floating-action', fab('|="top"'), 'top: calc(var(--tl-space-md) + env(safe-area-inset-top));');
  const side = 'calc(var(--tl-space-md) + max(env(safe-area-inset-left), env(safe-area-inset-right)));';
  has('floating-action', fab('$="-end"'), `inset-inline-end: ${side}`);
  has('floating-action', fab('$="-start"'), `inset-inline-start: ${side}`);
});

test('#30588 Hinweise der Shell: der Balken reicht bis an den Rand, der Text nicht unter die Notch', () => {
  has('notice-bar', '.tl-app-shell__notices .tl-notice-bar',
    'padding-right: max(var(--tl-space-md), env(safe-area-inset-right));',
    'padding-left: max(var(--tl-space-md), env(safe-area-inset-left));');
});

test('#30588 Overlay und maximiertes Fenster: Grund bis an den Rand, Inhalt im freien Bereich', () => {
  has('image-field', '.tl-image-overlay', 'padding: max(var(--tl-space-lg), env(safe-area-inset-top))'
    + ' max(var(--tl-space-lg), env(safe-area-inset-right)) max(var(--tl-space-lg), env(safe-area-inset-bottom))'
    + ' max(var(--tl-space-lg), env(safe-area-inset-left));');
  has('dialog', '.tl-dialog__surface[data-tl-state~="maximized"]', `padding: ${SIDES};`);
  has('snackbar', '.tl-snackbar', 'right: env(safe-area-inset-right);', 'left: env(safe-area-inset-left);');
});
