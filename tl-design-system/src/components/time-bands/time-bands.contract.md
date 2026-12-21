# Vertrag: Zeitbänder

Eine Uhrzeit, ohne Tippen gewählt: je ein senkrecht rollendes Band für Stunde, Minute und, wo verlangt, Sekunde, der Part
`TimeBands`, gezeigt im Popover eines Zeitfelds. Der gewählte Eintrag steht in der Mitte, seine Nachbarn darüber und darunter.

Ein Band ist ein sichtbarer Streifen mit Zahlen, der unter einer Maske durchläuft: Die Maske zeigt fünf Einträge, blendet
sie nach oben und unten aus und rahmt in der Mitte, über alle Bänder hinweg, die gewählte Uhrzeit. Die Bänder der Zahlen
sind endlos: Auf 59 folgt wieder 00, auf 23 die 00, bei der 12-Stunden-Uhr auf 11 die 12. Der Wechsel ändert nur diese
Zahl, nicht das Band daneben. Das Band der Tageshälfte hat zwei Einträge und Enden.

## Aufbau

| Klasse | Element |
|---|---|
| `tl-time-bands` | die Wurzel, eine Zeile, so breit wie ihre Bänder; `role="group"` mit Namen. `::after` ist das Fenster der Maske: der Rahmen über der Mitte aller Bänder, der keinen Zeiger fängt |
| `tl-time-bands__band` | ein Band, fünf Einträge hoch, der Rollbalken verborgen, zu den Rändern hin ausgeblendet (`mask-image`): Stunde, Minute, Sekunde, bei der 12-Stunden-Uhr die Tageshälfte. Seine Einträge liegen in der Reihenfolge ihres `order` untereinander |
| `tl-time-bands__entry` | ein Eintrag, ein Stück des Streifens mit Fläche, Rändern und Teilung; `tl-type-body`, in der Mitte einer gewählten Uhrzeit `tl-type-body-strong` |
| `tl-time-bands__separator` | der Doppelpunkt, `aria-hidden`, `tl-type-body` |

## Zustände

| Attribut | Bedeutung |
|---|---|
| `data-tl-state~="empty"` an der Wurzel | keine Uhrzeit gewählt: die Bänder stehen an der Anfangszeit, der Rahmen des Fensters ist unbetont |
| `data-tl-state~="touched"` am Band | ein Finger bewegt es: der Browser rastet ein (`scroll-snap-type`) |
| `data-tl-state~="current"` am Eintrag | der Eintrag in der Mitte |
| `data-tl-state~="cursor"` am Eintrag | ebenso der Eintrag in der Mitte: an ihm zeichnet `base.css` den Fokusring des Bandes |
| `aria-selected="true"` am Eintrag | der gewählte Eintrag |

## Bedienung und Rollen

| Element | Verhalten |
|---|---|
| Band | `role="listbox"` mit `aria-label`, ein Tab-Halt; `aria-activedescendant` nennt den Eintrag in der Mitte |
| Eintrag | `role="option"` mit `aria-selected`; ein Klick wählt ihn sofort |
| Wiederholung eines Eintrags | füllt den Streifen eines endlosen Bandes: `aria-hidden`, ohne Rolle und `id`; ein Klick wählt ihren Eintrag |
| Mausrad | eine Raste ist ein Eintrag; das Touchpad rollt frei, das Band kommt auf dem nächsten Eintrag zur Ruhe |
| Ziehen | mit dem Finger und mit der Maus; losgelassen kommt das Band auf dem nächsten Eintrag zur Ruhe |
| Pfeil auf, Pfeil ab | der Eintrag darüber, darunter; im endlosen Band vom ersten zum letzten und zurück |
| Bild auf, Bild ab | Stunden um sechs (12-Stunden-Uhr: drei), Minuten und Sekunden um zehn |
| `Home`, `End` | der erste, der letzte Eintrag; im endlosen Band die kleinste, die größte Zahl, auf dem kürzeren Weg |
| Leertaste, `Enter` | wählt den Eintrag in der Mitte sofort |

Eine Bewegung meldet die Einträge nicht, die vorbeilaufen, sondern den, auf dem das Band zur Ruhe kommt; ein Band, das
der Fokus verlässt oder das verschwindet, solange es rollt, meldet den Eintrag, auf den es zuläuft. Ein Wert von außen
bewegt die Bänder und meldet nichts. Bei `prefers-reduced-motion: reduce` springt das Band, statt zu gleiten.

Der Streifen eines endlosen Bandes wiederholt seine Einträge (mindestens 120 Stück). `TimeBandsPart` legt Einträge von
einem Ende an das andere (`order`) und rollt das Band um ebenso viel zurück, was nichts zeigt: in Ruhe so, dass die Mitte
des Streifens im Fenster steht, unter dem Finger erst kurz vor einem Ende - so stört es den Schwung des Rollens nicht.

## Im Popover eines Zeitfelds

Die Bänder stehen, beim Feld mit Datum unter dem Monatsraster, im Rollbereich eines Pickers (`tl-picker__scroll`,
`picker.contract.md`), darunter die Knopfleiste `tl-picker__actions` mit „Abbrechen“ (`secondary`) und „Übernehmen“
(`primary`). Das Popover hält die Wahl, bis sie übernommen wird.

| Bedienung | Wirkung |
|---|---|
| „Übernehmen“, `Enter` in einem Band | meldet, was die Bänder und das Monatsraster zeigen, auch ohne Wahl, und schließt |
| Druck daneben | meldet die Wahl und schließt; ohne Wahl meldet er nichts |
| „Abbrechen“, `Escape` | schließt; Feld und Server behalten den Wert von vor dem Öffnen |

Ohne Wert stehen die Bänder auf der aktuellen Uhrzeit. Ein Klick auf einen Tag nimmt die gezeigte Uhrzeit.

## Tokens

| Teil | Token |
|---|---|
| Eintrag | Höhe `--tl-size-control`, Fläche `--tl-surface-layer-muted`, Ränder und Teilung `--tl-border-width-sm` in `--tl-border-separator`, Text `--tl-text-secondary`, in der Mitte und beim Zeigen `--tl-text-primary` |
| Band | Breite `--tl-size-8`; die Maske zu den Rändern hin deckt mit `--tl-surface-base`, von dem nur die Deckung zählt |
| Fenster | Rahmen `--tl-border-width-md` in `--tl-border-selected`, Ecke `--tl-radius-sm`; ohne Uhrzeit in `--tl-border-emphasis` |
| Lücke | `--tl-space-2xs`, neben den Bändern `--tl-space-xs` |
| Doppelpunkt | `--tl-text-secondary` |

## Konformität

Zeitbänder bestehen den Vertrag, wenn jedes Band einen Namen trägt, den Eintrag in der Mitte als `aria-activedescendant`
nennt und nur ein gewählter Eintrag `aria-selected="true"` ist.
