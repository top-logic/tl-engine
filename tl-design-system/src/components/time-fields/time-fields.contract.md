# Vertrag: Zeitfelder

Eine Uhrzeit als Zahlenfelder für Stunde, Minute und, wo verlangt, Sekunde: der Part `TimeFields`, gezeigt im Popover
eines Zeitfelds.

## Aufbau

| Klasse | Element |
|---|---|
| `tl-time-fields` | die Wurzel, eine Zeile; `role="group"` mit Namen |
| `tl-time-fields__field` | der Platz eines Zahlenfelds (Part `TextInput`, `tl-field`), `--tl-size-8` breit |
| `tl-time-fields__separator` | der Doppelpunkt, `aria-hidden`, `tl-type-body` |
| `tl-segmented` | die Tageshälfte bei der 12-Stunden-Uhr, `role="radiogroup"` mit zwei Segmenten (`choice.contract.md`) |

## Tastatur und Rollen

| Element | Verhalten |
|---|---|
| Zahlenfeld | `role="spinbutton"` mit `aria-label`, `aria-valuenow`, `aria-valuemin`, `aria-valuemax`; Pfeil auf und ab zählen um eins, am Ende des Bereichs geht es am anderen Ende weiter; Ziffern ersetzen die Zahl |
| Tageshälfte | ein Tab-Halt, die Pfeile wählen |

## Tokens

| Teil | Token |
|---|---|
| Lücke | `--tl-space-2xs`, vor der Tageshälfte zusätzlich `--tl-space-xs` |
| Doppelpunkt | `--tl-text-secondary` |

## Konformität

Zeitfelder bestehen den Vertrag, wenn jedes Feld einen Namen und seinen Wert als `aria-valuenow` trägt und Feld und
Segmente aus `tl-field` und `tl-segmented` kommen.
