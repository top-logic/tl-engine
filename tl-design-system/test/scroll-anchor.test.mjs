// Rollposition beim Umordnen: wechselt ein Eintrag seinen Platz (andere Gruppe, andere Sortierung), bleibt der
// Rollbereich stehen. Chrome verankert die Rollposition sonst am fokussierten oder am ersten sichtbaren Eintrag und
// rollt ihm nach. Gemessen im Browser: die Specimen werden vielfach verlängert und umgeordnet, wie React es tut
// (dieselben Elemente an anderer Stelle, der Fokus ohne Rollen zurückgegeben): React bewegt nur die Einträge, die
// gegenüber den vor ihnen stehenden zurückgefallen sind; die übrigen bleiben im Dokument, und an ihnen verankert Chrome.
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

const ANZAHL = 40;

// Je Baustein: das Specimen, der Rollbereich, ein Eintrag darin, der Ort der Einträge und was am Eintrag den Fokus nimmt
// (ohne Angabe hält ihn der Rollbereich selbst). `absolut`: die Zeilen liegen an einem Platz, den das TSX ausrechnet.
const LISTE = { seite: 'list', rollbereich: '.tl-list__body', ort: '.tl-list__items', eintrag: '.tl-list__item' };
const BAUSTEINE = {
  'Liste, Fokus auf dem Eintrag': { ...LISTE, fokus: '.tl-list__main' },
  'Liste, Fokus auf dem Auslöser': { ...LISTE, fokus: '.tl-list__item > .tl-button' },
  'Baum': { seite: 'tree', rollbereich: '.tl-tree', ort: '.tl-tree', eintrag: '.tl-tree__node' },
  'Spalte eines Boards': {
    seite: 'data-grid', rollbereich: '.tl-data-grid__cards', ort: '.tl-data-grid__cards', eintrag: '.tl-data-grid__card', fokus: '',
  },
  'Board mit Zeilen': {
    seite: 'data-grid', rollbereich: '.tl-data-grid__rows', ort: '.tl-data-grid__rows .tl-data-grid__cell', eintrag: '.tl-data-grid__card',
    fokus: '',
  },
  'Tabelle': {
    seite: 'table', rollbereich: '.tl-table__body', ort: '.tl-table__canvas', eintrag: '.tl-table__row', absolut: true,
  },
};

// Neue Reihenfolgen der Einträge 0..n-1; `v` ist der oberste sichtbare, er hat den Fokus.
const UMORDNUNGEN = {
  'der Eintrag wandert ans Ende': '(alle, v) => [...alle.filter((i) => i !== v), v]',
  'der Eintrag wandert an den Anfang': '(alle, v) => [v, ...alle.filter((i) => i !== v)]',
  'alle Einträge werden neu gruppiert': '(alle) => [...alle.filter((i) => i % 3 === 2), ...alle.filter((i) => i % 3 === 1), ...alle.filter((i) => i % 3 === 0)]',
};

async function umordnen({ seite, rollbereich, ort, eintrag, fokus, absolut = false }, reihenfolge) {
  await browser.goto(`${origin}/src/components/${seite}/${seite}.spec.html`);
  return browser.evaluate(`(async () => {
    const bild = () => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)));
    const ort = document.querySelector(${JSON.stringify(ort)});
    const rollbereich = ort.closest(${JSON.stringify(rollbereich)});
    const vorlage = ort.querySelector(${JSON.stringify(eintrag)});
    const eintraege = Array.from({ length: ${ANZAHL} }, () => vorlage.cloneNode(true));
    ort.replaceChildren(...eintraege);
    rollbereich.style.cssText += '; flex: none; height: 200px';
    const hoehe = eintraege[0].getBoundingClientRect().height;
    const legen = (reihe) => {
      if (${absolut}) {
        reihe.forEach((i, platz) => {
          eintraege[i].style.cssText = 'position: absolute; left: 0; right: 0; height: ' + hoehe + 'px; top: ' + platz * hoehe + 'px';
        });
        return;
      }
      let letzter = -1;
      const bewegt = new Set();
      for (const i of reihe) i < letzter ? bewegt.add(i) : (letzter = i);
      reihe.forEach((i, platz) => {
        if (!bewegt.has(i)) return;
        const naechster = reihe.slice(platz + 1).find((j) => !bewegt.has(j));
        ort.insertBefore(eintraege[i], naechster === undefined ? null : eintraege[naechster]);
      });
    };
    const alle = eintraege.map((e, i) => i);
    if (${absolut}) ort.style.height = ${ANZAHL} * hoehe + 'px';
    legen(alle);
    rollbereich.scrollTop = Math.round(10.5 * hoehe);
    await bild();
    const oben = rollbereich.getBoundingClientRect().top;
    const v = eintraege.findIndex((e) => e.getBoundingClientRect().bottom > oben);
    const ziel = ${fokus === undefined} ? rollbereich : ${JSON.stringify(fokus ?? '')} ? eintraege[v].parentElement.querySelectorAll(${JSON.stringify(fokus || '*')})[v] : eintraege[v];
    ziel.focus({ preventScroll: true });
    await bild();
    const start = rollbereich.scrollTop;
    // Während React Elemente bewegt und den Fokus zurückgibt, meldet es keine Ereignisse: die Karte eines Boards rollt
    // dann nicht von selbst ins Sichtfeld.
    const still = (e) => e.stopImmediatePropagation();
    addEventListener('focusin', still, true);
    legen((${reihenfolge})(alle, v));
    ziel.focus({ preventScroll: true });
    removeEventListener('focusin', still, true);
    await bild();
    return { start, nachher: rollbereich.scrollTop, fokus: document.activeElement === ziel };
  })()`);
}

for (const [baustein, angaben] of Object.entries(BAUSTEINE)) {
  for (const [name, reihenfolge] of Object.entries(UMORDNUNGEN)) {
    test(`${baustein}: ${name}, der Rollbereich bleibt stehen`, async () => {
      const m = await umordnen(angaben, reihenfolge);
      assert.ok(m.start > 0, `gerollt vor dem Umordnen: ${JSON.stringify(m)}`);
      assert.equal(m.fokus, true, 'der Fokus bleibt');
      assert.equal(m.nachher, m.start);
    });
  }
}
