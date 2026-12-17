# Vertrag: Karte

Eine Fläche, die in der Oberfläche liegt: Panel als Karte, Accordion, Kachel. TopLogic garantiert die Fläche nach Lage,
nicht das Aussehen.

## Zustand

Die Karte ist eine Darstellung des Panels, kein eigenes Control: `TLPanel` mit `appearance` `card` oder
`elevated-card` (`panel.contract.md`) zeichnet seine Wurzel mit dem Part `Card` (`CardPartProps`). `level` ist die Lage
(unten); `elevated` zeichnet wie ohne — eine Karte schwebt nicht. Eine Komponentenbibliothek ersetzt den Part; Kopf und
Körper bleiben die des Panels.

## Fläche nach Lage (Weg B)

Die Stufe folgt der Verschachtelung, nicht einer Variante. Das TSX liest sie aus `useSurface()`:

| Lage | Klasse | Fläche |
|---|---|---|
| auf der Seite | `tl-card` | `--tl-surface-layer` |
| in einer Fläche (Panel als Karte, Accordion) | `tl-card` `tl-card--nested` | `--tl-surface-layer-nested` |
| in einem schlichten Panel | wie dort, wo das Panel liegt | (das Panel malt keine Fläche) |
| im Dialog oder Drawer | `tl-card` `tl-card--overlay` | `--tl-surface-overlay` |

Hell sind `layer` und `nested` weiß; dort trennt die Linie (`--tl-border-width-sm` `--tl-border-separator`).

Leser auch `TLDashboard` (`dashboard.contract.md`): die Kachel ist `tl-card` mit Fläche nach Lage wie oben; sie rollt
(`overflow: auto`) statt zu beschneiden, ihre Höhe gibt das Raster.

## Tokens

| Teil | Token |
|---|---|
| Schrift | `--tl-text-primary` |

Fläche und Linie stehen oben unter „Fläche nach Lage“.

## Attribute

| Attribut | Wann |
|---|---|
| `tl-card` | die Wurzel; beschneidet am Radius (`--tl-radius-md`) |
| `tl-panel` | mit `tl-card` an der Wurzel eines Panels als Karte; darin Kopf (`tl-titlebar`) und Körper (`tl-panel__body`) des Panels |
| `tl-inset` | im Körper, wenn der Inhalt eingerückt ist: wie in jedem Panel (`layout.contract.md`), sonst ist er bündig |

## Konformität

Eine Karte besteht den Vertrag, wenn sie keinen Schatten trägt und ihre Fläche aus der Tabelle oben nimmt.
