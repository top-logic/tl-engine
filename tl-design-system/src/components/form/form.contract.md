# Vertrag: Formular

Eine Kundenkomponente, die unter einem der TopLogic-Namen `TLFormField`, `TLFormGroup`, `TLFormLayout`
oder `TLFieldList` registriert ist (Stufe C der Spec), bekommt vom Server den Zustand unten, löst die
genannten Aktionen aus und trägt die genannten Attribute. TopLogic garantiert dann Funktion, Tastatur und
Fokus — nicht das Aussehen. Wer ins Bild passen will, liest die Tokens. Der Feldrahmen `tl-form-field`
legt Label, Eingabe und Meldungen um jedes Eingabefeld (`field.contract.md`, `choice.contract.md`); die
Eingabe selbst sitzt im Element `tl-form-field__input`.

## Zustand

Vom Server über `useTLState()`, aus `ReactFormFieldChromeControl`, `ReactFormGroupControl`,
`ReactFormLayoutControl` und `ReactFieldListControl`.

`TLFormField`:

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `label` | string | Text der Beschriftung: das `label` `tl-form-field__label-text`, das per `for` auf die Eingabe zeigt. |
| `required` | boolean | Pflichtfeld: Stern `tl-form-field__required` (`aria-hidden`) an der Beschriftung, die Eingabe trägt `aria-required="true"`. Im Lesemodus kein Stern. |
| `error` | string, optional | Text des Fehlers, `null` ohne Fehler: `tl-form-field__message` mit `role="alert"`. |
| `errorIcon` | string, optional | Kodiertes ThemeImage vor dem Fehlertext (`ThemeIcon` in `tl-icon-sm`). |
| `warnings` | Liste von string, optional | Warnungen, nur ohne Fehler: jede Warnung ist ein eigenes `tl-form-field__message` mit `aria-live="polite"`, mit Icon und Text. |
| `warningIcon` | string, optional | Kodiertes ThemeImage vor jeder Warnung. |
| `helpText` | string, optional | Hilfetext: ein Hilfeknopf (`tl-button tl-button--ghost tl-button--sm tl-button--icon tl-form-field__help`, Glyphe `bi bi-info-circle` — dieselbe wie das Info-Icon, `EXPLANATION_ICON` —, Name „Hilfe“) in der Beschriftung blendet `tl-form-field__help-text` ein und aus. Sein Tooltip ist die Erklärung des Felds (`hasTooltip`, `tooltipText`, sonst der Hilfetext), nicht sein Name. |
| `hasTooltip` | boolean | Die Erklärung des Felds ist ein reicher Tooltip, den der Server unter dem Schlüssel `tooltip` hält: an der Beschriftung, am Hilfeknopf und am Info-Icon. |
| `tooltipText` | string, optional | Schlichter Text als Erklärung des Felds, an denselben Stellen; der reiche Tooltip geht vor. |
| `dirty` | boolean | Das Feld ist geändert: `data-tl-state="dirty"` an der Wurzel, der Punkt `tl-form-field__dirty` erscheint. |
| `labelPosition` | string, optional | `side`, `top`, `after` oder `hidden`; fehlt er (`null`), gilt die Lage des Layouts. Klassen `tl-form-field--side`, `--top`, `--after`, `--hidden`. |
| `fullLine` | boolean | Das Feld füllt die ganze Zeile des Rasters: `tl-form-field--full`. |
| `visible` | boolean | Ob das Feld sichtbar ist. `false`: es bleibt im DOM, aber nicht zu sehen, damit das Kind seine Verbindung hält. |
| `field` | Kinddeskriptor | Das Eingabe-Control. |
| `resetLabel` | string, optional | Das Feld hält einen eingegebenen Wert, der einen geerbten verdeckt: ein Knopf (`tl-button tl-button--ghost tl-button--sm tl-button--icon tl-form-field__reset`, Glyphe `fa-solid fa-rotate-left`, Name `resetLabel`) am Ende von `tl-form-field__input` (dann `tl-form-field__input--resettable`) entfernt ihn. Für jede Art Eingabe, auch eine ohne leeren Zustand. Leeren und Zurücksetzen tun hier dasselbe, darum steht nur einer der Knöpfe: solange das Feld zurücksetzt, lässt die Eingabe ihren Löschknopf weg (`useFieldOffersReset`; Text, Zahl, Passwort, Datum, Auswahl), im Formular wie in der Tabellenzelle. Was einen einzelnen Wert entfernt (Chip, Zeile, Bild) oder im Popup „keinen Wert“ wählt, bleibt. Im Lesemodus kein Knopf. |
| `compact` | boolean | Kompakt: das Feld nimmt neben und unter der Eingabe keinen Platz (`tl-form-field--compact`, etwa in einer Tabellenzelle). Keine sichtbare Beschriftung wie bei `hidden`, kein Stern, kein Geändert-Punkt, keine Hilfe. Fehler oder Warnungen stehen nicht als Zeilen unter der Eingabe, sondern als Marke `tl-form-field__marker` auf der oberen Ecke am Ende (siehe unten). Der Zurücksetzknopf bleibt. |
| `discardInput` | boolean, optional | Das Feld zeigt eine abgelehnte Eingabe, die Escape verwirft: Die Taste sendet `discardInput`, das Feld zeigt wieder seinen Wert, ohne Fehler, und behält den Fokus. Eine offene Liste oder ein offenes Popover des Feldes nimmt Escape zuerst. Ohne abgelehnte Eingabe bleibt Escape dem, was das Feld umgibt. |

