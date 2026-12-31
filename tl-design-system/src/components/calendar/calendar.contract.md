# Vertrag: Kalender

Termine in Tag, Arbeitswoche, Woche, Monat und Jahr (Spec 5c §3, V8, V24–V27); Leser ist `TLCalendar`
(`CalendarViewControl`). Ein Block `tl-calendar` für alle Ansichten. TopLogic garantiert Funktion, Tastatur, Fokus und
Ansage, nicht das Aussehen; wer ins Bild passen will, liest die Tokens.

## Zustand

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `granularity` | `DAY` \| `WORK_WEEK` \| `WEEK` \| `MONTH` \| `YEAR` | Die Ansicht; die gewählte trägt in der Ansichtswahl `aria-checked="true"`. |
| `title` | string | Der Titel des Zeitraums in `tl-calendar__title`. |
| `rangeStart`, `rangeEnd`, `anchor` | string | Der erste gezeigte Tag, der Tag nach dem letzten und der Bezugstag (`yyyy-MM-dd`). |
| `utcOffsets` | Liste | Die Abstände der Zeitzone des Kontos zu UTC, je `offset` (ms) und `from` (ms, ab wann er gilt): der jetzige ohne `from`, dann die nächsten Umstellungen. Damit liest der Client aus seiner Uhr, was es für den Benutzer jetzt ist: heute, die Jetzt-Linie (jede Minute neu), der Beginn des Anlegen-Felds und die Rollmarke des Zeitrasters. |
| `firstDayOfWeek` | number | Erster Wochentag (0 = Sonntag). |
| `dayStartHour`, `dayEndHour` | number | Die Arbeitszeit (`tl-calendar__work`). |
| `nonWorkingDays` | Liste | Arbeitsfreie Wochentage: `data-tl-state~="nonworking"`. |
| `locale` | string | Sprache für Datum, Uhrzeit und die Namen der Tage. |
| `editable` | boolean | Termine lassen sich anlegen (Zeiger, „+“), verschieben und in der Länge ändern (Zeiger); ohne sie fehlt das „+“. |
| `events[]` | Liste | je Termin `id`, `start`, `end`, `allDay`, `title`, `tooltip`, `category`, `color`, `selected`, `movable`, `resizable`, `locked`. |
| `events[].locked` | boolean | Der Termin lässt sich nicht auswählen (`<selectable>` am `<calendar>`): `data-tl-state~="locked"`, kein `aria-selected`; fehlt an jedem anderen Termin. Verschieben und Länge ändern folgen allein `movable` und `resizable`. |

**Zeitzone.** Alle Tage und Zeiten sind die der Uhr in der Zeitzone des Kontos, ohne Angabe einer Zone: Tage als
`yyyy-MM-dd`, `start` und `end` eines Termins als `yyyy-MM-ddTHH:mm` (Sekunden nur, wenn nötig). In derselben Form
gehen sie in den Aktionen zurück (`date`, `start`, `end`). Die Zeitzone des Browsers spielt keine Rolle. Welcher
Zeitpunkt gemeint ist, wenn eine Uhrzeit bei der Zeitumstellung fehlt oder doppelt vorkommt, entscheidet der Server.

## Aktionen

| Aktion | Auslöser |
|---|---|
| `navigate` | Heute, zurück, vor in der Leiste (`direction`: `TODAY`, `PREV`, `NEXT`) |
| `switchGranularity` | Wahl einer Ansicht im `tl-segmented` |
| `selectEvent` | Klick auf einen Termin; Enter oder Leertaste am fokussierten Termin; nicht an einem gesperrten Termin |
| `goto` | Tageskopf, Tageszahl im Monat, „+n weitere“, Tag des Mini-Monats (`DAY`); Titel des Mini-Monats (`MONTH`) |
| `moveEvent`, `resizeEvent` | Ziehen eines Termins bzw. seines Griffs (nur Zeiger) |
| `createSlot` | Enter im Feld des Platzhalters nach Ziehen über freie Zeit, Klick auf einen Tag (Zeiger) oder „+“ in der Leiste (auch Tastatur); ebenso ein Druck daneben, wenn ein Titel eingegeben ist (ohne Titel verschwindet der Platzhalter). Ein Druck auf den Platzhalter selbst behält ihn und den Fokus im Feld (23.10.) |

