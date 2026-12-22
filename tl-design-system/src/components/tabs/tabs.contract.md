# Vertrag: Tabs

Reiter, die zwischen Inhalten desselben Orts wechseln. TopLogic garantiert Zugänglichkeit, nicht das
Aussehen; wer ins Bild passen will, liest die Tokens.

## Zustand

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `tabs` | Liste | Die Reiter in ihrer Reihenfolge; je Reiter `id`, `label`, optional `icon`. |
| `selectedId` | string | Id des gewählten Reiters; genau einer ist gewählt. |

## Aktionen

| Aktion | Wirkung |
|---|---|
| `selectTab` | wählt den Reiter `tabId`; sein Panel erscheint, die anderen sind `hidden` |

## Tastatur

Roving-Tabindex: der gewählte Reiter trägt `tabindex="0"`, alle anderen `tabindex="-1"`. Pfeile wählen
und fokussieren in einem Schritt.

| Taste | Wirkung |
|---|---|
| `ArrowRight`, `ArrowLeft` | nächster, vorheriger Reiter wird gewählt und fokussiert; am Ende geht es vorn weiter (zyklisch) |
| `Home`, `End` | erster, letzter Reiter wird gewählt und fokussiert |
| `Tab` | vom Reiter ins Panel |

## Überlauf

Sind die Reiter breiter als ihr Behälter, scrollt die Reiterreihe (`tl-tabs__list`) waagerecht in sich, ohne
sichtbaren Balken; kein Vorfahr scrollt mit. Behälter und Leiste schrumpfen auf ihren Platz (`min-width: 0`).

Die Leiste (`tl-tabs__strip`) trägt die Reiterreihe auf ihrer ganzen Breite. Die Reiterreihe lässt sich wischen und
mit Mausrad und Trackpad seitlich scrollen (unten). Dass weitere Reiter folgen, zeigt ein Scrollknopf über dem Rand, an
dem es weitergeht (`tl-tabs__scroll`, `data-tl-edge="start"` am Anfang, `"end"` am Ende der Schreibrichtung: von links
nach rechts links und rechts, von rechts nach links umgekehrt, der Chevron gespiegelt): er liegt über der Reiterreihe,
nimmt keinen Platz und darf einen herausgescrollten Reiter teilweise verdecken. Da ist ein Knopf nur, solange in seiner
Richtung Reiter verdeckt sind, sonst trägt er `hidden` — am Anfang nur der am Ende, in der Mitte beide, am Ende nur der
am Anfang, ohne Überlauf keiner. Am Anschlag verschwindet der Knopf dieses Rands also und gibt den ersten bzw. letzten
Reiter frei. Der Knopf steht auf der Fläche des Knopfs über einer Fläche (`tl-overlay__action`, Vertrag Overlay: Fläche,
Rand und Schatten wie ein Popover), damit er auf jedem Grund und über jedem Reiter als eigenes Element erkennbar ist. Ein Druck scrollt um etwa eine sichtbare
Breite der Reiterreihe (`PAGE_FRACTION`), animiert, außer bei `prefers-reduced-motion`. Scrollen ändert die Breite der
Reiterreihe nie.

Solange die Reiter überlaufen, scrollt eine senkrechte Drehung des Mausrads über der Reiterreihe diese seitlich, direkt
um die Weite der Drehung und ohne eigene Animation; Zeilen- und Seitenschritte (`deltaMode`) werden in Pixel
umgerechnet (eine Zeile `WHEEL_LINE_WIDTH`, eine Seite die sichtbare Breite). Die Reiterreihe nimmt dann jede solche
Drehung an (`preventDefault`), auch an ihrem Ende, sodass der Bereich darunter nicht plötzlich losscrollt. Dem Browser
bleiben: Strg+Mausrad (Zoom), waagerecht überwiegende Bewegungen (Wischen auf dem Touchpad, Kippen des Rads) und jedes
Mausrad, solange die Reiter passen. Das Mausrad wählt nie einen Reiter.

Die Knöpfe sind eine Hilfe für Zeiger und Finger: `tabindex="-1"`, kein Tab-Halt, ein Druck lässt den Fokus, wo er
ist. Die Tastatur erreicht jeden Reiter über die Pfeile, `Home` und `End` (oben); der Fokus wandert ohne Scrollen der
Vorfahren (`preventScroll`). Auf reinen Finger-Geräten misst die Fläche des Knopfs (`tl-overlay__action`)
`--tl-size-touch-target`, und die Trefffläche des Knopfs ist genau diese Fläche (Vertrag des Overlays): ein Tipp auf die
Fläche scrollt, auch auf ihren Innenabstand; ein Tipp daneben trifft den Reiter darunter. Ein Reiter ist dort mindestens
`--tl-size-touch-target` hoch.

