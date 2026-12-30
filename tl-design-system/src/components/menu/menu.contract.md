# Vertrag: Menu

Eine Liste von Befehlen auf einem `tl-popover`: Popup-Menü an einem Auslöser, Kontextmenü an einer
Stelle, Spalten-Kontextmenü der Tabelle, Überlauf der Werkzeugleiste. TopLogic garantiert
Zugänglichkeit, nicht das Aussehen; wer ins Bild passen will, liest die Tokens.

Drei Menüs, eine Komponente: jedes ist eine Instanz von `TLMenu`. Ein `TLButton` unter
`ButtonDefaults appearance="menu-item"` ist ein Eintrag; der Container schlägt die Server-Erscheinung.

## Zustand

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `items` | Liste | Die Einträge in ihrer Reihenfolge; je Eintrag `type` (`item`, `separator`, `header`, `page`, `identity`), `id`, `label`, `icon`, `disabled`, `active` (in Kraft), `description` und `descriptionDark` (nur am `item`: die zweite Zeile unter dem Label; `descriptionDark` gilt statt `description`, solange das Betriebssystem Dunkel bevorzugt, nicht solange die Seite dunkel ist), `tone` (`danger` für eine destruktive Aktion; fehlt er, ist der Eintrag gewöhnlich), `value` (an `page`: der Wert, leise am Zeilenende; an `identity`: der Login-Name), `page` (an Überschrift, Trenner und Eintrag: die `id` der `page`-Zeile, zu deren Seite er gehört; fehlt er, gehört er zur ersten Ebene). Die Liste ist flach; die Einträge einer Seite folgen ihrer `page`-Zeile. Ein `identity` (`label` der Name, `value` der Login-Name, ohne `id`) steht nur auf der ersten Ebene, vor allen anderen Einträgen, und ist nicht wählbar. |
| `open` | boolean | Das Menü ist sichtbar. Fehlt er, ist es zu. |
| `anchorId` | string | Id des Elements, an dem das Menü hängt; es klappt um, wenn der Platz fehlt. |
| `anchorX`, `anchorY` | number | Punkt, an dem das Menü hängt, wenn es kein Element gibt (Kontextmenü an der Mausposition). |

## Aktionen

| Aktion | Wirkung |
|---|---|
| `selectItem` | führt den Befehl des Eintrags `itemId` aus und schließt das Menü; ein Eintrag auf einer Seite (Alternative oder Schalter, `menuitemcheckbox`) lässt das Menü offen und liefert den neuen Stand der `items`. Eine `page`-Zeile wählt der Server nie: Blättern ist Sache des Clients |
| `close` | setzt `open` auf `false`; der Fokus kehrt zum Auslöser zurück |

## Tastatur

Der Fokus ist echt (Roving-Tabindex): der fokussierte Eintrag trägt `tabindex="0"`, alle anderen
`tabindex="-1"`. Beim Öffnen liegt der Fokus auf dem ersten wählbaren Eintrag.

| Taste | Wirkung |
|---|---|
| `ArrowDown`, `ArrowUp` | nächster, vorheriger Eintrag; am Ende geht es vorn weiter (zyklisch) |
| `Home`, `End` | erster, letzter Eintrag |
| `Enter`, Leertaste | `selectItem` des fokussierten Eintrags |
| `Escape` | `close`; auf einer Seite zurück zur ersten Ebene |
| `ArrowRight`, `Enter`, Leertaste auf einer `page`-Zeile | die Seite öffnet, der Fokus liegt auf der Alternative in Kraft (`aria-current="true"`), sonst auf dem ersten wählbaren Eintrag der Seite |
| `ArrowLeft` auf einer Seite, `Enter` auf dem Rückweg | zurück zur ersten Ebene, der Fokus liegt auf der `page`-Zeile, von der man kam |

Ein Menü öffnet immer auf der ersten Ebene. Pfeile, `Home` und `End` laufen nur über die Einträge der gezeigten Ebene, den Rückweg eingeschlossen.

Der DOM-Fokus wandert mit, der Browser scrollt den fokussierten Eintrag ins Bild. Deaktivierte
Einträge, Kopfzeilen, der Kopf mit der Identität und Trenner werden übersprungen.

## Verhalten

