---
description: Die Ansicht „Aktivität“ im Bereich „KI“ der Verwaltung – was die Agenten gerade tun und getan haben – laufende und fehlgeschlagene Durchläufe, Sitzungen, auf eine Antwort wartende Fragen, Token und Kosten eines Zeitraums sowie das Abbrechen eines Durchlaufs und das Löschen von Sitzungen.
order: 55
translated-from: 7283ec729f2f2fc06577f57f75966be4d8833f2976f40e67fda45cd363e66f3e
---

# Aktivität

Die Ansicht *„Aktivität“* im Bereich *„KI“* der [Verwaltung](doc:admin) zeigt, was die [Agenten](doc:admin/ai-agents) gerade tun und was sie getan haben: welche von ihnen arbeiten, welche auf jemanden warten, welche fehlgeschlagen sind und was das alles gekostet hat.

Jedes Mal, wenn ein Agent an einer Aufgabe arbeitet, wird ein *Durchlauf* aufgezeichnet. Die Durchläufe einer Konversation oder einer geplanten Aufgabe bilden eine *Sitzung*. Ein Durchlauf besteht aus *Runden*, den einzelnen Austauschvorgängen mit dem Modell. Ein Agent, der einen Teil seiner Aufgabe an einen anderen Agenten übergibt, startet dafür einen eigenen Durchlauf, einen *Unteragenten*.

## Der Zeitraum

Die Auswahl oberhalb der Tabs legt fest, welcher Zeitraum ausgewertet wird. Sie gilt für alle Tabs und bleibt erhalten, wenn Sie den Tab wechseln. Bei *„Benutzerdefiniert“* geben Sie den ersten und den letzten Tag selbst ein; beide Tage werden mit einbezogen.

Was gerade läuft oder in der Warteschlange steht, wird unabhängig vom Zeitraum angezeigt.

## Überblick

Fünf Kacheln fassen die Aktivität zusammen. Ein Klick auf eine Kachel öffnet die Liste hinter der jeweiligen Zahl, mit *„Zurück“* kehrt man zu den Kacheln zurück.

| Kachel | Bedeutung |
|------|---------|
| *Derzeit ausgeführt* | Die laufenden Läufe und der Zeitpunkt, zu dem der älteste davon gestartet wurde. |
| *Wartet auf einen Menschen* | Die Fragen und Genehmigungen, die noch niemand beantwortet hat. |
| *Fehlschläge* | Die Läufe des Zeitraums, die mit einem Fehler endeten. |
| *Läufe* | Alle in diesem Zeitraum gestarteten Läufe und wie viele davon Subagenten waren. |
| *Token* | Die abrechenbaren Token des Zeitraums mit ihren Kosten, einschließlich derjenigen aus gelöschten Konversationen. Die dahinterliegende Liste zeigt, was die noch gespeicherten Läufe verbraucht haben. |

Ein Klick auf *„Lauf anzeigen“* oder ein Doppelklick auf eine Zeile dieser Liste führt zum jeweiligen Lauf im Tab *„Läufe“* mit allen Details.

## Sitzungen und Läufe

Beide Tabs zeigen links eine Tabelle und rechts die Details der ausgewählten Zeile an. Über die Spalteneinstellungen der Tabelle lassen sich weitere Spalten einblenden, und die Tabelle kann nach Excel exportiert werden.

Die Details einer Sitzung umfassen ihre Daten, ihre Einstellungen und ihre Läufe. Die Details eines Laufs verteilen sich auf diese Tabs:

- *„Details“* enthält die Daten des Durchlaufs, sein Ergebnis, seine Token und die Umgebung, in der er ausgeführt wurde. Das Ergebnis und die Token werden angezeigt, sobald der Durchlauf beendet ist.
- *„Transkript“* enthält den Gesprächsverlauf des Agenten mit dem Modell und den Tools in chronologischer Reihenfolge.
- *„Turns“* listet den Austausch mit dem Modell auf. Ein Doppelklick öffnet einen der Einträge.
- *„Sub-Agenten“* listet die Durchläufe auf, die dieser Durchlauf gestartet hat.

