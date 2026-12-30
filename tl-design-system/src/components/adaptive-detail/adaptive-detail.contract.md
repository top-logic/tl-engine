# Vertrag: AdaptiveDetail

Responsives Master-Detail. Den Wechsel zwischen Split, Auswahl mit Drawer und Auswahl/Detail entscheidet der Server.
TopLogic garantiert Navigation und Fokus, nicht das Aussehen.

## Zustand

`content`, `parked` (die Auswahl, die kompakt hinter dem Detail erhalten bleibt), `overlay`, `breadcrumb[{depth,label}]`: die Ebenen von der ersten bis zur gezeigten. Der erste Eintrag heißt ohne
Konfiguration „Übersicht“. Die Leiste zeigt nur die vorletzte Ebene als Link zurück; die gezeigte Ebene nennt sich selbst.
`replacing`: Das Detail tritt an die Stelle der Auswahl (kompakt), statt neben oder über ihr zu stehen. Baum und Tabelle
bewegen mit den Pfeiltasten dann nur den Cursor; Enter, Leertaste oder ein Klick öffnet das Detail
(`ChoiceReplacesSelector`). Im Detail gilt das nicht mehr.
`toolbar`: die Befehle der verdeckten Auswahl zum gezeigten Objekt; fehlt, wenn es keine gibt.
`subject`: eine Zahl, die sich ändert, sobald die Befehle in der Leiste oder im Kopf des Drawers für ein anderes Objekt
gelten; fehlt vor der ersten Änderung. Sie bleibt, wenn sich das Objekt selbst ändert.

## Fokus

Öffnet sich kompakt das Detail anstelle der Auswahl, geht der Fokus an den Link zurück, gleich wodurch es sich geöffnet
hat; bei verschachtelten Elementen ist das der Link in der Leiste des äußersten. Nur ein Eingabefeld des Details, das ihn
schon trägt, behält ihn. Nie steht der Fokus nach dem Öffnen auf einem Befehl.

Gelten die Befehle danach für ein anderes Objekt (`subject`: der Baum wählt nach dem Löschen den Elternknoten), verlässt der
Fokus den Befehl, damit das nächste Enter ihn nicht dort ausführt: Er geht an den Link zurück, im Drawer an den
Schließen-Knopf. Das gilt auch, wenn erst ein Dialog des Befehls den Fokus genommen hat, und wenn der letzte Befehl
verschwindet. Bleibt das Objekt dasselbe, gilt die Regel der Toolbar (`toolbar.contract.md`).

Überschreitet die Breite die Schwelle, wechselt der Server die Darstellung und nimmt Auswahl und Detail mit. Der Client
baut sie an der anderen Stelle neu auf, und das Element mit dem Fokus verschwindet.
Lag der Fokus in `tl-adaptive-detail`, bleibt er darin: am Schließen-Knopf eines offenen Drawers, sonst in der Auswahl, wo sie
zu sehen ist, sonst am Link zurück, nie auf einem Befehl oder in einem Eingabefeld. Lag er außerhalb, bleibt er dort.

Mit dem Weg zurück verschwindet, was den Fokus trug: der Link, oder der Knopf des Befehls, der das Objekt gelöscht hat.
Der Fokus geht dann an das Element der Auswahl, das ihn zuletzt hatte (nicht in ein Eingabefeld, das die Tastatur des
Telefons öffnete), sonst an die Stelle, die ihre Darstellung als Einstieg der Tastatur nennt (`data-tl-keyboard-entry`,
unter Attribute), sonst an das erste, was ihn nimmt und weder Befehl noch Eingabefeld ist, und nur ohne all das an die Region der Auswahl. Ebenso, wenn sich der Detail-Drawer über der Auswahl
schließt und das, wovon er aufging, fehlt oder die Seite schon mit offenem Drawer gezeigt wurde. Einen Fokus, den der Benutzer inzwischen woanders hat, lässt die
Anzeige dort. Bleibt der Link stehen, weil darüber noch eine Ebene liegt, gilt dasselbe für den Weg zurück in die
verschachtelte Auswahl. Über einem offenen Dialog wartet sie, bis er geschlossen ist.

## Aktionen

| Befehl | Wann |
|---|---|
| `navigate` | Link zurück; Argument `depth` der vorigen Ebene |

## Tokens

