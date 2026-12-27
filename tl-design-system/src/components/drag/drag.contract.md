# Vertrag: Ziehen und Ablegen

Eine Optik für jedes Ziel, im Paket einmal gezeichnet (`drag.css`, 3b §9): Tabellenzeile, Baumknoten,
Spaltenkopf, Eintrag der Spaltenwahl (`tl-reorder-list`), Select-Chip, die Tabelle als Ganzes. Ein
Block zeichnet weder ein Drop-Ziel noch die gezogene Quelle selbst; er setzt nur den Zustand. TopLogic
garantiert Funktion und Zugänglichkeit, nicht das Aussehen; wer ins Bild passen will, liest die Tokens.

## Zustand

Ein Rechner: `dropPositionAt` (Drittel: davor, darauf, danach) für Ablageziele — Tabellenzeile,
Baumknoten; `useListReorder` (Hälften) für Reihenfolgen — Spaltenwahl, Spaltenköpfe, Select-Chips,
`TLValueList`. Der Rechner setzt am Ziel bzw. an der Quelle einen der sieben Zustände:

| `data-tl-state~=` | Wort | Bild | Token |
|---|---|---|---|
| `drop-before` | landet davor | Linie innen oben (waagerecht: links) | `--tl-border-width-accent` in `--tl-border-interactive` |
| `drop-after` | landet danach | Linie innen unten (waagerecht: rechts) | `--tl-border-width-accent` in `--tl-border-interactive` |
| `drop-onto` | landet darauf | Fläche und innerer Rahmen | Fläche `--tl-surface-interactive-strong`, Rahmen `--tl-border-width-md` in `--tl-border-interactive` |
| `drop-possible` | nimmt es an | leiser gestrichelter Rahmen am Ziel als Ganzem, solange etwas gezogen wird, das es annimmt, wo immer der Zeiger steht (Dateien von außerhalb des Browsers über dem Fenster); weicht `drop-onto` und `drop-refused` am selben Element | `--tl-border-width-sm` gestrichelt in `--tl-border-interactive` |
| `drop-target` | Zielabschnitt | Fläche an Überschrift, Zeilen und Platzhalter eines Abschnitts (Spaltenwahl: „Ausgeblendet“ oder ein leerer), Kopfzellen des Zielblocks (Tabelle) — kein Rahmen je Element | Fläche `--tl-surface-interactive-strong` |
| `drop-refused` | hier nicht | innerer Rahmen | `--tl-border-width-md` in `--tl-status-error-border` |
| `dragging` | wird gezogen | die Quelle wird blass | `opacity: 0.4` — ein Anteil, kein Maß; steht einmal hier statt in jedem Block |

Ablegen auf die ganze Tabelle trägt dieselben Zustände an ihrer Wurzel.

Leser auch: `TLDataGrid` (`data-grid.contract.md`): die Karte trägt `drop-before`/`drop-after`, die Zelle (ohne Zeilen die
Spalte) `drop-onto` (ans Ende) bzw. `drop-refused`, die gezogene Karte `dragging`. `TLDashboard` (`dashboard.contract.md`): das Raster trägt
`data-tl-axis="horizontal"`, die Kachel `drop-before`/`drop-after` und `dragging`.

Leser auch, für Dateien von außerhalb des Browsers: `TLPanel` und `TLWindow` (die Wurzel: Kopf und Inhalt, auch minimiert oder
maximiert), `TLDataList` (die Wurzel; ein Eintrag trägt `drop-onto` bzw. `drop-refused`) und `TLUploadButton` (die Hülle
`tl-upload`, wenn nichts um den Knopf die Dateien annimmt). Ihre Wurzel rollt nicht, der Rahmen liegt fest auf `::before`. Liegen
mögliche Ziele ineinander, zeigt jedes seinen leisen Rahmen; `drop-onto` oder `drop-refused` trägt nur das Ziel unter dem Zeiger.

Leser auch: `TLCalendar` (`calendar.contract.md`). Der gezogene Termin trägt `dragging`; im Monat trägt die
Tageszelle `drop-onto`, solange ein Termin darüber gezogen wird. Die Vorschau am Zielort im Zeitraster ist kein
Ziehen-Zustand, sondern `data-tl-state~="preview"` des Kalender-Blocks.

## Bild

