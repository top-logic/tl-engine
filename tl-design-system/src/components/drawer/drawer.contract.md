# Vertrag: Drawer

Eine Schublade vom Rand: Detail zu einer Liste, Navigation auf kleinen Bildschirmen. TopLogic garantiert
Zugänglichkeit und Verhalten, nicht das Aussehen.

## Zustand

Das Control ist `TLDrawer` (`ReactDrawerControl`).

| Schlüssel | Typ | Bedeutung |
|---|---|---|
| `open` | boolean | Offen: `data-tl-state~="open"`. |
| `position` | `left` \| `right` \| `bottom` | Rand; gerendert als `tl-drawer--start`, `--end`, `--bottom`. |
| `size` | `narrow` \| `medium` \| `wide` | Maß. |
| `anchor` | `viewport` \| `container` | Am Viewport oder im Behälter (`tl-drawer--container`). |
| `width` | number, optional | Ausdehnung in px statt des Maßes (Breite, unten Höhe). |
| `title` | string, optional | Mit Titel steht ein `tl-titlebar` mit Schließen-Knopf. |
| `toolbar` | Toolbar, optional | Befehle zum gezeigten Objekt im Kopf zwischen Titel und Schließen-Knopf (`tl-titlebar__actions`), nur solange die Schublade offen ist. |
| `modal` | boolean, optional | Modal: mit Scrim, Fokus gefangen (`ReactDrawerControl.setModal`). |
| `label` | string, optional | Zugänglicher Name einer Schublade ohne Titel (`aria-label`). |

## Aktionen

| Aktion | Wann |
|---|---|
| `close` | Escape, Schließen-Knopf, Klick auf den Scrim einer modalen Schublade |

## Verhalten

- **Ohne Scrim (nicht modal):** beim Öffnen geht der Fokus auf das erste fokussierbare Element, sonst auf die
  Schublade; keine Falle, die Seite bleibt bedienbar; beim Schließen kehrt der Fokus zurück. Geschlossen ist sie
  `inert`.
- **Mit Scrim (modal, `modal`):** vor der offenen Schublade steht ein `tl-drawer__scrim`, sie trägt `role="dialog"`
  und `aria-modal="true"`, der Fokus ist gefangen, ein Klick auf den Scrim schließt, beim Schließen kehrt der Fokus
  zurück. Am Viewport deckt der Scrim (`tl-drawer__scrim--viewport`) die Seite, im Behälter nur den Behälter. Leser
  ist `TLSideRail` (`side-rail.contract.md`).
- Beim Öffnen geht der Fokus nie auf einen Befehl im Kopf, sondern auf das nächste Element, den Schließen-Knopf.
  Dorthin geht er auch von einem Befehl, sobald die Befehle für ein anderes Objekt gelten (`adaptive-detail.contract.md`)
  oder der letzte von ihnen verschwindet.
- **Rückkehr des Fokus:** an das Element, das ihn vor dem Öffnen hatte. Gibt es das nicht mehr (die gelöschte Zeile), an
  die Liste, über der die Schublade liegt (`adaptive-detail.contract.md`). Über einem offenen Dialog wartet die Rückkehr,
  bis er geschlossen ist. Kommt oder geht die offene Schublade mit einer anderen Darstellung ihres Behälters (die Breite
  überschreitet die Schwelle), sorgt der Behälter für den Fokus; die Schublade nimmt ihn nicht und gibt ihn nicht zurück.
- Escape schließt.
- **Im Behälter** hat die geschlossene Schublade keine Box (`display: none`, gesetzt am Ende des Schließens): aus dem
  Rand geschoben, vergrößerte sie den rollbaren Bereich ihres Ankers, und ein Fokus rollte ihn seitwärts.

## Tokens

| Teil | Token |
|---|---|
| Fläche | `--tl-surface-overlay`, Schrift `--tl-text-primary`; Schatten `--tl-shadow-dialog` nur offen |
| Ebene | `--tl-layer-overlay`; im Behälter `--tl-layer-raised` |
| Scrim im Behälter | `--tl-surface-scrim`, Ebene `--tl-layer-raised` |
| Scrim am Viewport | `--tl-surface-scrim`, Ebene `--tl-layer-overlay` |
| Maße | `--tl-size-drawer-narrow`, `--tl-size-drawer-medium`, `--tl-size-drawer-wide` |
| Bewegung | `transform` über `--tl-duration-base`, kommend `--tl-easing-entrance`, gehend `--tl-easing-exit` |
| Kopf | `tl-titlebar`; eine überlaufende Toolbar gibt ihre Beschriftungen vor dem Titel her, ihre Icons nicht (`titlebar.contract.md`) |
| Körper | Innenabstand `--tl-space-md` |
| Sicherer Bereich am Viewport | Die Fläche reicht bis an den Rand; der Innenabstand der Schublade ist der sichere Bereich (`safe-area-inset-*`) ihrer Ränder. Seitliche Schublade: oben, unten und ihr Rand; untere Schublade: links, rechts und unten. Die Breite bleibt. Im Behälter nichts. |
| Ring im Behälter | innen, um `--tl-focus-offset` eingerückt |

## Attribute

| Attribut | Wann |
|---|---|
| `tl-drawer` + `tl-drawer--start` \| `--end` \| `--bottom` + `tl-drawer--narrow` \| `--medium` \| `--wide` | immer, an `aside` |
| `tl-drawer--container` | im Behälter verankert; der Fokusring liegt innen (der Behälter beschneidet) |
| `data-tl-state~="open"` | offen |
| `inert` | geschlossen |
| `aria-labelledby` | mit Titel, auf `tl-titlebar__title` |
| `role="dialog"` + `aria-modal="true"` | nur mit Scrim |
| `tl-titlebar__actions` | im Kopf, um die `tl-toolbar`; nur offen und mit `toolbar`, ohne Platz, wenn alle Befehle verborgen sind |
| `tl-drawer__body` | Inhalt |
| `tl-drawer__scrim` | Scrim einer modalen Schublade, vor ihr im DOM |
| `tl-drawer__scrim--viewport` | der Scrim einer am Viewport verankerten modalen Schublade |

## Konformität

Ein Drawer besteht den Vertrag, wenn er geschlossen `inert` ist, ohne Scrim den Fokus nicht fängt und zurückgibt, mit
Scrim modal ist, Escape schließt und im Klassen-Gate keine Klasse ohne `tl-`-Präfix bleibt.