| Teil | Token |
|---|---|
| Leiste | Mindesthöhe `--tl-size-bar`, seitlicher Abstand `--tl-space-md`, Linie unten `--tl-border-width-sm` in `--tl-border-separator` |
| Befehle | Abstand zum Link `--tl-space-xs`; mindestens so breit wie ihre Icons (`--tl-size-toolbar-compact`, `toolbar.contract.md`), dafür aber höchstens die halbe Leiste, und immer `--tl-size-control` für das Überlaufmenü; sonst die Tokens von `tl-toolbar` |
| Link zurück | Mindesthöhe `--tl-size-8` (Ziel für den Finger), seitlicher Abstand `--tl-space-2xs`, sonst die Tokens von `tl-button--link` |

Die Leiste gibt es nur in der kompakten Anzeige. Dort ist sie so hoch wie der Link: `--tl-size-8` und die Linie unten.

Den Fokusring liefert `base.css` über `:focus-visible`; am Link zurück liegt er innen (`outline-offset`
−`--tl-focus-offset`), weil der Link bis an den oberen Rand des Behälters reicht und der Behälter schneidet. Trägt die
Region der Auswahl den Fokus, liegt ihr Ring innen am `::after` von `tl-adaptive-detail__content`, über ihrem Inhalt (`--tl-layer-sticky`).

## Attribute

| Attribut | Wann |
|---|---|
| `tl-adaptive-detail` | Wurzel, Behälter und Anker des Drawers |
| `tl-adaptive-detail__bar` | Leiste um den Link zurück; nur da, wenn etwas gewählt ist. Sie ist eine Zeile mit dem Sprung zurück wie die Breadcrumb allein in einem `tl-inset` (eine Regel in `breadcrumb.css`): zur Seite `--tl-space-md` wie der Titel eines Panels, oben und unten nichts, der Link `--tl-size-touch-target` hoch mit innen liegendem Ring, eine Linie `--tl-border-separator` darunter, der Inhalt ohne Abstand |
| `tl-adaptive-detail__back` | der Link zurück, ein `<button type="button">` mit `tl-button tl-button--link tl-type-body`: Chevron (`aria-hidden`) und Name der vorigen Ebene in `tl-button__label`, auf eine Zeile gekürzt; `aria-label` aus `js.adaptiveDetail.back` mit dem Namen |
| `tl-adaptive-detail__commands` | Hülle um die `tl-toolbar` am Ende der Leiste; nur da, wenn es Befehle gibt, und ohne Platz, wenn alle für das Objekt verborgen sind. Zuerst zeigt die Toolbar Icons statt Beschriftungen, dann kürzt der Name im Link; brauchen die Icons mehr als die halbe Leiste, gehen Befehle in ihr Überlaufmenü. Die Knöpfe sind auf reinen Finger-Geräten `--tl-size-touch-target` hoch zu treffen wie in jeder Toolbar |
| `tl-adaptive-detail__content` | Inhalt, eine begrenzte Region (`tl-region`); beendet die Füllkette nicht: ein füllender Inhalt meldet sein Füllen an den Behälter von `<adaptive-detail>` |
| `tl-adaptive-detail__pane tl-region` | je Kind (Auswahl, Detail) eine eigene begrenzte Region in der einen Zelle des Inhalts, die ihr Kind auf die Höhe des Inhalts hält; je Kind eine eigene Scrollposition |
| `data-tl-keyboard-entry` | in der Auswahl, von ihrer Darstellung gesetzt (`keyboardEntryProps`): hier geht die Tastatur weiter. Tabelle, Baumtabelle und Baum setzen es an ihr Raster, Objektliste, Datengitter, Dashboard und Kalender an ihren Behälter mit einem Tab-Halt je Eintrag oder Liste, die Datenliste an den gewählten oder zuletzt gewählten Eintrag, sonst den ersten. Nimmt das Element den Fokus nicht selbst, bekommt ihn sein erster Tab-Halt |
| `data-tl-state~="covered"` | an der Region der Auswahl, die kompakt hinter dem Detail stehen bleibt: unsichtbar (`visibility: hidden`, damit weder sicht- noch fokussierbar) und auf die Box des Inhalts gelegt, wie ein verdeckter Rahmen des Kachelstapels; sie bestimmt weder die Höhe des Inhalts noch, ob `<adaptive-detail>` füllt; zurück aus dem Detail zeigt sie sich unverändert, samt Scrollposition |
| `tl-drawer--container` | der Detail-Drawer, im Behälter verankert. Sein Kopf trägt neben dem Titel die Befehle der Auswahl, über der er liegt, zu dem Objekt, das der Titel nennt (`drawer.contract.md`) |
