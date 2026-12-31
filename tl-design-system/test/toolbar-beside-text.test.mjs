// Eine kollabierende Toolbar neben einem Text: in der Leiste von <adaptive-detail> und im Kopf einer Schublade neben dem
// Titel. Reicht der Platz, stehen beide ganz da. In der Leiste eines Telefons kürzt sonst zuerst der Titel, dann zeigt
// die Toolbar Icons, dann das Überlaufmenü (#31084). Im Kopf einer Schublade gibt die Toolbar zuerst ihre
// Beschriftungen her, dann kürzt der Text, und erst wenn die Icons mehr als ihren Anteil der Zeile brauchen, gehen
// Befehle in den Überlauf (#31058). Neben einem gekürzten Text steht kein leerer Platz.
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
  toolbar.removeAttribute('data-tl-compact');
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
  const anzeigen = [];
  let anzeige;
  for (let i = 0; i < 4; i++) {
    const platz = breite(toolbar);
    verlauf.push(platz);
    anzeige = platz + 0.5 >= voll ? 'voll' : platz + 0.5 >= icons ? 'icons' : 'überlauf';
    toolbar.toggleAttribute('data-tl-compact', anzeige !== 'voll');
    anzeigen.push(anzeige);
    zeige(anzeige !== 'voll', anzeige === 'überlauf' ? 1 : items.length);
  }
  const label = text.querySelector('.tl-button__label') ?? text;
  let zeile = host.parentElement;
  while (getComputedStyle(zeile).display === 'contents') zeile = zeile.parentElement;
  const benutzt = items.filter((i) => breite(i) > 0)[0].getBoundingClientRect().left;
  return { anzeige, anzeigen, verlauf, voll, icons, gekuerzt: label.scrollWidth > label.clientWidth + 0.5, text: breite(text),
    luecke: benutzt - text.getBoundingClientRect().right,
    gap: parseFloat(getComputedStyle(zeile).columnGap) };
})()`;

const LEISTE = { page: '/src/components/adaptive-detail/adaptive-detail.spec.html', row: '#bar-commands',
  text: '.tl-head-bar__name', host: '.tl-adaptive-detail__commands' };
const KOPF = { page: '/src/components/drawer/drawer.spec.html', row: '.tl-drawer:has(#dr3-title)',
  text: '.tl-titlebar__title', host: '.tl-titlebar__actions' };

async function messen(ort, name, commands, width) {
  await browser.goto(origin + ort.page);
  const m = await browser.evaluate(MESSEN({ ...ort, name, commands, width }));
  assert.ok(m.verlauf.slice(1).every((w) => w === m.verlauf[1]), `die Breite der Toolbar kommt nicht zur Ruhe: ${m.verlauf}`);
  assert.equal(new Set(m.anzeigen).size, 1, `die Toolbar wechselt ihre Anzeige: ${m.anzeigen}`);
  return m;
}

/** Neben einem gekürzten Text steht nur der Abstand der Zeile. */
function ohneLuecke(m) {
  assert.equal(m.gekuerzt, true);
  assert.ok(Math.abs(m.luecke - m.gap) < 1.5, `${m.luecke} px zwischen Text und Befehlen statt ${m.gap}`);
}

const ZWEI = ['Vom Meilenstein lösen', 'Löschen'];
const LANG = 'Ein Name mit vierundachtzig Zeichen, wie ihn ein Ticket trägt, das jemand genau nahm';

test('Leiste, 390 px: Titel und Befehle stehen ganz da, wo sie passen', async () => {
  const m = await messen(LEISTE, 'Ticket', ['Kopieren', 'Löschen'], 390);
  assert.equal(m.anzeige, 'voll');
  assert.equal(m.gekuerzt, false);
});

test('Leiste, 390 px: ein langer Titel kürzt, bevor die Befehle ihre Beschriftungen hergeben', async () => {
  const m = await messen(LEISTE, LANG, ['Kopieren', 'Löschen'], 390);
  assert.equal(m.anzeige, 'voll');
  ohneLuecke(m);
});

test('Leiste, 390 px: reicht das nicht, zeigen die Befehle Icons, dann ihr Überlaufmenü', async () => {
  const zwei = await messen(LEISTE, LANG, ['Von ihrem Meilenstein lösen', 'Endgültig löschen'], 390);
  assert.equal(zwei.anzeige, 'icons');
  ohneLuecke(zwei);
  const m = await messen(LEISTE, LANG, 'ABCDEFGHIJ'.split(''), 390);
  assert.equal(m.anzeige, 'überlauf');
  assert.ok(m.text >= 80, `Titel nur ${m.text} px breit`);
});

test('Leiste, 390 px: zeigen beide Toolbars Icons, stehen sie nebeneinander und der Titel nimmt den Rest', async () => {
  await browser.goto(origin + LEISTE.page);
  const m = await browser.evaluate(`(() => {
    const bar = document.querySelector('#bar-commands');
    bar.style.width = '390px';
    bar.querySelector('.tl-head-bar__name').textContent = ${JSON.stringify(LANG)};
    const host = bar.querySelector('.tl-adaptive-detail__commands');
    const eigene = document.createElement('div');
    eigene.className = 'tl-head-bar__actions';
    eigene.innerHTML = host.innerHTML;
    bar.querySelector('.tl-head-bar__end > .tl-head-bar__place').append(eigene);
    for (const h of [eigene, host]) {
      const t = h.querySelector('.tl-toolbar');
      t.dataset.tlOverflow = 'trailing';
      t.toggleAttribute('data-tl-compact', true);
      t.style.width = '200px';
      h.style.setProperty('--tl-size-toolbar-compact', '40px');
    }
    const r = (e) => e.getBoundingClientRect();
    return { titel: r(bar.querySelector('.tl-head-bar__name')).right, eigene: [r(eigene).left, r(eigene).width],
      host: r(host).width, gap: parseFloat(getComputedStyle(bar.querySelector('.tl-head-bar__title').parentElement).columnGap) };
  })()`);
  assert.ok(Math.abs(m.eigene[1] - 40) < 1 && Math.abs(m.host - 40) < 1, `Befehle ${m.eigene[1]} und ${m.host} px`);
  assert.ok(Math.abs(m.eigene[0] - m.titel - m.gap) < 1.5, `${m.eigene[0] - m.titel} px neben dem Titel`);
});

test('Leiste, 390 und 320 px: Pfeil und Knöpfe behalten ihre Maße, nichts ragt aus der Leiste, nichts überlappt', async () => {
  await browser.goto(origin + '/src/components/head-bar/head-bar.spec.html');
  const bars = await browser.evaluate(`[...document.querySelectorAll('.tl-head-bar')].map((bar) => {
    const rect = (e) => { const r = e.getBoundingClientRect(); return { left: r.left, right: r.right, width: r.width, height: r.height }; };
    const parts = [...bar.querySelectorAll('.tl-adaptive-detail__back, .tl-head-bar__name, .tl-toolbar, .tl-head-bar__fixed')];
    const touch = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--tl-size-touch-target')) * 16;
    const back = bar.querySelector('.tl-adaptive-detail__back');
    return { id: bar.id, bar: rect(bar), parts: parts.map(rect), touch, back: back && rect(back) };
  })`);
  assert.equal(bars.length, 3);
  for (const { id, bar, parts, touch, back } of bars) {
    assert.ok(Math.abs(bar.height - touch - 1) < 0.5, `${id}: ${bar.height} px hoch`);
    if (back) assert.ok(back.width >= touch - 0.5 && back.height >= touch - 0.5, `${id}: Pfeil ${back.width} × ${back.height}`);
    for (const [i, part] of parts.entries()) {
      assert.ok(part.width > 0 && part.left >= bar.left && part.right <= bar.right + 0.5, `${id}: Teil ${i} ragt hinaus`);
      if (i > 0) assert.ok(part.left >= parts[i - 1].right - 0.5, `${id}: Teil ${i} überlappt`);
    }
  }
});

test('Leiste auf einem Finger-Gerät: ein Knopf ist so hoch zu treffen wie der Pfeil zurück', async () => {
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
    assert.ok(Math.abs(m.hoehe - m.link) < 1, `${m.hoehe} px zu treffen (Knopf ${m.knopf} px), der Pfeil ${m.link}`);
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
