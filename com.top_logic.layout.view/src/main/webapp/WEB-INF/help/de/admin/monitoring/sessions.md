---
description: Der Reiter Sitzungen - die in einem Zeitraum begonnenen Benutzersitzungen und die Protokolleinträge einer Sitzung.
order: 40
translated-from: b22057229fef15b4b765d1e23eeb21003a3b92e923fab7316282fd10d1d8da77
---

# Sitzungen

Der Reiter *Sitzungen* ist das Gästebuch der Anwendung: Jede Anmeldung beginnt eine Sitzung, und jede Sitzung wird hier mit ihrem Benutzer, ihrer Zeit und ihrer Herkunft festgehalten.

## Den Zeitraum wählen

Über der Tabelle wählen *Von (inklusiv)* und *Bis (exklusiv)* die Sitzungen aus, die im Zeitraum begonnen haben. Anfangs sind es die letzten sieben Tage einschließlich heute. Leeren Sie ein Feld, um den Zeitraum auf dieser Seite offen zu lassen: Ohne Anfang reicht die Tabelle bis zur ersten aufgezeichneten Sitzung zurück, ohne Ende bis jetzt. Die Tabelle folgt jeder Änderung des Zeitraums sofort.

## Die Tabelle

| Spalte | Bedeutung |
|--------|---------|
| *Benutzer* | Das Konto, das sich angemeldet hat. |
| *Anmeldung* | Wann die Sitzung begann. |
| *Abmeldung* | Wann sie endete; leer bei einer noch aktiven Sitzung. |
| *Rechner* | Der Rechner, von dem aus der Benutzer gearbeitet hat. |
| *Server* | Der Server, auf dem die Sitzung lief – interessant, wenn die Anwendung auf mehreren Servern läuft. |
| *Protokollmarke* | Die Marke, die die Protokolleinträge der Sitzung tragen, siehe unten. |

Die neuesten Sitzungen stehen oben, bis Sie die Tabelle selbst sortieren.

## Befehle

- *Aktualisieren* liest die Sitzungen neu ein, sodass Anmeldungen seit dem Öffnen des Reiters erscheinen.
- *Sitzungsprotokoll* öffnet für die ausgewählte Sitzung den Dialog *Protokoll der Sitzung*: alle Einträge der Protokolldateien, die geschrieben wurden, während eine Anfrage dieser Sitzung bearbeitet wurde, die neuesten zuerst. Schneller lässt sich „Was ist passiert, als dieser Benutzer jenen Fehler bekam?“ nicht beantworten. Auch der Dialog bietet einen Excel-Export seiner Einträge.
- *Nach Excel exportieren* speichert die angezeigten Zeilen als Excel-Datei.

Die Protokollmarke ist Teil der Nachricht jedes Protokolleintrags der Sitzung. Um diese Einträge stattdessen in der [Protokollansicht](doc:admin/monitoring/logs) zu finden, filtern Sie dort die Spalte *Nachricht* nach der Marke.
