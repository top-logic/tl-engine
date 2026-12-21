# Vertrag: AppBar

Die Leiste am oberen Rand einer Anwendung. TopLogic garantiert Landmarke, Reihenfolge und Nachgeben, nicht das
Aussehen.

## Zustand

Das Control ist `TLAppBar` (`ReactAppBarControl`, Zustand `AppBarState` in `state.proto`).

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `title` | string | Titel, Überschrift `h1` |
| `variant` | `flat` \| `elevated` | `elevated`: `tl-app-bar--elevated`, eine Linie unten |
| `leading` | Kind, optional | Anfang, z. B. der Hamburger der Sidebar |
| `children` | Kinder | neben dem Titel, z. B. die Breadcrumb |
| `actions` | Kind, optional | eine `tl-toolbar`, Knöpfe ghost |
| `trailing` | Kind, optional | Ende, z. B. das Benutzermenü |

## Aktionen

Keine eigenen; die Kinder senden ihre.

## Verhalten

- Wird die Leiste schmal, gibt zuerst eine Toolbar mit `data-tl-overflow` nach (Labels, dann Überlaufmenü) bis zu
  ihrem Überlaufknopf. Freier Platz geht an den ganzen Titel, bevor die Kinder über `--tl-size-app-bar-content-min`
  hinaus wachsen (bis zu ihrer natürlichen Breite). Schmaler geben erst die Kinder bis auf dieses Minimum nach, dann
  kürzt der Titel mit Ellipse bis auf `--tl-size-app-bar-title-min` (ein kürzerer Titel bleibt ganz).
- Reicht der Platz auch dafür nicht, läuft der Inhalt der Kinder über ihre Hülle; das Control verbirgt sie dann ganz
  (`data-tl-state="clipped"` und `inert` an `__children`): kein halb gezeichnetes Bedienelement, nichts Erreichbares
  unter einem Nachbarn. Wird die Leiste wieder breit genug, zeigt es sie wieder.
- Eine Breadcrumb unter den Kindern ist Navigation und verschwindet nicht: kompakt zeigt sie nur den Sprung zurück
  (siehe Breadcrumb), und ihr Minimum ist dann `--tl-size-touch-target` statt `--tl-size-app-bar-content-min`. Dieses
  Minimum samt dem Innenabstand des Fokusrings hält `__children`, bevor der Titel auf sein Minimum geht: der Sprung
  zurück wird nie verborgen, ein langer Name kürzt. Der Platz dafür kommt aus dem Anteil des Titels: neben dem
  Sprung zurück gibt der Titel auch unter `--tl-size-app-bar-title-min` nach, im äußersten Fall bis auf nichts; die
  Leiste wird nie breiter als das Fenster, das Ende (`__trailing`) steht ganz darin.
- Eine Toolbar ohne Befehl rendert nichts; ihre Hülle verschwindet.

## Tokens

| Teil | Token |
|---|---|
| Höhe | `--tl-size-shell-bar` |
| Fläche, Schrift | `--tl-surface-layer`, `--tl-text-primary`; Titel `tl-type-heading-sm` |
| Linie (`--elevated`) | `--tl-border-width-sm`, `--tl-border-separator` |
| Abstände | `--tl-space-xs`, `--tl-space-sm` |
| Sicherer Bereich | Die Fläche reicht bis an den Rand. Oben kommt `safe-area-inset-top` zur Höhe und zum Innenabstand dazu; seitlich ist der Innenabstand mindestens `safe-area-inset-left` / `-right`. |
| Platz für das Überlaufmenü | Mindestbreite der Aktionen `--tl-size-control` |
| Titel | Minimum `--tl-size-app-bar-title-min` |
| Kinder (`__children`) | ihr Inhalt mindestens `--tl-size-app-bar-content-min` breit; was übersteht, schneidet die Hülle zur Seite ab, nie über die Aktionen und das Ende; ein Innenabstand von `--tl-focus-width` plus `--tl-focus-offset` hält den Fokusring eines Kinds sichtbar |
| Ende im kompakten Bildschirm | die Labels der Knöpfe am Ende (`__trailing`) sind visuell verborgen (`--tl-size-hidden`) und bleiben deren Name |

## Attribute

| Attribut | Wann |
|---|---|
| `tl-app-bar` | immer, an `<header>` |
| `tl-app-bar--elevated` | Variante `elevated` |
| `tl-app-bar__leading`, `tl-app-bar__children`, `tl-app-bar__trailing` | um die Kinder |
| `tl-app-bar__title` | am `h1`, mit `tl-type-heading-sm` |
| `tl-app-bar__actions` | um die Toolbar; mit `data-tl-overflow` an der Toolbar gibt sie zuerst nach |
| `data-tl-state="clipped"` (mit `inert`) | an `__children`, wenn ihr Inhalt nicht mehr hineinpasst: verborgen, behält seinen Platz zum Messen |

## Konformität

Eine AppBar besteht den Vertrag, wenn sie `<header>` mit genau einem `h1` ist, eine überlaufende Toolbar vor dem
Titel nachgibt und im Klassen-Gate keine Klasse ohne `tl-`-Präfix bleibt.
