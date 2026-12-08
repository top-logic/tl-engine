---
description: Der Reiter Fehlgeschlagene Anmeldungen - die erfolglosen Anmeldeversuche eines Zeitraums, mit Benutzer, Rechner und Grund.
order: 50
translated-from: e125904865317a478f62f68c193b37bd2b628cbaf7d18ec3e43dca427c041f0f
---

# Fehlgeschlagene Anmeldungen

Der Reiter *Fehlgeschlagene Anmeldungen* listet jeden Anmeldeversuch, der abgewiesen wurde. Eine Handvoll Einträge ist normal – Menschen vertippen sich beim Passwort, besonders montagmorgens. Hunderte Versuche für dasselbe Konto von derselben Adresse sind eine andere Geschichte.

## Den Zeitraum wählen

Über der Tabelle wählen *Von (inklusiv)* und *Bis (exklusiv)* die Versuche aus, die im Zeitraum stattfanden. Anfangs sind es die letzten sieben Tage einschließlich heute. Leeren Sie ein Feld, um den Zeitraum auf dieser Seite offen zu lassen: Ohne Anfang reicht die Tabelle bis zum ersten aufgezeichneten Versuch zurück, ohne Ende bis jetzt. Die Tabelle folgt jeder Änderung des Zeitraums sofort.

## Die Tabelle

| Spalte | Bedeutung |
|--------|---------|
| *Zeit* | Wann der Versuch stattfand. |
| *Benutzer* | Der eingegebene Benutzername – zu dem es kein Konto geben muss. |
| *Client-IP* | Die Adresse, von der der Versuch kam. |
| *Server* | Der Server, der den Versuch entgegengenommen hat. |
| *Grund* | Warum die Anmeldung abgewiesen wurde. |

Die neuesten Versuche stehen oben, bis Sie die Tabelle selbst sortieren.

## Befehle

- *Aktualisieren* liest die Versuche neu ein, sodass Versuche seit dem Öffnen des Reiters erscheinen.
- *Nach Excel exportieren* speichert die angezeigten Zeilen als Excel-Datei, etwa für das Sicherheitsteam.

Die erfolgreichen Anmeldungen finden Sie im Reiter [Sitzungen](doc:admin/monitoring/sessions).