- Ein offenes Menü folgt seinen Einträgen: Erscheint, verschwindet oder ändert sich der Befehl eines Eintrags, zeigt es das sofort; mit dem letzten Eintrag schließt es. Verschwindet der fokussierte Eintrag, geht der Fokus an den ersten wählbaren (`useMenuFocusKept`). Wählt der Benutzer einen Eintrag, den es auf dem Server nicht mehr gibt, schließt das Menü mit einer Meldung.
- Die Rail der Sidebar (`tl-sidebar`) trägt ihre Einträge in derselben Anatomie (`tl-menu__item`, `tl-menu__header`, `tl-menu__separator`); dort heißt `aria-current="page"` „hier bist du“ und bekommt zusätzlich die Fläche der Auswahl.

- Eine Seite ersetzt die erste Ebene im selben Menü an derselben Stelle. Das Menü wird beim Blättern nie schmaler, nur breiter. Die Höhe folgt dem Inhalt.
- Eine Wahl auf einer Seite lässt das Menü offen: ein Schalter (Konvention für `menuitemcheckbox`) und eine Alternative, deren Wert die Wahlzeile dann zeigt. Ein Befehl der ersten Ebene schließt es.
- Eine Wahlzeile trägt ihr Icon (`tl-menu__icon tl-icon-sm`) wie jeder Eintrag; abgehoben ist sie rechts durch Wert und Chevron. Hat sie keins und trägt ein Eintrag der ersten Ebene eins, behält sie vorn einen leeren Icon-Platz (`aria-hidden`), damit ihr Titel mit den anderen fluchtet.

## Tokens

| Teil | Token |
|---|---|
| Fläche, Rand, Schatten, Ebene, Maße | die von `tl-popover` |
| Eintrag, Höhe | `--tl-size-row` |
| Eintrag, Höhe auf reinen Finger-Geräten (`hover: none` und `pointer: coarse`) | mindestens `--tl-size-touch-target` |
| Eintrag, Abstände | `--tl-space-control-x` seitlich, `--tl-space-xs` zwischen Icon und Label |
| Eintrag, Ecke | `--tl-radius-sm` |
| Eintrag, Text | `--tl-text-primary`, deaktiviert `--tl-text-disabled` |
| Zeiger darüber | `--tl-surface-interactive-hover`; auch am Eintrag mit Häkchen oder Schalter die ganze Zeile |
| gedrückt | `--tl-surface-interactive-active` |
| Eintrag destruktiv, Text | `--tl-status-error-text` |
| destruktiv, Zeiger darüber | `--tl-status-error-surface` mit `--tl-text-on-status-error` |
| destruktiv, gedrückt | `--tl-status-error-surface-active` mit `--tl-text-on-status-error-active` |
| Fokusring, innen | `--tl-focus-offset` (negativ; Ring und Breite aus `base.css`) |
| Wahlzeile, Wert | `--tl-text-secondary`; Wert und Chevron schrumpfen nicht, die Beschriftung gibt nach |
| Chevron (Wahlzeile, Rückweg) | `--tl-icon-secondary` |
| Seite, Einblenden | Keyframes aus `slide` (`tl-slide-in-forward`, `tl-slide-in-backward`), `--tl-duration-slow`, `--tl-easing-entrance` |
| Beschreibung | `--tl-text-secondary`, deaktiviert `--tl-text-disabled`; `--tl-space-2xs` über und unter Beschriftung und Beschreibung; Breite höchstens `--tl-size-popover-content-max` |
| Kopfzeile | `--tl-text-secondary`, Abstände `--tl-space-2xs` und `--tl-space-control-x` |
| Kopf mit Identität | Abstände `--tl-space-xs` oben und unten, `--tl-space-control-x` seitlich (der Avatar beginnt auf der Kante der Icons), `--tl-space-sm` zwischen Avatar und Text, Text `--tl-text-primary` |
| Login-Name im Kopf | wie die Beschreibung; der Name darüber schneidet mit Ellipse ab |
| Element, an dem ein Kontextmenü offen ist | innerer Rahmen `--tl-border-width-md` in `--tl-border-interactive`, auf `--tl-layer-sticky` über den Kindern des Elements; seine Fläche bleibt |
| Trenner | `--tl-space-2xs` darüber und darunter; die Linie trägt `tl-divider` |

