---
description: Der Bereich Entwicklung der Administration - die TL-Script-Konsole, um Ausdrücke gegen die laufende Anwendung auszuführen.
order: 90
translated-from: ede0c9b60100e199eb2d26a02429ac23358f31c3a0be01ec27c691bb2333ec50
---

# Entwicklung

Der Bereich *Entwicklung* der [Administration](doc:admin) enthält die *Skript-Konsole*: einen Ort, an dem Sie einen TL-Script-Ausdruck eintippen, ihn gegen die laufende Anwendung ausführen und sich ansehen, was zurückkommt. Schneller lässt sich „Wie viele davon haben wir eigentlich?“ nicht beantworten, ohne dafür eine Ansicht zu bauen.

## Die Skript-Konsole

Die Konsole ist zweigeteilt: Der Editor oben nimmt das Skript auf, die Tabelle darunter zeigt sein Ergebnis. Ziehen Sie den Trenner, um einem der beiden Teile mehr Platz zu geben.

Der Editor kennt TL-Script: Er hebt die Syntax hervor und bietet Vervollständigungen an, jede mit ihrer Dokumentation. Schreiben Sie einen einzelnen Ausdruck, zum Beispiel

```
all(`my.module:MyType`).filter(x -> $x.get(`my.module:MyType#name`).startsWith("A"))
```

Die Werkzeugleiste führt ihn auf eine von zwei Arten aus:

- *Auswerten* – führt das Skript ohne Transaktion aus. Nehmen Sie das für alles, was nur liest: Abfragen, Zählungen, das Prüfen einer Berechnung. Zum Anlegen, Ändern oder Löschen persistenter Objekte brauchen Sie *Anwenden*.
- *Anwenden* – führt das Skript in einer Transaktion aus und schreibt sie fest. Was das Skript anlegt, ändert oder löscht, wird gespeichert, als hätte es ein Benutzer getan. Die Änderung wird mit einer Commit-Nachricht festgehalten, die das Skript nennt.

Ein leerer Editor führt nichts aus und zeigt ein leeres Ergebnis.

## Die Ergebnistabelle

Die Tabelle zeigt eine Zeile je Element des Ergebnisses; ein einzelner Wert bekommt eine einzelne Zeile, und kein Ergebnis lässt die Tabelle leer.

- Ist jedes Element ein Objekt des Modells, zeigt die Tabelle eine Spalte je Attribut ihrer Typen, sortier- und filterbar wie jede andere Tabelle der Anwendung.
- Andernfalls zeigt eine Spalte *Ergebnis* die Beschriftung jedes Elements, gefolgt von Spalten für die Attribute der Objekte darunter.

Die Spalten werden bei jedem Lauf neu aufgebaut, sodass die Tabelle immer zum letzten Ergebnis passt.

## Was Sie bedenken sollten

- Ein Syntaxfehler wird gemeldet, sobald Sie das Skript ausführen; ein Fehler bei der Auswertung ebenso, und bei *Anwenden* wird vom gescheiterten Lauf nichts gespeichert.
- *Anwenden* wirkt auf die Live-Daten und kennt kein Rückgängig. Probieren Sie das Skript erst mit *Auswerten* aus – die Konsole ist mächtig, was die höfliche Umschreibung dafür ist, dass sie fröhlich genau das tut, was Sie eingetippt haben.
