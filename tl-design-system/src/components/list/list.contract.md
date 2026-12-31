# Vertrag: Liste

Eine auswählbare, gruppierbare, durchsuchbare Liste von Objekten im Stil einer Kontakt- oder Nachrichtenliste; Leser
ist `TLDataList` (das Element `<data-list>`). Jeder Eintrag folgt einer festen Vorlage: vorn ein Avatar oder Icon,
dann eine oder mehrere Zeilen Text (primär, sekundär), hinten Metadaten, ein Badge oder der Inhalt einer Vorlage der
Anwendung, daneben der Auslöser der Befehle des Eintrags. TopLogic garantiert Funktion, Tastatur, Fokus und Ansage, nicht das Aussehen; wer ins Bild
passen will, liest die Tokens.

## Zustand

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `rows` | Liste | Die Einträge in Reihenfolge, je Eintrag: |
| `rows[].id` | string | Kennung; damit kommen `select`, `rowMenu` und `contextMenu` zurück. |
| `rows[].lines` | Liste | Die Zeilen, je Zeile `text` und `emphasis` (`primary` \| `secondary`); fehlt `emphasis`, ist die erste Zeile primär, jede weitere sekundär. Eine leere Zeile nach der ersten steht nicht. |
| `rows[].leading` | optional | Was vorn im Eintrag steht; fehlt es, steht nichts: |
| `rows[].leading.name` | string | Name, für den das Avatar steht (Initialen, Kategorie). |
| `rows[].leading.icon` | string | Icon einer Icon-Schrift (kodiert), gezeichnet statt eines Avatars. |
| `rows[].leading.image` | string | Adresse des Bilds im Avatar (Pfad oder `data`-URI); fehlt es, zeigt das Avatar die Initialen. |
| `rows[].trailing` | optional | Was hinten im Eintrag steht; fehlt es, steht nichts: |
| `rows[].trailing.text` | string | Der Text. |
| `rows[].trailing.badge` | boolean | Der Text steht als Zähler (Part `Badge`), sonst als Metadaten. |
| `rows[].trailing.control` | Control, optional | Der Inhalt der Vorlage der Anwendung für den Eintrag, gezeichnet statt des Texts: `tl-list__trailing` steht dann neben `tl-list__main` im `tl-list__item`, nicht im Knopf, weil der Inhalt eigene Bedienelemente haben kann. Ein Klick auf ein solches Element gehört ihm, ein Klick auf den übrigen Inhalt wählt den Eintrag; der Inhalt zeigt deshalb die Hand (`cursor: pointer`) wie der Knopf. Die Suche sieht den Inhalt nicht. |
| `rows[].group` | string, optional | Zwischenüberschrift der Gruppe; Gruppen stehen in der Reihenfolge ihres ersten Eintrags. |
| `rows[].locked` | boolean, optional | Der Eintrag lässt sich nicht auswählen (`selectable` am `<data-list>`): `data-tl-state~="locked"`; fehlt an jedem anderen Eintrag. |
| `rows[].cssClass` | string, optional | Klassen der Anwendung am Eintrag; sie gehören nicht zum Paket. |
| `selectedId` | string | Der gewählte Eintrag. |
| `alsoSelectedIds` | Liste, optional | Die Kennungen weiterer Einträge mit demselben Wert; sie sind mit dem gewählten zusammen gewählt. |
| `title` | string | Titel im Kopf; leer steht keiner. |
| `emptyText` | string | Text der leeren Liste. |
| `search` | boolean | Die Suche steht; sie filtert auf dem Client über den Text aller Zeilen. |
| `buttons` | Liste | Befehle der Liste, je ein Command-Button-Control. |
| `hasRowMenu` | boolean | Es gibt Befehle je Eintrag. |
| `reportsContextMenu` | boolean | Ein umgebendes Kontextmenü erfährt den Eintrag, an dem es geöffnet wird. |
| `rowActions` | `hover` \| `always` \| `none` | Wann der Auslöser der Befehle eines Eintrags steht. |

## Aktionen

| Aktion | Auslöser |
|---|---|
| `select` | Klick auf einen Eintrag (`tl-list__main`), Enter oder Leertaste darauf; nicht an einem gesperrten Eintrag |
| `rowMenu` | der Auslöser der Befehle eines Eintrags; mit der Lage des Klicks |
| `contextMenu` | Rechtsklick auf einen Eintrag, `Shift+F10` und Kontextmenü-Taste am fokussierten Eintrag; nur mit `reportsContextMenu`. Die Auswahl bleibt; das umgebende Menü (`tl-menu-region`) öffnet danach selbst |

Suchen bleibt auf dem Client. Einklappen zu einem Streifen und die Schublade hat die Liste nicht selbst: eine
einklappbare Liste steht in einer `tl-side-rail` mit einem Abschnitt (`side-rail.contract.md`).

## Tastatur

