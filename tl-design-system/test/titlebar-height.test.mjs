// Jeder Kopf ist size-bar hoch, mit und ohne Toolbar (Spec 2026-10-16 Welle 4c §3, §9), und eine überlaufende
// Toolbar gibt ihre Beschriftungen vor dem Titel her. Gemessen im Browser an panel.spec.html und dialog.spec.html, beide Dichten.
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
  // Der Server schließt auch, wenn der Browser beim Beenden scheitert; offen hielte er den Prozess am Leben.
  try {
    await browser?.close();
  } finally {
    await new Promise((resolve) => (server ? server.close(resolve) : resolve()));
  }
});

const HOEHEN = (density) => `(() => {
  document.documentElement.dataset.tlDensity = '${density}';
  const bar = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--tl-size-bar')) * 16;
  const koepfe = [...document.querySelectorAll('.tl-titlebar')]
    .filter((t) => t.getBoundingClientRect().height > 0 && !t.closest('[data-tl-state~="collapsed"]'))
    .map((t) => [t.querySelector('.tl-titlebar__title')?.textContent ?? '(ohne Titel)', t.getBoundingClientRect().height]);
  return { bar, koepfe };
})()`;

for (const page of ['/src/components/panel/panel.spec.html', '/src/components/dialog/dialog.spec.html'])
  for (const density of ['normal', 'compact'])
    test(`${page} [${density}]: jeder Kopf ist size-bar hoch`, async () => {
      await browser.goto(origin + page);
      const { bar, koepfe } = await browser.evaluate(HOEHEN(density));
      assert.ok(koepfe.length > 0, 'kein Kopf gefunden');
      const falsch = koepfe.filter(([, h]) => Math.abs(h - bar) > 0.5).map(([n, h]) => `${n}: ${h} px statt ${bar}`);
      assert.deepEqual(falsch, []);
    });

const NACHGEBEN = (px) => `(() => {
  const stage = document.querySelector('#shrink');
  stage.style.width = '${px}px';
  const title = stage.querySelector('.tl-titlebar__title');
  const actions = stage.querySelector('.tl-titlebar__actions');
  const control = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--tl-size-control')) * 16;
  const toolbar = actions.querySelector(':scope > .tl-toolbar');
  return { titelGekuerzt: title.scrollWidth > title.clientWidth + 0.5, aktionen: actions.getBoundingClientRect().width, control,
    luecke: actions.getBoundingClientRect().right - toolbar.getBoundingClientRect().right };
})()`;

test('Panelkopf: bei 640 px ist der Titel ganz, bei 260 px hält die Toolbar am Knopf und der Titel kürzt', async () => {
  await browser.goto(origin + '/src/components/panel/panel.spec.html');
  const breit = await browser.evaluate(NACHGEBEN(640));
  assert.equal(breit.titelGekuerzt, false);
  assert.ok(breit.aktionen > breit.control + 1, `Aktionen ${breit.aktionen} px`);
  const schmal = await browser.evaluate(NACHGEBEN(260));
  assert.ok(Math.abs(schmal.aktionen - schmal.control) < 1, `Aktionen ${schmal.aktionen} px statt ${schmal.control}`);
  assert.equal(schmal.titelGekuerzt, true);
});

// #29918: die Aktionen nehmen beim Nachgeben den ganzen Rest; die Toolbar steht darin am Ende, nicht am Titel.
test('Panelkopf: die Toolbar steht am Ende des Kopfes, auch wenn die Aktionen den Rest nehmen', async () => {
  await browser.goto(origin + '/src/components/panel/panel.spec.html');
  const breit = await browser.evaluate(NACHGEBEN(1200));
  assert.ok(Math.abs(breit.luecke) < 1, `Toolbar endet ${breit.luecke} px vor dem Ende der Aktionen`);
});

const FREIER_INHALT = (px) => `(() => {
  const stage = document.querySelector('#trailing');
  stage.style.width = '${px}px';
  const rect = (sel) => stage.querySelector(sel).getBoundingClientRect();
  const trailing = rect('.tl-titlebar__trailing');
  const gap = parseFloat(getComputedStyle(stage.querySelector('.tl-titlebar')).columnGap);
  const title = stage.querySelector('.tl-titlebar__title');
  const allein = rect('#trailing-only .tl-titlebar');
  const ende = parseFloat(getComputedStyle(stage.querySelector('#trailing-only .tl-titlebar')).paddingRight);
  return { breite: trailing.width, abstand: rect('.tl-toolbar').left - trailing.right, gap,
    sichtbar: getComputedStyle(stage.querySelector('.tl-titlebar__trailing')).opacity,
    titelGekuerzt: title.scrollWidth > title.clientWidth + 0.5,
    amEnde: allein.right - ende - rect('#trailing-only .tl-titlebar__trailing').right };
})()`;

