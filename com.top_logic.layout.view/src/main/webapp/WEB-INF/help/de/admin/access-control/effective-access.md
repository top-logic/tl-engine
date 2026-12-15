---
description: Die Seite Wirksame Rechte - warum ein Konto eine Operation an einem Objekt ausführen darf oder nicht, und welche Rollen es wo hat.
order: 70
translated-from: 9c40b70b599234d2ae38d2488569d4e17a5466e1d35011cbaceb551f6119f92e
---

# Wirksame Rechte

„Warum kann sie dieses Dokument nicht öffnen?“ Die Seite *Wirksame Rechte* beantwortet diese Frage für ein Konto und ein Objekt, ohne dass sich jemand als jemand anderes anmelden muss.

## Auswählen, was Sie ansehen wollen

1. Öffnen Sie links im Baum *Typen* ein Modul und wählen Sie einen Typ aus.
2. Wählen Sie in der Liste *Objekte* eines seiner Objekte aus.
3. Wählen Sie im Bereich *Wirksame Rechte* im Feld *Konto* das Konto aus.

Unter dem Konto weist ein kurzer Hinweis darauf hin, was die normalen Regeln aushebelt: Das Konto ist ein Administrator (und darf alles), es ist ein eingeschränkter Benutzer, der Typ ist von der Zugriffskontrolle ausgenommen oder intern, oder das Objekt gibt seine Entscheidungen an ein Zugriffselternobjekt ab – dann wird das entscheidende Objekt genannt.

## Mit Objekt: die Entscheidung

Die Tabelle *Operationen* listet jede Operation, die auf das Objekt anwendbar ist. Zeilen verbotener Operationen sind hervorgehoben.

| Spalte | Bedeutung |
|--------|---------|
| *Erlaubt* | Die Entscheidung der Zugriffsprüfung für das Konto. |
| *Gewährende Rollen* | Die Rollen, die das Konto am entscheidenden Objekt hat und denen die Operation gewährt ist. |
| *Zulassende Rollen* | Alle Rollen, denen die Operation dort gewährt ist – eine davon würde genügen. |
| *Eingeschränkt* | Verboten, weil das Konto ein eingeschränkter Benutzer ist und die Operation ändert oder löscht. |
| *Begründung* | Die Erklärung in Worten. |

Die Tabelle *Gehaltene Rollen* darunter listet die Rollen, die das Konto am entscheidenden Objekt hat, eine Zeile je Quelle: *Quelle* (direkt zugewiesen oder von einer Rollenregel vergeben), *Regel*, *Gehalten an* (das Objekt selbst oder ein Rollenelternobjekt, von dem die Rolle geerbt ist), *Geerbt* und *Gruppe* (die eigene Gruppe des Kontos oder eine Gruppe, in der es Mitglied ist).

Meist liegt die Lösung von hier aus auf der Hand: Entweder fehlt die Rolle (sehen Sie sich die [Gruppen](doc:admin/access-control/groups) des Kontos und die [Regeln](doc:admin/access-control/coverage) an), oder der Rolle fehlt die Operation (siehe [Rechte](doc:admin/access-control/grants)).

## Ohne Objekt: die Rollenzuweisungen

Solange kein Objekt ausgewählt ist, listet der Bereich die Rollen, die das Konto an den Objekten des ausgewählten Typs hat – oder an beliebigen Objekten, nach *Auswahl zurücksetzen* im Typbaum. *Objekt abwählen* führt von einem Objekt zu dieser Liste zurück. Filtern Sie die Spalte *Rolle*, um sie auf eine Rolle einzuschränken.

*Aktualisieren* berechnet alles neu, um Rollenänderungen zu zeigen, die seit dem Öffnen der Seite vorgenommen wurden.
