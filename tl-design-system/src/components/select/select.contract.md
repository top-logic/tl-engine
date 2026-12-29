# Vertrag: Select

Eine Kundenkomponente, die unter dem TopLogic-Namen `TLDropdownSelect` registriert ist (Stufe C der
Spec), bekommt vom Server den Zustand unten, löst die genannten Aktionen aus und trägt die genannten
Attribute. TopLogic garantiert dann Funktion, Tastatur und Fokus — nicht das Aussehen. Wer ins Bild
passen will, liest die Tokens. Die Wurzel ist ein Feld: `tl-field tl-select` mit `role="combobox"`;
Rahmen, Fehler, Warnung und Fokusring kommen aus dem Vertrag des Feldes (`field.contract.md`). Dasselbe
Java-Control rendert mit `display` auch `TLOptionChips` und `TLSegmentedChoice`; deren Vertrag steht
in `choice.contract.md`.

## Zustand

Vom Server über `useTLState()`. Die Basisschlüssel aus `ReactFormFieldControl` — `value`, `editable`,
`mandatory`, `hasError`, `hasWarnings`, `label`, `hidden` und die übrigen — stehen im Vertrag des
Feldes (`field.contract.md`, Abschnitt Zustand) und gelten hier. Aus `ReactDropdownSelectControl`:

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `value` | Liste von Deskriptoren | Die gewählten Optionen, je ein Deskriptor (unten). Leer: nichts gewählt. Bei Einfachwahl höchstens einer. |
| `options` | Liste von Deskriptoren | Alle Optionen; erst nach `loadOptions` aktuell. |
| `optionsLoaded` | boolean | Ob `options` aktuell ist. `false`: der Client fordert die Liste beim Öffnen an und zeigt solange den Ladezustand. Der Server setzt es zurück, wenn der Wert oder die Optionen sich ändern. |
| `multiSelect` | boolean | Mehrfachwahl: die Werte erscheinen als Wert-Chips, jeder mit Entfernen-Knopf. |
| `compact` | boolean | Wenig Platz, etwa eine Tabellenzelle. Bei `multiSelect` bleibt das Feld eine Zeile hoch: die Wurzel zeigt die Werte als einen Text, der mit Ellipse endet (`tl-select__values--line`), die Wert-Chips stehen im Popup über dem Suchfeld (`tl-select__chosen`), wo alle zu erreichen sind. |
| `customOrder` | boolean | Die Wahl behält ihre Reihenfolge: Wert-Chips lassen sich ziehen und mit der Tastatur verschieben (`tl-select__drag-handle`). Sonst sortiert der Server. |
| `emptyOptionLabel` | string | Beschriftung für „nichts gewählt“: Platzhalter der Wurzel. |
| `display` | string, optional | Fehlt bei der Liste, die sich am Feld öffnet; `button` zeichnet statt des Feldes einen Knopf, der dieselbe Liste öffnet (unten); `chips` bzw. `segmented` wählen die anderen Formen. |
| `buttonImage` | string, optional | Nur bei `display: button`: kodiertes ThemeImage des Knopfs. Fehlt es, zeigt der Knopf das Icon zum Hinzufügen (Plus). |
| `buttonLabelShown` | boolean | Nur bei `display: button`: der Knopf zeigt neben dem Icon seine Beschriftung `label`, wie ein Kommandoknopf der Werkzeugleiste. Fehlt es: nur das Icon. |
| `editable` | boolean | `false`: kein Combobox, sondern der Lesewert `tl-field-value` (unten). |
| `mandatory` | boolean | Pflichtfeld: `aria-required="true"` an der Wurzel. |
| `hasError` | boolean | Fehler: `aria-invalid="true"` an der Wurzel. |
| `hasWarnings` | boolean | Warnung: `data-tl-state="warning"` an der Wurzel, nur ohne Fehler. |
| `disabled` | boolean | Inaktiv, wie beim Button (`button.contract.md`): der Client liest `state.disabled` (siehe Attribute). |
| `groups` | Liste, optional | Die Gruppen der Optionen und der gewählten Werte in ihrer Reihenfolge, je `label` (die Überschrift); die letzte Gruppe, die der Optionen und Werte ohne Gruppe, hat kein `label` und erscheint ohne Überschrift. Eine Liste für beide: sie deckt die geladenen Optionen und die Werte ab, auch einen Wert, der keine Option ist; ohne geladene Optionen nur die Werte. Die Optionen einer Gruppe stehen in `options` beieinander, die Gruppen in dieser Reihenfolge. Lesewert und Chips zeigen die Werte Gruppe für Gruppe. Fehlt ohne Gruppierung (`group-by`). |

