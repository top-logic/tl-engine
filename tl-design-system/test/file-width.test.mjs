// Die Dateizeile in ihrem Feld (#31044): der Name endet mit Ellipse am Rand des Felds und nur dort, beim Anzeigen und
// beim Bearbeiten; die Knöpfe behalten ihre Größe, eine Fehlermeldung bleibt im Feld. Gemessen im Browser an
// file.spec.html, je Zeile in einem schmalen und einem breiten Feld.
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

const SCHMAL = 256;
const BREIT = 1100;

// Misst die Zeile in einem Feld der gegebenen Breite; mit kurzem Namen als Vergleich für die Knöpfe.
const MESSEN = (id, width, stem) => `(() => {
  const stage = document.getElementById('${id}');
  stage.style.width = '${width}px';
  const name = stage.querySelector('.tl-file__stem');
  if (name && ${JSON.stringify(stem ?? null)}) name.textContent = ${JSON.stringify(stem ?? null)};
  const box = (e) => e.getBoundingClientRect();
  const feld = box(stage);
  const status = stage.querySelector('.tl-file-upload__status');
  const extension = stage.querySelector('.tl-file__extension');
  const zeile = status && parseFloat(getComputedStyle(status).lineHeight);
  return {
    feld: feld.right,
    links: Math.min(...[...stage.querySelectorAll('.tl-file, .tl-file *, .tl-button')].filter((e) => e.getClientRects().length > 0).map((e) => box(e).left)) - feld.left,
    // Der rechteste Punkt, den ein Teil der Zeile zeichnet, und der Inhalt, der über das Feld rollt.
    rechts: Math.max(...[...stage.querySelectorAll('*')].map((e) => box(e).right)),
    rollt: stage.scrollWidth > stage.clientWidth,
    gekuerzt: !!name && name.scrollWidth > name.clientWidth + 0.5,
    name: name && box(name).width,
    endung: extension && box(extension).width,
    knoepfe: [...stage.querySelectorAll('.tl-button')].map((b) => [box(b).width, box(b).height]),
    // Die Meldung steht unter der Dateizeile bzw. dem Knopf.
    darunter: !!status && box(status).top >= box(stage.querySelector('.tl-button')).bottom - 0.5,
    meldung: status && box(status).width,
    meldungGekuerzt: !!status && status.scrollWidth > status.clientWidth + 0.5,
    hoehe: feld.height,
    zeilen: status && Math.round(box(status).height / zeile),
  };
})()`;

async function messen(id, width, stem) {
  await browser.goto(origin + '/src/components/file/file.spec.html');
  return browser.evaluate(MESSEN(id, width, stem));
}

function imFeld(m) {
  assert.ok(m.rechts <= m.feld + 0.5, `endet bei ${m.rechts} px, das Feld bei ${m.feld} px`);
  assert.ok(m.links >= -0.5, `beginnt ${-m.links} px vor dem Feld`);
  assert.equal(m.rollt, false, 'der Inhalt ist breiter als das Feld');
}

for (const [id, was] of [['width-view', 'Anzeigen'], ['width-clear', 'Anzeigen mit Knopf zum Entfernen'], ['width-edit', 'Bearbeiten']]) {
  test(`${was}: im schmalen Feld endet der Name mit Ellipse im Feld, Endung und Knöpfe bleiben ganz`, async () => {
    const m = await messen(id, SCHMAL);
    imFeld(m);
    assert.equal(m.gekuerzt, true, 'das Specimen soll einen Namen zeigen, der nicht passt');
    assert.ok(m.name > 40, `Name nur ${m.name} px breit`);
    const kurz = await messen(id, SCHMAL, 'A');
    assert.equal(kurz.gekuerzt, false);
    assert.deepEqual(m.knoepfe, kurz.knoepfe, 'die Knöpfe sind neben dem langen Namen anders groß');
    assert.equal(m.endung, kurz.endung, 'die Endung ist gekürzt');
  });

  test(`${was}: im breiten Feld steht der Name ganz da`, async () => {
    const m = await messen(id, BREIT);
    imFeld(m);
    assert.equal(m.gekuerzt, false, `Name auf ${m.name} px gekürzt, obwohl das Feld ${BREIT} px breit ist`);
    assert.ok(m.name > 384, `Name nur ${m.name} px breit: das Specimen prüft keine feste Höchstbreite`);
  });
}

for (const [id, was] of [['width-edit-error', 'unter der Dateizeile'], ['width-upload-error', 'unter dem Knopf']]) {
  test(`Lange Fehlermeldung ${was}: sie bricht im schmalen Feld um und bleibt darin`, async () => {
    const m = await messen(id, SCHMAL);
    imFeld(m);
    assert.ok(m.zeilen > 1, 'die Meldung bricht nicht um');
    assert.equal(m.darunter, true, 'die Meldung steht neben dem Knopf und nimmt dem Namen den Platz');
    assert.deepEqual(m.knoepfe, (await messen(id, SCHMAL, 'A')).knoepfe);
  });
}

