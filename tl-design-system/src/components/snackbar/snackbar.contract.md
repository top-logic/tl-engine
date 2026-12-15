# Vertrag: Snackbar

Eine kurze Meldung unten über der Seite, die von selbst geht: „Gespeichert“, ein Fehler eines Befehls. Ein `tl-alert`
mit eigener Hülle: Bedeutung, Farbe und Ansage wie beim Alert, dazu Lage, Ebene, Schatten und Bewegung.

## Zustand

Das Control ist `TLSnackbar` (`ReactSnackbarControl`, `SnackbarStateJson`).

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `variant` | `info` \| `success` \| `warning` \| `error` | Bedeutung, gerendert als `data-tl-role`. |
| `message` / `content` | string / HTML | Text oder HTML (z. B. Titel `tl-alert__title` und Liste aus `CommandErrors`). |
| `duration` | number | ms bis zum Gehen, die Lesezeit des Textes eingerechnet; `0` bleibt stehen. |
| `visible` | boolean | Sichtbar. |
| `generation` | number | Fassung der Meldung; `dismiss` nennt sie. |

## Aktionen

| Aktion | Argument | Wann |
|---|---|---|
| `dismiss` | `generation` | nach der Dauer, oder Klick auf `tl-alert__close`, jeweils nach dem Ausblenden |

## Verhalten

- Die Dauer folgt der Länge des Textes: 5 s zum Bemerken, dazu 60 ms je Zeichen zum Lesen. Die Regel gilt für jede
  Bedeutung; eine Meldung mit vielen Gründen steht darum entsprechend lange. Der Server rechnet
  (`ReactSnackbarControl`), die Komponente liest `duration`.
- Zeigen und Tastaturfokus in der Meldung halten sie an. Halten verkürzt nie: danach steht sie für den Rest ihrer
  Dauer, mindestens aber eine kurze Frist. Was eine Meldung hält, endet mit ihr; die nächste zählt von vorn.
- Sie ist nie höher als das Fenster. Ein längerer Text rollt; Titel und Schließen-Knopf bleiben stehen. Nur solange er
  rollt, ist `tl-alert__message` eine Tab-Station mit Namen.
- Beim Gehen trägt sie `data-tl-state~="exiting"` für `--tl-duration-base`; das TSX liest die Dauer aus dem Token.
- Der Fokus bleibt, wo er ist; die Meldung wird angesagt: `role="alert"` bei `error`, sonst `role="status"`.

## Tokens

| Teil | Token |
|---|---|
| Fläche, Linie, Text, Knopf | aus `tl-alert` |
| Lage | unten mittig, Abstand `--tl-space-md`, höchstens `--tl-size-toast-max` breit; der Abstand gilt ab dem sicheren Bereich (`safe-area-inset-*` unten und an den Seiten) |
| Höhe | höchstens `--tl-size-viewport-height` ohne die sicheren Bereiche und oben wie unten `--tl-space-md` |
| Ebene | `--tl-layer-toast` |
| Schatten | `--tl-shadow-drag` |
| Einstieg | verschiebt sich um `--tl-space-sm` |
| Liste im Text | Abstand `--tl-space-2xs`, Einzug `--tl-space-lg` |
| Bewegung | `--tl-duration-base`, `--tl-easing-entrance`, `--tl-easing-exit` |

## Attribute

| Attribut | Wann |
|---|---|
| `tl-alert` + `tl-snackbar` + `data-tl-role` | immer |
| `role="alert"` | `error` |
| `role="status"` | `info`, `success`, `warning` |
| `data-tl-state~="exiting"` | während sie geht |
| `tabindex="0"` + `role="group"` + `aria-label` | am `tl-alert__message`, solange der Text rollt |

## Konformität

Eine Snackbar besteht den Vertrag, wenn sie den Alert-Vertrag erfüllt, Fehler sofort und alles andere höflich ansagt,
den Fokus nicht nimmt, nie über das Fenster hinausreicht und im Klassen-Gate keine Klasse ohne `tl-`-Präfix bleibt.