*„Sitzung anzeigen“* und *„Übergeordneten Lauf anzeigen“* führen zu dem Element, zu dem der Lauf gehört.

## Einen Lauf abbrechen

*Die Option „Abbruch anfordern“* oberhalb der Tabelle fordert einen laufenden Lauf auf, nach einer Bestätigung abzuschließen. Der Lauf wird nicht sofort gestoppt: Er schließt zunächst seine aktuelle Aufgabe ab und wird bei seinem nächsten Zug als abgebrochen beendet. Was er bereits gespeichert hat, bleibt unverändert. Wenn der Befehl nicht verwendet werden kann, wird der Grund in der Tooltip-Beschreibung angegeben.

## Sitzungen löschen

*„Löschen“* oberhalb der Tabelle der Sitzungen löscht die ausgewählten Sitzungen nach einer Bestätigung. Wählen Sie mehrere Zeilen aus, um sie gemeinsam zu löschen. Die Läufe, Rückfragen, Aufgaben, Screenshots und Dokumente einer Sitzung werden mitgelöscht, und ein laufender Lauf wird beendet. Ist die Sitzung ein Chat, verschwindet sie aus dem Chatverlauf ihres Eigentümers. Der erfasste Verbrauch und seine Kosten bleiben erhalten. Das Löschen kann nicht rückgängig gemacht werden.

Der Betreiber der Anwendung kann einstellen, nach wie vielen Tagen ohne Aktivität die Sitzungen von Hintergrundläufen und von Läufen, die ein Skript gestartet hat, automatisch gelöscht werden. Chats werden nie automatisch gelöscht.

## Rückfragen

Vor bestimmten Schritten bittet ein Agent um eine Genehmigung, eine Auswahl oder eine Antwort. Das Tab *„Rückfragen“* listet diese Anfragen zusammen mit der Person, die antworten soll, und der Wartezeit auf. Eine Anfrage, die noch niemand beantwortet hat, wird unabhängig von der Dauer angezeigt. Die Antwort erfolgt dort, wo die Frage gestellt wurde, beispielsweise im Chat, nicht hier.

## Verbrauch

Neun Diagramme zeigen die Durchläufe nach Ergebnis und nach Agent, die Token im Zeitverlauf, nach Modell und nach Agent sowie die Kosten im Zeitverlauf, nach Konto, nach Modell und nach Agent. Die *abrechenbaren* Token enthalten diejenigen nicht, die das Modell aus seinem Cache gelesen hat.

Token und Kosten decken den gesamten Verbrauch ab, so wie er von Budgets und Limits erfasst wird: den von gelöschten Unterhaltungen sowie den von Titeln, Entwürfen und Zusammenfassungen. Ein gelöschtes Konto wird mit seinem Namen angezeigt. Die Anzahl der Durchläufe umfasst nur die Durchläufe, die noch gespeichert sind.

Die Tab-Seite *„Verbrauch nach Monat“* zeigt denselben Verbrauch in Form einer Tabelle an, mit einer Zeile für jeden Monat, jedes Konto, jeden Agenten, jeden Anbieter, jedes Modell und jeden Zweck. Die Zeilen können nach jeder Spalte gefiltert und gruppiert werden, eine Gruppe zeigt ihre Summen an, und die Tabelle kann nach Excel exportiert werden. Vom ersten und vom letzten Monat zählen nur die Tage im ausgewählten Zeitraum.

Die Kosten werden in der Währung der Anwendung angezeigt. Ist für eine Währung kein Wechselkurs gespeichert, werden die Kosten in der Währung des Anbieters angezeigt, und dies wird im Überblick vermerkt. Geben Sie den Kurs als Umrechnungsfaktor dieser Währung auf der Seite [Währungen](doc:admin/system/currencies) ein; solange der Kurs fehlt, bietet der Überblick den Befehl *Währungen*, der dorthin führt.