Deskriptor einer Option (`OptionDescriptor`), in `value` und `options` gleich:

| Feld | Typ | Bedeutung |
|---|---|---|
| `value` | string | Id der Option in dieser Sitzung; `valueChanged` nennt sie. |
| `label` | string | Beschriftung. |
| `image` | string, optional | Kodiertes ThemeImage (`ThemeIcon` in `tl-icon-sm`) vor der Beschriftung. |
| `colorRole` | string, optional | Farbrolle des Wertes (`ReactValueColor`): der Wert erscheint als `tl-pill` dieser Rolle. Fehlt sie, ist der Wert Text. |
| `link` | boolean, optional | Nur im Lesewert: die Option führt dorthin, wo die Anwendung sie zeigt (`goto`). |
| `group` | number, optional | Nur wo die Optionen gruppiert sind: der Index der Gruppe in `groups`, in `options` wie in `value` – eine Liste für beide, so behält eine gewählte Option ihre Gruppe. |

**Pill:** ein Wert mit `colorRole` erscheint als `tl-pill` der Rolle — in der Optionsliste, als
gewählter Einzelwert (`tl-select__value`), im Wert-Chip und im Lesewert. Ein Wert-Chip ohne Rolle ist
die neutrale `tl-pill`.

**Wert-Chip:** ein gewählter Wert bei `multiSelect`, eine `tl-pill` mit `tl-select__chip` und einem
Entfernen-Knopf darin. Er ist passiv bis auf diesen Knopf — nicht der wählbare `tl-chip` von
`TLOptionChips` (`choice.contract.md`).

**Suchfeld:** ein `TextInput` mit Platzhalter `js.dropdownSelect.filterPlaceholder` und dem
zugänglichen Namen `js.dropdownSelect.filterLabel` („Optionen filtern“) als `aria-label` — der
Platzhalter ist ein Hinweis und verschwindet beim Tippen, er ist kein Name.

**Knöpfe und Popup:** Der Knopf zum Leeren entfällt, solange das Formularfeld auf einen geerbten Wert zurücksetzt
(`resetLabel`, `form.contract.md`). Wert-Chip entfernen und Leeren sind `tl-button tl-button--ghost tl-button--sm tl-button--icon`
mit `aria-label` (`button.contract.md`); das Popup trägt `tl-popover tl-select__popup`
(`popover.contract.md`) — Fläche, Ebene und Lage kommen aus `tl-popover`.

**Knopf (`display: button`):** statt der Wurzel `tl-field tl-select` ein Knopf (Part `Button`) mit dem
Icon `buttonImage`: nur mit Icon (`display="icon-only"`), dann ist `label` Tooltip und zugänglicher
Name, oder bei `buttonLabelShown` mit Icon und Beschriftung (`display="icon-label"`), in einer kompakten
Werkzeugleiste auch dann nur mit Icon. Dazu `aria-haspopup="listbox"` und offen `aria-expanded="true"` und
`aria-controls`; die Liste trägt `label` als `aria-label`. Der Knopf zeigt den Wert nie, weder als Text
noch als Wert-Chips, und keinen Leeren-Knopf: die Wahl einer Option ist die Aktion, für die er steht,
etwa eine Zeile zu einer Tabelle hinzuzufügen; was mit dem Wert danach geschieht, entscheidet der
Server. Er öffnet dasselbe Popup wie das Feld, am Knopf verankert und so breit, wie sein Inhalt braucht,
mindestens `--tl-size-popover-min` (aus `tl-popover`). Suche, Tastatur, Markieren und freie Eingabe wie
beim Feld, mit zwei Unterschieden: jede Wahl schließt das Popup, und `Backspace` im leeren Suchfeld
entfernt nichts. Bei `multiSelect` übernimmt ein schlichter Klick auf eine Option (ebenso `Enter` auf der
hervorgehobenen) sie zusammen mit den markierten in einem `valueChanged`, `Enter` mit Markierungen
übernimmt diese, so dass mehrere Objekte in einem Zug hinzukommen. Der Fokus kehrt nach Wahl oder
`Escape` zum Knopf zurück. Bei `editable: false` oder `disabled` ist der Knopf inaktiv.