Die Marke eines kompakten Felds ist ein Knopf (`tl-button tl-button--ghost tl-button--sm tl-button--icon
tl-form-field__marker`, Glyphe `errorIcon` oder `warningIcon`, Name „Fehler anzeigen“ / „Warnungen anzeigen“,
`data-tl-state="error"` oder `"warning"`), auf der oberen Ecke am Ende: bündig mit der Oberkante des Felds und zur
Hälfte über dessen Ende hinaus, damit sie keinen Inhalt der Eingabe verdeckt und eine Tabellenzelle, die oben und unten
beschneidet, sie nicht abschneidet. Das kompakte Feld nimmt die volle Breite seines Platzes, wie die Eingabe allein. Zeigen zeigt die Meldungen als Tooltip; Drücken (Klick, Tippen, Enter, Leertaste) öffnet sie in einem
Popover `tl-popover tl-form-field__messages` (`aria-expanded`, `aria-controls` am Knopf), das Escape und ein Drücken
außerhalb schließen. Die Meldungen stehen außerdem unsichtbar (`tl-visually-hidden`, mit `role="alert"` bzw.
`aria-live="polite"`) im Feld und beschreiben die Eingabe (`aria-describedby`) wie sonst.

Die Lage `hidden` zeigt keine Beschriftung, hält den Text aber in `tl-visually-hidden`, damit die Eingabe
ihren Namen behält. Hat das Feld eine Erklärung (`hasTooltip`, `tooltipText` oder `helpText`), steht am Ende von
`tl-form-field__input` (dann `tl-form-field__input--explained`) das Info-Icon `tl-form-field__info` (Glyphe
`bi bi-info-circle`, Name „Hilfe“, die Erklärung als Tooltip): im Bearbeiten-Modus mit `helpText` ein Hilfeknopf
wie in der Beschriftung, der `tl-form-field__help-text` ein- und ausblendet, sonst ein Bild (`role="img"`). Ein
kompaktes Feld zeigt kein Info-Icon. Die Lage `after` setzt die Eingabe (Kästchen, Schalter) vor die Beschriftung.

