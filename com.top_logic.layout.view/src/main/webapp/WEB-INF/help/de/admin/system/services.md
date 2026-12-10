---
description: Das Tab „Dienste“ – Starten, Beenden und Neustarten der Dienste der Anwendung sowie Ändern ihrer Konfiguration.
order: 10
translated-from: e45ae2b678c692577bb631b1a39516e0bff09866aaeff353aa6db05eff702f48
---

# Dienste

Eine Anwendung besteht aus einer Reihe von Diensten: Einer versendet E-Mails, einer führt den Scheduler aus, einer verwaltet den Volltextindex und so weiter. Auf dem Tab *„Dienste“* werden alle Dienste aufgelistet, es wird angezeigt, ob der jeweilige Dienst läuft, und Sie können dessen Konfiguration ändern, während die Anwendung weiterläuft.

## Die Liste der Dienste

Die Liste ist nach Kategorien gruppiert; der Tooltip einer Gruppe erläutert die jeweilige Kategorie. Für jeden Dienst sehen Sie dessen *Status* (*„Läuft“*, *„Gestoppt“* oder *„Läuft – Neustart erforderlich*, da sich die Konfiguration seit dem Start geändert hat“), das zugehörige *Modul* und die technische *Implementierung*. Die Filterleiste oberhalb der Liste durchsucht alle Spalten.

Die Symbolleiste wirkt sich auf den ausgewählten Dienst aus:

- *„Start“* – startet einen angehaltenen Dienst.
- *Stopp* – stoppt einen laufenden Dienst.
- *Neustart* – stoppt den Dienst und startet ihn erneut.
- *Aktualisieren* – lädt die Liste neu, z. B. nachdem ein Kollege in einer anderen Sitzung etwas geändert hat.

Dienste sind voneinander abhängig. Wenn andere Dienste vom ausgewählten Dienst abhängen, listen *„Stopp“* und *„Neustart“* diese zunächst auf und fragen nach: Sie werden zusammen mit dem ausgewählten Dienst gestoppt bzw. gestartet. Das Stoppen eines Dienstes, den die Anwendung gerade benötigt, ist eine zuverlässige Methode, um herauszufinden, welche Funktionen davon abhängen – jedoch nicht die empfohlene Vorgehensweise.

Das Starten, Stoppen und Neustarten wirkt sich nur auf den Server aus, bei dem Sie angemeldet sind.

## Die Konfiguration eines Dienstes

Ein Doppelklick auf einen Dienst (oder dessen Pfeilschaltfläche) öffnet dessen Konfiguration; *mit „Zurück“* kehren Sie zur Liste zurück. Das Formular ist schreibgeschützt, bis Sie auf *„Bearbeiten“* klicken; mit *„Speichern“* werden Ihre Änderungen in der Anwendung gespeichert. Eine gespeicherte Konfiguration ändert den laufenden Dienst nicht – ein Hinweis weist darauf hin, und *„Neustart“* wendet sie an. *Mit „Änderungen verwerfen“* in diesem Hinweis werden alle seit dem Start des Dienstes gespeicherten Änderungen verworfen, ohne einen Neustart durchzuführen.

*Die Option „In-App-Konfiguration entfernen“* wird angezeigt, sobald hier eine Konfiguration gespeichert wurde. Sie entfernt diese, sodass nach dem nächsten Neustart des Dienstes wieder die mit der Anwendung gelieferte Konfiguration gilt . Ein Dienst ohne Einstellungen weist darauf hin, anstatt ein leeres Formular anzuzeigen.

Einige Dienste bieten zusätzliche Befehle für die von ihnen verwalteten Elemente an:

- *„Neu erstellen“* (Suchindex) erstellt den Suchindex aus allen indizierten Objekten neu. Der aktuelle Index beantwortet Suchanfragen, bis der neue Index verfügbar ist; die Seite zeigt an, wie viele Objekte der neue Index bisher enthält.
- *„Rebuild Berechtigung“* berechnet die Rollen aller Benutzer für alle Objekte neu, was einige Minuten dauern kann.
- *„Reload“ (Neuladen* ) liest die Konfiguration erneut ein, die der Dienst ohne Neustart übernehmen kann, z. B. die Übersetzungen der Benutzeroberfläche.

Die lang laufenden Befehle zeigen ihren Fortschritt unterhalb der Symbolleiste an; während einer läuft, sind die anderen deaktiviert.