test('Die Fehlermeldung nimmt dem Dateinamen keinen Platz', async () => {
  for (const width of [SCHMAL, BREIT]) {
    const ohne = await messen('width-edit', width);
    const mit = await messen('width-edit-error', width);
    assert.ok(Math.abs(ohne.name - mit.name) < 0.5, `bei ${width} px: Name ${mit.name} px statt ${ohne.name} px`);
  }
});

test('Tabellenzelle: der Name endet mit Ellipse in der Zelle; eine Fehlermeldung steht an seiner Stelle, in einer Zeile', async () => {
  const lesen = await messen('width-cell', SCHMAL);
  imFeld(lesen);
  assert.equal(lesen.gekuerzt, true);
  const m = await messen('width-cell-error', SCHMAL);
  imFeld(m);
  assert.equal(m.name, 0, 'der Name nimmt der Meldung den Platz');
  assert.ok(m.meldung > SCHMAL / 3, `Meldung nur ${m.meldung} px breit`);
  assert.equal(m.meldungGekuerzt, true, 'die Meldung endet nicht mit Ellipse');
  assert.equal(m.zeilen, 1);
  assert.equal(m.hoehe, lesen.hoehe, 'die Meldung macht die Zelle höher');
  assert.deepEqual(m.knoepfe, [...lesen.knoepfe, ...lesen.knoepfe]);
});

// Eine Seite von rechts nach links: die Orte des ersten Zeichens des Stamms und des Punkts und des letzten Zeichens der
// Endung, dazu die Richtung, in der der Name steht.
const FOLGE = (id, width, stem) => `(() => {
  const stage = document.getElementById('${id}');
  stage.style.width = '${width}px';
  const name = stage.querySelector('.tl-file__stem');
  if (${JSON.stringify(stem ?? null)}) name.textContent = ${JSON.stringify(stem ?? null)};
  const extension = stage.querySelector('.tl-file__extension');
  const zeichen = (e, i) => {
    const range = document.createRange();
    range.setStart(e.firstChild, i);
    range.setEnd(e.firstChild, i + 1);
    const r = range.getBoundingClientRect();
    return { left: r.left, right: r.right };
  };
  const box = ({ left, right }) => ({ left, right });
  return {
    stamm: box(name.getBoundingClientRect()), anfang: zeichen(name, 0),
    endung: extension && box(extension.getBoundingClientRect()),
    punkt: extension && zeichen(extension, 0), schluss: extension && zeichen(extension, extension.textContent.length - 1),
    gekuerzt: name.scrollWidth > name.clientWidth + 0.5,
    richtung: getComputedStyle(name).direction, bidi: getComputedStyle(name).unicodeBidi,
  };
})()`;

async function folge(id, width, stem) {
  const m = await messen(id, width, stem);
  imFeld(m);
  return browser.evaluate(FOLGE(id, width, stem));
}

/** Der Stamm steht links von der Endung, deren Punkt neben ihm. */
function stammVorEndung(m) {
  assert.ok(m.stamm.right <= m.endung.left + 0.5, `Stamm bis ${m.stamm.right} px, Endung ab ${m.endung.left} px`);
  assert.ok(m.punkt.right <= m.schluss.left + 0.5, 'der Punkt steht nicht vor der Endung');
}

for (const [id, was, rechtsBeginnend] of [['rtl-view', 'Anzeigen', false], ['rtl-edit', 'Bearbeiten', false],
  ['rtl-hebrew', 'hebräischer Name', true], ['rtl-arabic', 'arabischer Name', true]]) {
  test(`Von rechts nach links, ${was}: die Endung steht rechts vom Stamm, gekürzt wie ganz, der Anfang des Namens bleibt sichtbar`, async () => {
    for (const [width, gekuerzt] of [[SCHMAL, true], [BREIT, false]]) {
      const m = await folge(id, width);
      assert.equal(m.gekuerzt, gekuerzt, `bei ${width} px`);
      stammVorEndung(m);
      const abstand = rechtsBeginnend ? m.stamm.right - m.anfang.right : m.anfang.left - m.stamm.left;
      assert.ok(Math.abs(abstand) < 2, `bei ${width} px beginnt der Name ${abstand} px neben dem Rand des Stamms`);
    }
  });
}

test('Von rechts nach links: ein Name aus Ziffern und Klammern behält seine Folge', async () => {
  const m = await folge('rtl-view', BREIT, '2026 (1)');
  stammVorEndung(m);
  assert.ok(Math.abs(m.anfang.left - m.stamm.left) < 2, 'die Jahreszahl steht nicht am Anfang');
});

test('Von rechts nach links: der Leer-Hinweis behält die Richtung der Seite', async () => {
  const m = await folge('rtl-empty', BREIT);
  assert.equal(m.richtung, 'rtl');
  assert.equal(m.bidi, 'normal');
  assert.ok(Math.abs(m.anfang.right - m.stamm.right) < 2, 'der Hinweis beginnt nicht rechts');
});
