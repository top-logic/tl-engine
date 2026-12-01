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
| `tl-adaptive-detail__content` | Inhalt: eine Zelle unter der Leiste, in der die Regionen der Kinder übereinander liegen |
| `tl-adaptive-detail__pane tl-region` | je Kind (Auswahl, Detail) eine begrenzte Region, die ihr Kind auf die Höhe unter der Leiste hält; je Kind eine eigene Scrollposition |
| `data-tl-state~="covered"` | an der Region der Auswahl, die kompakt hinter dem Detail stehen bleibt: unsichtbar (`visibility: hidden`, damit weder sicht- noch fokussierbar) mit ihrem Layout, wie ein verdeckter Rahmen des Kachelstapels; zurück aus dem Detail zeigt sie sich unverändert, samt Scrollposition |
| `tl-drawer--container` | der Detail-Drawer, im Behälter verankert |
