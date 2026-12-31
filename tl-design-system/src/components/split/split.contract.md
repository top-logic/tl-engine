# Vertrag: Split

Flächen nebeneinander (`horizontal`) oder untereinander (`vertical`), dazwischen ein Griff. TopLogic garantiert
Bedienung mit Maus und Tastatur, nicht das Aussehen.

## Zustand

Das Control ist `TLSplitPanel` (`ReactSplitPanelControl`): `orientation`, `resizable`, `children[]` mit `size`,
`unit`, `minSize`, `scrolling`, `collapsed`.

## Aktionen

| Befehl | Wann |
|---|---|
| `updateSizes` | nach dem Ziehen und nach dem Loslassen einer Taste; Argument `sizes` (Pixel je Fläche) |
| `resetSizes` | Doppelklick auf den Griff: die konfigurierte Aufteilung gilt wieder, die persönliche wird vergessen |

Tasten am Griff: Pfeile quer zum Griff um `--tl-space-md` (rechts-nach-links gespiegelt), `Home` an die kleinste,
`End` an die größte Größe der Fläche davor.

## Attribute

| Attribut | Wann |
|---|---|
| `tl-split` `tl-split--horizontal` \| `tl-split--vertical` | Wurzel; alle eingeklappt: `data-tl-state~="all-collapsed"` (Flächen untereinander, jede Richtung); waagrecht und schmaler als die Mindestbreiten der offenen Flächen samt Griffen: `data-tl-state~="stacked"` (Flächen untereinander, ohne Griffe; der Split scrollt senkrecht; eine Fläche mit füllendem Inhalt, `tl-fill`, ist so hoch wie der sichtbare Bereich des Splits, jede andere so hoch wie ihr Inhalt); in einer Fläche eines solchen Splits, gleich welcher Richtung und wie tief: `data-tl-state~="stacked flowing"` (Flächen untereinander, ohne Griffe; der Split füllt nicht, ist so hoch wie seine Flächen und scrollt nicht selbst; eine Fläche mit füllendem Inhalt ist so hoch wie der sichtbare Bereich des scrollenden Splits, als `flex` inline) |
| `tl-split__pane` | je Fläche, mit `id`; eingeklappt im waagrechten Split `data-tl-state~="collapsed"`: eine schmale Leiste, in der jedes Panel nur seinen um 90° gedrehten Titel und seinen Knopf zum Wiederherstellen zeigt, auch die Panels eines darin eingeklappten Splits; sein Kopf füllt die Leiste, auch hinter Stack, Inset, Formular und Anker (`tl-anchor`); sonst eingeklappt `data-tl-state~="collapsed-row"`: eine Zeile so hoch wie der Kopf des Panels; ein Inset um das Panel hält in beiden keinen Abstand |
| `tl-split__handle` | zwischen zwei offenen Flächen: `role="separator"`, `tabindex="0"`, `aria-orientation` (`vertical` zwischen Flächen nebeneinander), `aria-controls` auf die Fläche davor, `aria-valuenow` (Anteil der Fläche davor in Prozent), `aria-valuemin`, `aria-valuemax`, `aria-label` aus i18n |

## Tokens

| Teil | Token |
|---|---|
| Trefferzone | `--tl-space-xs` |
| Linie | `--tl-border-width-sm` `--tl-border-separator`; aktiv `--tl-border-width-md` `--tl-border-interactive` |
| Ring am Griff | innen, um `--tl-focus-offset` eingerückt |
| Griff zwischen untereinander stehenden Bereichen | auf reinen Finger-Geräten (`hover: none` und `pointer: coarse`) `--tl-size-touch-target` hoch |

## Konformität

Ein Split besteht den Vertrag, wenn jeder Griff mit der Tastatur bedienbar ist und seinen Wert meldet.
