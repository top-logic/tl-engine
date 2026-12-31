// Der leere Chat in einem niedrigen Fenster, etwa einem quer gehaltenen Telefon (#31084): der Chip über dem
// Eingabefeld ("Prompt verbessern") bleibt ganz sichtbar, und die Begrüßung macht ihm Platz, statt halb abgeschnitten zu
// werden. Gemessen mit dem Stylesheet des Moduls tl-chat und dem Gerüst, das dessen Controls zeichnen.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { specimenServer } from '../tools/serve.mjs';
import { launch } from './lib/browser.mjs';

const CHAT_CSS = readFileSync(new URL('../../tl-chat/ui/src/styles.css', import.meta.url), 'utf8');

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

const VORSCHLAG = '<button class="tl-button tl-button--secondary tl-type-body"><span class="tl-button__label">Welche Veranstaltungen sind fast voll?</span></button>';

/** Der Chat mit einem Text im Eingabefeld: `hoehe` ist, was Kopfzeile und Seitenleiste dem Gespräch lassen. */
const CHAT = `<div class="tl-chat-conversation">
  <div class="stage is-empty">
    <div class="thread-shell"><div class="thread-room"><div class="thread"><div class="thread-column">
      <div class="welcome"><h2>Hallo root.</h2><p>Womit kann ich helfen?</p></div>
    </div></div></div></div>
    <div class="prompt-suggestions" role="group">${VORSCHLAG.repeat(3)}</div>
    <footer class="composer">
      <div class="composer-overlays"><div class="composer-chips"><button class="tl-chip tl-type-label">Prompt verbessern</button></div></div>
      <div class="composer-surface"><div style="height: 4.75rem">Ein Text</div></div>
      <div style="flex: none; height: 2.375rem"></div>
    </footer>
  </div>
</div>`;

async function messen(width, height, amEnde = false) {
  await browser.goto(`${origin}/src/components/choice/choice.spec.html`);
  await browser.viewport(width, height);
  return browser.evaluate(`(() => {
    document.head.append(Object.assign(document.createElement('style'), { textContent: ${JSON.stringify(CHAT_CSS)} }));
    document.body.innerHTML = ${JSON.stringify(CHAT)};
    Object.assign(document.body.style, { margin: 0, padding: 0 });
    const chat = document.querySelector('.tl-chat-conversation');
    chat.style.height = '${height - 85}px';
    if (${amEnde}) document.querySelector('.stage').scrollTop = 1e6;
    const r = (s) => { const b = document.querySelector(s).getBoundingClientRect(); return { top: b.top, bottom: b.bottom, height: b.height }; };
    return { rollt: getComputedStyle(document.querySelector('.stage')).overflowY, chip: r('.tl-chip'), feld: r('.composer-surface'), vorschlaege: r('.prompt-suggestions'), chat: r('.tl-chat-conversation'),
      composer: r('.composer'), thread: r('.thread'), gruss: r('.welcome'), ueberschrift: r('.welcome h2') };
  })()`);
}

for (const [width, height] of [[844, 390], [667, 375], [667, 350]]) {
  test(`leerer Chat, ${width} x ${height} px: der Chip steht ganz über dem Feld, die Begrüßung weicht`, async () => {
    const m = await messen(width, height);
    assert.ok(m.chip.height >= 20, `Chip nur ${m.chip.height} px hoch`);
    assert.ok(m.chip.bottom <= m.feld.top, `das Feld (ab ${m.feld.top}) verdeckt den Chip (bis ${m.chip.bottom})`);
    assert.ok(m.chip.top >= m.vorschlaege.bottom - 0.5, 'der Chip liegt auf den Vorschlägen');
    assert.ok(m.composer.bottom <= m.chat.bottom + 0.5, 'das Eingabefeld ragt aus dem Chat');
    assert.equal(m.gruss.height, 0, 'die Begrüßung steht noch da');
  });
}

test('leerer Chat, 568 x 320 px: was nicht mehr passt, lässt sich herrollen', async () => {
  const oben = await messen(568, 320);
  assert.ok(oben.composer.bottom > oben.chat.bottom + 1, 'das Eingabefeld soll hier nicht passen');
  assert.ok(oben.vorschlaege.top >= oben.chat.top - 0.5, 'die Vorschläge beginnen über dem Chat');
  // Ein Skript rollt auch, was der Benutzer nicht rollen kann (hidden).
  assert.equal(oben.rollt, 'auto');
  const m = await messen(568, 320, true);
  assert.ok(m.composer.bottom <= m.chat.bottom + 0.5, `das Eingabefeld bleibt ${m.composer.bottom - m.chat.bottom} px abgeschnitten`);
  assert.ok(m.chip.bottom <= m.feld.top, 'das Feld verdeckt den Chip');
});

test('leerer Chat, 390 x 844 px: Begrüßung und Chip stehen ganz da', async () => {
  const m = await messen(390, 844);
  assert.ok(m.gruss.height > 0 && m.ueberschrift.top >= m.thread.top - 0.5 && m.gruss.bottom <= m.thread.bottom + 0.5,
    'die Begrüßung ist abgeschnitten');
  assert.ok(m.chip.bottom <= m.feld.top, 'das Feld verdeckt den Chip');
});
