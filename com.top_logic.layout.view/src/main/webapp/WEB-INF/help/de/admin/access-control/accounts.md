---
description: Die Seite Konten - Konten anlegen und löschen, Passwörter und zweite Faktoren zurücksetzen sowie Einstellungen und Gruppen eines Kontos bearbeiten.
order: 10
translated-from: 8320d4344d18571f4321ac6cc7d0590e29c083617c04c17e5a880606f162dee7
---

# Konten

Die Seite *Konten* listet alle Konten der Anwendung mit Benutzername, Sperre und letzter Anmeldung. Wählen Sie ein Konto aus, um es rechts anzuzeigen und zu bearbeiten. *Nach Excel exportieren* lädt die Liste als Tabellendokument herunter.

## Befehle

| Befehl | Was er tut |
|---------|--------------|
| *Neu* | Öffnet den Dialog *Neues Konto*: Benutzername, Passwort, Sprache, *Eingeschränkter Benutzer* und *Administrator*. *Erstellen* legt das Konto an und wählt es aus. Der Benutzername darf noch nicht vergeben sein. |
| *Löschen* | Löscht das ausgewählte Konto nach einer Rückfrage. Sie können weder sich selbst noch einen Administrator löschen. |
| *Passwort zurücksetzen* | Öffnet den Dialog *Passwort zurücksetzen*, in dem Sie ein neues Passwort für das ausgewählte Konto setzen. Teilen Sie es dem Benutzer auf einem Weg Ihrer Wahl mit. |
| *Passwort ablaufen lassen* | Lässt das aktuelle Passwort ablaufen: Der Benutzer muss bei der nächsten Anmeldung ein neues wählen. |
| *MFA verlangen (Einrichtung)* | Macht einen zweiten Faktor verpflichtend: Bei der nächsten Anmeldung richtet der Benutzer eine Authenticator-App ein. |
| *MFA zurücksetzen* | Entfernt die Authenticator-App des Kontos, etwa für einen Benutzer, dessen Telefon samt App verloren ist. Fragt vorher nach. |

Außer *Neu* stehen die Befehle im Überlaufmenü der Werkzeugleiste. Die Passwort-Befehle wirken nur bei Konten, deren Passwort die Anwendung selbst verwaltet; ein Konto, das gegen ein externes Verzeichnis geprüft wird, hat sein Passwort dort.

Nach *MFA zurücksetzen* behält das Konto seine MFA-Anforderung: Ein Benutzer, der einen zweiten Faktor verwenden muss, richtet bei der nächsten Anmeldung eine neue Authenticator-App ein; ein Benutzer, für den er optional ist, meldet sich nur mit dem Passwort an.

## Das Kontoformular

Mit *Bearbeiten* ändern Sie das Konto, mit *Speichern* übernehmen Sie die Änderung.

- *Login*: Benutzername, Vor- und Nachname, *Authentifizierung* (wo das Passwort geprüft wird; wird beim Anlegen des Kontos festgelegt), *Administrator* (darf alles, egal welche Rollen das Konto hat), *Eingeschränktes Benutzerkonto*, *Gesperrt* (ein gesperrtes Konto kann sich überhaupt nicht anmelden, und das Sperren beendet seine laufenden Sitzungen), *MFA Anforderung* (*Optional*, *Erforderlich* oder *Deaktiviert*) und ob eine Authenticator-App eingerichtet ist.
- *Einstellungen*: Sprache, Land und Zeitzone des Benutzers.
- *Gruppen*: die [Gruppen](doc:admin/access-control/groups), in denen das Konto Mitglied ist, und *Stellvertreter für* – die Konten, deren Zugriffsrechte dieses Konto erbt, praktisch in der Urlaubszeit.

Das Sperren ist die sanfte Alternative zu *Löschen*: Das Konto und alles, was darauf verweist, bleibt erhalten – der Benutzer bleibt nur draußen.
