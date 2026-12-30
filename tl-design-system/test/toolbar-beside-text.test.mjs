// Eine kollabierende Toolbar neben einem Text (#31058): in der Leiste von <adaptive-detail> neben dem Link zurück, im
// Kopf einer Schublade neben dem Titel. Reicht der Platz, stehen beide ganz da. Sonst gibt die Toolbar zuerst ihre
// Beschriftungen her, dann kürzt der Text, und erst wenn die Icons mehr als ihren Anteil der Zeile brauchen, gehen
// Befehle in den Überlauf. Neben einem gekürzten Text steht kein leerer Platz.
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

// Die Toolbar der Specimen-Seite verhält sich wie TLToolbar: sie misst ihre Breite mit Beschriftungen und als Icons,
// nennt die eine als eigene und die andere am Behälter und zeigt, was in die Breite passt, die sie bekommt. Mehrere
// Durchgänge, weil ihre Anzeige die Breite nicht ändern darf, die sie bekommt.
const MESSEN = ({ row, text, host, name, commands, width }) => `(() => {
  const row = document.querySelector('${row}');
  const text = row.querySelector('${text}');
  const host = row.querySelector('${host}');
  const toolbar = host.querySelector('.tl-toolbar');
  toolbar.dataset.tlOverflow = 'trailing';
  toolbar.removeAttribute('style');
  host.removeAttribute('style');
  row.style.width = '${width}px';
  (text.querySelector('.tl-button__label') ?? text).textContent = ${JSON.stringify(name)};
  const group = toolbar.querySelector('.tl-toolbar__group');
  const muster = group.firstElementChild;
  group.replaceChildren(...${JSON.stringify(commands)}.map((c) => {
    const item = muster.cloneNode(true);
    item.hidden = false;
    item.style.display = '';
    item.querySelector('.tl-button__label').textContent = c;
    return item;
  }));
  const items = [...group.children];
  const zeige = (icons, count) => items.forEach((item, i) => {
    item.style.display = i < count ? '' : 'none';
    item.firstElementChild.classList.toggle('tl-button--icon', icons);
    item.querySelector('.tl-button__label').style.display = icons ? 'none' : '';
  });
  const breite = (e) => e.getBoundingClientRect().width;
  toolbar.style.width = 'auto';
  toolbar.style.flexShrink = '0';
  zeige(false, items.length);
  const voll = Math.ceil(breite(toolbar));
  zeige(true, items.length);
  const icons = Math.ceil(breite(toolbar));
  toolbar.style.width = voll + 'px';
  toolbar.style.flexShrink = '';
  host.style.setProperty('--tl-size-toolbar-compact', icons + 'px');
  const verlauf = [];
  let anzeige;
  for (let i = 0; i < 4; i++) {
    const platz = breite(toolbar);
    verlauf.push(platz);
    anzeige = platz + 0.5 >= voll ? 'voll' : platz + 0.5 >= icons ? 'icons' : 'überlauf';
    zeige(anzeige !== 'voll', anzeige === 'überlauf' ? 1 : items.length);
  }
  const label = text.querySelector('.tl-button__label') ?? text;
  const benutzt = items.filter((i) => breite(i) > 0)[0].getBoundingClientRect().left;
  return { anzeige, verlauf, voll, icons, gekuerzt: label.scrollWidth > label.clientWidth + 0.5, text: breite(text),
    luecke: benutzt - text.getBoundingClientRect().right,
    gap: parseFloat(getComputedStyle(host.parentElement).columnGap) };
})()`;

const LEISTE = { page: '/src/components/adaptive-detail/adaptive-detail.spec.html', row: '#bar-commands',
  text: '.tl-adaptive-detail__back', host: '.tl-adaptive-detail__commands' };
const KOPF = { page: '/src/components/drawer/drawer.spec.html', row: '.tl-drawer:has(#dr3-title)',
  text: '.tl-titlebar__title', host: '.tl-titlebar__actions' };

async function messen(ort, name, commands, width) {
  await browser.goto(origin + ort.page);
  const m = await browser.evaluate(MESSEN({ ...ort, name, commands, width }));
  assert.ok(m.verlauf.every((w) => w === m.verlauf[0]), `die Breite der Toolbar hängt von ihrer Anzeige ab: ${m.verlauf}`);
  return m;
}

