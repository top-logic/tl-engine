# Vertrag: Rollbereich

Ein senkrecht rollender Bereich, der zeigt, dass sein Inhalt über eine Kante hinaus weitergeht: Der Inhalt blendet zu
dieser Kante hin aus. Das gilt auch, wo der Browser den Rollbalken verbirgt (Telefon, macOS). Gebraucht, wo der Benutzer
etwas liest, bevor er entscheidet: die Karte einer Freigabe im Chat, der Körper eines Dialogs.

Die Klasse gibt nur den Hinweis. Höhe, `overflow` und Innenabstand sind Sache des Elements, an dem sie steht.

## Attribute

| Attribut | Wann |
|---|---|
| `tl-scroll-area` | immer; am rollenden Element selbst |
| `data-tl-state~="more-below"` | unter dem sichtbaren Teil steht weiterer Inhalt |
| `data-tl-state~="more-above"` | über dem sichtbaren Teil steht weiterer Inhalt |

Beide Zustände können zugleich gelten; passt der Inhalt ganz, gilt keiner. Gesetzt werden sie von `useScrollArea` der
Bridge (`bridge/scroll-area.ts`): Der Hook liefert die Ref für das Element und misst beim Rollen, bei einer Größenänderung
und wenn der Inhalt wächst oder schrumpft (ein aufgeklapptes Detail, ein geladenes Bild).

## Darstellung

- Die Blende ist eine Maske (`mask-image`), keine Ebene über dem Inhalt: Sie fängt keinen Zeiger, passt auf jeden Grund in
  beiden Modi und fehlt am Ende des Inhalts, sodass die letzte Zeile frei steht.
- Ein Element, das den Fokus erhält oder angesprungen wird, rollt bis vor die Blende (`scroll-padding-block`).
- Was im Bereich schwebt (Menü, Popover), gehört an den Body, sonst blendet die Maske es mit aus.
- Mit erzwungenen Farben (`forced-colors`) steht statt der Blende eine Linie an der Kante.

## Tokens

| Teil | Token |
|---|---|
| Höhe der Blende, Abstand beim Rollen | `--tl-space-xl`, höchstens ein Drittel des Bereichs |
| Linie bei erzwungenen Farben | `--tl-border-width-md` |

## Konformität

Ein Rollbereich besteht den Vertrag, wenn er an jeder Kante, hinter der Inhalt steht, den Zustand trägt, am Ende des Inhalts
keinen, und wenn der Zustand folgt, sobald der Inhalt wächst.