Der gewählte Reiter wird sichtbar gehalten, sobald die Wahl wechselt (Zeiger, Tastatur, Server), beim Erscheinen,
wenn der Überlauf beginnt oder endet und wenn sich der Platz der Leiste oder ihr Inhalt ändert (Behälter schmaler
oder breiter, aus `hidden` gezeigt, Reiter hinzu, weg, umbenannt). Sichtbar heißt dabei auch: nicht unter einem
Scrollknopf; ein Reiter unter einem Knopf rückt neben ihn, am Anschlag so weit es geht (dort ist der Knopf weg).
Gescrollt wird dafür nur die Reiterreihe (`scrollLeft`, von rechts nach links negativ), nie über `scrollIntoView`, das
jeden Vorfahren mitscrollte.
Ein schon sichtbarer Reiter bewegt nichts.

Die Engine bündelt das in `useScrollStrip` (das Mausrad in `useWheelScroll`) und der Leiste `TabStrip`; alle
Reiterleisten nutzen beide. Der Reiter-Adapter einer Material-UI-Oberfläche nutzt `useWheelScroll` und behält die
Scrollknöpfe der Material-UI-`Tabs` (`scrollButtons="auto"`, auf Touch-Geräten verborgen): er folgt dem Bild des
Material-UI-Themes.

## Tokens

| Teil | Token |
|---|---|
| Reiterreihe, Abstand der Reiter | `--tl-space-xs` |
| Leiste, Innenabstand seitlich | `--tl-space-sm` |
| Leiste, Linie darunter (steht, während die Reiter scrollen) | `--tl-border-width-sm`, `--tl-border-separator` |
| Scrollknopf | `tl-button--icon --sm --ghost`; Icon Chevron links, rechts (von rechts nach links gespiegelt) |
| Scrollknopf, Fläche | die von `tl-overlay__action` (Vertrag Overlay); ihr Außenabstand `--tl-space-xs` hält sie vom Rand der Leiste |
| Reiter, Höhe | `--tl-size-bar` (so hoch wie die Toolbar) |
| Reiter, Abstände | `--tl-space-md` seitlich, `--tl-space-xs` zwischen Icon und Label |
| Reiter, Text | `--tl-text-secondary`; der gewählte `--tl-text-primary` |
| Zeiger darüber | `--tl-text-primary`, `--tl-surface-interactive-hover` |
| Akzentlinie unter dem gewählten Reiter | `--tl-border-width-accent`, `--tl-border-interactive` |

Den Fokusring liefert `base.css` über `:focus-visible`; am Reiter liegt er innen (`outline-offset`
−`--tl-focus-offset`), weil die Reiterreihe scrollt und schneidet. Der gewählte Reiter hat kein eigenes Gewicht:
nichts springt beim Wechsel; alle Reiter tragen `tl-type-body`.

## Attribute

| Attribut | Wann |
|---|---|
| `tl-tabs` | am Behälter aus Leiste und Panels |
| `tl-tabs__strip` | an der Leiste um die Reiterreihe |
| `tl-tabs__list` | an der Reiterreihe, mit `role="tablist"`; einziges scrollendes Element |
| `tl-overlay__action tl-tabs__scroll` + `data-tl-edge` | an der Fläche jedes Scrollknopfs in der Leiste, hinter der Reiterreihe, über dem linken (`start`) bzw. rechten (`end`) Rand der Reiterreihe; `hidden`, solange in seiner Richtung kein Reiter verdeckt ist. Darin ein `<button type="button">` mit `tl-button tl-button--icon tl-button--sm tl-button--ghost`, `tabindex="-1"` und `aria-label` (`js.tabs.scrollStart`, `js.tabs.scrollEnd`) |
| `tl-tabs__tab` | an jedem Reiter; ein `<button type="button">` mit `role="tab"` und `tl-type-body` |
| `aria-selected="true"` | am gewählten Reiter; die anderen tragen `aria-selected="false"` |
| `aria-controls` | am Reiter, mit der Id seines Panels; das Panel trägt `aria-labelledby` mit der Id des Reiters |
| `tabindex` | `0` am gewählten, `-1` an den anderen Reitern |
| `tl-tabs__panel` | am Inhalt; `role="tabpanel"`; ein nicht gewähltes Panel trägt `hidden` |

## Konformität

Tabs bestehen den Vertrag, wenn die Reiterreihe `role="tablist"` trägt, jeder Reiter ein `<button>` mit
`role="tab"`, `aria-selected` und `aria-controls` ist, genau einer `aria-selected="true"` trägt, jedes
Panel `role="tabpanel"` mit `aria-labelledby` hat, die Reiterreihe bei Überlauf allein scrollt und einen Scrollknopf
nur über einem Rand mit verdeckten Reitern zeigt, ohne dass Scrollen ihre Breite ändert, das Mausrad sie bei Überlauf seitlich scrollt,
die Tastatur oben vollständig wirkt und im
Klassen-Gate keine Klasse ohne `tl-`-Präfix hinterlässt.

## Leser

Der Picker (`tl-picker__tabs`) liest die Reiter und ihre Tastatur über `useTabList`.
