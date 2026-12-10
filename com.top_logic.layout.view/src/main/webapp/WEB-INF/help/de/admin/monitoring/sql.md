---
description: Der Reiter SQL - Statistiken der Datenbankanweisungen der Anwendung aufzeichnen, um langsame oder häufige zu finden.
order: 60
translated-from: 6242366e6c69e301cd722fecaeb21280b2912a26c8104cc7d7ed2652ea3e57f9
---

# SQL

Der Reiter *SQL* findet heraus, was die Anwendung ihre Datenbank fragt, wie oft und wie lange die Antworten dauern. Er ist das Werkzeug der Wahl, wenn sich die Anwendung langsam anfühlt und Sie die Datenbank verdächtigen – oder ihre Unschuld beweisen wollen.

## Anweisungen aufzeichnen

Aufgezeichnet wird erst, wenn Sie es verlangen. Die Werkzeugleiste bietet:

- *Starten* – beginnt die Aufzeichnung. Ab jetzt wird jede Anweisung gezählt, die die Anwendung an ihre Datenbank schickt, egal wer sie ausgelöst hat. Die Tabelle beginnt leer.
- *Aktualisieren* – zeigt die bisher gesammelten Statistiken; die Aufzeichnung läuft weiter.
- *Stoppen* – beendet die Aufzeichnung und zeigt die endgültigen Statistiken, die zum Studieren in der Tabelle bleiben.

*Starten* wird angeboten, solange nichts aufgezeichnet wird, *Aktualisieren* und *Stoppen*, während die Aufzeichnung läuft. Ein typischer Ablauf: *Starten* drücken, in einem anderen Fenster das Langsame tun, *Stoppen* drücken, nach *Gesamtzeit (ms)* sortieren.

Die Aufzeichnung gehört zur Anwendung, nicht zu Ihrer Sitzung: Sie läuft weiter, nachdem Sie sich abgemeldet haben, und ein anderer Administrator, der den Reiter öffnet, findet sie laufend vor, mit *Aktualisieren* und *Stoppen* zur Hand. Denken Sie also an *Stoppen* – jede Anweisung zu zählen ist nicht umsonst.

## Die Tabelle

Anweisungen, die sich nur in ihren Werten unterscheiden, zählen als eine: Zahlen werden durch `<number>` ersetzt, Texte durch `'...'` und die Werteliste eines `in` durch `(...)`.

| Spalte | Bedeutung |
|--------|---------|
| *Anweisung* | Die Anweisung, mit wie oben beschrieben ersetzten Werten. |
| *Aufrufe* | Wie oft sie ausgeführt wurde. |
| *Gesamtzeit (ms)* | Die Zeit aller Ausführungen zusammen. |
| *Durchschnittliche Zeit (ms)* | Die Zeit einer Ausführung im Durchschnitt. |
| *Max. Zeit (ms)* | Die Zeit der langsamsten Ausführung. |
| *Zeilen* | Die Zahl der Zeilen, die alle Ausführungen zusammen gelesen oder geschrieben haben. |

Eine Anweisung mit hoher *Gesamtzeit* ist einen Blick wert – ob sie einmal langsam ist oder schnell, aber eine Million Mal aufgerufen.

## Gut zu wissen

- Aufzeichnen ist nicht umsonst: Es bremst jede Anweisung ein wenig. Stoppen Sie es, wenn Sie fertig sind.
- Ist die Datenbankverbindung der Anwendung nicht für die Überwachung eingerichtet, zeigt ein Knopfdruck nur eine Meldung, die das sagt, und die Tabelle bleibt leer.
