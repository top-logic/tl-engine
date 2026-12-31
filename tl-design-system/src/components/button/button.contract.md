# Vertrag: Button

Eine Kundenkomponente, die unter dem TopLogic-Namen `TLButton` registriert ist (Stufe C der Spec),
bekommt vom Server den Zustand unten, löst die genannten Aktionen aus und trägt die genannten
Attribute. TopLogic garantiert dann Funktion, Tastatur und Fokus — nicht das Aussehen. Wer ins Bild
passen will, liest die Tokens.

## Zustand

Vom Server über `useTLState()`:

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `label` | string | Beschriftung; bei icon-only der zugängliche Name (`aria-label`). |
| `image` | string, optional | Kodiertes ThemeImage für das Icon (`ThemeIcon`). |
| `displayMode` | `icon-only` \| `icon-label` \| `label-only`, optional | Standard `label-only`. Ohne `image` fällt `icon-only` auf `label-only` zurück. |
| `appearance` | `primary` \| `ghost` \| `link`, optional | Fehlt er, gilt die Vorgabe des Containers (`ButtonDefaults`), sonst `secondary`. |
| `tone` | `danger`, optional | Destruktive Aktion. Nicht mit `link`. |
| `size` | `small`, optional | Nur mit `displayMode: icon-only` und Bild wirksam (`--sm`). Fehlt er, gilt `small` des Containers (`ButtonDefaults`: Tabellenzeile, Kopf). |
| `disabled` | boolean | Der Button ist `disabled`. |
| `active` | boolean | Der Button ist gedrückt oder die geltende Alternative: `aria-pressed="true"`. |
| `hidden` | boolean | Rendert nichts. Die Tastenbindung bleibt registriert und lehnt ab. |
| `tooltip` | string, optional | Tooltip-Text; bei icon-only Rückfall auf `label`. |
| `keyGesture` | string, optional | Tastengeste im umgebenden Scope (`useKeyboardBinding`); die Übersicht der Tastenkürzel nennt sie mit dem Label (sonst dem Tooltip), solange der Knopf weder `disabled` noch `hidden` ist. |
| `keyHint` | boolean, optional | Die Taste ist die eigene des Kommandos (`key` der Konfiguration) und wird gezeigt: im Tooltip nach dem Text in Klammern, im Menüeintrag als Wert am Zeilenende (`tl-menu__value`). Eine abgeleitete Taste (Enter am einzigen Knopf eines Dialogs, Escape am Abbrechen) zeigt der Knopf nicht. |
| `navigateUrl`, `navigateNewWindow` | string, boolean, optional | Klick navigiert statt zu senden. |
| `cssClasses` | string, optional | Zusätzliche Klassen des Kommandos; werden an `className` durchgereicht. |
| `content` | Control, optional | Anzeige statt Icon und `label`, etwa der Wert einer Tabellenzelle. `label` ist dann nur der zugängliche Name. |

## Aktionen

| Auslöser | Aktion |
|---|---|
| Klick, Enter, Leertaste | `sendCommand('click')` — oder `navigateUrl` öffnen, wenn gesetzt. |
| Tastengeste `keyGesture` | dasselbe wie Klick; `false` zurückgeben, wenn `disabled` oder `hidden`. |

## Tokens

Fläche, Beschriftung und Linie je Erscheinung; Hover und Active eine Stufe weiter auf derselben Rampe.

| Erscheinung | Fläche | Beschriftung | Linie |
|---|---|---|---|
| `secondary` (Default) | `--tl-surface-interactive-hover` / `--tl-surface-interactive-active` beim Zeigen und Drücken | `--tl-text-primary` | `--tl-border-control`, Breite `--tl-border-width-sm` |
| `primary` | `--tl-surface-brand`, `--tl-surface-brand-hover`, `--tl-surface-brand-active` | `--tl-text-on-brand`, `--tl-text-on-brand-hover`, `--tl-text-on-brand-active` | — |
| `ghost` | wie secondary beim Zeigen und Drücken | `--tl-text-primary` | — |
| `link` | — | `--tl-text-link`, `--tl-text-link-hover` | — |
| `danger` + `primary` | `--tl-status-error-surface`, `--tl-status-error-surface-hover`, `--tl-status-error-surface-active` | `--tl-text-on-status-error`, `--tl-text-on-status-error-hover`, `--tl-text-on-status-error-active` | — |
| `danger` + `secondary` / `ghost` | Zeigen: `--tl-status-error-surface` (Beschriftung `--tl-text-on-status-error`); Drücken: `--tl-status-error-surface-active` (Beschriftung `--tl-text-on-status-error-active`) | `--tl-status-error-text` (Grundzustand, nicht gezeigt/gedrückt) | `--tl-status-error-border` (nur secondary; folgt beim Zeigen und Drücken der Fläche) |
| gedrückt (`aria-pressed`) | `--tl-surface-brand-subtle`, `--tl-surface-brand-subtle-hover` | `--tl-text-primary` | `--tl-border-interactive` |
| `danger` + gedrückt (`aria-pressed`) | gefüllt rot wie `danger` + `primary`: `--tl-status-error-surface`, `--tl-status-error-surface-hover`, `--tl-status-error-surface-active` | `--tl-text-on-status-error`, `--tl-text-on-status-error-hover`, `--tl-text-on-status-error-active` | folgt der Fläche (nicht `--tl-border-interactive`) |
| `disabled` (vom Kontrast-Gate ausgenommen) | `--tl-surface-disabled` | `--tl-text-disabled` | `--tl-border-disabled` |
| `ghost` / `link` + `disabled` (vom Kontrast-Gate ausgenommen) | — | `--tl-text-disabled` | — |

