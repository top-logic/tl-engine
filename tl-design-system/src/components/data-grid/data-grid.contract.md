# Vertrag: Raster (data-grid)

Karten in den Zellen von Spalten und, wahlweise, Zeilen (Spec 5c §5, V23, V5, V6, V29); Leser ist `TLDataGrid`
(`ReactDataGridControl`). Ohne Zeilen ist jede Spalte selbst die Zelle. Eine Zelle ist eine Auswahlliste mit einem
Tab-Halt, eine Karte ein Eintrag wie jeder andere (`tl-item`, `layout.contract.md`): gewählt heißt Ring und Haken. TopLogic garantiert Funktion, Tastatur, Fokus und Ansage, nicht das Aussehen; wer ins
Bild passen will, liest die Tokens.

## Zustand

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `columns[]` | Liste | je Spalte `key`, `label`, `count` (Karten über alle Zeilen), `width` (Breite in Pixeln, nur an einer Spalte mit eigener Breite); ohne Zeilen auch `cards[]` (je Karte `key`, `content`, `draggable`, `locked`) |
| `rows[]` | Liste | je Zeile `key`, `label`, `count` und `cells[]` in der Folge der Spalten (je Zelle `key` und `cards[]`); leer ohne Zeilen |
| `cards[].locked` | boolean | Die Karte lässt sich nicht auswählen (`<selectable>` am `<data-grid>`): `data-tl-state~="locked"`, kein `aria-selected`; fehlt an jeder anderen Karte. |
| `showCounts` | boolean | die Köpfe zeigen die Anzahl der Karten (Standard) |
| `showColumnHeaders`, `showRowHeaders` | boolean | die Köpfe der Spalten bzw. Zeilen stehen da (Standard); `showRowHeaders` wirkt nur mit Zeilen |
| `columnSizing` | string | Breite der Spalten ohne `width`: `fill` (Standard) teilt die verfügbare Breite auf, `content` macht jede so breit wie ihren Inhalt |
| `selected` | Liste | die Schlüssel der gewählten Karten: `aria-selected="true"` |
| `multiSelect` | boolean | mehrere Karten wählbar: `aria-multiselectable="true"` an der Karten-Liste |
| `dragEnabled`, `dragKind` | boolean, string | Karten lassen sich ziehen; die Art der Nutzlast |
| `dropAcceptsAny`, `dropAccepts` | boolean, Liste | welche Nutzlast eine Zelle annimmt |
| `reorder` | boolean | Karten lassen sich in ihrer Zelle umordnen (Ablegen vor oder hinter einer Karte) |
| `dropVerdicts` | Objekt | Antwort des Servers je Probe: angenommen oder abgelehnt mit Grund (`tl-drop-hint`) |
| `fileDrops`, `fileDropVerdicts` | Liste, Objekt | was eine Zelle an Dateien von außerhalb des Browsers annimmt, und die Antwort des Servers je Probe |

## Aktionen

| Aktion | Auslöser |
|---|---|
| `selectCard` | Klick auf eine Karte (`toggle` mit Strg/Cmd, `range` mit Umschalt), Enter oder Leertaste auf der fokussierten Karte, langes Drücken (Touch, mehrfach wählbar); nicht an einer gesperrten Karte |
| `dropProbe` | Ziehen über einer Zelle: fragt, ob dort abgelegt werden darf (`targetKey` ist die Karte oder die Zelle, ohne Zeilen die Spalte) |
| `fileDropProbe` | Ziehen von Dateien über einer Zelle: fragt, ob sie dort abgelegt werden dürfen; das Ablegen lädt sie hoch |
| `drop` | Ablegen mit dem Zeiger; Alt+Pfeil auf der fokussierten Karte (derselbe Befehl, `selection: false`, die Schlüsselliste wie beim Ziehen) |

## Tastatur

