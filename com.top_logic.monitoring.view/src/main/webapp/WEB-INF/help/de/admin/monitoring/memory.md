---
description: Der Reiter Speicher - ein Diagramm des Speicherverbrauchs der Anwendung im Zeitverlauf, mit den Garbage Collections.
order: 25
translated-from: ec0efdd19fa51863276a1dfeb5b219613f22c1ba86499dfe6e09cf778c93609a
---

# Speicher

Der Reiter *Speicher* zeigt den Speicherverbrauch der Anwendung als Diagramm über die Zeit – der Film zur Momentaufnahme des Reiters [Anwendung](doc:admin/monitoring/application).

## Das Diagramm lesen

Die Zeit läuft am unteren Rand entlang. Die Linien zeigen, in MB auf der linken Achse:

- *Belegt* – den Speicher, den Daten belegen.
- *Reserviert* – den Speicher, den sich die Java-VM vom Betriebssystem genommen hat.
- *Maximal* (gestrichelt) – das meiste, was sich die Java-VM nehmen darf.

Die Balken, gezählt auf der rechten Achse, sind die *Garbage Collections*: wie oft die Java-VM seit dem vorigen Punkt des Diagramms ihren Speicher aufgeräumt hat. Fahren Sie mit der Maus über das Diagramm, um die Werte eines Zeitpunkts abzulesen. Drehen Sie das Mausrad (oder ziehen Sie zwei Finger auseinander), um in einen Zeitraum hineinzuzoomen, und ziehen Sie, um sich darin zu bewegen; *Zoom zurücksetzen* holt das ganze Bild zurück.

Eine gesunde Anwendung zeichnet einen Sägezahn: *Belegt* steigt, eine Garbage Collection bringt es wieder herunter. Sorgen sollten Sie sich machen, wenn die Talsohlen der Zähne immer weiter Richtung *Maximal* steigen oder wenn die Balken dichter werden, während *Belegt* nahe am oberen Rand bleibt – dann ist die Anwendung mit Aufräumen beschäftigt statt mit Arbeiten.

## Gut zu wissen

- Die Werte zeichnet der Dienst *Speicherprotokollierung* auf, standardmäßig einmal pro Minute, und hebt sie 24 Stunden auf. Läuft er nicht, sagt das Diagramm, dass nichts aufgezeichnet wurde; prüfen Sie ihn im Reiter [Dienste](doc:admin/system/services).
- *Aktualisieren* in der Werkzeugleiste zeichnet das Diagramm neu, mit den seither aufgezeichneten Werten.
