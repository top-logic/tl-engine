# Vertrag: Kopfleiste

Der eine Kopf über dem Inhalt eines Telefons: ein Weg zurück, ein Titel und Befehle. Es gibt sie an der Leiste über dem Detail
von `<adaptive-detail>` und am Kopf des Chat-Docks, das das Fenster füllt. TopLogic garantiert, dass genau ein Kopf zu sehen
ist, wer ihn füllt und wohin der Fokus geht, nicht das Aussehen.

## Wer den Kopf füllt

Der Behälter, der die Leiste zeigt, bietet sie dem einen Control an, das unmittelbar darunter steht (`useHeadBar`, `HeadBar`,
`HeadOffer`). Das Control fragt mit seiner eigenen ID danach (`useOfferedHead`) und tut eines von dreien:

| Element | Verhalten |
|---|---|
| `TLPanel` mit Kopf | setzt Titel mit Erklärung, freien Inhalt, Toolbar und Kopfknöpfe in die Leiste (`HeadPart`), ohne Minimieren; nicht als Karte, mit eigener Breite, minimiert oder maximiert |
| `TLPanel` ohne Kopf | gibt die Leiste an seinen Inhalt weiter |
| `TLStack`, senkrecht, erstes Kind an der Oberkante | gibt sie an sein erstes sichtbares Kind weiter; nicht mit wiederholten Einträgen |
| `TLSplitPanel` | gibt sie an die oberste Fläche weiter, wenn die Flächen untereinander stehen, sonst an die einzige offene; nicht bei mehreren nebeneinander |
| `TLAdaptiveDetail` | setzt Pfeil, Titel und Befehle in die Leiste und bietet sie seinem Detail an; zeigt es die Auswahl, gibt es sie an diese weiter |
| jedes andere | gibt sie nicht weiter: was darin steht, behält seinen Kopf |

Höchstens ein Element gibt seinen Kopf ab. Der Inhalt bleibt an seinem Platz und behält seinen Zustand, wenn der Kopf
abgegeben oder zurückgenommen wird. Eine eigene Darstellung eines dieser Controls nimmt teil, indem sie dieselben Bausteine
der Bridge benutzt; benutzt sie sie nicht, zeichnet sie ihren Kopf unter der Leiste, und darüber steht der Name des Objekts.

## Titel

Neben dem Pfeil steht immer ein Titel: der abgegebene, sonst der des Behälters (`HeadName`). Es ist ein `h2`; gekürzt zeigt er
den vollen Text als Tooltip.

## Platz

Zuerst kürzt der Titel, dann zeigen die Toolbars Icons statt Beschriftungen (die der Auswahl vor der des Details), dann das
Überlaufmenü. Zeigt eine Toolbar Icons (`data-tl-compact`), geht der frei gewordene Platz an den Titel: neben einem
gekürzten Titel bleibt nichts leer. Der Pfeil und die Knöpfe des Behälters geben nie nach. Die
Befehle des Details stehen vor denen der Auswahl.

## Tokens

| Teil | Token |
|---|---|
| Höhe | `--tl-size-touch-target` und die Linie unten, `--tl-border-width-sm` in `--tl-border-separator` |
| Abstand | vorn `--tl-space-md`, hinten und zwischen den Teilen `--tl-space-xs` |
| Titel | `tl-type-heading-sm`, Ellipse; Mindestbreite `--tl-size-app-bar-title-min`, höchstens ein Viertel der Leiste |
| Befehle des Inhalts | mindestens die Icons der Toolbar (`--tl-size-toolbar-compact`), höchstens ein Drittel der Leiste; immer `--tl-size-control` |
| Befehle der Auswahl | ebenso; neben Icons des Details mindestens `--tl-size-control` für das Überlaufmenü |

## Attribute

| Attribut | Wann |
|---|---|
| `tl-head-bar` | die Leiste |
| `tl-head-bar__start`, `tl-head-bar__title`, `tl-head-bar__end` | die drei Teile: Weg zurück, Titel, Befehle; der letzte ohne eigene Box |
| `tl-head-bar__place` | in jedem Teil die Stelle für den Inhalt, vor den Teilen des Behälters; ohne eigene Box |
| `tl-head-bar__name` | der Titel |
| `tl-head-bar__content` | freier Inhalt neben dem Titel (Panel: `titleContent`) |
| `tl-head-bar__actions` | um die Toolbar des Inhalts; leer ohne Platz |
| `tl-head-bar__fixed` | um Teile, die ihre Maße behalten: Knöpfe des Behälters, freier Inhalt am Ende (Panel: `headerContent`), Hilfeknopf der Erklärung |

## Konformität

Ein Behälter besteht den Vertrag, wenn über seinem Inhalt genau ein Kopf steht, neben dem Pfeil immer ein Titel, der Pfeil
mindestens `--tl-size-touch-target` breit und hoch ist und auch bei 320 px Breite kein Knopf abgeschnitten wird.