## Aktionen

| Auslöser | Aktion |
|---|---|
| erstes Öffnen, solange `optionsLoaded: false` | `sendCommand('loadOptions')`; der Server antwortet mit `options` und `optionsLoaded: true`. |
| „Erneut versuchen“ im Ladefehler | `sendCommand('loadOptions')` noch einmal. |
| Übernahme der markierten Optionen einer Mehrfachauswahl (`Enter`, Verlassen des Popups) | ein `sendCommand('valueChanged', { value })` mit den gewählten und dahinter allen markierten Optionen in der Reihenfolge von `options`, auch den gerade weggefilterten. |
| Wahl einer Option, Entfernen eines Wert-Chips, Löschen, Umordnen | `sendCommand('valueChanged', { value })`, `value` die Liste der gewählten Options-Ids in ihrer Reihenfolge. Eine Option behält ihre Id, solange sie angeboten wird oder zum Wert gehört; Agent und Wiedergabe senden denselben Befehl, eine Aufzeichnung speichert statt der Ids die Schlüssel der Optionen. |
| Link einer Option im Lesewert | `sendCommand('goto', { option })`, `option` die Id; nur bei `editable: false` und `link` im Deskriptor. |

## Tastatur

Der Fokus bleibt an der Wurzel bzw. am Suchfeld; die Hervorhebung wandert über
`aria-activedescendant`, nicht der Fokus. Verschwindet ein Wert-Chip mit seinem fokussierten
Entfernen-Knopf, geht der Fokus zum Entfernen-Knopf des Nachbarn (gleicher Platz, sonst der vorige), ohne
Chip an die Wurzel (WCAG 2.4.3; derselbe Helfer wie bei der Filterkapsel der Tabelle).

