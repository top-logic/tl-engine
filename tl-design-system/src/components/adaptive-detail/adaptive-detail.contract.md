# Vertrag: AdaptiveDetail

Responsives Master-Detail. Den Wechsel zwischen Split, Auswahl mit Drawer und Auswahl/Detail entscheidet der Server.
TopLogic garantiert Navigation und Fokus, nicht das Aussehen.

## Zustand

`content`, `parked` (die Auswahl, die kompakt hinter dem Detail erhalten bleibt), `overlay`, `breadcrumb[{depth,label}]`: die Ebenen von der ersten bis zur gezeigten. Der erste Eintrag heißt ohne
Konfiguration „Übersicht“. Die Leiste zeigt einen Pfeil zurück zur vorletzten Ebene; die letzte ist der Name des gezeigten Objekts.
`replacing`: Das Detail tritt an die Stelle der Auswahl (kompakt), statt neben oder über ihr zu stehen. Baum und Tabelle
bewegen mit den Pfeiltasten dann nur den Cursor; Enter, Leertaste oder ein Klick öffnet das Detail
(`ChoiceReplacesSelector`). Im Detail gilt das nicht mehr.
`toolbar`: die Befehle der verdeckten Auswahl zum gezeigten Objekt; fehlt, wenn es keine gibt.
`subject`: eine Zahl, die sich ändert, sobald die Befehle in der Leiste oder im Kopf des Drawers für ein anderes Objekt
gelten; fehlt vor der ersten Änderung. Sie bleibt, wenn sich das Objekt selbst ändert.

## Kopf

Kompakt steht über dem Detail genau ein Kopf, die Leiste (Vertrag `head-bar`): Pfeil zurück ohne Text, Titel, Befehle. Hat das
Detail unmittelbar unter der Leiste einen Kopf (ein Panel), stehen dessen Titel und Befehle in der Leiste, vor den Befehlen
der Auswahl. Gibt das Detail keinen Titel ab (eine Tab-Leiste, eine Karte), steht dort der Name des Objekts. Eine verschachtelte
Ebene hat keine eigene Leiste und gibt die des äußersten Elements weiter. Bekommt das Element selbst einen Kopf angeboten (im
Chat-Dock), steht seine Leiste in diesem, und die Auswahl setzt ihren Kopf dort ein. Die geparkte Auswahl bekommt keinen.

## Fokus

Öffnet sich kompakt das Detail anstelle der Auswahl, geht der Fokus an den Pfeil zurück, gleich wodurch es sich geöffnet
hat; bei verschachtelten Elementen ist das der Pfeil in der Leiste des äußersten. Nur ein Eingabefeld des Details, das ihn
schon trägt, behält ihn. Nie steht der Fokus nach dem Öffnen auf einem Befehl.

Gelten die Befehle danach für ein anderes Objekt (`subject`: der Baum wählt nach dem Löschen den Elternknoten), verlässt der
Fokus den Befehl, damit das nächste Enter ihn nicht dort ausführt: Er geht an den Pfeil zurück, im Drawer an den
Schließen-Knopf. Das gilt auch, wenn erst ein Dialog des Befehls den Fokus genommen hat, und wenn der letzte Befehl
verschwindet. Bleibt das Objekt dasselbe, gilt die Regel der Toolbar (`toolbar.contract.md`).

Überschreitet die Breite die Schwelle, wechselt der Server die Darstellung und nimmt Auswahl und Detail mit. Der Client
baut sie an der anderen Stelle neu auf, und das Element mit dem Fokus verschwindet.
Lag der Fokus in `tl-adaptive-detail`, bleibt er darin: am Schließen-Knopf eines offenen Drawers, sonst in der Auswahl, wo sie
zu sehen ist, sonst am Pfeil zurück, nie auf einem Befehl oder in einem Eingabefeld. Lag er außerhalb, bleibt er dort.

Mit dem Weg zurück verschwindet, was den Fokus trug: der Pfeil, oder der Knopf des Befehls, der das Objekt gelöscht hat.
Der Fokus geht dann an das Element der Auswahl, das ihn zuletzt hatte (nicht in ein Eingabefeld, das die Tastatur des
Telefons öffnete), sonst an die Stelle, die ihre Darstellung als Einstieg der Tastatur nennt (`data-tl-keyboard-entry`,
unter Attribute), sonst an das erste, was ihn nimmt und weder Befehl noch Eingabefeld ist, und nur ohne all das an die Region der Auswahl. Ebenso, wenn sich der Detail-Drawer über der Auswahl
schließt und das, wovon er aufging, fehlt oder die Seite schon mit offenem Drawer gezeigt wurde. Einen Fokus, den der Benutzer inzwischen woanders hat, lässt die
Anzeige dort. Bleibt der Pfeil stehen, weil darüber noch eine Ebene liegt, gilt dasselbe für den Weg zurück in die
verschachtelte Auswahl. Über einem offenen Dialog wartet sie, bis er geschlossen ist.

