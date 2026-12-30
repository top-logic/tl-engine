# Vertrag: TileStack

Rahmen übereinander, der aktive oben. Verdeckte Rahmen behalten Steuerbaum und Box. TopLogic garantiert Sichtbarkeit
und Fokus, nicht das Aussehen.

## Zustand

`frames[]` und `activeIndex`.
`replaced[]`: je Rahmen, ob eine Auswahl darin den nächsten Rahmen über ihn legt. Baum und Tabelle bewegen mit den
Pfeiltasten dann nur den Cursor; Enter, Leertaste oder ein Klick wählt (`ChoiceReplacesSelector`).

## Fokus

Öffnet sich ein Rahmen, geht der Fokus an den Link zurück der nächstgelegenen Breadcrumb (`data-tl-way-back="link"`),
ohne eine solche in den Rahmen; ein Eingabefeld des Rahmens, das ihn schon trägt, behält ihn. Auf dem Weg zurück geht er
dorthin, wo er in dem wieder aufgedeckten Rahmen war, sonst an den Einstieg der Tastatur in dessen Darstellung (`data-tl-keyboard-entry`,
`adaptive-detail.contract.md`). Einen Fokus, den der Benutzer
inzwischen woanders hat, lässt der Stapel dort.

## Attribute

| Attribut | Wann |
|---|---|
| `tl-tile-stack` | Wurzel; zurück: `data-tl-state~="backward"` (vorwärts ohne Marke) |
| `tl-tile-stack__frame` | je Rahmen; verdeckt: `data-tl-state~="covered"` (unsichtbar, nicht fokussierbar, nicht höher als der Stapel); ankommend `data-tl-state~="entering"`, gehend `data-tl-state~="exiting"` |

Die Marken setzt `useKeyedTransition`. Die Kopie des gehenden Rahmens ist ein inertes Bild (`useKeyedTransition`):
`aria-hidden`, `inert`, ohne ids. Der Wechsel gleitet mit den Keyframes von `slide`.

Ein verdeckter und ein gehender Rahmen schneiden ab, was ihr Inhalt über die Box des Stapels hinaus zeigt: sie
verlängern die Box, die den Stapel scrollt, nicht, und der aktive Rahmen lässt sich nicht aus dem Bild schieben. Den
Scrollstand dieser Box hält `TLTileStack` je Rahmen: ein neuer Rahmen beginnt oben, ein wieder aufgedeckter zeigt,
was er beim Verdecken zeigte.

## Tokens

`--tl-duration-slow`, `--tl-easing-entrance`, `--tl-easing-exit`.