/** Neben einem gekürzten Text steht nur der Abstand der Zeile. */
function ohneLuecke(m) {
  assert.equal(m.gekuerzt, true);
  assert.ok(Math.abs(m.luecke - m.gap) < 1.5, `${m.luecke} px zwischen Text und Befehlen statt ${m.gap}`);
}

const ZWEI = ['Vom Meilenstein lösen', 'Löschen'];
const LANG = 'Ein Name mit vierundachtzig Zeichen, wie ihn ein Ticket trägt, das jemand genau nahm';

test('Leiste, 390 px: Link und Befehle stehen ganz da, wo sie passen', async () => {
  const m = await messen(LEISTE, 'Tickets', ['Kopieren', 'Löschen'], 390);
  assert.equal(m.anzeige, 'voll');
  assert.equal(m.gekuerzt, false);
});

test('Leiste, 390 px: die Befehle geben ihre Beschriftungen her, bevor der Link kürzt', async () => {
  for (const commands of [['Von ihrem Meilenstein lösen', 'Endgültig löschen'], ['Zugriffsrechte', 'Kennzeichnen', 'Löschen']]) {
    const m = await messen(LEISTE, 'Tickets', commands, 390);
    assert.equal(m.anzeige, 'icons');
    assert.equal(m.gekuerzt, false, `Link nur ${m.text} px breit`);
  }
});

test('Leiste, 390 px: neben einem langen Namen bleiben die Icons, und der Link nimmt den Rest', async () => {
  const m = await messen(LEISTE, LANG, ZWEI, 390);
  assert.equal(m.anzeige, 'icons');
  ohneLuecke(m);
});

test('Leiste, 390 px: vier Befehle passen als Icons, zehn nehmen höchstens die halbe Leiste', async () => {
  assert.equal((await messen(LEISTE, LANG, ['A', 'B', 'C', 'D'], 390)).anzeige, 'icons');
  const m = await messen(LEISTE, LANG, 'ABCDEFGHIJ'.split(''), 390);
  assert.equal(m.anzeige, 'überlauf');
  assert.ok(m.verlauf[0] <= 195 && m.text >= 150, `Befehle ${m.verlauf[0]} px, Link ${m.text} px`);
});

test('Leiste auf einem Finger-Gerät: ein Knopf ist so hoch zu treffen wie der Link zurück', async () => {
  await browser.emulateTouch(true);
  try {
    await browser.goto(origin + LEISTE.page);
    const m = await browser.evaluate(`(() => {
      const bar = document.querySelector('#bar-commands');
      bar.scrollIntoView({ block: 'center' });
      const button = bar.querySelector('.tl-adaptive-detail__commands .tl-button');
      const link = bar.querySelector('.tl-adaptive-detail__back').getBoundingClientRect();
      const r = button.getBoundingClientRect();
      const x = r.left + r.width / 2;
      let hoehe = 0;
      for (let y = link.top - 20; y < link.bottom + 20; y += 0.25) {
        const e = document.elementFromPoint(x, y);
        if (e && button.contains(e)) hoehe += 0.25;
      }
      return { hoehe, knopf: r.height, link: link.height };
    })()`);
    assert.ok(Math.abs(m.hoehe - m.link) < 1, `${m.hoehe} px zu treffen (Knopf ${m.knopf} px), der Link ${m.link}`);
  } finally {
    await browser.emulateTouch(false);
  }
});

test('Kopf der Schublade: neben einem langen Titel bleiben die Befehle als Icons sichtbar', async () => {
  const m = await messen(KOPF, LANG, ZWEI, 420);
  assert.equal(m.anzeige, 'icons');
  ohneLuecke(m);
});

test('Kopf der Schublade: ein kurzer Titel lässt den Befehlen ihre Beschriftungen', async () => {
  const m = await messen(KOPF, 'Ticket 1', ZWEI, 480);
  assert.equal(m.anzeige, 'voll');
  assert.equal(m.gekuerzt, false);
});

test('Kopf der Schublade: viele Befehle nehmen neben einem langen Titel höchstens ein Drittel', async () => {
  const m = await messen(KOPF, LANG, 'ABCDEFGHIJ'.split(''), 420);
  assert.equal(m.anzeige, 'überlauf');
  assert.ok(m.verlauf[0] <= 140 && m.text >= 200, `Befehle ${m.verlauf[0]} px, Titel ${m.text} px`);
});