Ein Feld liegt oben in seiner Zeile des Rasters: ist ein Nachbar in derselben Zeile höher, bleiben
Beschriftung und Eingabe auf der Linie der anderen Felder, statt sich über dessen Höhe zu verteilen.

Der Feldrahmen hat keinen Schlüssel `disabled`; inaktiv ist das Eingabe-Control selbst
(`state.disabled`, `field.contract.md`). Schreibgeschützt ist etwas anderes: das Feld zeigt den Lesewert
`tl-field-value`, und das Layout nimmt im Lesemodus die Meldungen und den Stern weg.

`TLFormGroup`:

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `headerControl` | Kinddeskriptor, optional | Das Control der Überschrift, in `tl-form-group__title`. |
| `headerActions` | Liste von Kinddeskriptoren | Knöpfe neben der Überschrift, in `tl-form-group__actions`. |
| `collapsible` | boolean | Die Gruppe lässt sich einklappen: ein `tl-toggle` steht in der Kopfzeile. |
| `collapsed` | boolean | Die Gruppe ist eingeklappt: `aria-expanded="false"` am Knopf, `hidden` am Körper `tl-form-group__body`. |
| `border` | string | `none`, `subtle` oder `outlined`; bildet sich ab auf: keine Klasse, `tl-form-group--separator`, `tl-form-group--outlined`. |
| `fullLine` | boolean | Die Gruppe füllt alle Spalten des umgebenden Rasters: `tl-form-group--full`. |
| `children` | Liste von Kinddeskriptoren | Die Felder und Untergruppen im Körper. |

`TLFormLayout`:

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `maxColumns` | number | Höchstzahl der Spalten des Rasters; sie ist Datenwert, das Control setzt sie inline (`grid-template-columns`). |
| `labelPosition` | string | `side`, `top` oder `auto` (das Layout wählt nach der Breite der angezeigten Spalten zwischen `side` und `top`: unter 400 px `top`); die Felder erben sie. |
| `readOnly` | boolean | Die Felder zeigen Werte: weder Pflichtstern noch Meldungen noch Hilfe. |
| `children` | Liste von Kinddeskriptoren | `TLFormGroup` oder `TLFormField`. |
| `noModelMessage` | string, optional | Hat das Formular kein Modell, steht an Stelle der Felder diese Meldung in `tl-form-layout__empty`; das Formular füllt dann den Platz, den es bekommt, und die Meldung steht in seiner Mitte. In der scrollenden Spalte gestapelter Bereiche (`split.contract.md`) ist es nur so hoch wie die Meldung. |

`TLFieldList`:

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `title` | string, optional | Überschrift: `tl-field-list__title`. |
| `fields` | Liste von Kinddeskriptoren | Die Felder, je in `tl-field-list__item` innerhalb von `tl-field-list__fields`. |

## Aktionen

| Auslöser | Aktion |
|---|---|
| Klick auf den Einklappknopf (`tl-toggle`) | `sendCommand('toggleCollapse')`; der Server kehrt `collapsed` um. |
| Klick auf die Beschriftung | Fokus in die Eingabe (oder Umschalten des Kästchens); keine Server-Aktion. |
| Klick auf den Hilfeknopf oder das Info-Icon im Bearbeiten-Modus | blendet `tl-form-field__help-text` im Client ein oder aus; keine Server-Aktion. |
| Klick auf den Zurücksetzknopf | `sendCommand('resetValue')`; der Server entfernt den eingegebenen Wert, der geerbte gilt wieder. |

## Tokens