## Tastatur

| Taste | Wirkung |
|---|---|
| `Tab` | Leiste (Knöpfe, Ansichtswahl), dann je Raster: Tagesköpfe, eine Termin-Liste je Raster (ein Tab-Halt); im Monat die Tage (ein Tab-Halt), die Termin-Liste, dann „+n weitere“ |
| Pfeiltasten in einer Termin-Liste | nächster, vorheriger Termin in der Reihenfolge der Zeit (`useRovingFocus`, im Zeitraster `linear`) |
| `Enter`, Leertaste am Termin | wählt ihn (`selectEvent`); an einem gesperrten nichts |
| `Home`, `End` im Mini-Monat | erster, letzter Tag der Woche, auch wenn er zum Nachbarmonat gehört |
| Pfeiltasten in den Tagen des Monats und im Mini-Monat | nächster Tag, Woche darüber und darunter; die Tage sind ein Tab-Halt — heute, wo es zu sehen ist (im Mini-Monat nur im eigenen Monat), sonst der Erste des Monats |
| Bild auf, Bild ab, Pfeil über den Rand in einem blätternden Mini-Monat | der Nachbarmonat; der Zieltag bekommt den Fokus |
| `Enter` an einem Tag | öffnet ihn (`goto`) |
| Pfeiltasten in der Ansichtswahl | wie `tl-segmented` (`choice.contract.md`) |
| `Enter` im Anlegen-Feld | legt den Termin an (`createSlot`) |
| `Enter`, Leertaste am „+“ | öffnet das Anlegen-Feld für eine Stunde: heute, wo es gezeigt ist (nächste volle Stunde, spätestens 23:00), sonst am ersten gezeigten Tag ab `dayStartHour`; im Monat in der Tageszelle (heute, sonst der Erste), im Jahr erst `goto` in den Monat (`MONTH`); ein offenes Feld mit Titel wird dabei angelegt |
| `Escape` im Anlegen-Feld | verwirft nur den Platzhalter, über `useStandaloneKeyboardScope` (der Dispatcher); ein umgebendes Fenster bleibt offen |

Verschieben und Länge ändern sind Zeiger-Bedienung, nicht Tastatur (Spec 5c §1); Anlegen geht auch über das „+“.

**Rollen.** Das Zeitraster rollt beim Öffnen, beim Wechsel der Ansicht und nach „Heute“ auf die Jetzt-Linie (ein Drittel der Höhe von oben), wo heute gezeigt ist, sonst auf den Beginn der Arbeitszeit oder den frühesten Termin, wenn der früher liegt; Blättern rollt nie. Das „+“ rollt auf seine Stunde, wenn sie außer Sicht ist. Beim ersten Anzeigen und beim Neuaufbau in einer anderen Anzeigeklasse rollt es danach so wenig wie nötig weiter, bis der gewählte Termin zu sehen ist; ab der nächsten Eingabe des Benutzers bleibt es, wo es ist.

## Semantik

