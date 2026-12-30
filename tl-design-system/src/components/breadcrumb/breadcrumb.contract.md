# Vertrag: Breadcrumb

Der Pfad zur aktuellen Seite, jede Stufe ein Sprung zurück. TopLogic garantiert Zugänglichkeit, nicht
das Aussehen; wer ins Bild passen will, liest die Tokens.

## Zustand

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `entries` | Liste | Die Stufen von der Wurzel bis zur Seite davor; je Stufe `id`, `label`. |
| `current` | string | Beschriftung der aktuellen Seite; sie ist kein Sprung. |

Leser: `TLBreadcrumb`.

## Aktionen

| Aktion | Wirkung |
|---|---|
| `navigate` | springt zur Stufe `entryId` |

## Tastatur

Die Stufen sind native Knöpfe; es gibt keine eigene Belegung. Jede Stufe liegt in der Tab-Reihenfolge,
die aktuelle Seite ist kein Ziel.

| Taste | Wirkung |
|---|---|
| `Tab`, `Shift+Tab` | nächste, vorherige Stufe |
| `Enter`, Leertaste | `navigate` der fokussierten Stufe |

## Tokens

| Teil | Token |
|---|---|
| Abstand zwischen Stufe, Trenner und Stufe | `--tl-space-2xs` |
| Trenner | `--tl-icon-secondary` |
| Aktuelle Seite | `--tl-text-primary` |
| Zeile mit dem Sprung zurück (kompakt) | zur Seite `--tl-space-md`, Linie `--tl-border-width-sm` in `--tl-border-separator`, Ring innen (`--tl-focus-offset`); den Abstand eines Stacks (`--tl-space-sm`, `--tl-space-md`, `--tl-space-lg`) nimmt sie zurück |
| Trefffläche einer Stufe | auf reinen Finger-Geräten (`hover: none` und `pointer: coarse`) unsichtbar mindestens `--tl-size-touch-target` (44 px) je Achse um die Mitte der Stufe (Marker `@tl-touch-target`, WCAG 2.5.5); Maße und Layout bleiben, mit Maus und Trackpad gilt sie nicht |

Der Pfad bricht nicht um und wird nie breiter als sein Behälter. Reicht die Breite nicht, schrumpfen
Stufen und aktuelle Seite, jede auf einer Zeile mit Ellipse (`tl-button__label` an der Stufe,
`tl-breadcrumb__current` an der aktuellen Seite), eine lange am meisten; die Trenner behalten ihre
Größe. Die aktuelle Seite trägt ihre Beschriftung als einziges Element, so zeigt der Tooltip
abgeschnittenen Texts sie ungekürzt.

Kompakt (`data-tl-display~="compact"`, ein Telefon) zeigt der Pfad nur den Weg zurück: die Stufe vor der aktuellen
Seite, mit dem Pfeil `tl-breadcrumb__back` in ihrem Knopf vor dem Label. Die übrigen Stufen, die Trenner und die
aktuelle Seite entfallen; die Seite nennt sich selbst. Der Knopf ist dann selbst mindestens `--tl-size-touch-target`
breit und hoch, seine Trefffläche ist seine Box; ein langes Label kürzt mit Ellipse wie sonst.

Die Stufen sind `tl-button--link` und tragen dessen Tokens; Text liefert `tl-type-body` an Stufe und
aktueller Seite. Das Breadcrumb hat keine eigene Schrift und keine eigene Fokusregel; den Ring liefert
`base.css` über `:focus-visible`.

## Attribute

| Attribut | Wann |
|---|---|
| `tl-breadcrumb` | am `<nav>`, mit `aria-label` aus dem Schlüssel `js.breadcrumb.label` |
| `data-tl-way-back` | am Wurzelelement, in jeder Anzeigeklasse, auch von einer eigenen Darstellung der Breadcrumb: `link`, wenn es vor der aktuellen Seite eine Stufe gibt, sonst `none` |
| `tl-breadcrumb__list` | an der `<ol>` |
| `tl-breadcrumb__entry` | an jedem `<li>`: Stufe samt ihrem Trenner |
| `tl-button tl-button--link tl-type-body` | an der Stufe, ein `<button type="button">` |
| `tl-breadcrumb__separator` | am Trenner, zusammen mit `tl-icon-sm`; `aria-hidden="true"` |
| `tl-breadcrumb__back` | am Pfeil zurück im Knopf der Stufe vor der aktuellen Seite, vor dem Label, zusammen mit `tl-button__icon tl-icon-sm`; `aria-hidden="true"`; nur kompakt sichtbar |
| `tl-inset` um die Breadcrumb allein (erkannt an `data-tl-way-back`) | kompakt mit `none` nicht da, mit `link` eine Zeile mit dem Sprung zurück wie die Leiste von `<adaptive-detail>` (dieselbe Regel): zur Seite `--tl-space-md`, oben und unten nichts, der Link `--tl-size-touch-target` hoch mit innen liegendem Ring, eine Linie darunter; den Abstand eines umgebenden Stacks nimmt sie zurück, der Inhalt folgt ohne Abstand |
| `tl-breadcrumb__current tl-type-body` | an der aktuellen Seite, ein `<span>` mit `aria-current="page"` |

## Konformität

Ein Breadcrumb besteht den Vertrag, wenn es als `nav` mit `aria-label` über einer `ol` steht, jede
Stufe ein `<button>` ist, die aktuelle Seite `aria-current="page"` trägt und kein Sprung ist, jeder
Trenner `aria-hidden="true"` hat und im Klassen-Gate keine Klasse ohne `tl-`-Präfix hinterlässt.
