---
description: Der Reiter Änderungen - die Commits aller Benutzer an den Daten, was jeder davon geändert hat, und das Zurücknehmen oder Wiederherstellen eines Commits.
order: 70
translated-from: 3017313b7691ae575d1ca2289b465fdcc1f500ba3e20602e9c7bc76c1045c3c9
---

# Änderungen

Der Reiter *Änderungen* ist das Logbuch der Anwendung: Jedes Mal, wenn jemand etwas speichert, wird ein Commit mit Nummer, Zeit, Autor und Nachricht festgehalten. Hier sehen Sie die Commits aller Benutzer – und können einen zurücknehmen, den es nie hätte geben sollen.

## Die Commits auswählen

Die Zeile über der Tabelle wählt aus, welche Commits angezeigt werden:

- *Bereich* schaltet um zwischen einem Bereich von Zeitpunkten (*Datum*) und einem Bereich von Commit-Nummern (*Revision*). Beim Umschalten wird der aktuelle Bereich in die andere Art umgerechnet.
- *Von (inklusiv)* und *Bis (exklusiv)* bzw. *Von Revision (inklusiv)* und *Bis Revision (exklusiv)* geben den Bereich an. Ein leeres Feld lässt den Bereich auf dieser Seite offen. Anfangs umfasst der Bereich den heutigen Tag.
- *Vorheriger Bereich* und *Nächster Bereich* (die Pfeile) verschieben den Bereich um seine eigene Breite, etwa einen Tag zurück oder vor. Dafür müssen beide Enden ausgefüllt sein.
- *Aktualisieren* (zwischen den Pfeilen) übernimmt den eingegebenen Bereich und zeigt zusätzlich die Commits seit der letzten Aktualisierung.
- *Systemänderungen anzeigen* listet auch Commits, die die Anwendung selbst ausgeführt hat, ohne eine Person als Autor.
- *Systemobjekte anzeigen* listet auch Commits, die nur technische Objekte der Anwendung geändert haben, nicht Ihre fachlichen Daten.

Die Tabelle folgt Ihrer Eingabe nicht beim Tippen: Sie ändert sich erst, wenn Sie einen der drei Knöpfe drücken.

## Die Liste der Commits

Die Spalten sind *Revision* (die Commit-Nummer), *Datum*, *Autor*, *Nachricht* und *Zurückgenommen*, das einen Commit markiert, den ein späterer rückgängig gemacht hat. Der neueste Commit steht oben.

## Die Details eines Commits

Ein Doppelklick auf einen Commit (oder Enter) öffnet den Dialog *Änderungen des Commits*. Unter Nummer, Datum, Autor und Nachricht des Commits hat seine Tabelle eine Zeile je angelegtem oder gelöschtem Objekt und eine Zeile je geändertem Attribut eines geänderten Objekts: *Art*, *Objekt*, *Attribut*, *Alter Wert* und *Neuer Wert*.

- *Änderung zurücknehmen* nimmt den Commit nach einer Rückfrage zurück. Das Zurücknehmen ist ein eigener neuer Commit, und der ursprüngliche ist danach in der Liste als *Zurückgenommen* markiert.
- *Änderung wiederherstellen* wird stattdessen bei einem zurückgenommenen Commit angeboten: Es wendet seine Änderungen erneut an.
- *Schließen* schließt den Dialog, ohne etwas zu ändern.

Zurücknehmen funktioniert auch mit Zurücknahmen: Wer eine Zurücknahme zurücknimmt, bekommt zurück, was sie zurückgenommen hat. So aufgeräumt war Zeitreisen selten – trotzdem ändert es die Live-Daten aller Benutzer, also prüfen Sie die Details, bevor Sie den Knopf drücken.
