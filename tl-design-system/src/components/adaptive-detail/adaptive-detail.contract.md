# Vertrag: AdaptiveDetail

Responsives Master-Detail. Den Wechsel zwischen Split, Auswahl mit Drawer und Auswahl/Detail entscheidet der Server.
TopLogic garantiert Navigation und Fokus, nicht das Aussehen.

## Zustand

`content`, `parked` (die Auswahl, die kompakt hinter dem Detail erhalten bleibt), `overlay`, `breadcrumb[{depth,label}]`. Der erste Eintrag heißt ohne Konfiguration „Übersicht“.

## Aktionen

| Befehl | Wann |
|---|---|
| `navigate` | Stufe der Breadcrumb; Argument `depth` |

## Tokens

| Teil | Token |
|---|---|
| Leiste | Mindesthöhe `--tl-size-bar`, seitlicher Abstand `--tl-space-md`, Linie unten `--tl-border-width-sm` in `--tl-border-separator` |

## Attribute

| Attribut | Wann |
|---|---|
| `tl-adaptive-detail` | Wurzel, Behälter und Anker des Drawers |
| `tl-adaptive-detail__bar` | Leiste um `tl-breadcrumb`; die letzte Krume trägt `aria-current="page"`, `aria-label` aus `js.breadcrumb.label` |
| `tl-adaptive-detail__content` | Inhalt, eine begrenzte Region (`tl-region`); beendet die Füllkette nicht: ein füllender Inhalt meldet sein Füllen an den Behälter von `<adaptive-detail>` |
| `tl-adaptive-detail__pane tl-region` | je Kind (Auswahl, Detail) eine eigene begrenzte Region in der einen Zelle des Inhalts, die ihr Kind auf die Höhe des Inhalts hält; je Kind eine eigene Scrollposition |
| `data-tl-state~="covered"` | an der Region der Auswahl, die kompakt hinter dem Detail stehen bleibt: unsichtbar (`visibility: hidden`, damit weder sicht- noch fokussierbar) und auf die Box des Inhalts gelegt, wie ein verdeckter Rahmen des Kachelstapels; sie bestimmt weder die Höhe des Inhalts noch, ob `<adaptive-detail>` füllt; zurück aus dem Detail zeigt sie sich unverändert, samt Scrollposition |
| `tl-drawer--container` | der Detail-Drawer, im Behälter verankert |
