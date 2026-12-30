# Vertrag: AppShell

Der Rahmen einer Anwendung: Kopf, systemweite Hinweise, Inhalt, Fuß, Snackbar. TopLogic garantiert Landmarken
und Verhalten, nicht das Aussehen.

## Zustand

Das Control ist `TLAppShell` (`ReactAppShellControl`).

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `header` | Kind, optional | Kopf, meist die AppBar |
| `notices` | Kind, optional | Hinweise zwischen Kopf und Inhalt |
| `content` | Kind | Inhalt, füllt den Rest |
| `footer` | Kind, optional | Fuß, meist die BottomBar |
| `snackbar` | Kind | Meldungsdienst |

## Verhalten

- Der Breakpoint (768 px Fensterbreite) steht an einer Stelle der Brücke (`useDisplayClass`). Die Darstellungsklasse
  ist eine Eigenschaft des Browserfensters: Shell, Dialoge neben der Shell, Portale und Tooltips sehen dieselbe. Die
  Brücke meldet sie dem Server für jedes Fenster, auch ohne Shell, und setzt sie als `data-tl-display` an `<html>`,
  bevor etwas gerendert ist. Die Shell setzt es zusätzlich an ihrer Wurzel, für Stylesheets einer Anwendung; keine
  Regel des Pakets braucht es dort.
- Es gilt der nächste Vorfahre mit `data-tl-display`: ein `DisplayClassProvider` (Vorschau, Test) legt für seinen
  Inhalt eine andere Klasse fest als die des Fensters. Eine Regel für schmale Bildschirme liest
  `[data-tl-display~="compact"]` und nimmt an der ersten Klasse dahinter aus, was darin wieder breit ist:
  `[data-tl-display~="compact"] .tl-x:not(:where([data-tl-display~="compact"] [data-tl-display~="regular"] *))`.
  Das `:where()` lässt die Spezifität, wie sie ist.
- Der Inhalt ist das Landmark `<main>`.

## Tokens

Keine Fläche, kein Maß der Shell selbst; Kopf und Fuß bringen ihre (`--tl-size-shell-bar`).

Sicherer Bereich: der Inhalt hat seitlich den Innenabstand `safe-area-inset-left` / `-right`, ohne Fuß auch unten
`safe-area-inset-bottom`. Ohne Kopf hat die Shell oben den Innenabstand `safe-area-inset-top`. Kopf und Fuß halten
ihren Rand selbst, damit ihre Fläche bis an den Rand reicht.

## Attribute

| Attribut | Wann |
|---|---|
| `tl-app-shell` | immer |
| `data-tl-display="compact"` \| `"regular"` | immer; Regeln des Pakets lesen es an `<html>` oder am nächsten Vorfahren (siehe Verhalten) |
| `tl-app-shell__header`, `tl-app-shell__notices`, `tl-app-shell__footer` | um Kopf, Hinweise, Fuß |
| `tl-app-shell__content` | an `<main>` um den Inhalt |

## Konformität

Eine Shell besteht den Vertrag, wenn ihr Inhalt in `<main>` steht, sie `data-tl-display` setzt und keine Regel des
Pakets den Breakpoint wiederholt.