| Element | Rolle und Attribute |
|---|---|
| Leiste | `tl-toolbar` mit `tl-calendar__toolbar`, `role="toolbar"`, Name `js.calendar.toolbar`; Heute, zurück, vor als Part `Button` (`toolbar.contract.md`); nach der Ansichtswahl in einer eigenen Gruppe „+“ (`js.calendar.newEvent`, nur `editable`); Ansichtswahl und „+“ stehen in `tl-calendar__actions`. Die Leiste bricht nach der Breite des Kalenders um, nicht nach der des Fensters: reicht eine Zeile nicht für den ganzen Text, gehen Ansichtswahl und „+“ zusammen in die zweite; bis `26rem` Breite (ein Telefon, ein schmaler Bereich) stehen die Knöpfe und „+“ in der ersten Zeile, darunter der Titel und die Ansichtswahl je in einer Zeile für sich, und die Ansichtswahl bricht zwischen den Ansichten um, statt ihre Namen zu kürzen |
| Ansichtswahl | `tl-segmented` mit `role="radiogroup"`, Name `js.calendar.view`; je Ansicht `tl-segmented__segment` mit `aria-checked` |
| Termin-Liste | `role="listbox"`, Name `js.calendar.events`; eine je Raster: `tl-calendar__events` in Ganztagszeile und Zeitraster, `tl-calendar__layer` im Monat. Sie enthält nur Termine — keine Tagesknöpfe, kein „+n weitere“, kein Anlegen-Feld |
| Tage des Monats | `tl-calendar__days` mit `role="group"`, Name: Monat und Jahr (Intl, `locale`) |
| Titel im Zeitraster | `tl-calendar__event-title` bricht um und endet auf einer ganzen Zeile mit „…“: `-webkit-line-clamp` aus der Höhe des Termins, nach den Zeilen, die über der Uhrzeit hineinpassen (Maße aus Innenabstand und Zeilenhöhen der Tokens, bei Dichtewechsel neu gelesen); passt keine ganze Zeile oder fehlt die Messung, bleibt er ungekürzt; ein schmaler Termin (`narrow`) hält eine Zeile |
| Termin | `tl-calendar__event` bzw. im Monat mit Uhrzeit `tl-calendar__chip`, `role="option"`, `aria-selected` (nicht an einem gesperrten Termin); Name: Zeit und Titel, ganztägig Titel und `js.calendar.allDay` |
| Tageskopf, Tageszahl im Monat, Titel und Tag des Mini-Monats | `button`, Name: das volle Datum (Intl, `locale`) bzw. der Monat |
| „+n weitere“ | `button`, Name: der sichtbare Text, dann „, “ und das volle Datum (der Name beginnt mit dem, was zu sehen ist) |
| Heute | `aria-current="date"` am Tageskopf, an der Tageszahl des Monats, am Tag des Mini-Monats |
| Anlegen-Feld | `textarea` mit `tl-field` und `tl-calendar__create` im Platzhalter-Termin, außerhalb jeder Termin-Liste: in der Ganztagszeile in Zeile 1 der Spalte seines Tags, im Zeitraster in einer `tl-calendar__lane` über den Spalten, im Monat in der Tageszelle; hat nach dem Öffnen den Fokus; ein langer Titel bricht um, Enter legt an statt umzubrechen |

## Klassen

