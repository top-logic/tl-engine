---
description: Der Reiter Login-Meldungen - Meldungen, die jeder Benutzer nach der Anmeldung bestätigen muss, ihr Gültigkeitszeitraum und wie oft sie erneut erscheinen.
order: 65
translated-from: 82cb22c16295e8b665bf38f996672416710aa0b6bd94ac2b0a30a9cf74c0cbf6
---

# Login-Meldungen

Eine Login-Meldung ist der Aushang an der Bürotür, nur dass niemand daran vorbeikommt: Nach der Anmeldung bekommt jeder Benutzer die für ihn fälligen Meldungen angezeigt und muss sie mit *OK* bestätigen, bevor er in die Anwendung gelangt. Nutzen Sie sie für Nutzungsbedingungen, Ankündigungen einer geplanten [Wartung](doc:admin/system/maintenance) oder Neuigkeiten, die jeder einmal lesen sollte.

## Die Liste der Meldungen

Der Reiter *Login-Meldungen* listet alle Meldungen mit *Bezeichnung*, ob sie *Aktiv* sind, und den Daten *Gültig von* und *Gültig bis*. Wählen Sie eine Meldung aus, erscheint sie im Formular neben der Liste, wo Sie sie mit *Bearbeiten* und *Speichern* ändern.

- *Neu* – öffnet einen Dialog für eine neue Meldung; füllen Sie die Felder aus und drücken Sie *Erstellen*.
- *Erneut bestätigen lassen* – alle Benutzer müssen die ausgewählte Meldung bei ihrer nächsten Anmeldung erneut bestätigen, auch die, die sie schon bestätigt haben. Nützlich, nachdem Sie die Nutzungsbedingungen geändert haben.
- *Löschen* – löscht die ausgewählte Meldung nach einer Rückfrage.

Die letzten beiden stehen im Überlaufmenü der Werkzeugleiste.

## Die Felder einer Meldung

| Feld | Bedeutung |
|-------|---------|
| *Bezeichnung* | Der Name, unter dem Sie die Meldung verwalten. Benutzer sehen ihn nicht, aber er bestimmt die Reihenfolge, in der mehrere Meldungen erscheinen. |
| *Aktiv* | Nur eine aktive Meldung wird angezeigt. Statt eine Meldung zu löschen, setzen Sie sie inaktiv – dann können Sie sie später wieder aktivieren. |
| *Gültig von*, *Gültig bis* | Die Meldung erscheint nur Benutzern, die sich an oder nach bzw. an oder vor diesen Tagen anmelden. Leer heißt: keine Grenze. |
| *Bestätigungsintervall (in Tagen)* | Nach wie vielen Tagen eine bestätigte Meldung erneut erscheint. Leer: Jeder Benutzer bestätigt sie nur einmal. 0: Sie erscheint bei jeder Anmeldung – gehen Sie sparsam damit um, es sei denn, Sie wollen in Erinnerung bleiben. |
| *Meldung* | Der Text, den der Benutzer sieht, mit Formatierung und Bildern. |

Sind mehrere Meldungen fällig, sieht der Benutzer sie untereinander und bestätigt sie alle auf einmal. Schließt er den Dialog stattdessen, wird die Anmeldung abgebrochen.