| Taste | Wirkung |
|---|---|
| `Tab` | je Zelle ein Halt: die Karten-Liste (`useRovingFocus`) |
| Pfeil hoch, runter | vorige, nächste Karte der Zelle |
| `Enter`, Leertaste | wählt die Karte wie ein Klick (`selectCard`); mit Strg/Cmd bzw. Umschalt wie beim Klick; an einer gesperrten nichts |
| Alt+Pfeil hoch, runter | verschiebt die Karte (mit den gewählten der Zelle, wenn sie gewählt ist) mit `reorder` eine Stelle früher bzw. später; an der ersten bzw. letzten Stelle, ohne `reorder` von jeder, in die Zelle derselben Spalte in der vorigen Zeile (ans Ende) bzw. der nächsten (an den Anfang; ohne `reorder` auf die Zelle als Ganzes); nur mit `dragEnabled` |
| Alt+Pfeil links, rechts | verschiebt sie in die Nachbarzelle ihrer Zeile an dieselbe Stelle, gibt es sie dort nicht, ans Ende; nur mit `dragEnabled` |

Nach dem Verschieben hat die Karte den Fokus, und `tl-data-grid__live` sagt ihre neue Lage an (Spalte, mit Zeilen auch
die Zeile, Position). Lehnt der Server ab, kommt seine Warnung wie beim Ziehen, und der Fokus bleibt. Auch eine mit dem
Zeiger abgelegte Karte hat an ihrem neuen Platz den Fokus, wenn er vorher auf ihr oder in ihr lag; angesagt wird das nicht.
Beim nächsten Verschieben oder Ablegen wird die Ansage geleert: die alte Lage steht nicht länger im Dokument, und dieselbe
Lage wird ein zweites Mal angesagt.

Eine Karte, die den Tastaturfokus bekommt (Pfeiltasten, `Tab`, nach dem Verschieben), rollt an den nächsten Rand
jedes Rollbereichs um sie (`scrollIntoView`, `nearest`); `scroll-padding` `--tl-space-xs` an `tl-data-grid`,
`tl-data-grid__rows` und `tl-data-grid__cards` hält dabei ihren Fokusring im Sichtfeld. Eine Karte, die der Zeiger
fokussiert, rollt nicht: das Rollen schöbe vor dem Ziehen eine andere Karte unter den Zeiger.

**Auswahl im Blick.** Wie der Baum (`tree.contract.md`): beim ersten Anzeigen rollt das Gitter in sich zum ersten gewählten Eintrag, so wenig wie nötig, ohne den Fokus zu nehmen und ohne die Seite um sich zu bewegen. Ab der nächsten Eingabe des Benutzers bleibt es, wo es ist. Es rollt dabei auch waagerecht, bis die Spalte der Karte zu sehen ist.

`tl-data-grid__cards` und `tl-data-grid__rows` verankern ihre Rollposition nicht an einer Karte
(`overflow-anchor: none`): der Browser rollte sonst der fokussierten oder der obersten sichtbaren Karte nach, wenn sie
einen anderen Platz bekommt.

## Semantik

| Element | Rolle und Attribute |
|---|---|
| Spalte (ohne Zeilen) | `section` mit `tl-data-grid__column`, Name über `aria-labelledby` auf `tl-data-grid__label` |
| Zeile | `section` mit `tl-data-grid__row`, Name über `aria-labelledby` auf das `tl-data-grid__label` ihres Kopfs |
| Zelle | `tl-data-grid__cell`; ihre Karten-Liste heißt nach Spalte und Zeile (`aria-labelledby` auf beide Beschriftungen) |
| Beschriftung ohne Kopf | statt des Kopfs das `span` der Beschriftung mit `tl-visually-hidden`: Spalten, Zeilen und Zellen verweisen weiter mit `aria-labelledby` darauf |
| Karten-Liste | `tl-data-grid__cards` mit `role="listbox"`, Name über `aria-labelledby`, `aria-multiselectable` bei `multiSelect` |
| Karte | `tl-item` mit `tl-data-grid__card`, `role="option"`, `aria-selected` (nicht an einer gesperrten Karte); gewählt mit `tl-item__check` (`aria-hidden`), Markup wie `useItems` |
| Name der Karte | ihr Inhalt; besteht er nur aus Eingaben, ein `aria-label` aus Beschriftung und Wert jeder Eingabe und der Beschriftung der Zeile („Unit 22, Flow temperature“), das dem Wert folgt |
| Zähler | `tl-badge` (Part `Badge`) mit `tl-type-label-strong tl-nums` im Kopf; fehlt ohne `showCounts` |
| Ansage | `tl-data-grid__live` mit `tl-visually-hidden`, `role="status"` |
| Grund einer Ablehnung | `tl-popover` mit `tl-drop-hint`, `role="status"` (`DropHint`, `drag.contract.md`) |

