---
description: Die Seite Personen - Personen anlegen und löschen, ihnen ein Login geben oder wieder nehmen, Passwörter und zweite Faktoren zurücksetzen sowie Kontaktdaten, Einstellungen und Gruppen bearbeiten.
order: 10
translated-from: 2b78ef5f7ed6a6687ac5124a2b2a75e9faf7c4dd9c24560520fa22c4aea0957f
---

# Personen

Die Seite *Personen* listet die der Anwendung bekannten Personen mit Nachname, Vorname, E-Mail-Adresse und der Angabe, ob sie ein Login haben und ob dieses gesperrt ist. Eine Person muss sich nicht anmelden können – ein Kontakt ohne Login ist ein durchaus ehrenwerter Bürger des Adressbuchs. Wählen Sie eine Person aus, um sie rechts anzuzeigen und zu bearbeiten. *Nach Excel exportieren* lädt die Liste als Tabellendokument herunter.

## Personen und Logins

| Befehl | Was er tut |
|---------|--------------|
| *Neue Person* | Öffnet den Dialog *Neue Person*: Titel, Vor- und Nachname sowie E-Mail-Adresse. Kreuzen Sie *Login erlauben* an, um gleich das Login anzulegen, mit Benutzername, Passwort, Sprache, *Eingeschränkter Benutzer* und *Administrator*. *Erstellen* legt die Person an und wählt sie aus. |
| *Login hinzufügen* | Gibt der ausgewählten Person ein Login, im Dialog *Neues Konto*. Wird nicht angeboten, wenn die Person schon eins hat. |
| *Login entfernen* | Löscht das Login der ausgewählten Person nach einer Rückfrage; die Kontaktdaten bleiben. Sie können weder Ihr eigenes Login noch das eines Administrators entfernen. |
| *Kontakt löschen* | Löscht die ausgewählte Person nach einer Rückfrage. Eine Person mit Login lässt sich erst löschen, wenn das Login entfernt ist. |

## Passwörter und zweite Faktoren

Diese Befehle wirken auf das Login der ausgewählten Person:

| Befehl | Was er tut |
|---------|--------------|
| *Passwort zurücksetzen* | Öffnet den Dialog *Passwort zurücksetzen*, in dem Sie ein neues Passwort setzen. |
| *Passwort ablaufen lassen* | Der Benutzer muss bei der nächsten Anmeldung ein neues Passwort wählen. |
| *MFA verlangen (Einrichtung)* | Macht einen zweiten Faktor verpflichtend: Bei der nächsten Anmeldung richtet der Benutzer eine Authenticator-App ein. |
| *MFA zurücksetzen* | Entfernt die Authenticator-App des Logins, etwa für einen Benutzer, dessen Telefon samt App verloren ist. Fragt vorher nach. Ein Benutzer, der einen zweiten Faktor verwenden muss, richtet bei der nächsten Anmeldung einen neuen ein. |

Außer *Neue Person* und *Login hinzufügen* stehen die Befehle im Überlaufmenü der Werkzeugleiste. Die Passwort-Befehle wirken nur bei Logins, deren Passwort die Anwendung selbst verwaltet.

## Das Personenformular

Mit *Bearbeiten* ändern Sie die Person, mit *Speichern* übernehmen Sie die Änderung – Kontaktdaten und Login werden gemeinsam bearbeitet.

- *Persönliche Daten* und *Kontaktdaten*: Titel, Namen, E-Mail, Telefonnummern, Fax und Bemerkungen.
- *Login* (nur bei einer Person mit Login): Benutzername, *Authentifizierung* (wo das Passwort geprüft wird), *Administrator* (darf alles, egal welche Rollen das Konto hat), *Eingeschränktes Benutzerkonto*, *Gesperrt* (kann sich überhaupt nicht anmelden; das Sperren beendet die laufenden Sitzungen), *MFA Anforderung* (*Optional*, *Erforderlich* oder *Deaktiviert*) und ob eine Authenticator-App eingerichtet ist.
- *Einstellungen*: Sprache, Land und Zeitzone.
- *Gruppen*: die [Gruppen](doc:admin/access-control/groups) des Logins und *Stellvertreter für* – die Konten, deren Zugriffsrechte dieses erbt.

Ein Login zu sperren ist die sanfte Alternative zum Entfernen: Der Benutzer bleibt draußen, alles andere bleibt, wie es ist.