| Taste | geschlossen | offen |
|---|---|---|
| `ArrowDown` / `ArrowUp` | öffnet; ohne gewählte Option steht die Hervorhebung auf der ersten bzw. der letzten Option, mit gewählter auf ihr | bewegt die Hervorhebung, am Ende weiter am Anfang; Markierungen bleiben |
| `Shift` + `ArrowDown` / `ArrowUp` | öffnet | bei `multiSelect`: bewegt die Hervorhebung und markiert den Bereich von der Option, auf der sie zu Beginn der Shift-Folge stand, bis zur neuen; geht die Folge zurück, verliert, was sie selbst markiert hat, die Markierung wieder |
| `Enter` / Leertaste | öffnet (auf einem Knopf in der Wurzel: löst den Knopf aus) | `Enter` wählt die hervorgehobene Option; bei `multiSelect` mit Markierungen übernimmt es stattdessen alle markierten in einem `valueChanged`, leert Markierungen und Suche, das Popup bleibt offen (beim Knopf schließt es) |
| `Ctrl` + Leertaste | — | bei `multiSelect`: schaltet die Markierung der hervorgehobenen Option um; ohne Suchfeld (`noFilter`) auch die Leertaste allein, solange keine Typeahead-Folge läuft |
| `Escape` | — | mit Markierungen: hebt sie auf, das Popup bleibt offen; sonst schließt es, der Fokus kehrt zur Wurzel zurück |
| `Tab` | verlässt das Feld | übernimmt die markierten Optionen, schließt und verlässt das Feld |
| `Backspace` | — | im leeren Suchfeld bei `multiSelect`: entfernt den letzten Wert-Chip (beim Knopf nichts) |
| `Alt` + Pfeiltaste | auf dem Ziehgriff eines Wert-Chips (`customOrder`): verschiebt den Chip um eine Stelle, `ArrowLeft` / `ArrowUp` nach vorn, `ArrowRight` / `ArrowDown` nach hinten, weil die Chips umbrechen, und sendet dasselbe `valueChanged` wie das Ziehen; an den Enden nichts | — |
| `Shift` + `Tab` | verlässt das Feld | im kompakten Feld mit Wert-Chips im Popup: zum letzten Wert-Chip; `Tab` führt durch die Chips zurück zum Suchfeld, wer sie anders verlässt, schließt das Popup. Sonst wie `Tab` |
| Klick auf eine Option | — | wählt genau sie (Markierungen bleiben); beim Knopf übernimmt er sie mit den markierten und schließt das Popup. Bei `multiSelect` schaltet `Ctrl` / `Cmd` + Klick ihre Markierung um und behält die Suche; `Shift` + Klick markiert den Bereich der gelisteten Optionen vom Anker (der zuletzt umgeschalteten Option bzw. dem Anfang des letzten Bereichs) bis zu ihr. In der Einfachauswahl wirkt ein Klick mit `Ctrl` oder `Shift` wie ein Klick |
| Tippen | — | filtert die Optionen im Suchfeld (Filter: `filterOptions` — trim, Kleinschreibung, enthält); der Treffer im Label nimmt die kräftige Variante der Typo-Klasse seines Trägers: `tl-type-body-strong` in einem schlichten Label, `tl-type-label-strong` in einer Pill |

## Tokens