| Klasse | Element |
|---|---|
| `tl-calendar` | die Wurzel, füllt ihren Behälter; benannter Größenbehälter `tl-calendar` (`container-type: inline-size`) für die Leiste |
| `tl-calendar__toolbar` | am `tl-toolbar` der Leiste |
| `tl-calendar__actions` | Ansichtswahl und „+“ in der Leiste, eine Einheit beim Umbruch |
| `tl-calendar__title` | der Titel, mit `tl-type-heading-sm`; endet mit Ellipse |
| `tl-calendar__body` | der Bereich unter der Leiste |
| `tl-calendar__events` | die Termin-Liste; nur Semantik, keine Box (`display: contents`) — im Zeitraster umschließt sie die Spalten, in der Ganztagszeile stehen ihre Termine im Raster von `tl-calendar__all-day-days` |
| `tl-calendar__time-grid` | das Zeitraster (Tag, Arbeitswoche, Woche) |
| `tl-calendar__gutter` | der Platz der Stundenspalte in Kopf und Ganztagszeile, `--tl-size-9` |
| `tl-calendar__head` | die Zeile der Tagesköpfe |
| `tl-calendar__day-head` | Tageskopf, `button` |
| `tl-calendar__weekday` | Wochentag im Tageskopf, `tl-type-label`, Großbuchstaben |
| `tl-calendar__day-number` | Tageszahl, `tl-type-heading-sm`; im Tageskopf `span`, im Monat `button` |
| `tl-calendar__all-day` | die Ganztagszeile |
| `tl-calendar__all-day-label` | „ganztägig“ in der Stundenspalte, mit `tl-calendar__gutter`, `tl-type-label`: rechtsbündig, `--tl-space-2xs` Abstand zu beiden Seiten; ein längeres Wort bricht nur an einer Trennstelle um (nach der Sprache des Dokuments oder an einem weichen Trennstrich der Übersetzung), nie mitten in einer Silbe |
| `tl-calendar__all-day-days` | die Tage der Ganztagszeile: Raster, Spaltenzahl inline; Termine und Anlegen-Feld darin nach Tag und Zeile (inline), jede Zeile so hoch wie ihr Inhalt — reichen sie nicht, rollt die Ganztagszeile |
| `tl-calendar__all-day-cell` | Zelle eines Tages in der Ganztagszeile: Rand und Klickfläche, in einer `tl-calendar__layer` unter den Terminen |
| `tl-calendar__scroll` | der Rollbereich der Stunden |
| `tl-calendar__time-body` | Stundenspalte und Tage; Höhe inline (24 × Stundenhöhe) |
| `tl-calendar__hours` | die Stundenspalte |
| `tl-calendar__hour` | Beschriftung einer Stunde, `tl-type-label`; Lage inline |
| `tl-calendar__columns` | die Tagesspalten; Spaltenzahl inline |
| `tl-calendar__column` | eine Tagesspalte |
| `tl-calendar__lane` | die Spur eines Tags in einer `tl-calendar__layer` über den Spalten; beginnt wie die Spalte nach ihrem Rand |
| `tl-calendar__work` | die Arbeitszeit in einer Spalte; Lage inline |
| `tl-calendar__hour-line` | Stundenlinie; Lage inline |
| `tl-calendar__now` | die Jetzt-Linie; Lage inline |
| `tl-calendar__event` | ein gefüllter Termin: im Zeitraster (absolut, Lage und Größe inline), in der Ganztagszeile, als Balken im Monat; `tl-type-label` |
| `tl-calendar__event-time` | die Zeit im Termin bzw. im Chip, `tl-type-label`; im Zeitraster unter dem Titel, mit Uhr-Icon (`tl-icon-glyph`) davor (wie macOS: worum es geht zuerst, die Zeit zeigt das Raster) |
| `tl-calendar__event-title` | der Titel im gefüllten Termin `tl-type-label-strong`, im Chip `tl-type-label` (der Chip ist nicht gefüllt, der Punkt trägt die Farbe); endet mit Ellipse |
| `tl-calendar__resize` | Griff zum Längenändern am unteren Rand (`--tl-space-xs` hoch) |
| `tl-calendar__create` | das Feld im Platzhalter beim Anlegen (mit `tl-field`), randlos auf der Fläche |
| `tl-calendar__month` | der Monat |
| `tl-calendar__month-head` | die Zeile der Wochentage |
| `tl-calendar__month-weekday` | ein Wochentag, `tl-type-label`, Großbuchstaben |
| `tl-calendar__month-body` | die Wochen: die Tage und die Schichten darüber |
| `tl-calendar__days` | die untere Schicht: die Tageszellen, sieben je Woche, `role="group"` |
| `tl-calendar__day` | eine Tageszelle des Monats |
| `tl-calendar__layer` | eine Schicht über einem Raster: im Monat eine Zeile je Woche (die Termin-Liste bzw. „+n weitere“), im Zeitraster die Spur des Anlegen-Felds, in der Ganztagszeile die Zellen unter den Terminen |
| `tl-calendar__overlay` | eine Woche einer Schicht: Balken und Chips bzw. „+n weitere“, Zeile und Spalte inline. Balken liegen in der obersten Zeile, die über alle ihre Tage frei ist, Chips in den obersten freien Zeilen ihres Tages; so viele Zeilen, wie die Woche hoch ist (gemessen aus `grid-auto-rows`, `row-gap`, `padding-block-start`), eine Zeile so hoch wie ein Balken (`size-6`). Deckt ein Tag einen verborgenen Termin, trägt seine letzte Zeile „+n weitere“, n zählt jeden verborgenen Termin, der den Tag deckt |
| `tl-calendar__chip` | Termin mit Uhrzeit im Monat, nicht gefüllt, `tl-type-label`: Punkt, Titel (nimmt den Platz, „…“), Beginn leise rechtsbündig (wie macOS) |
| `tl-calendar__chip-dot` | der Punkt in der Farbe des Termins |
| `tl-calendar__more` | „+n weitere“, `button`, `tl-type-label` |
| `tl-calendar__year` | das Jahr: Raster der Mini-Monate, jeder mit Rahmen |
| `tl-calendar__mini` | ein Mini-Monat: der Part `MonthGrid`, im Jahr und im Popover eines Datumsfelds |
| `tl-calendar__mini-title` | sein Name im Jahr, `button`, `tl-type-label-strong` |
| `tl-calendar__mini-head` | der Kopf eines blätternden Mini-Monats: zwei `tl-button` zum Nachbarmonat, dazwischen der Name |
| `tl-calendar__mini-name` | der Name mit Jahr in diesem Kopf, `aria-live="polite"`, `tl-type-label-strong` |
| `tl-calendar__mini-grid` | sein Raster, ein Tab-Halt; `role="group"` mit dem Monat als Name (ein Name braucht eine Rolle) |
| `tl-calendar__mini-weekday` | Wochentag, `tl-type-label` |
| `tl-calendar__mini-day` | Tag, `button`, `tl-type-label`; Termintag `tl-type-label-strong` |

