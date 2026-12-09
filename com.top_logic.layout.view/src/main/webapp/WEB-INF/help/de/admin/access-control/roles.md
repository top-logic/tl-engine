---
description: Die Seite „Rollen“ – Erstellen, Beschreiben und Löschen der Rollen, auf die sich Berechtigungen und Rollenregeln beziehen.
order: 40
translated-from: 7b45f6d46244db242f955c2a9e4c3ff43ec966d750e58f213248a0b7a4b72b23
---

# Rollen

Eine Rolle bezeichnet eine Zuständigkeit – „Redakteur“, „Prüfer“, „Projektleiter“. Für sich allein hat eine Rolle keine Funktion: Sie wird erst durch die [Berechtigungen](doc:admin/access-control/grants) nützlich, die festlegen, was sie bei welchen Objekttypen tun darf, sowie durch die Regeln, die festlegen, wer sie für welche Objekte besitzt (siehe [Abdeckung](doc:admin/access-control/coverage)).

Die Seite *„Rollen“* listet alle Rollen nach Namen auf. Wählen Sie eine aus, um sie auf der rechten Seite anzuzeigen:

- *Name* – der Name der Rolle.
- *System* – Eine Systemrolle wird von der Anwendung selbst erstellt und verwaltet.
- *Beschreibung* – wozu die Rolle dient und wo sie zugewiesen ist; ein Text pro Sprache der Anwendung. Sie wird überall dort, wo die Rolle angezeigt wird, als Tooltip in der Sprache des Benutzers eingeblendet. In Zukunft wirst du das zu schätzen wissen.

Klicken Sie auf *„Bearbeiten“*, um die Rolle zu ändern, und auf *„Speichern“*, um die Änderung zu speichern.

## Befehle

| Befehl | Funktion |
|---------|--------------|
| *Neu* | Öffnet das Dialogfeld *„Neue Rolle“* mit Feldern für Name, *Systemkennzeichen* und Beschreibung. *Mit „Erstellen“* wird die Rolle angelegt und ausgewählt. |
| *Löschen* | Löscht die ausgewählte Rolle nach einer Bestätigung. |

Eine neue Rolle hat keine Berechtigungen und wird noch von niemandem innegehabt: Erteilen Sie ihr Operationen auf der Seite [„Berechtigungen“](doc:admin/access-control/grants) und fügen Sie eine Regel hinzu, die sie auf der Seite [„Abdeckung“](doc:admin/access-control/coverage) zuweist. Bevor Sie eine Rolle löschen, sehen Sie auf diesen beiden Seiten nach, wo sie noch verwendet wird – beim Löschen werden Sie nur gefragt, ob Sie sicher sind, nicht ob jemand die Rolle benötigt.
