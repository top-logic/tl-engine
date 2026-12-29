# Vertrag: Tastenkürzel

Die Übersicht der Tastenkürzel (`?`, Eintrag „Tastenkürzel“ des Benutzermenüs, Aktion `<show-shortcuts/>`); Leser ist
die Übersicht der Bridge (`shortcuts-overview.tsx`) im Körper eines Dialogs (`dialog.contract.md`). TopLogic garantiert
Inhalt, Ordnung und Ansage, nicht das Aussehen; wer ins Bild passen will, liest die Tokens.

## Zustand

Die Gruppen der Tasten, die gelten, als die Übersicht aufging (`activeShortcuts()`): zuerst der innerste Bereich (ein
offener Dialog, eine Tabelle mit dem Fokus), dann die Seite, zuletzt die Tasten, die überall gelten. Je Gruppe die
Kommandos, je Kommando seine Tasten (Tasten mit demselben Namen bilden ein Kommando) und sein Name.

## Aktionen

Keine.

## Tokens

| Teil | Token |
|---|---|
| Breite | die Tabelle füllt den Körper, höchstens `--tl-size-14`; der Dialog richtet sich nach ihr |
| Tasten | die Tasten eines Kommandos höchstens `--tl-size-12` breit, darüber brechen sie zwischen den Tasten um |
| Zelle | Abstand `--tl-space-2xs` oben und unten, `--tl-space-xs` an den Seiten |
| Gruppe | Abstand zur Gruppe davor `--tl-space-md` |
| Linie zwischen den Kommandos | `--tl-border-separator`, Breite `--tl-border-width-sm` |

## Attribute

| Attribut | Wann |
|---|---|
| `tl-shortcuts` | an der einen `<table>` aller Gruppen, mit `tl-type-body`; ihr Name (`aria-label`) ist der Titel der Übersicht |
| `<tbody>` je Gruppe | `aria-labelledby` auf die Überschrift der Gruppe |
| `tl-shortcuts__group` | die Überschrift einer Gruppe: `<th colspan="2" scope="colgroup">` mit `tl-type-body-strong` |
| `tl-shortcuts__row` | die Zeile eines Kommandos |
| `tl-shortcuts__keys` | die Tasten eines Kommandos, Kopf der Zeile: `<th scope="row">` mit `tl-type-body`, nicht fett |
| `tl-shortcuts__key-list` | Block in `tl-shortcuts__keys` um die Tasten eines Kommandos, getrennt durch „, “ |
| `tl-shortcuts__key` | eine Taste, bricht nicht um; in der Darstellung der Plattform (auf dem Mac ⌘, ⌥, ⇧) |
| `tl-shortcuts__command` | der Name des Kommandos |

## Konformität

Die Übersicht besteht den Vertrag, wenn alle Gruppen in einer Tabelle stehen, deren Spalten sie teilen, jede Gruppe
eine Überschrift hat, die ihre Zeilen benennt, und die Tasten einer Zeile deren Kopf sind.
