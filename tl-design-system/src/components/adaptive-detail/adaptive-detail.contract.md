# Vertrag: AdaptiveDetail

Responsives Master-Detail. Den Wechsel zwischen Split, Auswahl mit Drawer und Auswahl/Detail entscheidet der Server.
TopLogic garantiert Navigation und Fokus, nicht das Aussehen.

## Zustand

`content`, `overlay`, `breadcrumb[{depth,label}]`: die Ebenen von der ersten bis zur gezeigten. Der erste Eintrag heißt ohne
Konfiguration „Übersicht“. Die Leiste zeigt nur die vorletzte Ebene als Link zurück; die gezeigte Ebene nennt sich selbst.

## Aktionen

| Befehl | Wann |
|---|---|
| `navigate` | Link zurück; Argument `depth` der vorigen Ebene |

## Tokens

| Teil | Token |
|---|---|
| Leiste | Mindesthöhe `--tl-size-bar`, seitlicher Abstand `--tl-space-md`, Linie unten `--tl-border-width-sm` in `--tl-border-separator` |
| Link zurück | Mindesthöhe `--tl-size-8` (Ziel für den Finger), seitlicher Abstand `--tl-space-2xs`, sonst die Tokens von `tl-button--link` |

Die Leiste gibt es nur in der kompakten Anzeige. Dort ist sie so hoch wie der Link: `--tl-size-8` und die Linie unten.

Den Fokusring liefert `base.css` über `:focus-visible`; am Link zurück liegt er innen (`outline-offset`
−`--tl-focus-offset`), weil der Link bis an den oberen Rand des Behälters reicht und der Behälter schneidet.

## Attribute

| Attribut | Wann |
|---|---|
| `tl-adaptive-detail` | Wurzel, Behälter und Anker des Drawers |
| `tl-adaptive-detail__bar` | Leiste um den Link zurück; nur da, wenn etwas gewählt ist |
| `tl-adaptive-detail__back` | der Link zurück, ein `<button type="button">` mit `tl-button tl-button--link tl-type-body`: Chevron (`aria-hidden`) und Name der vorigen Ebene in `tl-button__label`, auf eine Zeile gekürzt; `aria-label` aus `js.adaptiveDetail.back` mit dem Namen |
| `tl-adaptive-detail__content` | Inhalt, eine begrenzte Region (`tl-region`); beendet die Füllkette nicht: ein füllender Inhalt meldet sein Füllen an den Behälter von `<adaptive-detail>` |
| `tl-drawer--container` | der Detail-Drawer, im Behälter verankert |