| Teil | Token |
|---|---|
| Wurzel | Rahmen aus `tl-field` (`field.contract.md`); Abstand der Teile `--tl-space-xs`; `--tl-space-control-y` liest sie nicht (nur mehrzeilig, im `tl-field--multiline`) |
| Höhe | `--tl-size-control`, Wert-Chips `--tl-size-control-sm`: Innenabstand oben und unten (`--tl-size-control` − `--tl-size-control-sm`) / 2 − `--tl-border-width-sm`, damit eine Reihe Wert-Chips das Feld nicht über `--tl-size-control` wachsen lässt |
| Werte, Wert-Chips, Knöpfe | Lücke `--tl-space-2xs`; Einzelwert `--tl-space-xs` |
| Wert-Chips im Popup | Lücke `--tl-space-2xs`, höchstens 4,5 Chip-Reihen (`--tl-size-control-sm`) hoch: vier passen ganz, bei mehr zeigt die halbe fünfte, dass der Bereich rollt; Innenabstand `--tl-space-2xs` für Fokusring und Einfügemarke, Abstand zum Suchfeld `--tl-space-2xs` |
| Link in der einzeiligen Werteliste | Fokusring nach innen (`--tl-focus-offset` negativ), weil die Zeile abschneidet |
| Platzhalter | `--tl-text-placeholder` |
| Entfernen, Löschen | `tl-button--icon` mit `--sm` und `--ghost`: Trefferfläche `--tl-size-control-sm` im Quadrat (WCAG 2.5.8), Farben, Zeigen und Deaktiviert aus `button.contract.md`. Der Entfernen-Knopf weicht davon ab: er liegt ganz innerhalb des Pillenrandes, ein Kreis (`--tl-radius-round`) mit Durchmesser `--tl-size-control-sm` − 2 × `--tl-border-width-sm` − 2 × `--tl-space-chip-inset` (18 px normal, 16 px kompakt), konzentrisch zum runden Ende; die Lücke zum Rand ist oben, unten und am Ende `--tl-space-chip-inset` (2 px normal, 1 px kompakt), am Ende als Innenabstand des Chips. Das Icon bleibt `tl-icon-sm`. Dasselbe Modell trägt `tl-chip__remove` der Filterkapsel (`choice.contract.md`) |
| Knöpfe im Feld: Löschen und Pfeil | am Ende der Wurzel, `--tl-space-2xs` vom Rand (Innenabstand am Ende der Wurzel); beim Zeigen `--tl-surface-interactive-strong`, beim Drücken `--tl-surface-interactive-active` statt der Ghost-Stufen, die auf `surface-field` hell nicht zu sehen sind (`docs/skalen.md` „Knöpfe im Feld zeigen eine Stufe kräftiger“). Nicht am deaktivierten Knopf und nicht in der Wurzel mit `aria-disabled="true"` |
| Entfernen im Wert-Chip | liegt auf der Pille, nicht auf dem Feld: beim Zeigen **und** beim Drücken `--tl-surface-interactive-active` — die einzige Stufe, die sich auf allen 14 Pillenflächen abhebt (die neutrale Pille ist selbst `--tl-surface-interactive-strong`). Keine kräftigere Drücken-Stufe. Nicht am deaktivierten Knopf |
| Pfeil | Quadrat `--tl-size-control-sm`, Ecke `--tl-radius-sm`, das Icon mittig; Übergang der Fläche `--tl-duration-fast`, `--tl-easing-standard`. Er bleibt `aria-hidden` und ohne Fokus; der Klick trifft die Wurzel |
| Ziehgriff, Pfeil, Icon eines Vorschlags | `--tl-icon-secondary` |
| Beschreibung eines Vorschlags | `--tl-text-secondary` |
| Ziehgriff im Wert-Chip | Der Chip-Griff ist ein Knopf (`useListReorder`, Alt + Pfeiltaste): `tl-button--icon --sm --ghost` und derselbe Kreis wie das Entfernen (Durchmesser, `--tl-radius-round`, Zeigen und Drücken `--tl-surface-interactive-active`); am Anfang der Pille trägt der Chip dieselbe Lücke `--tl-space-2xs` / 2 als Innenabstand wie am Ende |
| Gezogen, Einfügemarke | aus `drag.css` (`drag.contract.md`); `tl-select__values` trägt `data-tl-axis="horizontal"`, die Marke steht links oder rechts |
| Popup | aus `tl-popover` (`popover.contract.md`): Fläche, Schatten, Ebene, Ecke, Rand, Innenabstand, Text; `tl-select__popup` setzt nur Spalte und Höhe |
| Popup-Höhe | höchstens 8 × `--tl-size-row` + `--tl-size-control` + 2 × `--tl-space-xs` (acht Optionen und das Suchfeld) |
| Suchfeld | ein `tl-field`; Abstand zur Liste `--tl-space-xs` |
| Option | Höhe `--tl-size-row` (als `min-height`), Innenabstand `--tl-space-control-x`, Ecke `--tl-radius-sm`, Lücke `--tl-space-xs`; beim Zeigen `--tl-surface-interactive-hover` |
| hervorgehobene Option (Tastaturposition) | Fläche `--tl-surface-interactive-strong`; den Fokusring innen zeichnet `base.css` am `::after` der Option (der eine Ring des Pakets, kein eigener); Zeigen bleibt `--tl-surface-interactive-hover`; Markenton und Kante heißen im Paket „gewählt“, die Wahl ist der Haken |
| markierte Option (`multiSelect`) | Fläche `--tl-surface-selected`, Kante `--tl-border-selected` (innerer Schatten `--tl-border-width-accent` an der Anfangsseite) wie die Auswahl in Liste und Baum, dazu der Haken; beim Zeigen `--tl-surface-selected-hover`. Die Fläche gewinnt gegen die der Hervorhebung, deren Ring bleibt: hervorgehoben und markiert sind zugleich zu sehen |
| Status (Laden, keine Treffer, Ladefehler, Anzahl der Markierten) | eine `tl-status`-Zeile, siehe `status.contract.md` |
| Trefffläche im Chip auf Finger-Geräten | Griff und Entfernen tragen die Trefffläche `--tl-size-touch-target` (Vertrag des Buttons), aber nur bis an den Rand der Pille (`--tl-border-width-sm` plus `--tl-space-chip-inset`) und nicht über die Beschriftung; ebenso das Entfernen der Filterkapsel (`tl-chip__remove`). Ein Tipp auf Beschriftung oder Feld entfernt keinen Wert |