Den Fokusring liefert `base.css` über `:focus-visible`; im Menü liegt er innen, weil der Behälter
scrollt. In Kraft hat kein eigenes Gewicht im Stylesheet: es trägt die Typo-Klasse
`tl-type-body-strong`.

## Attribute

| Attribut | Wann |
|---|---|
| `tl-popover tl-menu` | immer; an der Fläche mit `role="menu"` |
| `tl-menu__item` | an jedem Eintrag; ein `<button type="button">` mit `role="menuitem"` und `tl-type-body` |
| `aria-current="true"` | am Eintrag, dessen Befehl in Kraft ist; dazu `tl-type-body-strong` statt `tl-type-body` |
| `tl-menu__item--danger` | am Eintrag einer destruktiven Aktion; folgt dem Ton des Kommandos (`tone`), nie vom Autor gesetzt. Deaktiviert gewinnt `--tl-text-disabled`; ein Eintrag kann in Kraft und destruktiv zugleich sein |
| `role="menuitemcheckbox"` | statt `menuitem` an einem Umschalter; dazu `aria-checked`. Auch die Listenart im Wysiwyg: zwei Umschalter, von denen höchstens einer an ist (keiner, solange der Text keine Liste ist); wer die gewählte Listenart wählt, hebt die Liste auf |
| `tl-menu__item--check` | am Eintrag, der etwas an- und abschaltet (`role="menuitemcheckbox"` mit `aria-checked`, `true`, `false` oder `mixed`): Häkchen der Werteliste (`filter-list.contract.md`) oder Schalter einer Einstellung (`tl-checkbox--switch`; im Benutzermenü ein Befehl, dessen Eintrag `toggle` trägt, der Schalter steht nach dem Label und zeigt `active`). Die ganze Zeile ist die Klickfläche und trägt Fläche, Zeigen und Drücken des Eintrags; es gibt kein `tl-choice` und keine Eingabe darin. Die Marke ist ein gezeichnetes `<span class="tl-checkbox" aria-hidden="true">` (Häkchen, vor dem Label) oder `<span class="tl-checkbox tl-checkbox--switch" aria-hidden="true">` (Schalter, nach dem Label); `choice.css` zeichnet sie nach `aria-checked` der Zeile wie die Eingabe nach `:checked` (`mixed` wie `:indeterminate`, nur am Kästchen). Die Marke nimmt keinen Zeiger an (`pointer-events: none`): der Zeiger trifft die Zeile |
| `menuitemradio` | als `role` statt `menuitem` an einem Eintrag einer Gruppe, aus der genau einer gilt (Absatzformat im Wysiwyg); dazu `aria-checked`, `true` an genau einem Eintrag der Gruppe; ein Eintrag, der sich selbst abwählt, ist kein Radio, sondern ein Umschalter (`menuitemcheckbox`). Die Gruppe entsteht über `ButtonDefaults` mit `radio`: jeder `TLButton` darunter wird ein Eintrag mit dieser Rolle, `aria-checked` folgt seinem `checked` |
| `tl-menu__item--nav` | an der Wahlzeile (`type` `page`): ein `<button role="menuitem">` mit `tl-type-body`, darin `tl-menu__label`, ein Leerzeichen, `<span class="tl-menu__value tl-type-body">` (fehlt ohne Wert) und `<i class="tl-menu__chevron tl-icon-sm …chevron-right…" aria-hidden="true">`. Das Leerzeichen macht den Namen „Theme System“ |
| `tl-menu__item--back` | am Rückweg als erster Eintrag der Seite: `<button role="menuitem">` mit `tl-type-body`, davor `<i class="tl-menu__chevron tl-icon-sm …chevron-left…" aria-hidden="true">`, dann `<span class="tl-menu__label tl-type-body-strong">` mit dem Titel; darunter ein `tl-divider` |
| `tl-menu__page` | an der Seite: ein `<div>` mit dem Rückweg, dem Trenner und den Einträgen der Ebene. Sie gleitet beim Ankommen ein |
| `data-tl-state="backward"` | an `tl-menu__page`, wenn man zurück blättert; ohne das Wort kommt sie vorwärts. Nur die ankommende Ebene bewegt sich |
| `tl-menu__value`, `tl-menu__chevron` | Wert und Chevron der Wahlzeile; der Chevron des Rückwegs trägt dieselbe Klasse. Einen Wert am Zeilenende (`tl-menu__value tl-type-body`, nach dem Label) trägt auch ein gewöhnlicher Eintrag — die Taste eines Kommandos mit `keyHint`, dann mit `aria-hidden="true"`, denn `aria-keyshortcuts` nennt sie schon |
| `disabled` | am Eintrag, der nicht gewählt werden kann |
| `tl-menu__icon` | am Icon des Eintrags, zusammen mit `tl-icon-sm`; `aria-hidden="true"` |
| `tl-menu__label` | am Text des Eintrags; er schneidet mit Ellipse ab |
| `tl-menu__text` | an einem Eintrag mit Beschreibung: ein `<span>` um `tl-menu__label` und `tl-menu__description`, die untereinander stehen |
| `tl-menu__description` | an der zweiten Zeile eines Eintrags unter der Beschriftung (z. B. die technische ID einer Wahl, die Zusammenfassung eines Agenten), mit `tl-type-label`, `aria-hidden="true"` und einer `id`, auf die `aria-describedby` des Eintrags zeigt: sie beschreibt den Eintrag und gehört nicht zu seinem Namen. Sie bricht um, höchstens so breit wie ein Inhalts-Popover |
| `tl-menu__identity` | am Kopf mit der Identität (`type` `identity`): `<div role="presentation">`, darin der Avatar (Part `Avatar`, `medium`, `decorative`) und `tl-menu__text` mit `<span class="tl-menu__name tl-type-body-strong">` und, wo ein Login-Name da ist, `<span class="tl-menu__description tl-type-label">`. Kein Eintrag: kein `role="menuitem"`, kein `tabindex`; Pfeile überspringen ihn. Fehlt der Login-Name oder ist er der Name, entfällt die zweite Zeile |
| `tl-menu__header` | an einer Kopfzeile, `role="presentation"`, mit `tl-type-label` |
| `tl-divider` | am Trenner zwischen Gruppen (`<hr>`) |
| `tl-menu-region` | am Auslöser, immer mit `data-tl-trigger` |
| `data-tl-trigger="click"` | der Auslöser ist ein `button.tl-button.tl-button--ghost` mit `aria-haspopup="menu"` und `aria-expanded` (`true` offen, `false` zu); seine Kinder sind nicht interaktiv (Avatar, Text) |
| `data-tl-trigger="contextmenu"` | die Region ist reine Durchreiche ohne eigene Box; das Menü öffnet mit der rechten Maustaste, mit `Shift+F10` und mit der Kontextmenü-Taste am Element mit dem Tastatur-Cursor (`aria-activedescendant` des fokussierten Elements, sonst dieses selbst) |
| `data-tl-state~="menu-target"` | am Element des Inhalts (Tabellenzeile, Baumknoten, Listeneintrag), an dem das Kontextmenü geöffnet wurde, solange es offen ist; höchstens eins je Region. Das Control setzt das Wort nach `useMenuTarget` der Bridge, gezeichnet wird es einmal in `menu.css` |

## Konformität

Ein Menü besteht den Vertrag, wenn die Fläche `role="menu"` trägt, ein Kopf mit Identität weder `menuitem` noch Fokusziel ist, jeder Eintrag ein `<button>` mit
`role="menuitem"` (oder `menuitemcheckbox` bzw. `menuitemradio` mit `aria-checked`) ist, in einer Radio-Gruppe genau
ein Eintrag `aria-checked="true"` trägt, der Eintrag in Kraft
`aria-current="true"` und `tl-type-body-strong` trägt, ein destruktiver Eintrag (`tone` ist
`danger`) `tl-menu__item--danger` trägt, die Tastatur oben vollständig wirkt, ein Klick-Auslöser
`aria-haspopup="menu"` und `aria-expanded` setzt und im Klassen-Gate keine Klasse ohne `tl-`-Präfix
hinterlässt; eine Wahlzeile `tl-menu__item--nav` mit `tl-menu__value` und `tl-menu__chevron` trägt, der Rückweg einer Seite `tl-menu__item--back` ist und die Seite `tl-menu__page` mit `data-tl-state="backward"` nur beim Zurückblättern.
