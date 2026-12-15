---
description: Der Reiter SQL-Konsole - SQL-Abfragen und -Änderungen direkt gegen die Datenbank der Anwendung ausführen, und der Verlauf der Anweisungen.
order: 80
translated-from: 77e7473e18152a899969f19ba2889b5cb743eb129e65434fddd57aadc9960ce7
---

# SQL-Konsole

Der Reiter *SQL-Konsole* führt SQL-Anweisungen direkt gegen die Datenbank der Anwendung aus. Er ist das Skalpell der Administration: präzise, mächtig und ohne jeden Schutz. Eine Anweisung umgeht die Zugriffskontrolle und die Datenhaltung der Anwendung, und jede Anweisung wird ins Anwendungsprotokoll geschrieben.

## Eine Anweisung ausführen

Geben Sie die *Anweisung* ein. Nach `FROM` oder `JOIN` schlägt die Eingabe die Namen der Tabellen vor. Dann:

- *Abfrage ausführen* (Strg+Enter) – führt die Anweisung als Abfrage aus und zeigt die gelieferten Zeilen, höchstens *Maximale Zeilenzahl* (standardmäßig 1000).
- *Änderung ausführen* – führt die Anweisung als Änderung aus und schreibt sie nach einer Rückfrage unwiderruflich fest.
- *Änderung simulieren* – führt die Anweisung als Änderung aus und rollt sie zurück, um zu sehen, wie viele Zeilen sie beträfe. Eine Anweisung, die die Datenbank von sich aus festschreibt, etwa eine Schemaänderung oder in vielen Datenbanken `TRUNCATE TABLE`, lässt sich nicht zurückrollen – sie zu simulieren ist der Ernstfall.

**Die laufende Anwendung sieht die von einer Änderung betroffenen Zeilen nicht** in den Objekten, die sie bereits im Speicher hält, bis ihre Persistenzschicht neu gestartet wird. Eine Änderung hier ist daher vor allem ein Reparaturwerkzeug für Lagen, die die Anwendung selbst nicht beheben kann.

## Das Ergebnis

Der Bereich *Ergebnis* darunter sagt, wie viele Zeilen gelesen wurden, ob die Abfrage mehr als das Maximum liefert oder wie viele Zeilen eine Änderung betroffen hat. Eine Abfrage zeigt ihre Zeilen in einer Tabelle mit Filterleiste und einem Export der angezeigten Zeilen. Eine Anweisung, die die Datenbank ablehnt, wird mit der Meldung der Datenbank gemeldet.

## Der Verlauf

Der Bereich *Verlauf* listet die Anweisungen, die Sie in diesem Reiter ausgeführt haben, die neuesten zuerst, jeweils mit ihrer *Art* (*Abfrage*, *Änderung* oder *Simulierte Änderung*); eine erneut ausgeführte Anweisung rückt nach oben. Ein Doppelklick setzt eine Anweisung zurück in die Eingabe; ihr Tooltip zeigt sie vollständig. *Verlauf leeren* leert die Liste. Der Verlauf bleibt bis zur Abmeldung erhalten.

Welche Anweisungen die Anwendung selbst an die Datenbank schickt, finden Sie im Reiter [SQL](doc:admin/monitoring/sql) des Bereichs *Überwachung* heraus.