Die Schrift setzen die Typo-Klassen im TSX; `calendar.css` setzt keine.

## Attribute

| Attribut | Wann |
|---|---|
| `aria-current="date"` | heute: Tageskopf, Tageszahl des Monats, Tag des Mini-Monats |
| `aria-selected="true"` | der gewählte Termin (`selected`) |
| `data-tl-state~="locked"` | ein Termin, der sich nicht auswählen lässt: der Chip zeigt beim Zeigen keine Fläche, der Zeiger bleibt der gewöhnliche (`cursor: default`); `aria-selected` fehlt, das heißt für Hilfstechnik: nicht auswählbar. Den Fokus nimmt er wie jeder andere |
| `data-tl-state~="movable"` | neben `locked` an einem Termin, der sich hier verschieben lässt: der Zeiger ist der Griff (`grab`) |
| `aria-pressed` | Tag eines Mini-Monats, in dem ein Tag gewählt wird: `true` am gewählten |
| `data-tl-role="category-N"` | Termin und Punkt einer Kategorie, `N` = `categoryOf(category)` (1–8); ohne Kategorie kein Attribut |
| `data-tl-state~="nonworking"` | arbeitsfreier Tag: Tageskopf, Spalte, Tageszelle; der Mini-Monat markiert kein Wochenende (U93) |
| `data-tl-state~="other"` | Tag eines anderen Monats (Monat, Mini-Monat) |
| `data-tl-state~="event"` | Tag des Mini-Monats mit Termin |
| `data-tl-state~="preview"` | die Vorschau am Zielort und der Platzhalter beim Anlegen |
| `data-tl-state~="narrow"` | ein Termin im Zeitraster, schmaler als ein Zwanzigstel des Rasters (in der Woche ab drei nebeneinander): der Titel bleibt eine Zeile mit „…“ |
| `data-tl-state~="dragging"`, `~="drop-onto"` | der gezogene Termin bzw. die Tageszelle unter ihm im Monat; gezeichnet von `drag.css` (`drag.contract.md`) |
| `hidden` | verbirgt den Kalender bzw. einen Teil |

## Farbe eines Termins

| Fall | Fläche | Schrift |
|---|---|---|
| ohne Kategorie, ohne Serverfarbe | `--tl-surface-brand` | `--tl-text-on-brand` |
| Kategorie `N` | `--tl-category-<n>-surface` | `--tl-text-on-category-<n>` (gerechnet) |
| Serverfarbe `color` | inline, die Datenfarbe | inline, `textOn(color)`: `--tl-text-contrast-light` oder `--tl-text-contrast-dark`; ist die Farbe nicht lesbar, gilt die Kategorie bzw. die Marke |

Der Punkt eines Chips liest dieselbe Fläche, ohne Schrift. Die Regeln je Kategorie schreibt der Generator
(`@tl-roles: category-surface` am Termin, `category-fill` am Punkt). Keine Custom Property im Namensraum `--tl`
außerhalb des Pakets.

