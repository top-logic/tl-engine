# Vertrag: Panel

Eine Fläche mit Kopf, Körper und Knopfleiste. TopLogic garantiert Kopf, Zustände und Bedienung, nicht das Aussehen.

## Zustand

Das Control ist `TLPanel` (`ReactPanelControl`).

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `title` | string | Titel, `h2` im `tl-titlebar` |
| `explanation` | string, optional | Erklärung dessen, was das Panel zeigt (etwa die Beschreibung des Attributs einer Tabelle): Tooltip des Titels. Ohne Titel steht ein Info-Icon (Glyphe `bi bi-info-circle`, Name „Hilfe“, die Erklärung als Tooltip): hat das Panel einen Kopf (Toolbar oder Kopfknöpfe), in diesem vor den Aktionen (`tl-titlebar__explanation`), sonst neben dem Körper (`tl-panel__info`). Der Körper liegt in beiden Fällen in `tl-panel__explained`: erscheint oder verschwindet der Kopf, wandert nur das Icon, der Inhalt behält seinen Zustand. |
| `explanationHelp` | boolean | Die Erklärung ist auch Hilfetext (Bearbeiten-Modus): ein Hilfeknopf (Part `Button`, `small`, Glyphe `bi bi-info-circle` — dieselbe wie das Info-Icon, `EXPLANATION_ICON` —, Name „Hilfe“, die Erklärung als Tooltip, `aria-expanded`, `aria-controls`) in `tl-titlebar__explanation` hinter dem Titel — ohne Titel das Info-Icon als Knopf — blendet `tl-panel__help-text` unter dem Kopf ein und aus. Ohne `explanationHelp` steht am Titel kein Icon. |
| `titleContent` | Kind, optional | frei gestalteter Inhalt neben dem Titel (`tl-titlebar__content`) |
| `headerContent` | Kind, optional | freier Inhalt am Ende des Kopfes vor der Toolbar (`tl-titlebar__trailing`), Knöpfe ghost und `small`; ein Klick oder Doppelklick darauf gehört ihm, `hoverActions` blendet ihn nicht aus |
| `toolbar` | Kind, optional | Toolbar im Kopf (`tl-titlebar__actions`) |
| `buttonBar` | Kind, optional | Toolbar am Fuß (`tl-button-bar`, Knöpfe secondary) |
| `expansionState` | `NORMALIZED` \| `MINIMIZED` \| `MAXIMIZED` \| `HIDDEN` | `data-tl-state~="minimized"`, `data-tl-state~="maximized"`; versteckt rendert nichts |
| `showMinimize`, `showMaximize`, `showPopOut` | boolean | Kopfknöpfe (`tl-titlebar__buttons`, Part `Button`, `small`) |
| `appearance` | `default` \| `card` \| `elevated-card` | `card`: die Wurzel ist der Part `Card` und trägt `tl-card` (Vertrag `card`); `elevated-card` gibt dem Part `elevated` und zeichnet wie `card` — eine Karte schwebt nicht |
| `hoverActions` | boolean | `tl-panel--hover-actions` |
| `fullLine` | boolean | `tl-panel--full-line` |

## Kopf auf einem Telefon

Steht das Panel unmittelbar unter einer Kopfleiste (Vertrag `head-bar`: über dem Detail von `<adaptive-detail>`, im Chat-Dock, das
das Fenster füllt), setzt es Titel mit Erklärung, `titleContent`, `headerContent`, `toolbar` und Kopfknöpfe dort ein und zeichnet
keinen `tl-titlebar`. Minimieren bietet es dort nicht an. Als Karte, mit eigener Breite, minimiert und maximiert behält es
seinen Kopf. Ein Panel ohne Kopf gibt die Leiste an seinen Inhalt weiter. Es braucht dafür keine Einstellung.

## Aktionen