| Teil | Token |
|---|---|
| Label-Spalte der Seitenlage | `--tl-size-field-label-min` bis `--tl-size-field-label-max` als `minmax(…)`, danach die Eingabe `minmax(0, 1fr)` |
| Abstände | `--tl-space-2xs` (Raster im Feld, Gruppen der Meldung), `--tl-space-xs`, `--tl-space-sm` (Spaltenabstand, Gruppen, Feldliste), `--tl-space-md` (Layout, Innenabstand der umrandeten Gruppe), `--tl-space-lg` (Innenabstand der Meldung ohne Modell) |
| Höhe von Beschriftung und Kopfzeile | `--tl-size-control` (folgt der Dichte) |
| Lesewert im Feld | Mindesthöhe `--tl-size-control`, auch die Lesewert-Liste `tl-select__values` (mittig): die Zeile springt nicht zwischen bearbeitbar und schreibgeschützt |
| Kästchen und Schalter im Feld | ohne eigene Beschriftung, bearbeitbar wie schreibgeschützt: mittig in einer Zeile von `--tl-size-control`, auf der Mitte des Labels (nicht im kompakten Feld) |
| Beschriftung | Text `--tl-text-secondary`; Pflichtstern `--tl-status-error-text` |
| Geändert-Punkt | Größe `--tl-size-indicator`, Form `--tl-radius-round`, Fläche `--tl-surface-brand` |
| Fehler / Warnung | Text `--tl-status-error-text` / `--tl-status-warning-text` |
| Marke (kompakt) | Größe `--tl-size-icon-sm`, rund (`50%`, eine Form), Fläche `--tl-surface-field`, beim Zeigen `--tl-surface-interactive-hover`; Glyphe `--tl-status-error-text` / `--tl-status-warning-text` |
| Meldungs-Popover (kompakt) | aus `tl-popover`; Abstand `--tl-space-2xs`, höchste Breite `--tl-size-popover-content-max`, Text `--tl-status-error-text` / `--tl-status-warning-text` |
| Hilfeknopf, Info-Icon | `--tl-icon-secondary`, unter dem Zeiger `--tl-icon-primary`; das Info-Icon in der Fläche `--tl-size-control-sm`, Abstand zur Eingabe `--tl-space-2xs` |
| Info-Icon der Ansicht (`span.tl-form-field__help`, `role="img"`) auf reinen Finger-Geräten | eine unsichtbare Trefffläche von `--tl-size-touch-target` um seine Mitte wie der Hilfeknopf; zur Seite nicht, wo ein Nachbar steht |
| Hilfetext | `--tl-text-helper` |
| Gruppe, Trennlinie | `--tl-border-separator`, Breite `--tl-border-width-sm` |
| Gruppe, umrandet | Rand `--tl-border-control` (er begrenzt ein Bedienfeld), Ecke `--tl-radius-md` |
| Kopfzeile, Überschrift | Text `--tl-text-primary` |
| Einklappknopf | aus `tl-toggle` (`toggle.contract.md`) |
| Feldliste | Überschrift `--tl-text-primary` mit Linie `--tl-border-separator` |
| leeres Formular | `--tl-text-secondary` |

Schrift setzt das Control von außen: `tl-type-label` an der Beschriftung und den Meldungen,
`tl-type-heading-sm` an Gruppen- und Listentiteln, `tl-type-body` an den Eingaben.

## Attribute

| Attribut | Wann |
|---|---|
| `data-tl-state="dirty"` | `dirty`, an der Wurzel `tl-form-field`. Der Punkt ist `aria-hidden="true"`. |
| `aria-required="true"` | `required`, an der Eingabe; der sichtbare Stern ist `aria-hidden="true"`. |
| `role="alert"` | `error`, an `tl-form-field__message`. |
| `aria-live="polite"` | `warnings`, je Warnung an einem eigenen `tl-form-field__message`. Der Fehler verdrängt die Warnung: steht ein Fehler, rendert keine Warnung. |
| `aria-invalid="true"` | `hasError` an der Eingabe — das Feld zeichnet den Rand selbst (`field.contract.md`). |
| `aria-expanded` | am Einklappknopf `tl-toggle`: `true` offen, `false` eingeklappt; dazu `aria-controls` auf den Körper. |
| `hidden` | am `tl-form-group__body`, wenn `collapsed`. |
| `:focus-visible` | den Ring liefert `base.css`; das Formular setzt und entfernt keinen Fokusstil. |

