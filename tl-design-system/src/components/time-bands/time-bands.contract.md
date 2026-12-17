# Vertrag: Zeitbänder

Eine Uhrzeit, ohne Tippen gewählt: je ein senkrecht rollendes Band für Stunde, Minute und, wo verlangt, Sekunde, der Part
`TimeBands`, gezeigt im Popover eines Zeitfelds. Der gewählte Eintrag steht in der Mitte, seine Nachbarn darüber und darunter.

## Aufbau

| Klasse | Element |
|---|---|
| `tl-time-bands` | die Wurzel, eine Zeile; `role="group"` mit Namen. `::before` ist der Streifen hinter der Mitte aller Bänder |
| `tl-time-bands__band` | ein Band, fünf Einträge hoch, der Rollbalken verborgen: Stunde, Minute, Sekunde, bei der 12-Stunden-Uhr die Tageshälfte |
| `tl-time-bands__entry` | ein Eintrag, `tl-type-body`, in der Mitte einer gewählten Uhrzeit `tl-type-body-strong` |
| `tl-time-bands__separator` | der Doppelpunkt, `aria-hidden`, `tl-type-body` |

## Zustände

| Attribut | Bedeutung |
|---|---|
| `data-tl-state~="empty"` an der Wurzel | keine Uhrzeit gewählt: die Bänder stehen an der Anfangszeit, der Streifen ist nur ein Rahmen |
| `data-tl-state~="touched"` am Band | ein Finger bewegt es: der Browser rastet ein (`scroll-snap-type`) |
| `data-tl-state~="current"` am Eintrag | der Eintrag in der Mitte |
| `data-tl-state~="cursor"` am Eintrag | ebenso der Eintrag in der Mitte: an ihm zeichnet `base.css` den Fokusring des Bandes |
| `aria-selected="true"` am Eintrag | der gewählte Eintrag |

## Bedienung und Rollen

| Element | Verhalten |
|---|---|
| Band | `role="listbox"` mit `aria-label`, ein Tab-Halt; `aria-activedescendant` nennt den Eintrag in der Mitte |
| Eintrag | `role="option"` mit `aria-selected`; ein Klick wählt ihn sofort |
| Mausrad | eine Raste ist ein Eintrag; das Touchpad rollt frei, das Band kommt auf dem nächsten Eintrag zur Ruhe |
| Ziehen | mit dem Finger und mit der Maus; losgelassen kommt das Band auf dem nächsten Eintrag zur Ruhe |
| Pfeil auf, Pfeil ab | der Eintrag darüber, darunter |
| Bild auf, Bild ab | Stunden um sechs (12-Stunden-Uhr: drei), Minuten und Sekunden um zehn |
| `Home`, `End` | der erste, der letzte Eintrag |
| Leertaste, `Enter` | wählt den Eintrag in der Mitte sofort |

Eine Bewegung meldet die Einträge nicht, die vorbeilaufen, sondern den, auf dem das Band zur Ruhe kommt. Ein Wert von außen
bewegt die Bänder und meldet nichts. Bei `prefers-reduced-motion: reduce` springt das Band, statt zu gleiten.

## Tokens

| Teil | Token |
|---|---|
| Eintrag | Höhe `--tl-size-control`, Text `--tl-text-secondary`, in der Mitte und beim Zeigen `--tl-text-primary` |
| Band | Breite `--tl-size-8`, Ecke `--tl-radius-sm` |
| Streifen | `--tl-surface-selected`, Ecke `--tl-radius-sm`; ohne Uhrzeit Rahmen `--tl-border-width-sm` in `--tl-border-separator` |
| Lücke | `--tl-space-2xs` |
| Doppelpunkt | `--tl-text-secondary` |

## Konformität

Zeitbänder bestehen den Vertrag, wenn jedes Band einen Namen trägt, den Eintrag in der Mitte als `aria-activedescendant`
nennt und nur ein gewählter Eintrag `aria-selected="true"` ist.
