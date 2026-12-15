---
description: Die Seite Einladungen - Personen per E-Mail einladen, ihr Konto selbst einzurichten, eine Einladung erneut senden und eine Einladung oder den daraus entstandenen Zugang widerrufen.
order: 15
translated-from: 45a3092d38179baef61ee386ee51fe58c95c4dbc0693aba616ced372536f6799
---

# Einladungen

Statt sich ein Passwort auszudenken und es am Telefon vorzulesen, laden Sie Personen ein: Sie erhalten eine E-Mail mit einem Link und richten ihr Konto selbst ein. Die Seite *Einladungen* listet alle Einladungen, die neuesten zuerst.

| Spalte | Bedeutung |
|--------|---------|
| *E-Mail Adresse* | Wohin die Einladung ging. Sie ist zugleich der Benutzername des neuen Kontos. |
| *Sprache* | Die Sprache der E-Mails und des Kontos, das aus der Einladung entsteht. |
| *Status* | *Offen* (kann angenommen werden), *Abgelaufen* (zu spät – erneut senden) oder *Angenommen* (das Konto existiert). |
| *Gültig bis* | Bis wann der Link funktioniert. |
| *Erstellt*, *Erstellt von* | Wann und von wem die Einladung angelegt wurde. |
| *Angenommen*, *Zugang* | Wann die Person das Konto angelegt hat, und das Konto selbst. |
| *MFA Anforderung* | Ob das neue Konto einen zweiten Faktor verwenden muss. |

## Befehle

| Befehl | Was er tut |
|---------|--------------|
| *Einladen* | Öffnet den Dialog *Einladen* mit E-Mail-Adresse, Sprache und MFA-Anforderung; sein Knopf *Einladen* speichert die Einladung und verschickt die E-Mail. Eine Adresse, zu der es schon ein Konto oder eine offene Einladung gibt, wird abgewiesen. |
| *Erneut senden* | Verschickt die ausgewählte Einladung noch einmal. Eine abgelaufene erhält vorher einen neuen Link und ein neues Ablaufdatum. Bei einer angenommenen Einladung nicht möglich. |
| *Zurückziehen* | Bei einer offenen oder abgelaufenen Einladung: löscht sie nach einer Rückfrage, ihr Link funktioniert dann nicht mehr. |
| *Widerrufen* | Bei einer angenommenen Einladung: entfernt nach einer Rückfrage das daraus entstandene Login; die Einladung verschwindet mit, die Kontaktdaten der Person bleiben. |

Lässt sich die E-Mail nicht verschicken, wird die Einladung trotzdem angelegt, und eine Warnung sagt es Ihnen – bringen Sie die Mail-Einstellungen in Ordnung und verwenden Sie *Erneut senden*. Die aus Einladungen entstandenen Konten erscheinen auf der Seite [Konten](doc:admin/access-control/accounts) wie alle anderen.