## Aktionen

| Befehl | Wann |
|---|---|
| `navigate` | Pfeil zurück; Argument `depth` der vorigen Ebene |

## Tokens

| Teil | Token |
|---|---|
| Leiste | die Tokens von `tl-head-bar` |
| Befehle | mindestens `--tl-size-control` für das Überlaufmenü; sonst die Tokens von `tl-toolbar` |
| Pfeil zurück | `--tl-size-touch-target` breit und hoch; Chevron `--tl-size-icon-sm`, `--tl-space-2xs` hinter dem Rand der Leiste; sonst die Tokens von `tl-button--ghost` |

Die Leiste gibt es nur in der kompakten Anzeige.

Den Fokusring liefert `base.css` über `:focus-visible`; am Pfeil zurück liegt er innen (`outline-offset`
−`--tl-focus-offset`), weil der Pfeil bis an den oberen Rand des Behälters reicht und der Behälter schneidet. Trägt die
Region der Auswahl den Fokus, liegt ihr Ring innen am `::after` von `tl-adaptive-detail__content`, über ihrem Inhalt (`--tl-layer-sticky`).

## Attribute

| Attribut | Wann |
|---|---|
| `tl-adaptive-detail` | Wurzel, Behälter und Anker des Drawers |
| `tl-adaptive-detail__bar` | an der Leiste, einem `tl-head-bar`; nur da, wenn etwas gewählt ist. Höhe, Rand und Linie teilt sie mit der Breadcrumb allein in einem `tl-inset` (eine Regel in `breadcrumb.css`), der Inhalt folgt ohne Abstand |
| `tl-adaptive-detail__back` | der Pfeil zurück, ein `<button type="button">` mit `tl-button tl-button--ghost tl-button--icon` ohne sichtbaren Text; `aria-label` und Tooltip aus `js.adaptiveDetail.back` mit dem Namen der vorigen Ebene; in einer Schrift von rechts nach links zeigt er nach rechts |
| `tl-adaptive-detail__commands` | Hülle um die `tl-toolbar` mit den Befehlen der Auswahl am Ende der Leiste; nur da, wenn es Befehle gibt, und ohne Platz, wenn alle für das Objekt verborgen sind. Zuerst kürzt der Titel, dann zeigt die Toolbar Icons statt Beschriftungen, dann ihr Überlaufmenü |
| `tl-adaptive-detail__content` | Inhalt, eine begrenzte Region (`tl-region`); beendet die Füllkette nicht: ein füllender Inhalt meldet sein Füllen an den Behälter von `<adaptive-detail>` |
| `tl-adaptive-detail__pane tl-region` | je Kind (Auswahl, Detail) eine eigene begrenzte Region in der einen Zelle des Inhalts, die ihr Kind auf die Höhe des Inhalts hält; je Kind eine eigene Scrollposition |
| `data-tl-keyboard-entry` | in der Auswahl, von ihrer Darstellung gesetzt (`keyboardEntryProps`): hier geht die Tastatur weiter. Tabelle, Baumtabelle und Baum setzen es an ihr Raster, Objektliste, Datengitter, Dashboard und Kalender an ihren Behälter mit einem Tab-Halt je Eintrag oder Liste, die Datenliste an den gewählten oder zuletzt gewählten Eintrag, sonst den ersten. Nimmt das Element den Fokus nicht selbst, bekommt ihn sein erster Tab-Halt |
| `data-tl-state~="covered"` | an der Region der Auswahl, die kompakt hinter dem Detail stehen bleibt: unsichtbar (`visibility: hidden`, damit weder sicht- noch fokussierbar) und auf die Box des Inhalts gelegt, wie ein verdeckter Rahmen des Kachelstapels; sie bestimmt weder die Höhe des Inhalts noch, ob `<adaptive-detail>` füllt; zurück aus dem Detail zeigt sie sich unverändert, samt Scrollposition |
| `tl-drawer--container` | der Detail-Drawer, im Behälter verankert. Sein Kopf trägt neben dem Titel die Befehle der Auswahl, über der er liegt, zu dem Objekt, das der Titel nennt (`drawer.contract.md`) |