Schrift: Klasse `.tl-type-body` an Wurzel, Suchfeld und Liste, `.tl-type-label` an Pill und Wert-Chip, von
außen gesetzt; `tl-select` hat keine Schriftregel. Laden, keine Treffer und Ladefehler sind eine
`tl-status`-Zeile; deren Farben halten am Gate 4,5 auf `surface-overlay`.

## Attribute

| Attribut | Wann |
|---|---|
| `role="combobox"` | an der Wurzel `tl-field tl-select`, mit `tabindex="0"`. |
| `aria-expanded` | an der Wurzel: `"true"`, solange das Popup offen ist. |
| `aria-haspopup="listbox"` | an der Wurzel. |
| `aria-controls` | an Wurzel und Suchfeld: die Id der Liste, solange sie offen ist. |
| `aria-activedescendant` | am Suchfeld: die Id der hervorgehobenen Option. |
| `role="listbox"` | an `tl-select__list`. |
| `role="option"` | an jeder `tl-select__option`. |
| `aria-multiselectable="true"` | an `tl-select__list` einer Mehrfachauswahl. |
| `aria-selected` | an jeder `tl-select__option`: `"true"` an der gewählten Option einer Einfachauswahl (mit Haken) und an den markierten Optionen einer Mehrfachauswahl (mit Haken, Markenton und Kante), sonst `"false"`. Die Liste einer Einfachauswahl führt alle Optionen; die einer Mehrfachauswahl nur die ungewählten, das Gewählte steht als Wert-Chip in der Wurzel, im kompakten Feld im Popup über der Liste. Markiert gehört noch nicht zum Wert: erst `Enter` oder das Verlassen des Popups übernimmt die markierten Optionen. Hervorgehoben ist nicht gewählt (#29859). |
| `data-tl-state="highlighted"` | an der hervorgehobenen Option (Tastatur oder Zeiger). Die Tastaturposition ist Fokus, nicht Auswahl: Fläche `--tl-surface-interactive-strong`, dazu der Fokusring innen, den `base.css` am `::after` der Option zeichnet (Gate 3,0 `focus-ring` auf `surface-interactive-strong`); sie trägt weder Markenton noch Kante, die Wahl zeigt der Haken. |
| `data-tl-state="dragging"` | am Wert-Chip, der gerade gezogen wird; die Optik zeichnet `drag.css`. |
| `data-tl-state="drop-before"` / `"drop-after"` | am Wert-Chip, vor bzw. hinter dem der gezogene landet; die Optik zeichnet `drag.css`. |
| `role="group"` | an `tl-select__chosen`, benannt wie das Feld; an jeder `tl-select__group`, benannt über `aria-labelledby` von ihrer Überschrift. |
| `role="presentation"` | an `tl-select__group-label`: die Überschrift ist keine Option; Hervorhebung, Tippen eines Anfangs und Markieren überspringen sie. |
| `data-tl-axis="horizontal"` | an `tl-select__values` bzw. `tl-select__chosen`: die Wert-Chips stehen nebeneinander, die Einfügemarke links oder rechts. |
| `aria-invalid="true"` | `hasError`, an der Wurzel. Das CSS von `tl-field` liest es selbst. |
| `data-tl-state="warning"` | `hasWarnings && !hasError`, an der Wurzel. Der Fehler verdrängt die Warnung. |
| `aria-required="true"` | `mandatory`, an der Wurzel. |
| `aria-busy="true"` | am `tl-progress` im `tl-status`, solange `optionsLoaded: false`. |
| `role="alert"` | am `tl-status` des Ladefehlers; darin ein Link „Erneut versuchen“. |
| `role="status"`, `aria-live="polite"` | am `tl-status` unter der Liste einer Mehrfachauswahl, solange Optionen markiert sind: „{0} markiert“, gezählt auch die gerade weggefilterten. |
| `aria-label` | an Entfernen- und Löschen-Knopf, am Ziehgriff, am Suchfeld. |
| `aria-disabled="true"` | `state.disabled`, wie beim Button. Die Wurzel ist ein `div` und kennt `:disabled` nicht: sie trägt `aria-disabled="true"` und `tabindex="-1"`, öffnet kein Popup und zeigt weder Entfernen- noch Löschen-Knopf. Offen: `aria-disabled` bekommt in dieser Welle keine Regel. |
| `:focus-visible` | den Ring liefert `base.css`; Wurzel und Suchfeld setzen und entfernen keinen Fokusstil. |

Bei `editable: false` rendert kein Combobox, sondern der Lesewert (`tl-field-value`, siehe
`field.contract.md`): jeder Wert als Text oder als `tl-pill` seiner `colorRole`, Werte mit `link` als
`a`, der `goto` sendet.

Klassen:

| Klasse | Element |
|---|---|
| `tl-select` | die Wurzel, zusammen mit `tl-field` |
| `tl-select__values` | `span` um Platzhalter, Einzelwert oder Wert-Chips |
| `tl-select__values--line` | an `tl-select__values` im kompakten Feld mit Mehrfachwahl (in der Tabellenzelle gilt dasselbe ohne die Klasse): die Werte als Lesewerte (`tl-field-value`, `tl-select__separator`) in einer Zeile, die mit Ellipse endet |
| `tl-select__placeholder` | `span` mit `emptyOptionLabel` |
| `tl-select__value` | `span` um den gewählten Einzelwert: Text oder `tl-pill` |
| `tl-select__values-heading` | `span` mit der Überschrift einer Gruppe gewählter Werte (`groups`) und „: “, in `tl-select__values-lead` vor dem ersten Wert ihrer Gruppe – im Lesewert wie vor den Chips des bearbeiteten Felds und in `tl-select__chosen`; `--tl-text-secondary`. Die Werte ohne Gruppe stehen zuletzt, ohne Überschrift |
| `tl-select__values-lead` | `span`, die Einheit aus `tl-select__values-heading` und dem ersten Wert (Lesewert) oder ersten Chip der Gruppe: bricht nicht um (`inline-flex`, `nowrap`, Abstand `--tl-space-2xs`), so steht eine Überschrift nie allein am Zeilenende. In einer Zeile (`tl-select__values--line`, Tabellenzelle) löst sie sich auf (`display: contents`). Die Gruppe ohne Überschrift hat keine |
| `tl-select__values-break` | `span` „; “ zwischen zwei Gruppen gewählter Werte: in der Liste mit Platz ein Zeilenumbruch (`flex-basis` 100 %, Höhe 0, Text verborgen), in einer Zeile (`tl-select__values--line`, Tabellenzelle) der Text im Fluss. Mit ihm hat die Liste den Takt einer Reihe Chips: jede Zeile mindestens `--tl-size-control-sm` hoch, Inhalt mittig, `--tl-space-2xs` zwischen zwei Zeilen; im Formular steht die erste Zeile mittig auf `--tl-size-control`, auf der Linie des Labels |
| `tl-select__separator` | `span` mit „, “ zwischen zwei schreibgeschützten Werten, die beide Text sind (keine Pill); folgt dem Wert davor ohne Spalt, der Spalt der Reihe steht danach |
| `tl-select__chip` | der Wert-Chip bei `multiSelect`: eine `tl-pill` mit dieser Klasse, darin Label und Entfernen-Knopf |
| `tl-select__drag-handle` | Ziehgriff im Wert-Chip, nur bei `customOrder`: ein `button type="button"` mit `tl-button--icon --sm --ghost` vor dem Label |
| `tl-select__controls` | `span` um Löschen-Knopf und Pfeil; Entfernen- und Löschen-Knopf sind `button type="button"` mit `tl-button--icon` (oben) |
| `tl-select__arrow` | `span` mit `aria-hidden="true"` um das Pfeil-Icon: das Quadrat, das beim Zeigen die Fläche trägt |
| `tl-select__popup` | das schwebende Popup, zusammen mit `tl-popover` |
| `tl-select__chosen` | `div` um die Wert-Chips im Popup des kompakten Felds, vor der Suchgruppe |
| `tl-select__search-group` | `span.tl-field-group` um Lupe und Suchfeld; trägt den Abstand zur Liste |
| `tl-select__search` | das Suchfeld, zusammen mit `tl-field` |
| `tl-select__list` | die Liste, `role="listbox"` |
| `tl-select__option` | eine Option, `role="option"` |
| `tl-select__group` | `div` um die Optionen einer Gruppe mit Überschrift (`groups`), `role="group"` in der Liste; die Optionen der letzten Gruppe ohne Überschrift stehen ohne sie am Ende. Eine Gruppe, deren Optionen die Suche alle ausblendet, fehlt samt Überschrift. Abstand zur Gruppe davor `--tl-space-xs` |
| `tl-select__group-label` | die Überschrift einer Gruppe, erstes Kind ihrer `tl-select__group`, mit `tl-type-label`; `--tl-text-secondary`, Innenabstand `--tl-space-2xs` × `--tl-space-control-x` |
| `tl-select__option-check` | der Haken der gewählten Option einer Einfachauswahl und der markierten Optionen einer Mehrfachauswahl, am Zeilenende (`ThemeIcon` `ICON_CONFIRM` in `tl-icon-sm`) |
| `tl-select__option-icon` | das Icon eines Vorschlags des Teils `Listbox` vor der Beschriftung, in `tl-icon-sm` mit `aria-hidden="true"`; in `--tl-icon-secondary`. Fehlt ohne Icon |
| `tl-select__option-text` | an einem Vorschlag mit Beschreibung: `span` um `tl-select__option-label` und `tl-select__option-description`, die untereinander stehen, `--tl-space-2xs` darüber und darunter |
| `tl-select__option-label` | die Beschriftung eines Vorschlags mit Beschreibung; sie bricht um. Ohne Beschreibung steht die Beschriftung als Text in der Option |
| `tl-select__option-description` | die zweite Zeile eines Vorschlags unter der Beschriftung, mit `tl-type-label`, `aria-hidden="true"` und einer `id`, auf die `aria-describedby` der Option zeigt: sie beschreibt die Option und gehört nicht zu ihrem Namen. In `--tl-text-secondary`, bricht um, höchstens `--tl-size-popover-content-max` breit |
| `tl-status` | Laden, keine Treffer, Ladefehler, Anzahl der Markierten |

Symbole (Pfeil, Löschen, Entfernen, Suche, Ziehgriff) sind `ThemeIcon` in `tl-icon-sm`. Das Control
setzt feste ThemeImages (`css:fa-solid fa-chevron-down` / `fa-chevron-up`, `fa-xmark`,
`fa-magnifying-glass`, `fa-grip-vertical`), wie `TLValueList` — sie kommen nicht aus dem Theme.

Leser auch `TLValueList` (`value-list.contract.md`): der Trenner „, “ zwischen lesenden Werten ist
`tl-select__separator`.

Leser auch `ReactCompactFieldControl` (`compact-field.contract.md`): der Öffner des bearbeitbaren Compact field
(`tl-compact-field__opener`) ist ein Knopf im Feld wie die Knöpfe in `tl-select__controls` und zeigt Zeigen und Drücken
mit derselben Regel (ein Selektor, zwei Leser).

## Konformität

Eine Komponente besteht den Vertrag, wenn sie im Specimen-Harness des Pakets für jeden Zustand oben
das jeweilige Attribut trägt, die Hervorhebung allein über `data-tl-state` und `aria-activedescendant`
ausdrückt, jede Option der Liste mit `aria-selected="false"` führt, die Tastatur wie oben bedient, den Treffer in der kräftigen Variante der Typo-Klasse seines Trägers zeigt, der Fehler die
Warnung verdrängt, bei `editable: false` kein Combobox rendert und im Klassen-Gate keine Klasse ohne
`tl`-Präfix hinterlässt. Der Test dazu folgt mit der ersten Kundenkomponente; bis dahin gilt dieser
Text.