Im Lesemodus (`readOnly`) weder Pflichtstern noch Meldungen noch Hilfe. Fehler verdrängt Warnung.

Klassen:

| Klasse | Element |
|---|---|
| `tl-form-field` | Wurzel des Feldrahmens; `--side`, `--top`, `--after`, `--hidden`, `--full`, `--compact` (dazu immer `--hidden`; Bezugsrahmen der Marke) |
| `tl-form-field__label` | `div` um Beschriftung, Stern, Punkt und Hilfeknopf; kein `label`, denn ein `button` darf nicht in einem `label` stehen und fließt sonst in den Namen der Eingabe |
| `tl-form-field__label-text` | das `label for="…"` mit dem Beschriftungstext, bricht um; ein Wort, das breiter ist als die Spalte, wird getrennt |
| `tl-form-field__required` | der Pflichtstern, `aria-hidden="true"`, im `tl-form-field__label` neben dem Text |
| `tl-form-field__dirty` | der Geändert-Punkt, `aria-hidden="true"`, nur sichtbar unter `data-tl-state="dirty"` |
| `tl-form-field__input` | der Platz der Eingabe; trägt `tl-type-body`, die Schrift, die ein Lesewert darin erbt (`field.contract.md`) |
| `tl-form-field__message` | der Fehler oder je eine Warnung |
| `tl-form-field__help` | der Hilfeknopf in der Beschriftung, auch das Icon im Info-Icon |
| `tl-form-field__info` | das Info-Icon eines Felds ohne sichtbare Beschriftung; steht am Ende von `tl-form-field__input--explained` |
| `tl-form-field__reset` | der Knopf, der den eingegebenen Wert entfernt; steht am Ende von `tl-form-field__input--resettable` |
| `tl-form-field__help-text` | der Hilfetext |
| `tl-form-field__marker` | die Marke des kompakten Felds, ein Icon-Knopf auf der oberen Ecke am Ende; auf reinen Finger-Geräten ohne vergrößerte Trefffläche (`within 0`): jede größere läge über der Eingabe oder dem, was über dem Feld steht |
| `tl-form-field__messages` | das Popover der Marke mit je einem `tl-form-field__message` |
| `tl-form-group` | Wurzel der Gruppe; `--separator`, `--outlined`, `--full` |
| `tl-form-group__header`, `__title`, `__actions`, `__body` | Kopfzeile (darin der Einklappknopf `tl-toggle`), Überschrift, Knöpfe, Körper; die Felder stehen unmittelbar im Körper, Gruppe und Körper sind Subgrids und behalten die Spalten des Layouts |
| `tl-form-layout` | das Raster; `--fill` für ein Formular mit füllender Region; Element `__empty` |
| `tl-field-list` | die Feldliste; Elemente `__title`, `__fields`, `__item` |

Der Einklappknopf ist ein `tl-toggle`: ein `button type="button"` mit `aria-label`, sein Chevron ein
Icon `tl-icon-sm`, das rechts (zu) zeigt und bei `aria-expanded="true"` nach unten dreht. Zustände sind Attribute, nie Klassen: `--dirty`, `--collapsed`, `--error`,
`--warning` und `--readonly` gibt es nicht.

## Konformität

Eine Komponente besteht den Vertrag, wenn sie im Specimen-Harness des Pakets für jeden Zustand oben das
jeweilige Attribut trägt, der Fehler die Warnung verdrängt, im Lesemodus weder Stern noch Meldung noch
Hilfe rendert, der Einklappknopf `aria-expanded` und der Körper `hidden` im Takt halten und im
Klassen-Gate keine Klasse ohne `tl-`-Präfix hinterlässt. Der Test dazu folgt mit der ersten
Kundenkomponente; bis dahin gilt dieser Text.