| Befehl | Wann |
|---|---|
| `toggleMinimize` | Minimieren-Knopf; ein Klick auf den Kopf außerhalb seiner Knöpfe und des freien Inhalts am Ende öffnet nur ein minimiertes Panel, er minimiert nicht |
| `toggleMaximize` | Maximieren-Knopf; Doppelklick auf den Kopf außerhalb seiner Knöpfe und des freien Inhalts am Ende; `Escape` im maximierten Panel über den Tastatur-Verteiler: ein Popup darin schließt zuerst, ein von einem Element darin schon verbrauchtes Escape stellt nicht her |
| `popOut` | Lösen-Knopf |
| — | Hilfeknopf der Erklärung oder Info-Icon im Bearbeiten-Modus: blendet `tl-panel__help-text` im Client ein oder aus |

## Tokens

| Teil | Token |
|---|---|
| Ebene maximiert | `--tl-layer-raised` |
| Grund maximiert | `--tl-surface-base` |
| Knöpfe beim Zeigen | `--tl-duration-base`, `--tl-easing-standard` |
| Hilfetext der Erklärung | Text `--tl-text-helper`, Innenabstand `--tl-space-2xs` oben und unten, `--tl-space-md` seitlich |
| Info-Icon | Fläche `--tl-size-control-sm`, Abstand zum Körper `--tl-space-2xs`; Glyphe `--tl-icon-secondary`, unter dem Zeiger `--tl-icon-primary` (`tl-panel__help`) |

## Attribute

| Attribut | Wann |
|---|---|
| `tl-panel` | immer |
| `tl-titlebar` | der Kopf, wenn er etwas trägt und nicht in einer Kopfleiste steht |
| `tl-titlebar__buttons` | um die Kopfknöpfe; Minimieren trägt `aria-expanded` (zu = minimiert) und, solange offen, `aria-controls` auf den Körper |
| `tl-panel__body` | der Körper, mit `id` |
| `tl-panel__explained` | Zeile um den Körper eines Panels ohne Titel mit Erklärung, ohne Kopf auch um das Info-Icon |
| `tl-panel__info` | um das Info-Icon eines Panels ohne Kopf, oben am Ende neben dem Körper |
| `tl-panel__help` | am Info-Icon selbst |
| `tl-panel__help-text` | der Hilfetext der Erklärung unter dem Kopf, `hidden` solange eingeklappt |
| `tl-button-bar` | um die Knopfleiste |
| `data-tl-state~="minimized"`, `data-tl-state~="maximized"` | Zustand |
| `data-tl-state~="drop-possible"`, `~="drop-onto"`, `~="drop-refused"` | Ziel für Dateien von außerhalb des Browsers, an der Wurzel (`drag.contract.md`): Kopf und Körper zusammen, minimiert der Kopf; dazu `aria-busy="true"`, solange abgelegte Dateien hochgeladen werden |

## Maximierungswurzel

Das Control ist `TLMaximizeRoot` (`ReactMaximizeRootControl`): der Bereich, den ein maximiertes Panel deckt — der
Inhalt der AppShell, der Inhalt eines Eintrags der Sidebar. Ein Panel maximiert in die nächste Wurzel um es.

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `child` | Kind | der Inhalt |
| `maximized` | boolean | ein Panel darin ist maximiert: `data-tl-state~="maximized"` |

| Attribut | Wann |
|---|---|
| `tl-maximize-root` | die Wurzel, eine begrenzte Region (`tl-region`), positioniert, rollt nicht |
| `tl-maximize-root__content` | um den Inhalt, eine begrenzte Region, die rollt |

Das maximierte Panel bleibt an seinem Platz im Dokument und deckt doch die Wurzel: solange es maximiert ist,
positioniert kein Behälter zwischen beiden, auch nicht der Körper eines Panels, in dem es steht.

## Konformität

Ein Panel besteht den Vertrag, wenn sein Kopf `size-bar` hoch ist, Minimieren `aria-expanded` meldet,
Doppelklick, Escape und Kopfklick wie oben wirken, ohne einen Kopfknopf doppelt auszulösen, und es maximiert genau
die Fläche seiner Maximierungswurzel deckt, wie tief es auch in ihr steht.
