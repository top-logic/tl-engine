// Eine füllende Tabelle an ihrem Minimum (#29922, #30940): in einem Panel, dessen Körper für eine Zeile zum Hochladen
// und die Tabelle zu niedrig ist, scrollt der Körper; die drei Zeilen, die das Minimum zeigt, passen ganz in die
// Tabelle. Ein Panel hat so einen Rollbereich, nicht zwei. Mit Maus und mit Finger (der Kopf ist dann höher).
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

for (const touch of [false, true]) {
  test(`Füllende Tabelle am Minimum (${touch ? 'Finger' : 'Maus'}): der Panelkörper scrollt, die drei Zeilen passen in die Tabelle`, async () => {
    await browser.emulateTouch(touch);
    try {
      await browser.goto(origin + '/src/components/table/table.spec.html');
      const m = await browser.evaluate(`(() => {
        const panel = document.getElementById('table-at-min');
        panel.scrollIntoView();
        const body = panel.querySelector('.tl-panel__body');
        const rows = panel.querySelector('.tl-table__body');
        return { body: [body.scrollHeight, body.clientHeight], rows: [rows.scrollHeight, rows.clientHeight] };
      })()`);
      assert.ok(m.body[0] > m.body[1], `das Specimen soll die Tabelle an ihr Minimum drücken: Körper ${m.body}`);
      assert.ok(m.rows[0] <= m.rows[1], `die Tabelle scrollt neben dem Körper: ${m.rows[0]} px Zeilen in ${m.rows[1]} px`);
    } finally {
      await browser.emulateTouch(false);
    }
  });
}
