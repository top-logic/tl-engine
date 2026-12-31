# Vertrag: Tabelle

Ein Raster aus Kopf und virtuell gerendertem Körper (3b §3–§6), Leser ist `TLTableView`. Darüber
optional eine Filterleiste, im Rahmen die Spaltenwahl und der Griff der Fixiergrenze. Zustände sind
Attribute: ausgewählt, sortiert, aufgeklappt, Cursor, Lage einer Spalte, aktiver Filter, Ziehen.
TopLogic garantiert Funktion, Tastatur und Fokus, nicht das Aussehen; wer ins Bild passen will, liest
die Tokens.

## Zustand

Die Schlüssel von `TableViewControl` (`TLTableView.tsx`). Die Zeilenhöhe ist kein Zustand: das TSX
rechnet sie aus `--tl-size-row` (`useTokenPx`).

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `columns` | Liste | Die angezeigten Spalten in ihrer Reihenfolge, je Spalte: |
| `columns[].name` | string | Name der Spalte; Schlüssel der Zellen. |
| `columns[].label` | string | Überschrift. |
| `columns[].width` | number | Breite in Pixeln; steht inline an Kopf- und Zelle. |
| `columns[].sortable` | boolean | Die Überschrift ist ein Sortierknopf (`tl-table__sort`). |
| `columns[].sortDirection` | `asc` \| `desc` | Richtung, solange nach der Spalte sortiert wird. |
| `columns[].sortPriority` | number | Stufe einer mehrstufigen Sortierung (1 = erste); ab zwei Stufen als `tl-badge`. |
| `columns[].filterable` | boolean | Die Kopfzelle trägt den Trichter (`tl-table__filter`). |
| `columns[].filterActive` | boolean | Ein Filter der Spalte wirkt: `data-tl-state~="filtered"`, der Trichter heißt `js.table.filterActive` statt `js.table.filter`. |
| `columns[].groupable` | boolean | Nach der Spalte darf gruppiert werden. |
| `columns[].aggregate` | `true` | Nur an einer Spalte, die in der Gruppenzeile eine Aggregation zeigt. Der Gruppenwert läuft über die Spalten vor der ersten solchen Spalte hinweg (siehe `aria-colspan`); fehlt das Merkmal, läuft er bis an die angehefteten Spalten am Ende. |
| `columns[].pinnedEnd` | boolean | Angeheftet am rechten Ende: `data-tl-state~="pinned"`, die erste davon `"pinned-first"`. |
| `columns[].cssClass` | string | Klasse an jeder Zelle der Spalte, Kopf eingeschlossen. |
| `columns[].headerClass` | string | Klasse nur an der Kopfzelle (`Column#headerClass`), nicht an den Datenzellen; gehört der Anwendung. |
| `columns[].headerRole` | string | Farbrolle des Kopfs (`Column#headerRole`): `data-tl-role` an `tl-table__header-cell`; fehlt: keine Tönung. |
| `columns[].tooltip` | string | Was die Überschrift über ihren Text hinaus sagt. |
| `totalRowCount` | number | Zeilen insgesamt; Grundlage von `aria-rowcount`. |
| `rows` | Liste | Die Zeilen im sichtbaren Fenster, je Zeile: |
| `rows[].id` | string | Kennung der Zeile. |
| `rows[].index` | number | Position in der ganzen Tabelle; Grundlage von `aria-rowindex` und der Id `<controlId>-row-<index>`. |
| `rows[].selected` | boolean | `aria-selected="true"`. |
| `rows[].cells` | Objekt | Die Zellen nach Spaltenname (Server-Controls). |
| `rows[].tooltips` | Objekt | Tooltip je Spaltenname, wo die Zelle mehr sagt, als sie zeigt. |
| `rows[].treeDepth` | number | Ebene im Baum; `aria-level` = `treeDepth` + 1, Einzug = Ebene × `--tl-size-control-sm`. |
| `rows[].expandable` | boolean | Die Zeile trägt einen `tl-toggle`; sonst hält `tl-table__spacer` seinen Platz. |
| `rows[].expanded` | boolean | `aria-expanded` an Zeile und Toggle. |
| `rows[].groupCount` | number | Nur an einer Gruppenzeile: wie viele Zeilen die Gruppe hält (`tl-table__count`). |
| `rows[].draggable` | boolean | Die Zeile lässt sich ziehen (`draggable="true"`). |
| `rows[].locked` | boolean | Die Zeile lässt sich nicht auswählen (`TableViewControl#setSelectable`): `data-tl-state~="locked"`, kein `aria-selected`, in der Auswahlspalte kein Kästchen; fehlt an jeder anderen Zeile. |
| `rows[].cssClass` | string | Klasse der Anwendung an der Zeile (`row-class`, #29815); ein freier Haken für ihre Stylesheets, das Design-System liest sie nicht. |
| `rows[].cellClasses` | Objekt | Klasse der Anwendung je Spaltenname an einzelnen Zellen der Zeile, zusätzlich zur Klasse der Spalte. |
| `rows[].colorRole` | string | Farbrolle der Zeile (`TableView#rowColor`): `data-tl-role` an `tl-table__row`; fehlt: keine Tönung. |
| `rows[].cellRoles` | Objekt | Farbrolle je Spaltenname an einzelnen Zellen der Zeile (`TableView#cellColor`): `data-tl-role` an `tl-table__cell`. |
| `rows[].transferCells` | Liste | Nur im Modus „Werte übertragen“ (#30790): die Spaltennamen der Zellen der Zeile, die ihren Wert übertragen. Eine solche Zelle trägt hinter ihrem Inhalt den Knopf `tl-table__transfer`; eine Zelle, die hier fehlt, hält keinen Platz dafür. |
| `selectionMode` | `single` \| `multi` | Bei `multi` die Auswahlspalte mit `tl-checkbox` und `aria-multiselectable="true"`. |
| `selectAllState` | `none` \| `some` \| `all` | Was das Kopf-Kästchen zeigt (leer, teilweise, gesetzt); der Server zählt die Zeilen, auf die „alle auswählen“ wirkt — die der Filter durchlässt, eingeklappte Gruppen eingeschlossen (#29757), gesperrte Zeilen (`rows[].locked`) nicht. |
| `rowCount` | string | Zeilenzahl unter der Tabelle (`tl-table__row-count`), „von …“ solange gefiltert; leer: keine Zeilenzahl. |
| `transferTargets` | number | Nur im Modus „Werte übertragen“: wie viele ausgewählte Zeilen der Filter durchlässt. Ziel eines Knopfs `tl-table__transfer` sind sie ohne die Zeile des Knopfs; ohne Ziel ist der Knopf deaktiviert. |
| `rowCountSelected` | string | Ausgewählte Zeilen (`tl-table__selection-count`); leer, solange keine oder nur Einzelauswahl. |
| `reportsContextMenu` | boolean | Ein umgebendes Kontextmenü erfährt die Zeile, an der es geöffnet wird. |
| `cursorIndex` | number | Zeile des Tastatur-Cursors; −1: kein Cursor. Der Cursor bleibt auf seiner Zeile, wo immer sie nach dem Sortieren, Filtern, Gruppieren, Auf- und Zuklappen steht; die Tabelle rollt dabei nicht. Solange die Cursorzeile nicht angezeigt wird (gelöscht, gefiltert, eingeklappt), gibt es keinen; die Pfeile gehen an ihrer Stelle weiter: ab zur nachgerückten Zeile, auf zur Zeile davor. Wird sie wieder angezeigt, hat sie den Cursor wieder. |
| `frozenColumnCount` | number | Wie viele Spalten links fixiert sind (`frozen`, die letzte `frozen-last`). |
| `treeMode` | boolean | Baum: `role="treegrid"`. |
| `grouping` | string | Spalte, nach der gruppiert wird; leer: nicht gruppiert. Gruppiert: `role="treegrid"`. |
| `columnSelect` | boolean | Die Spaltenwahl (`tl-table__columns`) steht im Rahmen. |
| `filterBar` | boolean | Die Filterleiste steht über dem Rahmen. |
| `namedFilters` | Liste | Benannte Filter als `tl-chip` (`id`, `label`, `deletable`). |
| `activeNamedFilter` | string | Id des wirkenden benannten Filters; sein `tl-chip__toggle` trägt `aria-pressed="true"`. |
| `search` | string | Suchtext über die angezeigten Spalten. |
| `filterSaving` | boolean | Die aktuellen Kriterien lassen sich speichern (`tl-table__save`). |
| `columnSelection` | Control \| `null` | Die Spaltenwahl im Popover am Zahnrad (`TLColumnSelect`, `reorder-list.contract.md`) als Kind der Tabelle, solange das Popover offen ist; `null`: das Popover ist nicht offen. Jede Handlung darin ändert die Tabelle sofort, es gibt nichts zu bestätigen. |
| `dragEnabled` | boolean | Zeilen lassen sich ziehen. |
| `dragKind` | string | Art der gezogenen Daten (#29776). |
| `dropAcceptsAny` | boolean | Die Tabelle nimmt jede Art an. |
| `dropAccepts` | Liste | Arten, die die Tabelle als Ziel annimmt. |
| `dropModes` | Liste | Modi der Ablage-Operationen: `ordered` (vor/hinter einer Zeile), `onto` (auf eine Zeile), `control` (auf die Tabelle als Ganzes). Danach teilt das TSX eine Zeile: beide → Drittel, nur `ordered` → Hälften, nur `onto` → ganz. |
| `dropModesByKind` | Objekt | Die Modi je angenommener Art. Geteilt wird nach den Modi der gezogenen Art; eine Art, die hier fehlt, nach `dropModes`. So bekommt eine Liste, die Knoten einordnet und Notizen auf eine Zeile legt, für Knoten Hälften und für Notizen die ganze Zeile — nicht Drittel, deren Mitte den Knoten ablehnte (Review !1838). |
| `dropVerdicts` | Objekt | Antwort des Servers je Probe: angenommen oder abgelehnt mit Grund (`tl-drop-hint`, `drag.contract.md`). |

## Aktionen

| Aktion | Auslöser |
|---|---|
| `contextMenu` | Rechtsklick auf eine Datenzeile, `Shift+F10` und Kontextmenü-Taste am Cursor; nur mit `reportsContextMenu`. Die Auswahl bleibt; das umgebende Menü öffnet danach selbst |
| `select` | Klick auf eine Zeile oder ihr Kästchen, Leertaste am Cursor |
| `selectAll` | Kopf-Kästchen, Strg + A |
| `moveSelection` | Pfeile, Pos1/Ende, Bild auf/ab — mit Richtung, Umschalt (erweitern), Strg (nur Cursor). Wo die gewählte Zeile an die Stelle der Tabelle tritt (`useChoiceReplacesSelector`: `tl-adaptive-detail` kompakt, ein Rahmen von `tl-tile-stack`), bewegt jede dieser Tasten nur den Cursor; Enter und Leertaste wählen |
| `activate` | Doppelklick, Enter |
| `expand` | Toggle, Pfeil rechts/links an einer Baum- oder Gruppenzeile |
| `sort` | Sortierknopf; mit Umschalt eine Stufe dazu. Das Kontextmenü einer sortierten Kopfzelle („Sortierung nach dieser Spalte aufheben“) sendet `sort` mit `mode` `remove`: die Spalte verlässt die Sortierung, die übrigen Stufen bleiben; ohne Stufe stehen die Zeilen in der Ordnung, mit der die Tabelle definiert ist. Der Klick auf die Überschrift wechselt weiter nur die Richtung |
| `moveRow` | Alt + `ArrowUp` / `ArrowDown` im Raster: verschiebt die Cursorzeile vor die Zeile darüber bzw. hinter die Zeile darunter (`direction` `up` / `down`), nur in einer Tabelle, die ihre Zeilen zieht (`dragEnabled`) und ihre eigene Art (`dragKind`) im Modus `ordered` annimmt. Der Server wendet sie wie die Ablage mit der Maus an derselben Stelle an, eine Ablehnung meldet er ebenso |
| `columnResize` | Griff `tl-table__resize` losgelassen |
| `columnMove` | Kopfzelle an eine neue Stelle gezogen oder mit Alt + Pfeil verschoben: Position und Fixierung in einem Schritt. Die Hälfte der Überschrift unter dem Zeiger entscheidet die Seite (`useListReorder`, `data-tl-axis="horizontal"`); die Ablage über einer fixierten Spalte fixiert, über einer beweglichen löst; angeheftete Spalten ziehen nicht und nehmen nichts an |
| `setFrozenColumnCount` | Griff `tl-table__freeze` losgelassen, Kontextmenü „Bis hier fixieren“ / „Alle lösen“ |
| `openFilter` | Trichter |
| `openColumns` | Öffnen des Popovers am Zahnrad, wo die Tabelle die Spaltenwahl anbietet (`columnSelect`): der Server legt die Spaltenwahl in `columnSelection`, die erste Seite „Spalten“ zeigt sie |
| `closeColumns` | Schließen dieses Popovers auf jeder seiner Seiten (`Escape`, Druck außerhalb, zweiter Druck aufs Zahnrad, „Spalten zurücksetzen“, das Zahnrad verschwindet), nicht der Wechsel zwischen den Seiten: der Server gibt die Spaltenwahl frei; die Tabelle bleibt, wie sie ist |
| `search` | Eingabe in der Suche (verzögert) |
| `applyNamedFilter` | `tl-chip__toggle` eines benannten Filters |
| `clearFilter` | `tl-chip__toggle` des wirkenden Filters |
| `saveNamedFilter` | Speichern in `tl-table__save` |
| `deleteNamedFilter` | `tl-chip__remove` |
| `drop` | Ablegen auf, vor oder hinter einer Zeile oder auf der Tabelle |
| `dropProbe` | Ziehen über ein Ziel: fragt einmal je Ziel, ob dort abgelegt werden darf |
| `scroll` | Rollen des Körpers: das neue sichtbare Fenster |
| `transferValue` | Knopf `tl-table__transfer` einer Zelle: Zeile (`rowId`) und Spalte (`column`) der Zelle |

`TLTableView` sendet heute zusätzlich `group` aus dem Kontextmenü der Kopfzelle („Nach dieser Spalte
gruppieren“, „Gruppierung aufheben“); die Spaltenwahl sendet dafür `groupBy` (`reorder-list.contract.md`).

## Tastatur

Das Raster `tl-table__grid` ist fokussierbar (`tabindex="0"`) und hält den Fokus; der Cursor ist
virtuell (`aria-activedescendant`). Knöpfe im Kopf (Kopf-Kästchen, Sortieren, Trichter, Spaltenwahl)
sind eigene Tab-Halte; Kästchen und Toggles in Zeilen tragen `tabindex="-1"`.

Ein Editor im Raster (`input`, `textarea`, `select`, `contenteditable`) behält seine Tasten: steht der
Fokus auf ihm, lehnt das Raster Pfeile, Pos1/Ende, Bild auf/ab, Enter und Strg + A ab. Pfeil
links/rechts und die Leertaste wirken nur, solange das Raster selbst den Fokus hat — an einem Knopf
oder Kästchen im Raster gehören sie dem Bedienelement.

| Taste | im Raster |
|---|---|
| `ArrowUp` / `ArrowDown` | Cursor eine Zeile; mit Umschalt erweitert sich die Auswahl, mit Strg bewegt sich nur der Cursor |
| `Home` / `End` | erste bzw. letzte Zeile (Umschalt, Strg wie oben) |
| `PageUp` / `PageDown` | eine Fensterhöhe (Umschalt, Strg wie oben) |
| `Space` | wählt die Cursorzeile bzw. wählt sie ab |
| Strg + `A` | alle Zeilen (`selectAll`) |
| `Enter` | öffnet die Cursorzeile (`activate`) |
| Alt + `ArrowUp` / `ArrowDown` | verschiebt die Cursorzeile um einen Schritt (`moveRow`), wo sich die Zeilen durch Ziehen umordnen lassen, und nur dort steht sie in der Übersicht der Tastenkürzel („Zeile verschieben“); sonst bleiben die Tasten dem umgebenden Bereich |
| `ArrowRight` / `ArrowLeft` | klappt eine Baum- oder Gruppenzeile auf bzw. zu; an jeder anderen Zeile schiebt der Körper waagerecht |

| Taste | im Kopf |
|---|---|
| `Enter` am Sortierknopf | sortiert nach der Spalte; Umschalt + `Enter` fügt eine Stufe an |
| Alt + `ArrowLeft` / `ArrowRight` an der Kopfzelle | verschiebt die Spalte um einen Schritt (`columnMove`); an der Fixiergrenze, Alt + `ArrowLeft` auf der ersten beweglichen fixiert sie, Alt + `ArrowRight` auf der letzten fixierten löst sie — die Stelle bleibt, die Ansage nennt den Zustand. Angeheftete Spalten nehmen nichts an |

## Semantik

| Element | Rolle und Attribute |
|---|---|
| `tl-table__grid` | `role="grid"`, im Baum- und Gruppenmodus `role="treegrid"`; `aria-rowcount` = Zeilen + 1 (ohne Zeilen 2: die Statuszeile `aria-rowindex="2"` zählt mit); `aria-colcount`; `aria-multiselectable="true"` bei `multi`; `aria-busy="true"`, solange Zeilen im Fenster nachgeladen werden; `aria-activedescendant` = `<controlId>-row-<index>` |
| `tl-table__header` | `role="rowgroup"` |
| `tl-table__header-row` | `role="row"`, `aria-rowindex="1"`, `data-tl-axis="horizontal"` (Einfügemarke links/rechts) |
| `tl-table__header-cell` | `role="columnheader"`; `aria-sort` (`ascending` / `descending`) nur an der ersten Sortierstufe |
| `tl-table__body` | `role="rowgroup"`; `tabindex="-1"`, solange alles hineinpasst; solange er scrollt, `tabindex="0"` und `aria-label` „Zeilen der Tabelle“: ein eigener Tab-Halt, die Pfeiltasten scrollen ihn (#30129) |
| `tl-table__row` | `role="row"` mit `id="<controlId>-row-<index>"`, `aria-rowindex`, `aria-selected`; im Baum `aria-level` und an aufklappbaren Zeilen `aria-expanded` |
| `tl-table__cell` | `role="gridcell"` |
| `tl-table__footer` | `role="status"`, `aria-live="polite"`: ein Screenreader hört die Zahl, die ein Filter übrig lässt |

**Auswahl im Blick.** Wird die Tabelle neu aufgebaut (andere Anzeigeklasse), zeigt sie die Zeilen von vorher (`scrollStart`) und rollt so wenig wie nötig, bis die gewählte Zeile ganz zu sehen ist, wenn diese unter den zuletzt gezeigten war (`scrollRows`). Hatte der Benutzer von ihr weggerollt, bleibt es dabei. Die Seite um eine Tabelle, die so hoch ist wie ihre Zeilen, bewegt sie nicht.

**Cursor und Fokus (WCAG 2.4.7).** Das Raster setzt `aria-activedescendant` nur, solange eine Zeile
mit dieser Id gerendert und im sichtbaren Bereich des Körpers ist und `data-tl-state~="cursor"` trägt.
Ohne Cursor (`cursorIndex` −1), in der leeren Tabelle oder solange die Cursorzeile nicht sichtbar ist
(gerollt oder noch nicht geschickt), fehlt das Attribut — dann
zeigt das Raster selbst den Ring aus `base.css`, nach innen: `tl-table` schneidet an seiner Kante, ein Ring
außen wäre weg. Er liegt am `::after` von `tl-table__frame` (`--tl-layer-sticky`), über Kopfzellen, fixierten Zellen und
der Spaltenwahl, die den Umriss des Rasters selbst deckten. Ebenso innen: der Körper und die Spaltenwahl in der Ecke (`focus-clip.test.mjs`). Mit dem Attribut gibt das Raster den Ring an die
Cursorzeile ab: `base.css` zeichnet ihn innen auf ihrem `::after`. Ein `aria-activedescendant` auf eine
Id, die es nicht gibt, ließe den Fokus unsichtbar.

## Spalten (Popover des Zahnrads)

Das Zahnrad (`tl-table__columns`) öffnet ein Popover `tl-popover tl-picker tl-menu tl-table-view-options` mit
`role="dialog"`, benannt „Spalten“ — so heißt auch das Zahnrad. Das Popover hat eine einzige Seite
(`tl-table-view-options__page`): Titel, die Spaltenwahl und, wo die Tabelle ihren Zustand speichert, nach einer Trennlinie
„Spalten zurücksetzen“. Es ist kein Menü: der Knopf ist ein schlichter `<button>` ohne Rolle. Es ist nicht modal und wirkt
sofort. Das Zahnrad steht nur da, wo das Popover etwas anbietet — mit Spaltenwahl oder mit „Spalten zurücksetzen“; ohne
beides fehlt es, und die Tabelle hält keinen Platz dafür frei. Wo nur „Spalten zurücksetzen“ da ist, besteht das Popover aus
diesem Knopf allein, ohne Titel und ohne Trennlinie. Was es zeigt:

| Element | Aufbau |
|---|---|
| `tl-table-view-options__page` | die Seite des Popovers: Flex-Spalte, die das Popover füllt und mit ihm schrumpft (`flex: 1 1 auto`, `min-block-size: 0`); sie rollt nie selbst, allein die Liste der Spaltenwahl rollt |
| `tl-table-view-options__title` | Titel „Spalten“: `tl-type-label-strong` in Primärtext, kein Abschnittskopf; nur mit Spaltenwahl |
| `tl-menu__item` | „Spalten zurücksetzen“: ein `<button>` ohne Rolle, der letzte Eintrag der Seite. Er setzt die Anordnung der Spalten zurück (Spalten, Reihenfolge, Breiten, Fixierung, Sortierung, Gruppierung), nicht die Ansicht der Person, und schließt das Popover |
| `tl-divider` | Trennlinie in `--tl-border-separator` zwischen Spaltenwahl und „Spalten zurücksetzen“; nur, wo beide da sind |
| `tl-reorder-list__host` | die Wurzel der Spaltenwahl (`reorder-list.contract.md`): Suche und Liste in einer Flex-Spalte, ohne Fensterabstand und Fensterhöhe; die Liste ist der einzige Rollbereich |
| `tl-menu__icon` | „Spalten zurücksetzen“ trägt ein Icon vor der Beschriftung (`menu.contract.md`), damit der Befehl auch bei weiteren Einträgen auffindbar bleibt (Review !2226) |

Reihenfolge: Titel, Spaltenwahl, Trennlinie, „Spalten zurücksetzen“.

Die Spaltenwahl lebt, solange das Popover offen ist: `openColumns` beim Öffnen, `closeColumns` beim Schließen. Sie kommt
einen Roundtrip nach dem Öffnen; bis dahin zeigt das Popover Titel und Fuß. Gibt der Server sie von sich aus frei, bleibt
das Popover stehen und zeigt nichts, bis eine neue kommt. Eine Auswahl, die der Client freigegeben hat (Schließen und
erneutes Öffnen innerhalb eines Roundtrips), wird nicht mehr gezeichnet.

Fokus: Beim Öffnen liegt er auf dem Popover selbst, nie auf „Spalten zurücksetzen“; kommt die Auswahl an und steht er dann
noch dort, wandert er einmal in deren Suche, wenn sie eine hat (mehr als zehn Spalten) — ohne Suche bleibt er, der Griff der
ersten Zeile zeigt sich nur unter dem Zeiger. Verschwindet die Auswahl mit dem Fokus, geht er auf das Popover. `Escape` und
Druck außerhalb schließen, der Fokus geht ans Zahnrad.

Wie Tabellen aussehen — Dichte, Zebrastreifen, Spaltenlinien — gehört der Person, gleich für alle Tabellen des Fensters, und
steht darum nicht an der Tabelle, sondern im Benutzermenü (Gruppen „Dichte“ und „Tabellen“, `TableViewPreferences`). Die
Dichte ist die der Seite (`data-tl-density` an `<html>`); die Tabelle erbt sie und hat keine eigene. Zebra und Spaltenlinien
setzt das Benutzermenü als Attribute an die Wurzel der Seite, die Tabelle liest sie von dort und zeichnet sie als
`data-tl-striped` und `data-tl-column-lines` (Zustand der Tabelle unten). `viewOptions` sagt nur, dass die Tabelle ihren
Zustand speichert (`TableView.isPersonalized()`); nur dann gibt es „Spalten zurücksetzen“.

Die Höhe gibt der Anker: `usePopover` setzt `maxHeight` an der Hülle (Raum bis zum Fensterrand), die Seite gibt nach, die Liste
rollt (`picker.contract.md`).

### Filter-Popover am Trichter

Der Trichter (`tl-table__filter`) öffnet ein Popover unter der Kopfzelle, ohne die Seite abzudunkeln. Ist der Filter eine Auswahl
aus Werten, ist es die Werteliste `tl-filter-list` auf `tl-popover tl-picker` (`filter-list.contract.md`); jede Zeile wirkt sofort. Der
Trichter trägt `aria-haspopup="dialog"` und `aria-expanded` (`true`, solange das Popover offen ist) und bleibt dann sichtbar, auch
ohne Zeigen (`tl-reveal-on-hover`, `layout.contract.md`).

## Stapel

Ring (`::after`, `base.css`) und Einfügemarke (`::before`, `drag.css`) einer Zeile liegen auf
`--tl-layer-sticky`, über den haftenden Zellen ihrer Zeile (`--tl-layer-raised`). Die Zeile ist
positioniert (`position: relative`, im TSX `absolute`), bildet aber keinen eigenen Stapel; der Körper
isoliert ihn (`isolation: isolate`): nichts aus einer Zeile liegt über Filterleiste, Spaltenwahl oder
Fixiergrenze. Der Rahmen `tl-table__frame` isoliert ebenso (`isolation: isolate`): haftende Kopfzellen
(`--tl-layer-raised`), Fixiergrenze und Vorschau (`--tl-layer-sticky`) liegen nie über einem Popover
oder einem Nachbarn der Seite. Was die Tabelle öffnet (Kontextmenü, Grund einer Ablehnung), steht als
Portal im `body`, nicht im Rahmen. Der Kopf liegt **außerhalb** des Rollbehälters `tl-table__body`, der seine Zeilen
abschneidet (`overflow: auto`): Ring und Marke einer Zeile, die unter den Kopf rollt, werden mit ihr
abgeschnitten und können den Kopf nicht übermalen. Darum braucht der Kopf keine eigene Ebene. Jede
Kopfzelle isoliert ihren Stapel (`isolation: isolate`): die Einfügemarke eines Spaltenzugs (`::before`,
`drag.css`) bleibt in ihrer Zelle und malt nicht über fixierte Kopfzellen, unter die die Überschrift
gerollt ist. Fixierte und angeheftete Kopfzellen sind deckend: sie erben die Fläche der Kopfzeile. Kopf und
Körper scrollen waagerecht gemeinsam: das TSX überträgt `scrollLeft` des Körpers auf den Kopf
(`overflow: hidden`). Solange Spalten fixiert sind, setzt das TSX am Körper `scroll-padding-inline-start`
(Inline-Stil) auf die Breite der fixierten Spalten (mit der Auswahlspalte): eine Zelle, die Tab oder der Sprung
in die Nachbarzeile einblendet, hält vor den fixierten Spalten, nicht unter ihnen. Das Einblenden der
Cursorzeile ändert nur die senkrechte Lage; die waagerechte bleibt, wie der Benutzer sie gerollt hat.

## Tokens

| Teil | Token |
|---|---|
| Tabelle | abgesetzte Fläche (außer `tl-fill` und `flowing`): `--tl-surface-layer`, Rundung `--tl-radius-md`, Rand `--tl-border-width-sm` in `--tl-border-separator`, kein Schatten (sie liegt in der Oberfläche wie die Karte; eine Tabelle, die eine ganze Fläche füllt, trägt auch weder Rundung noch Rand — ihre Tiefe kommt vom Kopf) |
| Füllende Tabelle (`tl-fill`) | mindestens Kopf, drei Zeilen und Fuß samt den Linien unter dem Kopf und über dem Fuß; auf einem Finger-Gerät mit dem Kopf in `--tl-size-touch-target`: an diesem Minimum passen drei Zeilen ganz hinein, und nur der Rollbereich um die Tabelle scrollt |
| Schrift | `--tl-text-primary`; Titel im Kopf `--tl-text-secondary` in Großbuchstaben (`text-transform: uppercase`), die Sperrung trägt `tl-type-overline` am `tl-table__label`; Anzahl der Gruppenzeile `--tl-text-primary` |
| Filterleiste | Lücke `--tl-space-xs`, Innenabstand `--tl-space-xs` `--tl-space-sm`, Fläche `--tl-surface-layer`, Linie darunter `--tl-border-width-sm` in `--tl-border-separator`; Speichern mit Lücke `--tl-space-2xs` |
| Kopf | Linie darunter `--tl-border-width-sm` in `--tl-border-emphasis`; Kopfzeile `--tl-size-bar` hoch auf `--tl-surface-layer-muted` (dieselbe Fläche wie Zebra und Gruppenzeile; Text darauf `--tl-text-secondary`, `--tl-text-primary` mit Kontrast gegen sie geprüft) |
| Kopfzelle | Innenabstand `--tl-space-control-x`, Lücke `--tl-space-2xs`; ohne Trennlinie, mit `data-tl-column-lines` rechts `--tl-border-width-sm` in `--tl-border-separator`; eine Kopfzelle mit Sortierknopf oder Griff der Breite unter dem Zeiger ganz in `--tl-surface-interactive-strong` (eine Stufe kräftiger: `surface-interactive-hover` ist auf `surface-layer-muted` im Hellen unsichtbar; Review !2014) |
| Sortiermarke, Trichter | `--tl-icon-secondary`; Trichter bei aktivem Filter `--tl-icon-primary` (Spalte mit `filtered`: Glyphe in `--tl-text-link`). Der Trichter trägt `tl-reveal-on-hover` (`layout.contract.md`; das TSX setzt die Klasse, Task 9) und steht direkt in der Kopfzelle: verborgen per `opacity` (Tab erreicht ihn), sichtbar beim Zeigen auf die Kopfzelle, bei Tastaturfokus und ohne Zeigen (Touch). An einer Spalte mit `data-tl-state~="filtered"` steht er immer (`table.css`, schlägt `tl-reveal-on-hover` durch Spezifität). Verborgen hält er keine Breite (`@media (hover: hover)`, Review !2206): beim Zeigen, bei Tastaturfokus in der Kopfzelle und bei aktivem Filter fährt sein Platz auf; ohne Zeigen (Touch) steht er immer, der Titel einer Zahlenspalte dann um seine Breite vor den Ziffern. Das Auffahren läuft über `--tl-duration-fast` mit `--tl-easing-standard`. Sortierpfeil und Gruppenmarke (`tl-table__mark`) bleiben stets sichtbar: sie stehen nur dort, wo sie gelten |
| Spaltenwahl | `--tl-size-control` breit (`tl-button--icon`), `--tl-size-bar` hoch, Fläche `--tl-surface-layer-muted` (wie der Kopf; auch der Verlauf davor), unter dem Zeiger `--tl-surface-interactive-strong` wie die Kopfzelle; die Reserve, mit der Kopf und Körper hinter der letzten Spalte enden, ist dasselbe Token (das TSX liest `--tl-size-control`) und passt so in jeder Dichte |
| Griffe (Breite, Fixiergrenze) | `--tl-space-xs` breit, Fixiergrenze `--tl-size-bar` hoch. Der Griff der Breite zeigt immer einen Trenner im Kopf: in Ruhe `--tl-border-width-sm` in `--tl-border-separator`, oben und unten um `--tl-space-sm` eingerückt (entfällt, wo die Zelle ihre Kante selbst zeichnet: `frozen-last`, `data-tl-column-lines`); unter dem Zeiger, beim Ziehen und bei Tastaturfokus volle Höhe, `--tl-border-width-md` in `--tl-border-interactive` (Review !2014). Die Fixiergrenze zeigt ihre Linie nur unter dem Zeiger und beim Ziehen |
| Treffflächen auf Finger-Geräten | Auf reinen Finger-Geräten (`hover: none` und `pointer: coarse`) trägt der Sortierknopf `tl-table__sort` eine unsichtbare Trefffläche von mindestens `--tl-size-touch-target` (44 px) je Achse um seine Mitte (Marker `@tl-touch-target`, WCAG 2.5.5), der Trichter wie jeder Icon-Knopf; die Kopfzelle schneidet sie an ihrem Rand. Die Kopfzeile ist dort darum `--tl-size-touch-target` hoch statt `--tl-size-bar`, ebenso der Streifen der Spaltenwahl und der Griff der eingefrorenen Spalten. Der Griff der Breite ist dort `--tl-size-touch-target` (44 px) breit, über die volle Höhe der Kopfzelle, über dem Sortierknopf (`--tl-layer-raised`); sein Trenner bleibt auf der Spaltengrenze. Zwischen zwei Spalten desselben Blocks (beide fixiert oder beide rollend, keine angeheftet) reicht er über die Grenze: sein Anfang `tl-table__resize-lead` liegt im Innenabstand `--tl-space-control-x` am Anfang der folgenden Kopfzelle, wo kein Bedienelement steht, der Rest am Ende der eigenen; sonst liegt er ganz am Ende. Die Kopfzelle hält nur den Teil an ihrem Ende frei, damit er weder über dem Trichter noch über der Beschriftung liegt. Beide Griffe tragen `touch-action: none`: ein Finger zieht sie, statt die Tabelle zu rollen. Die Trefffläche der Spaltenwahl (`tl-table__columns`) wächst nicht zu ihrem Anfang, wo der Griff der Spalte liegt, die unter ihr endet, und oben und unten nicht über die Kopfzeile hinaus. Die benannten Filter (`tl-table__preset`: der Chip selbst als `button`, oder sein Umschalter `tl-chip__toggle`, wenn er einen Entfernen-Knopf hat) und „+ n weitere“ (`tl-table__more`) tragen sie über ihre Breite und `--tl-size-touch-target` hoch; die Filterleiste hält dafür Zeilenabstand und Innenabstand oben und unten frei. Das Kästchen der Auswahlspalte nimmt den Tipp in der ganzen Zelle an. Maße und Layout bleiben, mit Maus und Trackpad gilt beides nicht |
| Vorschau der Fixiergrenze | `--tl-border-width-md` in `--tl-border-interactive` |
| Ebenen | Griff der Breite, haftende Zellen `--tl-layer-raised`; Fixiergrenze, Vorschau, Ring und Marke der Zeile `--tl-layer-sticky` |
| Zeile | `--tl-size-row` hoch (`min-height`), Fläche `--tl-surface-layer`, Linie darunter `--tl-border-width-sm` in `--tl-border-separator`; gerade Zeile mit `data-tl-striped` an der Tabelle (`data-tl-state~="even"`) und Gruppenzeile (`data-tl-state~="group"`) auf `--tl-surface-layer-muted`; gezeigt `--tl-surface-interactive-hover`, Zebra- und Gruppenzeile gezeigt eine Stufe kräftiger `--tl-surface-interactive-strong` (`surface-interactive-hover` ist auf `surface-layer-muted` im Hellen unsichtbar; U62), ausgewählt `--tl-surface-selected`, ausgewählt und gezeigt `--tl-surface-selected-hover`, dazu an der ersten Zelle die Kante (innerer Schatten `--tl-border-width-accent` links (Anfangsseite in LTR; RTL ist nicht gelöst) in `--tl-border-selected`; haftende Zellen erben die Fläche, die Kante sitzt auf der Zelle; ohne fixierte Spalte rollt sie mit der ersten Zelle weg); jede Fläche der Zeile steht in `:where`, Ablegen darauf (`drop-onto`, `drag.css`) übermalt sie. **Vorrang: gewählt vor gezeigt vor Zebra und Gruppe** — gleiche Spezifität, die Reihenfolge in `table.css` entscheidet; eine getönte Zeile (`data-tl-role`) übermalt Zebra und Gruppe |
| Zelle | Innenabstand `--tl-space-control-x`; ohne Trennlinie, mit `data-tl-column-lines` rechts `--tl-border-width-sm` in `--tl-border-separator` (die letzte Zelle nie; die Kante von `frozen-last` bleibt `--tl-border-emphasis`). Zahlenspalte (`data-tl-align="end"`): rechtsbündig, `justify-content: flex-end`, `font-variant-numeric: tabular-nums`; der Kopf einer solchen Spalte behält die Folge Titel, Sortiermarke, Gruppenmarke, Trichter wie jede Spalte, nur sein Inhalt rückt ans Ende der Zelle; der Titel endet bündig mit den Ziffern, weil der verborgene Trichter keine Breite hält (`test/table-align.test.mjs`) |
| Kante zur scrollenden Fläche | `frozen-last` rechts, `pinned-first` links: `--tl-border-width-sm` in `--tl-border-emphasis` |
| Feld in der Zelle | wie im Formular, eine Stufe niedriger (#30383): Fläche `--tl-surface-field`, voller Rahmen `--tl-border-width-sm` in `--tl-border-control`, auf gezeigter und ausgewählter Zeile `--tl-border-emphasis`, Radius `--tl-radius-sm`; Höhe `--tl-size-row` − 2 × `--tl-space-cell-inset` (die Zeile behält ihre Höhe; 28 px normal, 20 px kompakt), oben `--tl-space-cell-inset` − `--tl-border-width-sm`, seitlich `--tl-space-cell-inset`, Innenabstand `--tl-space-control-x` − `--tl-space-cell-inset` (der Text steht wie beim Lesen); `disabled`, `readonly` und `aria-disabled` ohne Fläche und Rahmen; Knöpfe im Feld (Leeren, Pfeil, Öffner des kompakten Felds) eine Rahmenbreite kürzer als das Feld; Fokusring innen (`outline-offset` −`--tl-focus-offset`); Warnung innere Linie `--tl-border-width-md` in `--tl-status-warning-border`, Fehler in `--tl-status-error-border` |
| Werkzeug der Eingabe in der Zelle | was nur Werkzeug ist (Leeren, Pfeil der Auswahl, Öffner des kompakten Felds und des Datums-Popovers, Link öffnen), nimmt dem Wert keinen Platz: in Ruhe hat es die Breite 0 und der Wert die Breite der Zelle; beim Zeigen auf die Zelle, bei Fokus in ihr und bei offener Auswahl oder offenem Popover steht es am Ende des Felds. Der Anfang des Werts und die Höhe der Zeile bleiben dabei, mit Tab bleibt jeder Knopf erreichbar. Ohne Zeigen (Touch) bringt ihn nur der Fokus, nach dem Tipp, der ihn setzt: dieser Tipp trifft immer die Eingabe, auch wo danach ein Knopf steht. Öffner und Zurücksetzknopf des kompakten Felds stehen dort immer, weil das Feld selbst keinen Fokus nimmt. Ein schmales Datumsfeld zeigt nur den Öffner seines Popovers (`field.contract.md`); es leert das Löschen des Texts. Fehler- und Warnmarke sind kein Werkzeug und stehen immer |
| Pflicht in der bearbeiteten Zeile | Stern im Kopf: `--tl-status-error-text` hinter dem Titel (Symbol, 3:1 gegen `--tl-surface-layer-muted` und `--tl-surface-interactive-strong`, in `pairs.mjs`); Pflichtfeld in der bearbeiteten Zeile: Ecke `--tl-status-error-text`, `--tl-space-xs` breit, oben rechts im Feld, an `[aria-required="true"]`, am kompakten Feld (`role="group"`, das `aria-required` nicht erlaubt) an `[data-tl-state~="required"]`; mit Fokusring (`:focus-visible`) um `--tl-focus-width` größer, weil der Ring nach innen über ihr liegt (3:1 gegen `--tl-surface-field`); nicht an read-only oder inaktiven Feldern |
| Baum | Toggle und Einzug je Ebene `--tl-size-control-sm` (Platzhalter `tl-table__spacer`); Abstand der Anzahl `--tl-space-xs` |
| Zelle mit Feldmarke | am Ende eine halbe Markenbreite frei: `--tl-size-icon-sm` / 2; der Fokusring der Marke liegt innen (`outline-offset` −`--tl-focus-offset`) |
| Platzhalter | Innenabstand `--tl-space-control-x`, Linie darunter wie die Zeile |
| Ablehnung | Rand `--tl-status-error-border`, Text `--tl-status-error-text` |
| Spalten, Popover | Fläche, Rand und Schatten die von `tl-popover`; Breite `--tl-size-popover-view`, am schmalen Fenster höchstens `--tl-size-viewport-width` abzüglich zweimal `--tl-space-xs`; Lücke zwischen den Zeilen `--tl-space-2xs`; Titel `--tl-text-primary` in `tl-type-label-strong`, Innenabstand `--tl-space-2xs` `--tl-space-control-x`; Trennlinie `--tl-border-width-sm` in `--tl-border-separator` (`tl-divider`) |
| „+ n weitere“ | der Chevron steht im Label, die Lücke zum Text ist `--tl-space-2xs` |

Der Kopf scrollt waagerecht ohne eigenen Balken (`scrollbar-width: none`); Kopf und Körper folgen einander in beide Richtungen (12.10.). Schrift: `.tl-type-body` am `tl-table__body`, von der Komponente gesetzt. Die Gruppenzeile ist stark: jede ihrer Zellen
trägt `tl-type-body-strong`, und ein Lesewert darin erbt sie (`field.contract.md`, 09.10.). Ein Text setzt seine
Variante selbst; ihm gibt der Server dieselbe Klasse als `css-class` (`text.contract.md`). Ihre Anzahl ist `tl-type-label` und steht als Kapsel (mindestens `--tl-size-icon-sm` breit und hoch, `--tl-radius-full`, `--tl-surface-interactive-strong`, Schrift `--tl-text-primary`, so hoch wie `tl-badge`). Eine Zeile schwebt nicht: kein Schatten, Kanten sind Linien; nur die Tabelle als Ganzes steht abgesetzt (siehe oben). Ziehen und Ablegen
zeichnet `drag.css` (`drag.contract.md`), den Cursor-Ring `base.css`.

## Attribute

| Attribut | Wann |
|---|---|
| `aria-selected` | an jeder Zeile, die sich auswählen lässt: `"true"` ausgewählt, sonst `"false"`; an einer gesperrten Zeile (`locked`) fehlt es, das heißt für Hilfstechnik: nicht auswählbar |
| `aria-sort` | an der Kopfzelle der ersten Sortierstufe |
| `aria-expanded` | an aufklappbaren Zeilen und ihrem `tl-toggle` |
| `aria-busy` | am Raster, solange Zeilen nachgeladen werden; an `tl-table`, solange abgelegte Dateien hochgeladen werden |
| `data-tl-state~="menu-target"` | an der Zeile, an der ein umgebendes Kontextmenü offen ist (`menu.contract.md`) |
| `data-tl-state~="cursor"` | an der Cursorzeile (genau eine, die Id aus `aria-activedescendant`) |
| `aria-colspan` | an der ersten Zelle einer Gruppenzeile, wenn ihr Wert über Nachbarspalten läuft: die Zahl der Spalten, die sie deckt; die gedeckten Zellen werden nicht gezeichnet, die Zelle behält `data-col` der ersten Spalte, steht sie links fixiert, bleibt sie haften |
| `data-tl-state~="group"` | an einer Gruppenzeile: eigene Zeilenform auf `--tl-surface-layer-muted`, der Gruppenwert halbfett (`tl-type-body-strong`), die Anzahl als Kapsel (`tl-table__count`) |
| `data-tl-state~="even"` | an jeder zweiten Zeile, gezählt aus `rows[].index` (nicht aus dem DOM: die Zeilen sind virtuell gerendert und absolut gelegt, `nth-child` zählte die Fenster-Position); sie liest nur mit `data-tl-striped` an der Tabelle |
| `data-tl-state~="locked"` | an einer Zeile, die sich nicht auswählen lässt: gezeigt behält sie ihre Fläche, der Zeiger bleibt der gewöhnliche (`cursor: default`; ist sie ziehbar, der Griff) |
| `data-tl-striped` | an `tl-table`, vorhanden = an: Zebra (die geraden Zeilen auf `--tl-surface-layer-muted`); ab Werk aus |
| `data-tl-column-lines` | an `tl-table`, vorhanden = an: Linien zwischen den Spalten in Kopf und Zeilen; ab Werk aus |
| `data-tl-align="end"` | an Kopf- und Datenzelle einer Zahlenspalte (`ColumnKind.NUMBER`): rechtsbündig, Ziffern gleich breit; fehlt es, steht die Spalte am Anfang |
| `data-tl-state~="frozen"` | an Kopf- und Zellen der fixierten Spalten; die letzte zusätzlich `"frozen-last"` |
| `data-tl-state~="pinned"` | an Kopf- und Zellen der angehefteten Spalten; die erste zusätzlich `"pinned-first"` |
| `data-tl-state~="drop-target"` | an den Kopfzellen des Blocks, in den die Ablage die gezogene Spalte fixiert oder löst (nur wenn sich ihr Zustand ändern würde); Fläche `--tl-surface-interactive-strong`, auch an fixierten Zellen |
| `data-tl-state~="filtered"` | an der Kopfzelle einer Spalte mit aktivem Filter |
| `data-tl-state~="flowing"` | an `tl-table`, die in einem Fließbereich steht (die Spalte eines untereinander gestellten Splits, `split.contract.md`): sie füllt nicht, ist so hoch wie alle ihre Zeilen und zeigt die Zeilen, die die scrollende Spalte um sie zeigt; wie eine füllende Tabelle ohne Rundung und Rand |
| `data-tl-state~="covered"` | am Kopf, solange Spalten unter der Spaltenwahl weiterlaufen (Kopf breiter als sein Fenster, nicht ganz nach rechts gescrollt); vor der Spaltenwahl blenden die Überschriften dann aus |
| `data-tl-state~="dragging"`, `"drop-before"`, `"drop-after"`, `"drop-onto"`, `"drop-refused"` | an Zeile, Kopfzelle oder `tl-table` als Ganzem (`drag.contract.md`) |
| `data-tl-state~="drop-possible"` | an `tl-table`, solange Dateien über das Fenster gezogen werden und sie welche annimmt (`drag.contract.md`) |
| `draggable="true"` | an ziehbaren Zeilen und verschiebbaren Kopfzellen |
| `role="separator"` | an `tl-table__resize` mit `aria-label` `js.table.columnWidth` („Breite von {0} ändern“, {0} die Überschrift der Spalte) und an `tl-table__freeze` mit `aria-label` `js.table.freezeSplitter`; `aria-orientation="vertical"`, Zeigerbedienung; der Griff der Breite zusätzlich `tabindex="0"`, `aria-valuenow` (Breite in px), `aria-valuemin`; Pfeile links/rechts um `--tl-space-md`, Home an die Mindestbreite, End passt die Spalte an ihren Inhalt an (wie der Doppelklick); das Loslassen einer Pfeiltaste sendet `columnResize` |
| `hidden` | an jedem Element, das gerade nicht steht |

Cursor, Lage, Filter, Überdeckung und Ziehen sind Zustände: die Wörter `cursor`, `group`, `even`, `locked`, `frozen`, `frozen-last`, `pinned`,
`pinned-first`, `filtered`, `covered` und die des Ziehens (auch `drop-target`) stehen in `data-tl-state`, nie als Modifier (Klassen-Gate).

Bauteile anderer Blöcke:

| Bauteil | Wo und wie |
|---|---|
| `tl-checkbox` | Auswahlspalte (`tl-table__select`): im Kopf mit `aria-label` `js.table.selectAll`, in der Zeile `js.table.selectRow` und `tabindex="-1"`. Kopf „teilweise“ nur als `indeterminate` — **kein** `aria-checked`: ARIA in HTML verbietet es am nativen Kästchen, der Browser meldet `indeterminate` als „gemischt“ (entschieden 07.10.). |
| `tl-toggle` | Auf-/Zuklapper in Baum- und Gruppenzeilen: `tabindex="-1"`, `aria-expanded`, `aria-label` wie jeder Toggle, **ohne** `aria-controls` — er zeigte auf die eigene Zeile. Zeigen und Drücken mit dem veil (`toggle.contract.md`): sichtbar auch auf gezeigter und ausgewählter Zeile. Ein Druck mit der Maus lässt den Fokus, wo er ist (`mousedown` ohne Standardaktion): am Raster, dessen Ring an der Cursorzeile bleibt. |
| `tl-button--icon` | Trichter (`--sm --ghost`, `aria-label` und Tooltip `js.table.filter`, bei aktivem Filter `js.table.filterActive`), Spaltenwahl (`--ghost`, benannt nach der Seite, die es öffnet: `js.table.columns` mit `columnSelect`, sonst `js.table.view`; in angehefteter letzter Kopfzelle `--sm`), Speichern; Icons `tl-icon-sm` |
| `tl-badge` | Stufe einer mehrstufigen Sortierung im Sortierknopf |
| `tl-status` | statt Zeilen in der leeren Tabelle: `role="row"` `aria-rowindex="2"` (im `treegrid` mit `aria-level="1"`) > `div.tl-status` mit `role="gridcell"` — die Zelle ist die Statuszeile —, Text `js.table.empty`; die Zeile klebt am linken Rand des Körpers (`position: sticky`), auch wenn er waagerecht gescrollt ist. Die Tabelle hat keine Ladezeile: Zeilen im Fenster, die noch fehlen, sind `tl-table__placeholder` (`aria-hidden`), das Raster trägt `aria-busy`. |
| `tl-skeleton` | als Textzeile (`tl-skeleton--text`, Part `Skeleton` mit `shape="text"`) in `tl-table__placeholder` für Zeilen im Fenster, die der Server noch nicht geschickt hat; der Platzhalter ist `aria-hidden`, das Raster trägt `aria-busy` |
| `tl-chip` | benannter Filter in der Filterleiste: `span.tl-chip` > `tl-chip__toggle` (`aria-pressed`) und, wenn löschbar, `tl-chip__remove`. Verschwindet die Kapsel mit ihrem fokussierten `tl-chip__remove`, geht der Fokus zum Entfernen-Knopf der Nachbarkapsel (gleicher Platz, sonst der vorige), ohne einen ins Suchfeld, sonst ins Raster (WCAG 2.4.3; derselbe Helfer wie beim Wert-Chip des Select) |
| `tl-field-group` | Suche (`tl-table__search`) am Ende der Filterleiste, im kompakten Bildschirm (`data-tl-display~="compact"`) mit den Knöpfen danach über ihre ganze Zeile, mit Lupe und, solange Text steht, Löschknopf (`js.textInput.clear`), nach dem Löschen bleibt der Fokus im Feld — dieselbe Suche wie in der Spaltenwahl (`reorder-list.contract.md`); der Name beim Speichern ist ein `tl-field` in `tl-table__save` |
| `tl-popover` | Grund einer Ablehnung beim Ziehen, mit `tl-drop-hint` (`drag.contract.md`; vorher `tl-table__hint`), Lage aus `bridge/popover.ts` |

Klassen:

| Klasse | Element |
|---|---|
| `tl-table` | die Wurzel; Ziel, wenn auf der Tabelle als Ganzem abgelegt wird |
| `tl-table__filter-bar` | die Filterleiste über dem Rahmen |
| `tl-table__more` | der Chip „+ n weitere“ in der Filterleiste: ein `tl-chip` (`tl-chip__toggle`, `aria-haspopup="menu"`), der die übrigen benannten Filter als Menü öffnet; die Klasse gibt ihm nur `flex: none`, die Form liefert `tl-chip` |
| `tl-table__preset` | ein benannter Filter: sein `tl-chip` in der Filterleiste und sein Eintrag im Menü „+ n weitere“ (die Zeile `tl-stack` aus `tl-menu__item` und Entfernen-Knopf, ohne Entfernen der `tl-menu__item` selbst); höchstens `--tl-size-filter-preset-max` breit, ein längerer Name endet mit Ellipse (`tl-chip__label`, `tl-menu__label`), der volle Name steht im Tooltip; der Entfernen-Knopf schrumpft nicht und bleibt sichtbar |
| `tl-table__search` | die `tl-field-group` der Suche, am Anfang von `tl-table__search-group`; im kompakten Bildschirm (`data-tl-display~="compact"`) füllt sie, was die Knöpfe danach von der Gruppe lassen |
| `tl-table__search-group` | die Suche mit den Knöpfen danach (Speichern), am rechten Ende; bricht nur als Ganzes um; im kompakten Bildschirm füllt sie ihre Zeile |
| `tl-table__save` | Speichern der Kriterien (Name, Speichern, Abbrechen) |
| `tl-table__frame` | der Rahmen um Raster, Spaltenwahl und Fixiergrenze; hat das Raster den Tastaturfokus und keinen Cursor, trägt sein `::after` den Ring (Regel in `base.css`) |
| `tl-table__grid` | das Raster (`role="grid"` / `"treegrid"`), Fokus |
| `tl-table__header` | der Kopf (`role="rowgroup"`) |
| `tl-table__header-row` | die Kopfzeile |
| `tl-table__header-cell` | jede Kopfzelle |
| `tl-table__sort` | der Sortierknopf, ein `button` |
| `tl-table__label` | die Überschrift, Großbuchstaben in `--tl-text-secondary`; endet mit Ellipse. Das TSX setzt `tl-type-overline` daran (Sperrung `0.04em`) |
| `tl-table__required` | der Pflichtstern hinter dem Titel, solange die Tabelle bearbeitet wird: `--tl-status-error-text`, `aria-hidden`, ohne eigene Typo-Klasse (erbt die Schrift der Kopfzelle); gibt nie nach; in einer Zahlenspalte vor dem Titel |
| `tl-table__mark` | Sortierpfeil, Gruppierungsmarke: `tl-icon-sm`, `aria-hidden`; die Gruppierungsmarke trägt bei einer Gruppierung nach mehreren Spalten hinter dem Symbol die Ebene als `tl-badge` (Part Badge, `aria-hidden`), Symbol und Ebene tragen zusammen ihren Tooltip |
| `tl-table__filter` | der Trichter |
| `tl-table__columns` | die Spaltenwahl (Zahnrad) |
| `tl-table__resize` | Griff der Spaltenbreite |
| `tl-table__resize-lead` | Anfang des Griffs der Spalte davor in einer Kopfzelle, nur auf Finger-Geräten sichtbar, `aria-hidden` |
| `tl-table__freeze` | Griff der Fixiergrenze |
| `tl-table__freeze-preview` | wo die Fixiergrenze beim Loslassen landet |
| `tl-table__viewport` | die Hülle des Körpers, scrollt nicht; hat der Körper den Tastaturfokus, trägt ihr `::after` seinen Ring über den Zeilen (Regel in `base.css`, Alternative der einen Ring-Regel) |
| `tl-table__body` | der rollende Körper (`role="rowgroup"`) |
| `tl-table__canvas` | trägt die volle Höhe aller Zeilen; die Zeilen stehen absolut darin |
| `tl-table__row` | jede Zeile |
| `tl-table__cell` | jede Zelle |
| `tl-table__select` | die Zelle der Auswahlspalte (mit `tl-table__cell` bzw. `tl-table__header-cell`) |
| `tl-table__cell--command` | die Zelle einer Spalte mit einem Befehl je Zeile (`RowCommandColumn`): ohne Innenabstand, der Knopf (ghost, klein) mittig. Die Java-Klasse der Spalte landet an Kopf- und Datenzelle, darum gilt die Regel für `tl-table__cell` und `tl-table__header-cell`. Eine Form, kein Zustand |
| `tl-table__tree` | Toggle, Einzug und Wert in der Baumspalte; ein `div`, kein `span`: er ist eine Flex-Reihe, kein Lesewert — als Lesewert füllt die Zelle nur ein `span` ohne Klasse oder ein `tl-text` (siehe „Zellinhalt“) |
| `tl-table__spacer` | Platzhalter eines Blatts an der Stelle des Toggles |
| `tl-table__value` | der Wert neben dem Toggle; endet mit Ellipse |
| `tl-table__count` | Anzahl der Gruppenzeile, eine Kapsel |
| `tl-table__transfer` | Hülle des Knopfs „Übertragen“ (ghost, klein, nur Symbol) hinter dem Inhalt einer Zelle aus `rows[].transferCells`; gibt nie nach, der Inhalt davor nimmt den übrigen Platz |
| `tl-table__no-value` | Text an Stelle eines fehlenden Werts, z. B. der Wert der Gruppe der Zeilen ohne Wert in der Gruppierungsspalte („(leer)“ oder die Bezeichnung der Spalte, `empty-group-label`): `--tl-text-secondary` in `tl-type-body`, nicht halbfett wie die übrige Gruppenzeile |
| `tl-table__placeholder` | Zeile im Fenster, die der Server noch nicht geschickt hat: `aria-hidden`, trägt ein `tl-skeleton`; keine Ladezeile mit `tl-progress` |
| `tl-table__footer` | die Zeilenzahl unter dem Rahmen, `tl-type-label`; steht nur, solange `rowCount` nicht leer ist |
| `tl-table__row-count` | wie viele Zeilen (von wie vielen) |
| `tl-table__selection-count` | wie viele ausgewählt, nach einem Mittelpunkt |

Klassen und Farbrollen (#29815, #30256): `row-class` und die Klasse je Zelle stehen zusätzlich an
`tl-table__row` bzw. `tl-table__cell`; sie gehören der Anwendung, `TLTableView` deutet keinen Klassennamen. Die
Tönung kommt als eigenes Feld: `rows[].colorRole` setzt `data-tl-role` an die Zeile, `rows[].cellRoles` an
einzelne Zellen. Gezeichnet über `@tl-roles: brand`, `status` und `category` (Fläche `--tl-surface-brand-subtle`, `--tl-status-<s>-subtle`, `--tl-category-<n>-subtle`; Linie `--tl-border-interactive`,
`--tl-status-<s>-border`, `--tl-category-<n>-border`); `neutral` zeichnet nichts. Eine Zelle mit eigener Rolle
trägt ihre, die übrigen die der Zeile. An einer ausgewählten Zeile und ihren Zellen steht keine Rolle: die Auswahl
gewinnt. Zeigen ändert die Tönung nicht, haftende Zellen erben die Tönung ihrer Zeile.
`columns[].headerRole` setzt `data-tl-role` an die Kopfzelle, über dieselben drei `@tl-roles`-Arten gezeichnet:
die Fläche der Rolle, dazu ein Streifen unten (`--tl-border-width-accent`) in der Linie der Rolle, die Überschrift
in `--tl-text-primary`; Zeigen ändert die Tönung nicht (keine kräftigere Fläche je Rolle), das Grau des Zeigens
(`--tl-surface-interactive-strong`) bekommt nur eine Kopfzelle ohne Rolle. `columns[].headerClass` steht nur an der
Kopfzelle, die Datenzellen tragen sie nicht.

## Zellinhalt

| Wurzel in der Zelle | Wie |
|---|---|
| `span` ohne Klasse, `tl-text` | Lesewert ohne eigene Form: füllt die Zelle als Block (volle Breite, `nowrap`), endet mit Ellipse. Spezifität (0,2,0), damit `text.css`, das im Bundle danach steht, das Füllen nicht kippt; ein leerer `tl-text` und `hidden` blenden weiterhin aus. |
| `tl-pill`, `tl-badge`, `tl-chip` | Kapsel: behält ihr `display` und ihre Form, an die Zelle gebunden mit `max-width: 100%`. Die Pill (auch die Wurzel eines Texts als Pill, `text.contract.md`) kürzt ihre Beschriftung `tl-pill__label` mit Ellipse. |
| `a` | so breit wie sein Text, höchstens die Zelle, endet mit Ellipse. |
| `tl-field-value`, `tl-choice-group` | bleibt eine Reihe und bricht nicht um. |
| `tl-select__values` (die gewählten Werte einer Auswahl) | eine Zeile wie `tl-select__values--line` (`select.contract.md`): füllt die Zelle, Texte und Links im Fluss, endet mit Ellipse; eine Pill bleibt ganz oder fällt in die Ellipse. In der Zahlenspalte steht sie am Ende. |
| `tl-value-list` (lesend, `span`) | ein Lesewert wie ein Text: füllt die Zelle als Block, eine Zeile, endet mit Ellipse; die Variante `tl-value-list--block` steht in der Zelle in einer Zeile, Einträge und Trenner im Fluss (`value-list.contract.md`). Spezifität (0,2,0), `hidden` blendet aus. |
| `tl-stack--row` (Wert mit Zusatzknopf, etwa dem Sprachknopf eines mehrsprachigen Texts) | eine Reihe in Spaltenbreite; mit `tl-stack--grow-first` nimmt der Wert den Platz und endet mit Ellipse. |
| `tl-file`, `tl-file-upload` (eine Datei) | höchstens so breit wie die Zelle, der Dateiname endet mit Ellipse vor seiner Endung (`file.contract.md`). Eine Fehlermeldung des Hochladens bleibt in der Zeile, steht anstelle des Dateinamens und endet ebenso mit Ellipse. Der Fokusring der Knöpfe liegt innen. |
| `tl-field`, `tl-field-group` | steht in der Zelle als Feld eine Stufe niedriger als die Zeile (siehe Tokens, „Feld in der Zelle“). Eine Auswahl mehrerer Werte zeigt sie darin als eine Zeile mit Ellipse, die Wert-Chips stehen in ihrem Popup (`compact`, `select.contract.md`). |
| `tl-form-field__reset` | der Zurücksetzknopf eines Felds mit geerbtem Wert (`form.contract.md`), neben dem Feld; in der Zelle so hoch wie die anderen Werkzeuge der Eingabe und wie sie nur beim Zeigen auf die Zelle und bei Fokus in ihr zu sehen, per Tab immer erreichbar; steht er, hat die Eingabe keinen Löschknopf |

Breiten, Versätze haftender Zellen, Einzug und die Lage der Zeilen sind Daten und stehen inline
(`style`), alles andere in `table.css`. Inline wird nichts im Namensraum `--tl` definiert.

## Konformität

Eine Tabelle besteht den Vertrag, wenn das Raster fokussierbar ist und `aria-activedescendant` nur auf
eine gerenderte, sichtbare Cursorzeile setzt, jede Zeile `aria-selected` und `aria-rowindex` trägt, Sortierung,
Auswahl, Lage, Filter und Ziehen allein über `aria-*` und `data-tl-state` ausgedrückt sind, das
Kopf-Kästchen „teilweise“ nur als `indeterminate` meldet und im Klassen-Gate keine Klasse ohne
`tl`-Präfix bleibt.