Maße: Höhe `--tl-size-control` (klein `--tl-size-control-sm`), Innenabstand `--tl-space-control-x` (klein `--tl-space-2xs`), Abstand Icon–Text `--tl-space-xs`, Ecke `--tl-radius-sm`. Bewegung: `--tl-duration-fast` mit `--tl-easing-standard`; der Puls von `aria-busy` `--tl-duration-loop`. Icon: Klasse `.tl-icon-sm` neben Text, `.tl-icon-md` allein. Ein Avatar im Button (Menüauslöser des Kontos) hat den Durchmesser `--tl-size-control-sm`, in jeder Größe des Avatars. Text: Klasse `.tl-type-body`.

`--tl-status-error-subtle` wird vom Button nicht gelesen — die getönte Fläche bleibt dem
Hinweisstreifen vorbehalten (siehe Kommentarkopf in `button.css`).

## Attribute

| Attribut | Wann |
|---|---|
| `type="button"` | immer — kein Submit. |
| `disabled` | `state.disabled`. Nicht `aria-disabled`: der Button soll wirklich nicht bedienbar sein (`aria-disabled` trägt nur der beschäftigte Knopf, siehe `aria-busy`). Der Zeiger erreicht ihn trotzdem (kein `pointer-events: none`), damit sein Tooltip den Grund nennt (#29675); Zeigen und Drücken ändern sein Aussehen nicht. |
| `aria-pressed="true"` | `state.active`. Fehlt sonst ganz (nicht `false`), damit ein gewöhnlicher Button kein Umschalter wird. |
| `aria-busy="true"` + `aria-disabled="true"` | `busy`: während einer laufenden Aktion (Upload). Nicht `disabled` — ein fokussierter Knopf verlöre damit den Fokus an die Seite. Er sieht aus wie deaktiviert, das Icon pulsiert (`tl-button-busy`, `duration-loop`); der Puls ist der einzige Hinweis, denn `[aria-disabled="true"]:hover` hält den Zeiger wie bei `disabled` auf `default`. Der Part reicht den Klick nicht weiter. |
| `tl-button--icon` | quadratisch, ohne `__label`; Pflicht `aria-label` und Tooltip; mit `--sm` `--tl-size-control-sm` (24 px normal, 20 px kompakt; kompakt hält der Abstand zum Nachbarn die Ausnahme aus WCAG 2.5.8). Auf reinen Finger-Geräten (`hover: none` und `pointer: coarse`) eine unsichtbare Trefffläche von mindestens `--tl-size-touch-target` (44 px) je Achse um die Mitte (Marker `@tl-touch-target`, WCAG 2.5.5); Maße und Layout bleiben, mit Maus und Trackpad gilt sie nicht. Zur Seite eines Nachbarn wächst sie nicht (ein Geschwister davor oder danach, auch eines Vorfahren bis drei Ebenen hinauf): Nachbarn überlappen nie, ein Tipp trifft das Ziel, auf dem er liegt. Ein Behälter, dessen Rand sie nicht überschreiten darf, begrenzt sie mit `within` (Chip, Feld, Leiste, Kopf, Fläche eines Overlays). Die Trefffläche ist also nur in den freien Richtungen 44 px groß; wo ein Nachbar oder ein Behälter sie begrenzt, misst sie, was die Regel lässt: der Hilfeknopf neben der Beschriftung eines Felds (`--sm`, das Label davor) `--tl-size-control-sm` breit und 44 px hoch, die Aktion im Feld so hoch wie das Feld, am Ende bis an dessen Rand (Vertrag des Felds) |
| Knopf mit Beschriftung (nicht `--icon`, nicht `--link`) | breit genug für einen Finger; auf reinen Finger-Geräten wächst seine unsichtbare Trefffläche nach oben und unten auf `--tl-size-touch-target`, zur Seite nicht (Marker `@tl-touch-target` mit `within none 0`): in Toolbar, Titelleiste und Fuß eines Dialogs 44 px hoch. In der Zelle einer Tabelle schneidet die Zelle sie auf die Höhe der Zeile ab. Ein Link-Knopf steht im Text und wächst nicht in dessen Zeilen. |
| Kopfknopf | `tl-button--ghost tl-button--sm tl-button--icon` mit `ThemeIcon` in `tl-titlebar` (Maximieren, Schließen) und als `tl-alert__close`: `--tl-size-control-sm` (24 px normal, 20 px kompakt), `aria-label` und Tooltip Pflicht |
| `aria-label` | bei icon-only oder wenn ein Icon gesetzt ist: der `label`. |
| `data-tooltip` | `text:<tooltip>`; das Tooltip-System liest es. Mit `keyHint` folgt dem Text die Taste in der Darstellung der Plattform („Speichern (Strg+S)“, auf dem Mac „Speichern (⌘S)“), auch bei einem Knopf mit sichtbarem Label. |
| `aria-keyshortcuts` | `keyGesture` in der Schreibweise von ARIA (`Control+S`, auf dem Mac `Meta+S`); am Knopf und am Menüeintrag. |
| `:focus-visible` | den Ring liefert `base.css`; die Komponente setzt und entfernt keinen Fokusstil. |

## Knopf über einer Anzeige

Mit `content` zeigt der Knopf ein anderes Control. Es kann Links, Knöpfe oder Felder enthalten, die in einem
`button` nicht stehen dürfen. Darum steht es daneben, nicht darin:

| Element | Aufgabe |
|---|---|
| `span.tl-button-cover` | so breit wie die Anzeige; `data-tl-state="disabled"`, solange der Knopf deaktiviert ist |
| `span.tl-button-cover__content` | die Anzeige, `inert`: nicht bedienbar, nicht im Fokus, nicht vorgelesen. Farbe `--tl-text-link` und unterstrichen, beim Zeigen `--tl-text-link-hover`, deaktiviert `--tl-text-primary` ohne Strich |
| `button.tl-button-cover__button` | leer, bedeckt die Anzeige; `aria-label` ist das `label`, `data-tl-cover` kennzeichnet ihn für die Fläche darum: ein Klick wählt die Zeile nicht aus. Der Fokusring liegt um `--tl-focus-offset` nach innen, weil die Zelle abschneidet |

Ein `data-tooltip` trägt der Knopf nur mit `tooltip`, etwa dem Grund der Sperre; sonst gilt der Tooltip der
Zelle. Ein Doppelklick löst einmal aus.

## Leser: Medienknöpfe

Die Medien-Controls (Welle 5b §3) zeichnen keine eigenen Knöpfe; jeder ist ein Part `Button`, icon-only
(`tl-button--icon`).

| Control | Erscheinung | Zustände |
|---|---|---|
| `TLAudioRecorder` | `secondary`, Tönung `danger` | Aufnahme läuft: `aria-pressed="true"` — gedrückt in `danger` ist gefüllt rot, das Icon wird zum Stopp; Upload: `aria-busy="true"` und `disabled` |
| `TLAudioPlayer` | `secondary` | lädt: `aria-busy="true"`; ohne Audio `disabled` mit Tooltip |
| `TLPhotoCapture` | `secondary` | Upload: `aria-busy="true"` |

## Konformität

Eine Komponente besteht den Vertrag, wenn sie im Specimen-Harness des Pakets für jeden Zustand
oben das jeweilige Attribut trägt, auf Klick und Enter `click` sendet, bei `hidden` nichts rendert
und im Klassen-Gate keine Klasse ohne `tl-`-Präfix hinterlässt. Ein Icon-Knopf ohne `aria-label` fällt durch. Der Test dazu folgt mit der
ersten Kundenkomponente; bis dahin gilt dieser Text.

## Container-Kontext (`ButtonDefaults`)

`appearance` ist die Erscheinung; `menu-item` rendert als `button.tl-menu__item` (siehe
`menu.contract.md`) und **schlägt die Server-Erscheinung** — ein Eintrag ist Struktur. `iconOnly`:
ein Knopf, der sein Icon zeigt, lässt sein Label weg und wird `--icon`; ein Knopf ohne Icon oder mit
`label-only` bleibt, wie er ist. `small`: eine Tabellenzeile sagt `true`, jeder Icon-Knopf darin (mit Bild) wird `--sm`; eine Fläche, die aus der Zeile
öffnet (Menü, Popover, Picker, Bildoverlay), sagt `false`, ihre Knöpfe sind normal. Die Medien-Controls (Aufnahme, Abspielen, Kamera) sagen ebenfalls `false`: sie
behalten in der Zeile ihre Größe, weil sie als Ausnahme eine Fläche tragen. Ein Knopf ohne Bild bleibt `label-only`, auch dann ohne `--sm`.