## Tokens

| Teil | Token |
|---|---|
| Wurzel | `--tl-surface-layer`, `--tl-text-primary` |
| Werkzeugleiste | seitlicher Abstand `--tl-space-sm` |
| Ränder, Stundenlinien | `--tl-border-width-sm` in `--tl-border-separator` |
| Tagesspalte, arbeitsfreier Tag | `--tl-surface-base` |
| Arbeitszeit | `--tl-surface-layer` |
| Tag im Monatsblatt (`__mini-day`) | auf reinen Finger-Geräten (`hover: none` und `pointer: coarse`) `--tl-size-touch-target` hoch und so breit, wie die Spalte es erlaubt |
| Jetzt-Linie | `--tl-border-width-md` in `--tl-status-error-border`, Punkt `--tl-size-2` |
| Wochentag, Stunde, anderer Monat, Zeit im Chip | `--tl-text-secondary` |
| Termin | Ecke `--tl-radius-sm`, Innenabstand `--tl-space-2xs` `--tl-space-xs` |
| Ausgewählt | Ring innen `--tl-border-width-md` auf `::after`, wie `tl-item`: am Termin in der Schriftfarbe (`currentColor`, hält gegen jede Füllung), am Chip in `--tl-border-selected`; die Fläche bleibt die Kategorie |
| Vorschau | `--tl-surface-brand` mit Deckkraft 0,4 |
| Heute | Kreis `--tl-size-icon-lg`, `--tl-radius-full`, `--tl-surface-brand`, `--tl-text-on-brand`. Im Mini-Monat mit Wahl (`aria-pressed` an jedem Tag) ein Ring `--tl-border-width-md` in `--tl-border-selected`: die volle Fläche gehört dort dem gewählten Tag |
| Termintag im Mini-Monat | Punkt `--tl-size-1` in `--tl-surface-brand` (auf der Marke, heute oder gewählt: `--tl-text-on-brand`) |
| Gewählter Tag im Mini-Monat | Kreis `--tl-surface-brand`, `--tl-text-on-brand`; ist er heute, darin ein Ring `--tl-border-width-sm` in `--tl-text-on-brand`, um `--tl-border-width-md` vom Rand abgesetzt |
| Zeigen | `--tl-surface-interactive-hover` (Tageskopf, Chip, Tag des Mini-Monats) |
| „+n weitere“ | `--tl-text-link`, gezeigt `--tl-text-link-hover` |
| Stundenspalte | `--tl-size-9` |
| Ganztagszeile | mindestens `--tl-size-6`, höchstens `--tl-size-10`, darüber rollt sie; Termine behalten ihre Höhe |
| Monat | Schicht der Termine ab `--tl-size-6`, Zeilen `--tl-size-5`, Lücke `--tl-space-2xs` |
| Jahr | Mini-Monat mindestens `--tl-size-12`, Lücke und Rand `--tl-space-md`; Mini-Monat `--tl-radius-md`, `--tl-space-xs` |
| Stapel | `--tl-layer-raised` für Jetzt-Linie, gewählten, fokussierten Termin und Vorschau; sonst Quellreihenfolge in der Spalte: `tl-calendar__work`, `tl-calendar__hour-line`, Termine |

Den Fokusring liefert `base.css`. Was in einem schneidenden Behälter bündig liegt — Tageskopf, Tageszahl, Termin,
Chip, „+n weitere“, Anlegen-Feld — trägt ihn innen (`outline-offset` −`--tl-focus-offset`).

## Konformität

Ein Kalender besteht den Vertrag, wenn heute, arbeitsfrei, anderer Monat, Termintag, Vorschau und Auswahl Attribute
sind, die Termine eines Rasters eine Liste mit einem Tab-Halt bilden, Tage Knöpfe mit dem vollen Datum als Namen
sind, die Kategorie über `data-tl-role` und `categoryOf` kommt, eine Serverfarbe ihre Schrift über `textOn` bekommt
und im Klassen-Gate keine Klasse ohne `tl-`-Präfix bleibt.