Jeder Eintrag ist ein Knopf und liegt in der Tab-Folge, dahinter sein Auslöser. Enter und Leertaste wählen, an
einem gesperrten Eintrag tun sie nichts. `Shift+F10` und die Kontextmenü-Taste öffnen ein umgebendes Kontextmenü
am fokussierten Eintrag.

**Auswahl im Blick.** Wie der Baum (`tree.contract.md`): beim ersten Anzeigen und nach dem Leeren der Suche rollt die Liste in sich zum ersten gewählten Eintrag, so wenig wie nötig, ohne den Fokus zu nehmen und ohne die Seite um sich zu bewegen. Ab der nächsten Eingabe des Benutzers bleibt sie, wo sie ist.

## Semantik

| Element | Rolle und Attribute |
|---|---|
| `tl-list` | `div`; der Titel ist der Name der Liste (`aria-label`), wenn es einen gibt |
| `tl-list__header` | `div`; steht kein Titel, trägt er `hidden` |
| `tl-list__body` | `div` mit `aria-live="polite"` und `tabindex="-1"` (Ziel des Fokus, wenn der letzte Eintrag verschwindet) |
| `tl-list__items` | `ul` mit allen Gruppen; der Titel ist ihr Name (`aria-label`), wenn es einen gibt |
| `tl-list__group` | `li` vor dem ersten Eintrag der Gruppe, mit ihrer Zwischenüberschrift; vor Einträgen ohne Gruppe, die auf eine Gruppe folgen, leer mit `role="presentation"`; stehen sie zuerst, fehlt es |
| `tl-list__subheader` | `h2` im `tl-list__group` |
| `tl-list__item` | `li` |
| `tl-list__main` | `button`; am gewählten Eintrag `aria-current="true"`; an einem gesperrten `aria-disabled="true"` (er behält Platz und Fokus in der Tab-Folge); `title` = die erste Zeile |
| Auslöser der Befehle | Part `MenuTrigger` (ghost, klein, icon-only) mit `aria-haspopup="menu"` und dem Namen `js.dataList.rowActions` + „: “ + erste Zeile, bei `rowActions` = `hover` mit `tl-reveal-on-hover` |
| `tl-list__message` | `p`: leer (`emptyText`, sonst `js.dataList.empty`), oder kein Treffer der Suche (`js.dataList.noMatch`) |

Verschwindet der Eintrag, dessen Befehle offen waren (Löschen), geht der Fokus auf den Auslöser des Nachbarn davor,
sonst dahinter, sonst auf `tl-list__body`.

Wechselt ein Eintrag die Gruppe, bleibt er dasselbe Element: deshalb stehen alle Gruppen in einem `ul`. Der Fokus
bleibt am Eintrag, an seinem Auslöser oder im Inhalt seiner Vorlage, ohne dass der Körper rollt.

`tl-list__body` verankert seine Rollposition nicht an einem Eintrag (`overflow-anchor: none`): der Browser rollte sonst
dem fokussierten oder dem obersten sichtbaren Eintrag nach, wenn er die Gruppe wechselt oder neu gruppiert wird. Kommt
über dem sichtbaren Ausschnitt ein Eintrag dazu oder fällt einer weg, verschiebt sich der Ausschnitt um dessen Höhe, wie in der Tabelle.

## Tokens

| Teil | Token |
|---|---|
| Schrift | `--tl-text-primary`; Nebentext, Metadaten, Zwischenüberschrift und Meldung `--tl-text-secondary` |
| Kopf | mindestens `--tl-size-bar` hoch, innen `--tl-space-control-x` am Anfang, `--tl-space-2xs` am Ende und als Lücke |
| Befehle, Suche | innen `--tl-space-2xs` und `--tl-space-xs`, Lücke `--tl-space-2xs` |
| Körper | innen `--tl-space-2xs` und `--tl-space-xs` |
| Zwischenüberschrift, Meldung | innen `--tl-space-xs`, `--tl-space-2xs` und `--tl-space-control-x`; Abstand der Gruppen `--tl-space-xs` |
| Eintrag | Form `--tl-radius-sm`, Lücke `--tl-space-2xs`; gezeigt `--tl-surface-interactive-hover`, gewählt `--tl-surface-selected`, gewählt und gezeigt `--tl-surface-selected-hover`, dazu die Kante (innerer Schatten `--tl-border-width-accent` an der Anfangsseite in `--tl-border-selected`) |
| Knopf des Eintrags | mindestens `--tl-size-row` hoch, innen `--tl-space-2xs` und `--tl-space-control-x`, Lücke zwischen Avatar, Text und Metadaten `--tl-space-sm`; Ring innen (`--tl-focus-offset` nach innen) |
| Trefffläche des Auslösers auf Finger-Geräten | `--tl-size-touch-target` (Vertrag des Buttons), am Ende der Zeile bis an den Rand des Körpers (2 × `--tl-space-2xs`), damit er nicht zur Seite rollt |
| Eingeklappt | so breit wie ein Icon-Knopf mit Rand: `--tl-size-control` + 2 × `--tl-space-2xs`; die Beschriftung eines Befehls ist nur noch sein Name (`--tl-size-hidden`) |

