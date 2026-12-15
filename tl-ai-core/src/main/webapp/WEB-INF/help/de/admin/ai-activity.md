---
description: Die Ansicht Aktivität im Bereich KI der Administration - was die Agenten tun und getan haben - laufende und fehlgeschlagene Läufe, Sitzungen, Rückfragen, die auf eine Antwort warten, Token und Kosten eines Zeitraums, und das Abbrechen eines Laufs.
order: 55
translated-from: 85482335e894429de0b018dca503f9ab90c985d5afca15e77666469c068a950e
---

# Aktivität

Die Ansicht *Aktivität* im Bereich *KI* der [Administration](doc:admin) zeigt, was die [Agenten](doc:admin/ai-agents) gerade tun und was sie getan haben: welche arbeiten, welche auf jemanden warten, welche gescheitert sind und was das alles gekostet hat.

Immer wenn ein Agent eine Aufgabe bearbeitet, wird ein *Lauf* aufgezeichnet. Die Läufe einer Unterhaltung oder einer geplanten Aufgabe bilden eine *Sitzung*. Ein Lauf besteht aus *Turns*, den einzelnen Austauschen mit dem Modell. Gibt ein Agent einen Teil seiner Aufgabe an einen anderen Agenten ab, startet er dafür einen eigenen Lauf, einen *Teilagenten*.

## Der Zeitraum

Die Auswahl über den Reitern legt fest, welcher Zeitraum ausgewertet wird. Sie gilt für alle Reiter und bleibt beim Wechsel des Reiters erhalten. Mit *Benutzerdefiniert* geben Sie den ersten und den letzten Tag selbst ein; beide Tage zählen mit.

Was im Moment läuft oder wartet, wird unabhängig vom Zeitraum angezeigt.

## Überblick

Fünf Kacheln fassen die Aktivität zusammen. Ein Klick auf eine Kachel öffnet die Liste hinter ihrer Zahl, *Zurück* führt wieder zu den Kacheln.

| Kachel | Bedeutung |
|------|---------|
| *Läuft jetzt* | Die laufenden Läufe und wann der älteste von ihnen gestartet wurde. |
| *Wartet auf einen Menschen* | Die Rückfragen und Freigaben, die noch niemand beantwortet hat. |
| *Fehler* | Die Läufe des Zeitraums, die mit einem Fehler endeten. |
| *Läufe* | Alle im Zeitraum gestarteten Läufe und wie viele davon Teilagenten waren. |
| *Token* | Die abrechenbaren Token des Zeitraums mit ihren Kosten. |

*Lauf anzeigen* oder ein Doppelklick auf eine Zeile einer solchen Liste führt zum Lauf im Reiter *Läufe*, mit allen Details.

## Sitzungen und Läufe

Beide Reiter zeigen links eine Tabelle und rechts die Details der ausgewählten Zeile. Die Spalteneinstellungen der Tabelle bieten weitere Spalten an, und die Tabelle lässt sich nach Excel exportieren.

Die Details einer Sitzung enthalten ihre Daten, ihre Einstellungen und ihre Läufe. Die Details eines Laufs verteilen sich auf diese Reiter:

- *Details* enthält die Daten des Laufs, sein Ergebnis, seine Token und die Umgebung, in der er lief. Ergebnis und Token erscheinen, sobald der Lauf beendet ist.
- *Transkript* ist die Unterhaltung des Agenten mit dem Modell und den Tools, der Reihe nach.
- *Turns* führt die Austausche mit dem Modell auf. Ein Doppelklick öffnet einen davon.
- *Teilagenten* führt die Läufe auf, die dieser Lauf gestartet hat.

*Sitzung anzeigen* und *Übergeordneten Lauf anzeigen* führen zu dem, wozu der Lauf gehört.

## Einen Lauf abbrechen

*Abbruch anfordern* über der Tabelle fordert einen laufenden Lauf nach einer Rückfrage auf, sich zu beenden. Der Lauf endet nicht sofort: Er schließt ab, woran er gerade arbeitet, und endet mit seinem nächsten Turn als abgebrochen. Was er bereits gespeichert hat, bleibt bestehen. Solange der Befehl nicht verwendbar ist, nennt sein Tooltip den Grund.

## Rückfragen

Vor manchen Schritten bittet ein Agent um eine Freigabe, eine Auswahl oder eine Antwort. Der Reiter *Rückfragen* führt diese Anfragen auf, mit der Person, die antworten soll, und der bisherigen Wartezeit. Eine Anfrage, die noch niemand beantwortet hat, steht unabhängig vom Zeitraum in der Liste. Beantwortet wird eine Rückfrage dort, wo sie gestellt wurde, zum Beispiel im Chat, nicht hier.

## Verbrauch

Sechs Diagramme zeigen die Läufe nach Ausgang und nach Agent, die Token im Zeitverlauf, nach Modell und nach Agent und die Kosten nach Konto. Die *abrechenbaren* Token lassen die weg, die das Modell aus seinem Cache gelesen hat.

Kosten erscheinen in der Währung der Anwendung. Ist für eine Währung kein Wechselkurs hinterlegt, erscheinen die Kosten in der Währung des Anbieters, und der Überblick weist darauf hin.
