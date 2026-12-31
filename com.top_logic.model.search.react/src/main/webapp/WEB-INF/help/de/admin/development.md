---
description: Der Abschnitt „Entwicklung der Verwaltung“ – die TL-Script-Konsole zur Ausführung von Ausdrücken in der Live-Anwendung.
order: 90
translated-from: 462110c836ed40ece3a1f286d68fcc049ff4038084d05d423e0e3bd8136329c5
---

# Entwicklung

Der Abschnitt *„Entwicklung“* der [Administration](doc:admin) enthält die *Skript-Konsole*: Hier können Sie einen TL-Script-Ausdruck eingeben, ihn in der laufenden Anwendung ausführen und die Rückgabe anzeigen. Dies ist der schnellste Weg, um die Frage „Wie viele davon haben wir eigentlich?“ zu beantworten, ohne dafür eine Ansicht erstellen zu müssen.

## Die Skript-Konsole

Die Konsole ist zweigeteilt: Der Editor oben nimmt das Skript auf, die Tabelle darunter zeigt das Ergebnis an. Ziehen Sie die Trennlinie, um einem der beiden Bereiche mehr Platz zu geben.

Der Editor versteht TL-Script: Er hebt die Syntax hervor und bietet Vervollständigungsvorschläge an, jeweils mit der dazugehörigen Dokumentation. Schreiben Sie einen einzelnen Ausdruck, zum Beispiel

```
all(`my.module:MyType`).filter(x -> $x.get(`my.module:MyType#name`).startsWith("A"))
```

Die Symbolleiste führt es auf eine von zwei Arten aus:

- *„Auswerten“* – führt das Skript ohne Transaktion aus. Verwenden Sie diese Option für alles, was nur liest: Abfragen, Zählungen, Überprüfen einer Berechnung. Zum Erstellen, Ändern oder Löschen persistenter Objekte ist *„Anwenden“* erforderlich.
- *„Anwenden“* – führt das Skript in einer Transaktion aus und führt ein Commit durch. Was auch immer das Skript erstellt, ändert oder löscht, wird gespeichert, genau so, als hätte ein Benutzer dies getan. Die Änderung wird mit einer Commit-Meldung protokolliert, in der das Skript genannt wird.

Ein leerer Editor führt nichts aus und zeigt ein leeres Ergebnis an.

## Die Ergebnistabelle

Die Tabelle zeigt eine Zeile pro Element des Ergebnisses an; ein einzelner Wert erhält eine einzelne Zeile, und kein Ergebnis lässt die Tabelle leer.

- Sind alle Elemente Objekte des Modells, zeigt die Tabelle eine Spalte pro Attribut ihrer Typen an, sortierbar und filterbar wie jede andere Tabelle der Anwendung. Sind die Objekte von unterschiedlichen Typen, stehen die Spalten *„Ergebnis“* und *„Typ“* an erster Stelle und geben an, wofür jede Zeile steht: die Bezeichnung des Objekts und dessen Typ.
- Andernfalls zeigt die Spalte *„Ergebnis“* die Bezeichnung jedes Elements an, gefolgt von Spalten für die Attribute der jeweiligen Objekte – und davor die Spalten *„Typ“*, sofern die Objekte unterschiedlicher Typen sind.

Die Spalten werden bei jedem Durchlauf neu aufgebaut, sodass die Tabelle immer dem aktuellen Ergebnis entspricht.

## Zu beachtende Punkte

- Ein Syntaxfehler wird gemeldet, sobald Sie das Skript ausführen; ein Fehler während der Auswertung wird ebenfalls gemeldet, und bei *„Anwenden“* wird nichts vom fehlgeschlagenen Durchlauf gespeichert.
- *„Anwenden“* wirkt auf die Live-Daten und lässt sich nicht rückgängig machen. Probieren Sie das Skript zunächst mit *„Auswerten“* aus – die Konsole ist leistungsstark, was die höfliche Art ist zu sagen, dass sie fröhlich genau das tut, was Sie eingegeben haben.
