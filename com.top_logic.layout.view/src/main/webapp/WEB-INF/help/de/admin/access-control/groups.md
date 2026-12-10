---
description: Die Seite Gruppen - Gruppen anlegen und löschen und ihre Mitglieder verwalten.
order: 30
translated-from: 2ab7f0304ef7ac6879d830efa864d2c9f6b7ad87882083768ad834bdd1285a1f
---

# Gruppen

Eine Gruppe fasst Konten zusammen. Rollen werden an Gruppen vergeben statt an einzelne Konten – ein Konto in die richtige Gruppe aufzunehmen ist also der Weg, auf dem es seine Rechte bekommt, und es herauszunehmen der Weg, auf dem es sie verliert.

Die Seite *Gruppen* listet alle Gruppen nach Namen. Wählen Sie eine aus, um sie rechts anzuzeigen:

- *Name* – der Name der Gruppe.
- *System* – eine Systemgruppe legt die Anwendung selbst an und pflegt sie.
- *Standard-Gruppe* – gesetzt bei der Standardgruppe der Anwendung, der jedes neue Konto automatisch beitritt. Das kommt aus der Konfiguration und lässt sich hier nicht ändern; bestehende Konten bleiben unberührt, wenn sich die Konfiguration ändert.
- *Mitglieder* – die Konten in der Gruppe. Jedes Mitglied erhält alle Rollen, die die Gruppe hat.

Mit *Bearbeiten* benennen Sie die Gruppe um oder ändern ihre Mitglieder, mit *Speichern* übernehmen Sie die Änderung. Es geht auch andersherum: Das Formular eines [Kontos](doc:admin/access-control/accounts) listet die Gruppen, in denen es Mitglied ist.

## Befehle

| Befehl | Was er tut |
|---------|--------------|
| *Neu* | Öffnet den Dialog *Neue Gruppe* mit dem Namen und dem Schalter *System*. *Erstellen* legt die Gruppe an und wählt sie aus. |
| *Löschen* | Löscht die ausgewählte Gruppe nach einer Rückfrage. Ihre Mitglieder verlieren alles, was sie über die Gruppe durften. |

Lassen Sie die mit *System* markierten Gruppen in Ruhe; die Anwendung verlässt sich auf sie, und eine davon zu löschen ist ein zuverlässiger Weg, genau herauszufinden, wie sehr.

Welche Rollen die Mitglieder einer Gruppe an welchen Objekten haben, entscheiden die Rollenregeln und Rollenzuweisungen, siehe [Abdeckung](doc:admin/access-control/coverage) und [Wirksame Rechte](doc:admin/access-control/effective-access).