Marke und Rahmen liegen auf `::before` über dem Ziel (über den Hintergründen seiner Kinder und
haftenden Zellen, `--tl-layer-sticky`, ohne Zeigerereignisse, mit der Ecke des Ziels — `border-radius: inherit`, die Marke folgt der runden Pille), `::after` bleibt dem Cursor-Ring
(`base.css`); ein Ziel braucht kein eigenes `position` — `drag.css` setzt es über `:where` ohne
Spezifität, eine Lage, die der Block setzt (absolute Zeile, haftende Kopfzelle), bleibt. Die Fläche von
`drop-onto` steht am Ziel selbst; ein Block, dessen eigene Fläche sie übermalen würde, stellt diese in
`:where`.

Ein Drop-Ziel ist kein Fokus: kein `outline`, kein `--tl-focus-ring`. Die eine Ausnahme ist `drop-possible` an Baum und Raster: sie rollen
selbst, `::before` rollte mit, darum ist ihr Rahmen ein gestrichelter `outline`, um `--tl-focus-offset` nach innen gerückt, der dem Fokusring weicht. Fokus und Ziel können zugleich
an einem Element stehen und bleiben unterscheidbar.

## Ablehnungshinweis

Warum ein Ziel ablehnt, sagt ein `tl-popover` mit `tl-drop-hint` (`DropHint`, `role="status"`) am Zeiger, für
Tabelle, Baum und Raster gleich: Rand `--tl-status-error-border`, Schrift `--tl-status-error-text`, der Zeiger geht
hindurch. Lage aus `bridge/popover.ts`. Vorher hieß die Klasse `tl-table__hint`; sie gehört nicht mehr der Tabelle.
Die Regel steht als `.tl-popover.tl-drop-hint`: `popover.css` steht im Bundle nach `drag.css`.

## Über allem beim Ziehen

Was beim Ziehen über jeder anderen Ebene liegt, steht auf `--tl-layer-drag` (über Tooltip und Toast):

| Klasse / Attribut | Leser | Bild |
|---|---|---|
| `tl-drag-shield` | `pointer-drag.ts` | deckt das Fenster (`position: fixed`, `inset: 0`), keine Textauswahl; die Geste geht über Pointer-Capture an den Griff |
| `tl-drag-image` | `touch-drag.ts` | die Kopie unter dem Finger: `opacity: 0.9`, Schatten `--tl-shadow-drag` |
| `data-tl-armed` | `touch-drag.ts` | bereit nach langem Drücken, noch nicht bewegt: Schatten `--tl-shadow-drag`, `transform: scale(1.02)`, Übergang `--tl-duration-fast` mit `--tl-easing-standard`. Ein eigenes Attribut, nicht `data-tl-state`: dort schreibt das Control, ein Re-Render verwürfe ein fremdes Wort. Danach trägt die Quelle `dragging` wie beim Ziehen mit der Maus |
| `tl-drop-hint` | `DropHint` | liegt über dem Zieh-Bild (steht im DOM danach) |
| `tl-pick-highlight` | `element-picker.ts` | Markierung des Element-Pickers: Rand deckend, `--tl-border-width-md` in `--tl-border-interactive`; die Fläche `--tl-surface-brand-subtle` durchscheinend auf `::before` (`opacity: 0.5`); der Zeiger geht hindurch |
| `data-tl-state~="picking"` am `body` | `element-picker.ts` | Zeiger Fadenkreuz am ganzen Fenster, solange der Picker wählt |

Auf Geräten ohne Maus (`@media (pointer: coarse)`) öffnet langes Drücken auf `[draggable="true"]` weder Kontextmenü
noch Textauswahl.

## Attribute

| Attribut | Wann |
|---|---|
| `data-tl-state` | am Ziel bzw. an der Quelle, mit einem der Wörter oben; neben anderen Wörtern (`~=`) |
| `data-tl-axis="horizontal"` | am Behälter von Einträgen, die nebeneinander stehen (Select-Chips, Spaltenköpfe): die Einfügemarke steht links und rechts statt oben und unten |
| `data-tl-armed` | an der Quelle, solange der Finger sie aufgenommen und sich noch nicht bewegt hat |

Ziel und Quelle haben keine Klassen: ihre Optik liest nur die Attribute. Klassen tragen nur Schild, Zieh-Bild,
Hinweis und Picker-Markierung — eigene Elemente, die die Bridge anlegt.

## Konformität

Ein Ziehen besteht den Vertrag, wenn Quelle und Ziel ihren Zustand allein über `data-tl-state`
ausdrücken, ein Behälter nebeneinanderstehender Einträge `data-tl-axis="horizontal"` trägt, kein Block
eine eigene Regel für diese Zustände hat (Test `drag.test.mjs`) und jede Reihenfolge, die sich ziehen
lässt, auch mit der Tastatur verschiebbar ist (`reorder-list.contract.md`, Tastatur).