Typo, von außen gesetzt: Titel `.tl-type-heading-sm`, primäre Zeile `.tl-type-body`, sekundäre Zeile, Metadaten und
Meldung `.tl-type-label`, Zwischenüberschrift `.tl-type-label-strong`. Jede Zeile steht auf einer Zeile und endet mit
Ellipse. Die Liste setzt keine Fläche und keinen Rand: Breite, Fläche und Linie gibt ihr Ort.

Die Liste nimmt die Höhe, die ihr Behälter übrig lässt (`tl-fill`), und rollt in `tl-list__body`; in einem Fließbereich
ist sie so hoch wie ihre Einträge.

## Attribute

| Attribut | Wann |
|---|---|
| `aria-current="true"` | am `tl-list__main` des gewählten Eintrags und der mit ihm gewählten (`alsoSelectedIds`) |
| `data-tl-state~="locked"` | am `tl-list__item`, das sich nicht auswählen lässt: kein Zeigen, der gewöhnliche Zeiger (`cursor: default`); sein Auslöser, der Inhalt seiner Vorlage und ein umgebendes Kontextmenü bleiben bedienbar |
| `data-tl-state~="menu-target"` | am `tl-list__item`, an dem ein umgebendes Kontextmenü offen ist (`menu.contract.md`) |
| `data-tl-state~="drop-possible"`, `~="drop-onto"`, `~="drop-refused"` | Ziel für Dateien von außerhalb des Browsers (`drag.contract.md`): die Wurzel für die Liste als Ganzes, `drop-onto` und `drop-refused` auch am `tl-list__item`. Seine Flächen stehen in `:where`, `drop-onto` übermalt sie |
| `hidden` | an jedem Element, das gerade nicht steht |

Gewählt ist ein Zustand: ein Attribut, nie ein Modifier (Klassen-Gate).

Bauteile anderer Blöcke:

| Bauteil | Wo und wie |
|---|---|
| `tl-avatar` | Part `Avatar` in `tl-list__leading` als Dekoration (`decorative`: `aria-hidden="true"`, ohne `role` und Namen): sein Name steht in den Zeilen, die der Knopf vorliest |
| Icon | `ThemeIcon` mit `tl-icon-md` in `tl-list__leading`, wenn `leading.icon` steht |
| `tl-badge` | Part `Badge` in `tl-list__trailing`, wenn `trailing.badge` steht; Metadaten-Text sonst mit `.tl-type-label` am `tl-list__trailing` |
| `tl-button` | Befehle der Liste (`tl-list__commands`), Auslöser der Befehle eines Eintrags (direktes Kind von `tl-list__item`, damit `tl-reveal-on-hover` ihn beim Zeigen auf den Eintrag und bei Tastaturfokus darin zeigt) |
| `tl-field-group` | die Suche (`SearchField`, Name `js.dataList.search`), `tl-list__search` an ihrer Hülle |

Klassen:

| Klasse | Element |
|---|---|
| `tl-list` | die Wurzel; füllt sie ihren Behälter, mit `tl-fill` |
| `tl-list__header` | Kopf: der Titel |
| `tl-list__title` | Titel, auf einer Zeile mit Ellipse |
| `tl-list__commands` | die Befehle der Liste, untereinander |
| `tl-list__search` | Hülle der Suche |
| `tl-list__body` | der rollende Körper |
| `tl-list__group` | der Kopf einer Gruppe, ein eigenes Element der Liste vor ihren Einträgen |
| `tl-list__subheader` | Zwischenüberschrift einer Gruppe |
| `tl-list__items` | die Liste: die Köpfe der Gruppen und die Einträge |
| `tl-list__item` | ein Eintrag: Knopf und Auslöser |
| `tl-list__main` | der Knopf des Eintrags: Avatar, Text, Metadaten |
| `tl-list__leading` | vorn: Avatar oder Icon |
| `tl-list__text` | die Zeilen, untereinander |
| `tl-list__primary` | eine primäre Zeile |
| `tl-list__secondary` | eine sekundäre Zeile |
| `tl-list__trailing` | hinten: Metadaten oder Badge |
| `tl-list__message` | Meldung: leer, kein Treffer |

## Konformität

Eine Liste besteht den Vertrag, wenn jeder Eintrag ein Knopf ist, der gewählte `aria-current="true"` trägt, der
Auslöser der Befehle eines Eintrags ein Part mit Namen ist und auch mit der Tastatur erscheint, Avatar und Badge
Parts sind und im Klassen-Gate keine Klasse ohne `tl-`-Präfix bleibt.
