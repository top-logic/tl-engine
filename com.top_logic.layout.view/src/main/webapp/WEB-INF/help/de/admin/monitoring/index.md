---
description: Der Bereich Überwachung der Administration - Ansichten, die zeigen, wie es dem Server, seinen Benutzern und seiner Datenbank geht.
order: 20
translated-from: 250ac8fbd668fa5ffa2d46d77427391c912ef23a67e66fc49764dcafe35ef923
---

# Überwachung

Der Bereich *Überwachung* ist das Armaturenbrett des Maschinenraums: Er zeigt, was der Server gerade tut und was er in letzter Zeit getan hat. Fast alles hier ist nur zum Ansehen, schauen Sie sich also ruhig um – die Ausnahmen sind das Rückgängigmachen einer Änderung unter [Änderungen](doc:admin/monitoring/changes) und das Aufzeichnen von Anweisungen unter [SQL](doc:admin/monitoring/sql).

| Reiter | Was er zeigt |
|-----|---------------|
| [Systemumgebung](doc:admin/monitoring/system-environment) | Die Java-Systemeigenschaften und die Startargumente des Servers. |
| [Anwendung](doc:admin/monitoring/application) | Den Status der Anwendung, ihren Speicher, die Java-VM und den Host. |
| [Threads](doc:admin/monitoring/threads) | Die Threads des Servers und was jeder von ihnen gerade tut. |
| [Sitzungen](doc:admin/monitoring/sessions) | Wer sich wann und von wo angemeldet hat, und das Protokoll jeder Sitzung. |
| [Fehlgeschlagene Anmeldungen](doc:admin/monitoring/failed-logins) | Anmeldeversuche, die schiefgegangen sind. |
| [SQL](doc:admin/monitoring/sql) | Statistiken der Datenbankanweisungen, auf Wunsch aufgezeichnet. |
| [Änderungen](doc:admin/monitoring/changes) | Die Commits an den Daten, mit Rückgängig und Wiederherstellen. |
| [Protokolle](doc:admin/monitoring/logs) | Die Protokolldateien der Anwendung und ihre Einträge. |

Je nach den Modulen Ihrer Anwendung gibt es weitere Reiter, etwa ein Diagramm des Speicherverbrauchs oder der Anmeldungen im Zeitverlauf; sie haben in diesem Kapitel eigene Seiten.

Die meisten Tabellen hier lassen sich per Klick auf einen Spaltenkopf sortieren und je Spalte filtern – die eine interessante Zeile unter Tausenden zu finden ist meist eine Sache von Sekunden.