test('Panelkopf: freier Inhalt steht unmittelbar vor der Toolbar, ohne Titel am Ende, und behält seine Breite', async () => {
  await browser.goto(origin + '/src/components/panel/panel.spec.html');
  const breit = await browser.evaluate(FREIER_INHALT(1000));
  assert.ok(Math.abs(breit.abstand - breit.gap) < 1, `Abstand zur Toolbar ${breit.abstand} px statt ${breit.gap}`);
  assert.ok(Math.abs(breit.amEnde) < 1.5, `ohne Titel ${breit.amEnde} px vor dem Ende`);
  assert.equal(breit.sichtbar, '1', 'hover-actions blendet den freien Inhalt nicht aus');
  const schmal = await browser.evaluate(FREIER_INHALT(220));
  assert.equal(schmal.titelGekuerzt, true);
  assert.ok(Math.abs(schmal.breite - breit.breite) < 0.5, `${schmal.breite} px statt ${breit.breite}`);
});

// Die Toolbar nennt ihre natürliche Breite wie TLToolbar als Inline-Stil und klappt ein, wenn sie weniger bekommt: ihre
// Knöpfe verschwinden bis auf einen ohne Beschriftung. Die Breite, die der Kopf ihr gibt, darf davon nicht abhängen.
const INHALT_UND_TOOLBAR = (id, px) => `(() => {
  const stage = document.querySelector('#stretch');
  const bar = document.querySelector('#${id} > .tl-titlebar');
  const toolbar = bar.querySelector('.tl-toolbar');
  const buttons = [...toolbar.querySelectorAll('.tl-button')];
  if (!toolbar.style.width) {
    stage.style.width = '2000px';
    toolbar.style.width = Math.ceil(toolbar.getBoundingClientRect().width) + 'px';
  }
  const natural = parseFloat(toolbar.style.width);
  stage.style.width = '${px}px';
  const verlauf = [];
  for (let i = 0; i < 4; i++) {
    const granted = toolbar.getBoundingClientRect().width;
    verlauf.push(granted);
    const collapsed = granted + 0.5 < natural;
    buttons.forEach((b, n) => { b.hidden = collapsed && n > 0; b.firstElementChild.hidden = collapsed; });
  }
  const content = bar.querySelector('.tl-titlebar__content');
  const rect = (e) => e.getBoundingClientRect();
  const trailing = bar.querySelector('.tl-titlebar__trailing');
  return { natural, verlauf, gap: parseFloat(getComputedStyle(bar).columnGap),
    control: parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--tl-size-control')) * 16,
    inhalt: rect(content).width, ende: rect(content.firstElementChild).right,
    naechstes: rect(trailing ?? bar.querySelector('.tl-titlebar__actions')).left };
})()`;

for (const id of ['stretch-plain', 'stretch-trailing'])
  test(`Panelkopf [${id}]: die Toolbar bekommt ihre Breite vor dem Inhalt neben dem Titel, auch wieder breit`, async () => {
    await browser.goto(origin + '/src/components/panel/panel.spec.html');
    const breit = (m) => {
      assert.ok(m.verlauf.every((w) => Math.abs(w - m.natural) < 0.5), `Toolbar ${m.verlauf} px statt ${m.natural}`);
      assert.ok(Math.abs(m.naechstes - m.ende - m.gap) < 1, `Inhalt endet ${m.naechstes - m.ende} px vor dem Nächsten`);
    };
    const erst = await browser.evaluate(INHALT_UND_TOOLBAR(id, 640));
    breit(erst);
    const schmal = await browser.evaluate(INHALT_UND_TOOLBAR(id, 200));
    assert.ok(schmal.verlauf.every((w) => Math.abs(w - schmal.control) < 0.5), `Toolbar ${schmal.verlauf} px statt ${schmal.control}`);
    assert.ok(schmal.inhalt < erst.inhalt, `Inhalt ${schmal.inhalt} px`);
    const wieder = await browser.evaluate(INHALT_UND_TOOLBAR(id, 640));
    breit(wieder);
    assert.deepEqual(wieder, erst);
  });
