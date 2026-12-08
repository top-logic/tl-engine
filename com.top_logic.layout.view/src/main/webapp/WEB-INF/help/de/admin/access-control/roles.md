---
description: Die Seite Rollen - die Rollen anlegen, beschreiben und löschen, auf die sich Rechte und Rollenregeln beziehen.
order: 40
translated-from: 3403279ec76610dd1fbb40b96a59511a413006a9803ae64217fd6b5192c5be16
---

# Rollen

Eine Rolle benennt eine Zuständigkeit – „Redakteur“, „Prüfer“, „Projektleiter“. Für sich allein bewirkt eine Rolle nichts: Nützlich wird sie durch die [Rechte](doc:admin/access-control/grants), die sagen, was sie an welchen Typen darf, und durch die Regeln, die sagen, wer sie an welchen Objekten hat (siehe [Abdeckung](doc:admin/access-control/coverage)).

Die Seite *Rollen* listet alle Rollen nach Namen. Wählen Sie eine aus, um sie rechts anzuzeigen:

- *Name* – der Name der Rolle.
- *System* – eine Systemrolle legt die Anwendung selbst an und pflegt sie.
- *Beschreibung* – wofür die Rolle gedacht ist. Ihr zukünftiges Ich wird es Ihnen danken.

Mit *Bearbeiten* ändern Sie die Rolle, mit *Speichern* übernehmen Sie die Änderung.

## Befehle

| Befehl | Was er tut |
|---------|--------------|
| *Neu* | Öffnet den Dialog *Neue Rolle* mit Name, Schalter *System* und Beschreibung. *Erstellen* legt die Rolle an und wählt sie aus. |
| *Löschen* | Löscht die ausgewählte Rolle nach einer Rückfrage. |

Eine neue Rolle hat keine Rechte, und niemand hat sie bisher: Gewähren Sie ihr Operationen auf der Seite [Rechte](doc:admin/access-control/grants) und fügen Sie auf der Seite [Abdeckung](doc:admin/access-control/coverage) eine Regel hinzu, die sie vergibt. Bevor Sie eine Rolle löschen, sehen Sie auf diesen beiden Seiten nach, wo sie noch verwendet wird – das Löschen fragt nur, ob Sie sicher sind, nicht, ob jemand die Rolle noch braucht.
