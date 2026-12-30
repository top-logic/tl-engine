---
description: Die Seite „Abdeckung“ – Überprüfen, ob für jeden Typ eine vollständige Zugriffsdefinition vorliegt, Lesen der Ergebnisse mit den dazugehörigen Lösungen sowie Bearbeiten von Zugriffsrechten, Markierungen, Rollenregeln und übergeordneten Rollenregeln.
order: 60
translated-from: 23f174d2004cef3698c0761b8443c573ff436f5aa7c5b4985fa9d2315ab2a5d6
---

# Abdeckung

Die Seite *„Abdeckung“* prüft, ob die Zugriffsdefinition der Anwendung vollständig ist: Verfügt jeder Typ über eine Möglichkeit, dass Benutzer Rollen für seine Objekte erhalten, und darf mindestens eine Rolle diese lesen? Wo etwas fehlt oder sinnlos ist, wird dies angezeigt und eine Korrektur vorgeschlagen.

## Die Abdeckungstabelle

Die Module der Anwendung mit ihren Typen:

| Spalte | Bedeutung |
|--------|---------|
| *Typ* | Das Modul oder der Typ. |
| *Status* | *Abgedeckt* (vollständig), *Delegiert* (der Typ hat einen übergeordneten Zugriffstyp, der für ihn entscheidet), *Ausgenommen* (intern oder von der Zugriffskontrolle ausgeschlossen) oder *Unvollständig* (es liegen Feststellungen vor). |
| *Leserechte* | Die Rollen, die Objekte des Typs lesen dürfen. |
| *Rollenregeln*, *übergeordnete Rollen* | Die Regeln, die Benutzern Rollen für die Objekte zuweisen, sowie die Regeln, die das Objekt benennen, von dem sie Rollen erben. |
| *Zugriffsübergeordneter* | Das Objekt, an das der Typ seine Entscheidungen weitergibt, falls vorhanden. |
| *Ergebnisse* | Die gefundenen Probleme. Die Spalte ist zunächst ausgeblendet; zeigen Sie sie über die Spaltenauswahl der Tabelle an. |

Befunde, die keinem Typ zugeordnet sind – Prüfungen in der Anwendung, die keinen Typ benennen – werden in einer eigenen Auflistung hinter den Modulen zusammengefasst.

*„Aktualisieren“* analysiert die aktuell gültige Zugriffsdefinition erneut. *„Konfiguration anwenden“* liest die gespeicherte Definition ein, startet die Zugriffsdienste neu und führt eine erneute Analyse durch (nach einer Bestätigung; dies dauert einen Moment).

## Befunde

Wählen Sie einen Typ aus, um dessen Befunde auf der rechten Seite anzuzeigen, jeweils mit den entsprechenden Lösungsmöglichkeiten – „Keine Rollenquelle“, „Keine Leseberechtigung“, „Ungültige Berechtigung“ und Ähnliches. Bei den meisten Lösungen wird der Befehl angegeben, mit dem sie umgesetzt werden. Die Befehle befinden sich oberhalb der Tabelle; auf einem Smartphone neben dem Zurück-Link, während ein Typ angezeigt wird:

- *Zugriffsrechte…* – bearbeitet die Berechtigungen, die Markierungen und den übergeordneten Zugriff, die die Anwendung für den ausgewählten Typ festlegt. *Modul-Zugriffsrechte…* tut dasselbe für alle Typen eines ausgewählten Moduls.
- *Als intern**markieren* / *Markierung aufheben* – ein interner Typ wird ausschließlich vom Anwendungscode verwendet: Er wird nicht überprüft, und kein Benutzer erhält Zugriff auf seine Objekte.
- *Ohne Zugriffskontrolle* / *Mit Zugriffskontrolle* – vom Zugriffskontrollmechanismus ausgeschlossen; jeder Benutzer darf auf die Objekte des Typs zugreifen. Dies ist als Übergangslösung gedacht, bis die Zugriffsrechte konfiguriert sind, nicht als dauerhafte Lösung.

Die Markierungsbefehle befinden sich im Überlaufmenü und erfordern eine Bestätigung. Das Setzen einer Markierung hebt die andere auf. Eine Markierung, die der Typ von seinem Modul oder einem allgemeineren Typ erbt, kann nur dort geändert werden.

## Gültige Regeln

Unterhalb der Ergebnisse werden die Regeln angezeigt, die Benutzern Rollen für Objekte des ausgewählten Typs zuweisen, mit deren Art, ID und Beschreibung:

- *„Rolle übergeordnet“…* erstellt eine Regel, die das Objekt benennt, dessen Rollen die Objekte erben.
- *Rollenregel…* erstellt eine Regel, die Benutzern eine Rolle für die Objekte zuweist – zum Beispiel die Benutzer und Gruppen, auf die eine Referenz des Objekts verweist, oder die Benutzer, die am Ende eines Pfades eine bestimmte Rolle für das Objekt innehaben.
- *„Regel bearbeiten…“* öffnet die ausgewählte Regel; *„Regel löschen“* entfernt sie nach einer Bestätigung.

Die Spalte *„Gespeichert“* kennzeichnet hier erstellte oder bearbeitete Regeln; die übrigen stammen unverändert aus der Konfiguration, mit der die Anwendung ausgeliefert wird.

## Es ändert sich nichts, bis Sie die Änderungen übernehmen

Jeder Befehl auf dieser Seite speichert seine Änderung in der Anwendungskonfiguration, nicht in der laufenden Anwendung. Ein Hinweis auf der rechten Seite erinnert Sie an gespeicherte, aber noch nicht übernommene Änderungen, und die Spalte *„Ausstehende Änderung“* zeigt eine Regel als neu, geändert oder gelöscht an – während die Tabelle und die Ergebnisse weiterhin die geltende Definition anzeigen. Klicken Sie auf *„Konfiguration übernehmen“*, um die Änderungen wirksam werden zu lassen.
