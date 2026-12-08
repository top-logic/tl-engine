---
description: Die Seite Rechte - welche Rolle welche Operation an den Objekten eines Typs und an seinen Attributen ausführen darf, bearbeitet als Matrix aus Ankreuzfeldern.
order: 50
translated-from: f8de103a37f584431c1a13516af003c8589961fd118d3008779712e3143045fd
---

# Rechte

Ein Recht erlaubt einer Rolle eine Operation an den Objekten eines Typs: Die Rolle *Redakteur* darf etwa Dokumente *Schreiben*. Die Seite *Rechte* zeigt und bearbeitet diese Erlaubnisse. Wer eine Rolle an einem Objekt tatsächlich hat, ist eine andere Frage, die die Seite [Abdeckung](doc:admin/access-control/coverage) beantwortet; erst beides zusammen entscheidet, siehe [Zugriffskontrolle](doc:admin/access-control).

## Der Typbaum

Links die Module der Anwendung mit ihren Typen, mit denselben Spalten wie auf der Seite [Abdeckung](doc:admin/access-control/coverage): Status, leseberechtigte Rollen, Rollenregeln, Rollenelternobjekte und Zugriffselternobjekt. Ein Modul hat keine eigenen Rechte – wählen Sie einen Typ aus.

## Die Rechtematrix

Rechts die Rechte des ausgewählten Typs:

- eine Zeile je Rolle, die ein Benutzer an Objekten des Typs haben kann, gefolgt von Zeilen je Rolle und Attribut, gruppiert nach *Recht an* – dem Typ selbst oder einem seiner Attribute;
- eine Spalte je Operation, die auf den Typ anwendbar ist. Der Tooltip eines Spaltenkopfs nennt die Ansichten, Befehle und Skripte, die diese Operation prüfen – so sehen Sie, was ein Häkchen tatsächlich freischaltet. Eine Attributzeile bietet nur Lesen und Schreiben an.

Ein Klick auf ein Ankreuzfeld gewährt oder entzieht das Recht. Ein angekreuztes Feld, das sich nicht anklicken lässt, ist über eine andere Operation gehalten, die es impliziert; sein Tooltip nennt diese Operation, und deren Feld ist das richtige zum Ändern. Eine als unwirksam markierte Rollenzeile hat zwar Rechte, aber keine Regel gibt einem Benutzer diese Rolle je an Objekten dieses Typs – das Recht ist toter Ballast, den Sie ebenso gut entziehen können.

Ein Typ, der seine Entscheidungen an ein Zugriffselternobjekt abgibt, von der Zugriffskontrolle ausgenommen ist oder nur intern von der Anwendung verwendet wird, hat keine Rechte. Die Seite erklärt dann, warum, statt eine Matrix zu zeigen.

## Änderungen wirken mit *Konfiguration anwenden*

Ein Klick speichert die Änderung sofort in der Anwendungskonfiguration, die laufende Anwendung arbeitet aber weiter mit den alten Rechten: Die geänderte Zelle ist als noch nicht wirksam markiert. Drücken Sie *Konfiguration anwenden* über dem Baum, wenn Sie fertig sind. Nach einer Rückfrage wird die gespeicherte Zugriffsdefinition neu eingelesen und die Zugriffsdienste werden neu gestartet, was einen Moment dauert. Sammeln Sie Ihre Änderungen und wenden Sie sie in einem Rutsch an – die Zugriffsdienste für jedes einzelne Häkchen neu zu starten ist eine prima Methode, einen Nachmittag herumzubringen.