Ein Klick auf ein Bedienelement in der Karte (Link, Knopf der Kartenansicht) gehört dem Element: er wählt die Karte
nicht und beginnt kein Ziehen.

## Klassen

| Klasse | Element |
|---|---|
| `tl-data-grid` | die Wurzel: Spalten nebeneinander, rollt waagerecht |
| `tl-data-grid__rows` | mit Zeilen das einzige Kind der Wurzel neben der Ansage: Spaltenköpfe und Zeilen untereinander im Abstand `--tl-space-md`; rollt als Ganzes. Ihr Raster gibt allen Zeilen die Spalten vor, siehe unten |
| `tl-data-grid__column` | eine Spalte ohne Zeilen, `section`; Breite von `--tl-size-12` bis `--tl-size-13` |
| `tl-data-grid__column--fixed` | an einer Spalte ohne Zeilen mit eigener Breite: genau `width` (inline gesetzt, ein Datenwert) |
| `tl-data-grid__column--content` | an einer Spalte ohne Zeilen bei `content`: so breit wie ihr Inhalt; ihre Karten-Liste hält links und rechts den Platz des Rollbalkens frei (`scrollbar-gutter: stable both-edges`) |
| `tl-data-grid__heads` | mit Zeilen: die Spaltenköpfe, einmal oben, in den Spalten des gemeinsamen Rasters (`subgrid`); fehlt ohne Spaltenköpfe |
| `tl-data-grid__header` | der Kopf der Spalte: Beschriftung und Zähler, `tl-type-body-strong` |
| `tl-data-grid__row` | eine Zeile, `section`: ihr Kopf und darunter ihre Zellen, in den Spalten des gemeinsamen Rasters (`subgrid`) |
| `tl-data-grid__cells` | die Zellen einer Zeile, in denselben Spalten wie die Spaltenköpfe |
| `tl-data-grid__row-header` | der Kopf der Zeile über alle Spalten mit der Linie unten, `tl-type-body-strong`; sein einziges Kind ist `tl-data-grid__row-title` |
| `tl-data-grid__row-title` | Beschriftung und Zähler der Zeile; bleiben beim waagerechten Rollen am linken Rand stehen (`position: sticky`), während Kopf und Linie mit der Zeile rollen. Die Köpfe der Spalten rollen mit ihren Spalten |
| `tl-data-grid__cell` | eine Zelle: die Mulde der Spalte in der Zeile; leer mindestens `--tl-size-control` hoch |
| `tl-data-grid__label` | die Beschriftung; endet mit Ellipse |
| `tl-data-grid__cards` | die Karten-Liste; rollt ohne Zeilen senkrecht, in einer Zelle wächst sie mit |
| `tl-data-grid__card` | die Karte, am `tl-item`: Fläche, Rand und Innenabstand der Karte |
| `tl-data-grid__live` | der Live-Bereich der Ansage, mit `tl-visually-hidden` |

**Die Spalten mit Zeilen** setzt das Control inline an `tl-data-grid__rows` (`grid-template-columns`), denn sie sind
Datenwerte: je Spalte eine Spur — `--tl-size-12` bis `--tl-size-13`, ihre `width` in Pixeln oder bei `content`
`max-content` —, zwischen zwei Spalten eine Spur `--tl-space-md` als Abstand und am Ende eine Spur für den Rest der
Breite, die der Zeilenkopf mit überspannt. Kopf und Zelle einer Spalte stehen inline in ihrer Spur (`grid-column`). So
stehen sie in allen Zeilen übereinander, auch wo der Inhalt die Breite bestimmt. Gerollt wird erst, wenn die Spalten in
ihrer Mindestbreite nicht mehr passen.

Die Schrift setzen die Typo-Klassen im TSX; `data-grid.css` setzt keine.

## Attribute

