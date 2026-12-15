---
description: Die Seite „Berechtigungen“ – welche Rolle darf welche Aktion an den Objekten eines Typs und an deren Attributen ausführen – wird als Matrix aus Kontrollkästchen dargestellt.
order: 50
translated-from: 7ff1b8521345825f4f3258111588133ef34472e6387affea92d6e433012f7c3c
---

# Berechtigungen

Eine Berechtigung erlaubt einer Rolle eine Aktion an den Objekten eines Typs: Der *Rolleneditor* darf beispielsweise Dokumente *schreiben*. Die Seite *„Berechtigungen“* zeigt diese Berechtigungen an und ermöglicht deren Bearbeitung. Wer tatsächlich eine Rolle für ein Objekt innehat, ist eine separate Frage, die auf der Seite [„Abdeckung“](doc:admin/access-control/coverage) beantwortet wird; beide zusammen entscheiden darüber, siehe [Zugriffskontrolle](doc:admin/access-control).

## Der Typbaum

Auf der linken Seite befinden sich die Module der Anwendung mit ihren Typen, mit denselben Spalten wie auf der Seite [„Abdeckung](doc:admin/access-control/coverage)“: Status, Rollen, die lesen dürfen, Rollenregeln, übergeordnete Rollen und übergeordneter Zugriff. Ein Modul hat keine eigenen Berechtigungen – wählen Sie einen Typ aus.

## Die Berechtigungsmatrix

Auf der rechten Seite die Berechtigungen des ausgewählten Typs:

- eine Zeile pro Rolle, die ein Benutzer für Objekte des Typs innehaben kann, gefolgt von Zeilen pro Rolle und Attribut, gruppiert nach *„Berechtigung für“* – dem Typ selbst oder einem seiner Attribute;
- eine Spalte pro Operation, die für den Typ gilt. Der Tooltip einer Spaltenüberschrift beschreibt die Operation und gibt an, welche Ansichten, Befehle und Skripte sie prüfen, sodass Sie sehen, was ein Kontrollkästchen tatsächlich freischaltet. Eine Attributzeile bietet nur Lese- und Schreibzugriff.

Der Tooltip einer Rolle gibt an, wozu die Rolle dient und wo sie zugewiesen ist.

Der Typ *„Zentrale Sicherheit“* zeigt auch die Berechtigungen an, die keinem Objekt zugeordnet sind: Die Gruppe *„SecurityRoot“* listet die Rollen mit den Operationen auf, über die sie in der Sicherheitswurzel verfügen, wie z. B. *„Administration“* und *„Externe Kommunikation*“. Der Tooltip einer solchen Spalte gibt an, was eine Rolle, der die Operation gewährt wurde, tun darf. Diese Kontrollkästchen zeigen nur die Berechtigungen an; sie werden in der Konfiguration der Anwendung geändert.

Klicken Sie auf ein Kontrollkästchen, um eine Berechtigung zu erteilen oder zu widerrufen. Ein Kontrollkästchen, das markiert ist, aber nicht angeklickt werden kann, wird durch eine andere Operation gehalten, die diese impliziert; sein Tooltip nennt diese Operation, und das ist das Kontrollkästchen, das geändert werden muss. Eine als unwirksam markierte Rollenzeile verfügt zwar über eine Berechtigung, aber keine Regel weist einem Benutzer diese Rolle jemals für Objekte dieses Typs zu – die Berechtigung ist überflüssiger Ballast, den Sie genauso gut widerrufen können.

Ein Typ, der seine Entscheidungen an einen übergeordneten Zugriffstyp delegiert, von der Zugriffskontrolle ausgeschlossen ist oder von der Anwendung intern verwendet wird, hat keine Berechtigungen. Die Seite erklärt dann, warum dies so ist, anstatt eine Matrix anzuzeigen.

## Änderungen werden mit *„Konfiguration anwenden*“ wirksam

Ein Klick speichert die Änderung sofort in der Anwendungskonfiguration, aber die laufende Anwendung verwendet weiterhin die alten Berechtigungen: Die geänderte Zelle wird als „noch nicht wirksam“ gekennzeichnet. Klicken Sie oben im Baum*auf „Konfiguration anwenden“*, wenn Sie fertig sind. Nach einer Bestätigung liest das System die gespeicherte Zugriffsdefinition erneut ein und startet die Zugriffsdienste neu, was einen Moment dauert. Führen Sie eine Auflistung Ihrer Änderungen durch und wenden Sie sie in einem Durchgang an – die Zugriffsdienste für jedes Kontrollkästchen neu zu starten, ist eine gute Möglichkeit, einen Nachmittag zu verbringen.
