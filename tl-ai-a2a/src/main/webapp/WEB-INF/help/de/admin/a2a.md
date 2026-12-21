---
description: Die Ansicht A2A im Bereich KI der Administration - die Agent-zu-Agent-Unterhaltungen der Anwendung in beiden Richtungen, mit ihren Aufgaben, Nachrichten und Tool-Aufrufen.
order: 70
translated-from: 07ce2dc5457c75d15591ea4fd6425a292d4bae5a7aa27b7907d053618a9dbbb8
---

# A2A

Die Ansicht *A2A* im Bereich *KI* der [Administration](doc:admin) zeigt die Unterhaltungen, die die Agenten dieser Anwendung über das A2A-Protokoll mit Agenten anderer Anwendungen führen – die, die andere Anwendungen mit uns begonnen haben, und die, die unsere Agenten mit ihnen begonnen haben. Sie ist nur zum Ansehen: Sie hören den Agenten zu, Sie reden nicht mit. So ordentlich organisiert war Lauschen selten.

Drei Ebenen stehen nebeneinander: die Unterhaltungen, die Aufgaben der ausgewählten Unterhaltung und die Details der ausgewählten Aufgabe. Auf einem schmalen Bildschirm folgen sie aufeinander, mit einer Brotkrumen-Navigation zurück. Die Ansicht folgt den gespeicherten Daten, wenn sie sich ändern, sodass sich eine laufende Unterhaltung von selbst aktualisiert.

## Unterhaltungen

Die Tabelle *A2A-Unterhaltungen* listet eine Zeile je Unterhaltung, die mit der jüngsten Aktivität zuerst:

| Spalte | Bedeutung |
|--------|---------|
| *Richtung* | *Eingehend* (eine andere Anwendung hat einen unserer Agenten gefragt) oder *Ausgehend* (einer unserer Agenten hat eine andere Anwendung gefragt). |
| *Lokaler Agent* | Der beteiligte Agent dieser Anwendung. |
| *Gegenseite* | Die andere Anwendung; bei einer eingehenden Unterhaltung gefolgt von dem Konto, mit dem sie aufgerufen hat, falls es abweicht. |
| *Thema* | Die erste Nachricht der Unterhaltung. |
| *Status der letzten Aufgabe* | Wo die letzte Aufgabe steht. |
| *Begonnen*, *Letzte Aktivität* | Wann die Unterhaltung begann und wann zuletzt etwas darin geschah. |

Eine ausgehende Unterhaltung wird über die Agentenläufe dieser Anwendung gefunden, die den entfernten Agenten aufgerufen haben; sie erscheint, soweit diese Läufe aufgezeichnet sind.

## Aufgaben

Eine Unterhaltung besteht aus Aufgaben – einer Anfrage mit ihrer Antwort oder einem längeren Austausch. Die Tabelle *Aufgaben* listet sie mit *Status*, *Begonnen*, *Dauer (s)* und *Aufgaben-ID*. Die Status sind *Angenommen*, *In Arbeit*, *Wartet auf Antwort*, *Wartet auf Anmeldung*, *Abgeschlossen*, *Fehlgeschlagen*, *Abgebrochen* und *Abgelehnt*.

## Details einer Aufgabe

- *Nachrichten* – was gesagt wurde, eine Zeile je Nachricht, mit wem sie stammt (*Von*) und dem *Text*.
- *Tool-Aufrufe des Laufs* – die Tool-Aufrufe des lokalen Agentenlaufs hinter der Aufgabe: des Laufs, der eine eingehende Aufgabe beantwortet hat, oder des Laufs unseres Agenten, der gefragt hat. Jede Zeile hat *Zeit*, *Tool*, *Status*, *Dauer (ms)*, *Argumente* und *Ergebnis* (oder die Fehlermeldung). Lange Argumente und Ergebnisse werden nach 1000 Zeichen abgeschnitten.