| Attribut | Wann |
|---|---|
| `aria-selected="true"` | an der gewählten Karte (Ring und Haken aus `layout.css`) |
| `data-tl-state~="locked"` | an einer Karte, die sich nicht auswählen lässt: kein Hof beim Zeigen, der Zeiger bleibt der gewöhnliche (`cursor: default`; ist sie ziehbar, der Griff); `aria-selected` fehlt, das heißt für Hilfstechnik: nicht auswählbar. Den Fokus nimmt sie wie jede andere |
| `draggable="true"` | an einer Karte, die sich ziehen lässt (Zeiger `grab`) |
| `data-tl-state~="dragging"` | an der gezogenen Karte |
| `data-tl-state~="drop-before"`, `~="drop-after"` | an der Karte, vor bzw. hinter der abgelegt wird (Einfügelinie) |
| `data-tl-state~="drop-onto"` | an der Zelle (ohne Zeilen der Spalte) unter dem Ziehen, solange sie annimmt (Hendrik 19.10., wie zuvor); landet die Karte neben einer anderen, trägt diese zusätzlich die Einfügelinie |
| `data-tl-state~="drop-refused"` | an der Zelle, die ablehnt; dazu `tl-drop-hint` mit dem Grund |
| `data-tl-state~="drop-possible"` | an `tl-data-grid`, solange Dateien über das Fenster gezogen werden und es welche annimmt (`drag.contract.md`) |
| `aria-busy` | an `tl-data-grid`, solange abgelegte Dateien hochgeladen werden |
| `hidden` | verbirgt Raster, Spalte, Zeile, Zelle, Kopf oder Liste |

Die Ziehen-Zustände zeichnet allein `drag.css` (`drag.contract.md`). Die Ablageposition rechnet das Raster wie bisher:
die nächste Kartengrenze irgendwo in der Zelle, auch in Lücken und unter der letzten Karte.

## Tokens

| Teil | Token |
|---|---|
| Wurzel | Abstand `--tl-space-md`, Innenabstand `--tl-space-sm` |
| Spalte | `--tl-surface-base` (Mulde; die Karte in `--tl-surface-layer` liegt in beiden Modi heller darauf), Rand `--tl-border-width-sm` in `--tl-border-separator`, Ecke `--tl-radius-md` |
| Kopf | Innenabstand `--tl-space-sm` `--tl-space-md`, Linie unten `--tl-border-width-sm` in `--tl-border-separator`, Schrift `--tl-text-primary`, Abstand `--tl-space-xs`; mit Zeilen eine Mulde wie die Spalte |
| Zeile | Abstand zwischen Kopf und Zellen `--tl-space-sm`; Spaltenköpfe und Zellen im Abstand `--tl-space-md` |
| Zeilenkopf | Innenabstand `--tl-space-xs` `--tl-space-sm`, Linie unten `--tl-border-width-sm` in `--tl-border-separator`, Schrift `--tl-text-primary`, Abstand `--tl-space-sm` |
| Zelle | wie die Spalte: `--tl-surface-base`, Rand `--tl-border-width-sm` in `--tl-border-separator`, Ecke `--tl-radius-md`; Mindesthöhe `--tl-size-control` |
| Karten-Liste | Abstand und Innenabstand `--tl-space-sm` |
| Karte | `--tl-surface-layer`, Rand `--tl-border-width-sm` in `--tl-border-separator`, Innenabstand `--tl-space-sm` `--tl-space-md`, rechts die Ecke des Hakens frei (`--tl-space-xs` + `--tl-size-icon-md` + `--tl-space-xs`, immer); Ecke, Hof beim Zeigen, Ring und Haken aus `tl-item` |

Kein Schatten, kein `z-index`. Den Fokusring liefert `base.css`; der Innenabstand der Karten-Liste hält ihn in der
rollenden Liste.

## Konformität

Ein Raster besteht den Vertrag, wenn jede Zelle (ohne Zeilen jede Spalte) eine Auswahlliste mit einem Tab-Halt ist, Karten `tl-item` mit
`role="option"` und (außer an einer gesperrten) `aria-selected` sind, Alt+Pfeil denselben `drop` schickt wie das Ziehen, Ziehen und Ablegen allein
über `data-tl-state` gezeichnet werden, eine Ablehnung `tl-drop-hint` zeigt und im Klassen-Gate keine Klasse ohne
`tl-`-Präfix bleibt.
