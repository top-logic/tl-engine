# Vertrag: Titelleiste

Der Kopf über einer Fläche, die einen Titel trägt: Dialog, Drawer; Panel und Karte (Welle 4c). Titel links, Aktionen
rechts, eine Linie darunter. Kein Control für sich — die Fläche rendert ihn.

## Tokens

| Teil | Token |
|---|---|
| Höhe | `--tl-size-bar`, mit und ohne Toolbar (eine Toolbar im Kopf hat keine eigene Leistenhöhe) |
| Abstand | `--tl-space-2xs` oben und unten, `--tl-space-md` vor dem Titel, `--tl-space-xs` hinter den Aktionen und zwischen ihnen |
| Linie | `--tl-border-width-sm` `--tl-border-separator` unten |
| Titel | `tl-type-heading-sm`, Ellipse |
| Platz für die Befehle | Mindestbreite der Aktionen: die Icons der Toolbar (`--tl-size-toolbar-compact`, `toolbar.contract.md`), dafür aber höchstens ein Drittel des Kopfs; immer `--tl-size-control` für das Überlaufmenü |
| Hilfeknopf der Erklärung | `--tl-icon-secondary`, unter dem Zeiger `--tl-icon-primary` |
| Trefffläche der Kopfknöpfe auf Finger-Geräten | `--tl-size-touch-target` (Vertrag des Buttons), oben und unten auf die Höhe des Kopfs begrenzt, der dort `--tl-size-touch-target` hoch ist (ohne Innenabstand oben und unten); zwischen Nachbarn (Maximieren, Schließen) wächst sie nicht |

## Attribute

| Attribut | Wann |
|---|---|
| `tl-titlebar` | immer, am Kopf |
| `tl-titlebar__title` | am Titel; ein `h2` mit `id`, auf die die Fläche mit `aria-labelledby` zeigt |
| `tl-titlebar__actions` | um eine Toolbar der Fläche (Fensteraktionen, Befehle zum Objekt einer Schublade), wenn es eine gibt; leer ohne Platz |
| `tl-titlebar__content` | um frei gestalteten Inhalt neben dem Titel (Panel: `titleContent`); nimmt den Rest des Kopfes, den die Toolbar für ihre Knöpfe nicht braucht |
| `tl-titlebar__trailing` | um freien Inhalt am Ende des Kopfes, unmittelbar vor den Aktionen (Panel: `headerContent`); behält seine Breite, Toolbar und Titel geben vor ihm nach |
| `tl-titlebar__explanation` | um den Hilfeknopf der Erklärung des Titels, unmittelbar hinter dem Titel; der Titel nimmt dann nur seine Breite. Ohne Titel steht er als erstes Kind am Ende, unmittelbar vor den Aktionen |
| `tl-titlebar__help` | am Hilfeknopf der Erklärung |
| `tl-titlebar__buttons` | um die Kopfknöpfe eines Behälters (Part `Button`, `small`): Minimieren mit `aria-expanded`, Maximieren, Lösen |

Kopfknöpfe (Maximieren, Schließen) stehen hinter den Aktionen als `tl-button tl-button--ghost tl-button--sm tl-button--icon`
mit `ThemeIcon` (`tl-icon-sm`), `aria-label` und Tooltip.

## Konformität

Eine Titelleiste besteht den Vertrag, wenn der Titel ein `h2` mit `id` ist, auf den die Fläche zeigt, und die
Kopfknöpfe `--tl-size-control-sm` groß (24 px normal, 20 px kompakt) und benannt sind.
Ein Kopf ist `--tl-size-bar` hoch, mit und ohne Toolbar; eine Toolbar mit `data-tl-overflow` gibt
ihre Beschriftungen vor dem Titel her. Ein langer Titel kürzt, bevor die Icons ins Überlaufmenü gehen, solange sie nicht
mehr als ein Drittel des Kopfs brauchen.
