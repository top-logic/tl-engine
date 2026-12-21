---
description: Die Ansicht Skills im Bereich KI der Administration - Anlegen, Bearbeiten und Löschen der in der Anwendung gespeicherten Skills, der Anweisungen, die ein Agent bei Bedarf lädt.
order: 50
translated-from: 194b3794f6ba9eee5c70111e443a2560692386a8d8aed60881a7210ad0cda347
---

# Skills

Die Ansicht *Skills* im Bereich *KI* der [Administration](doc:admin) enthält die in der Anwendung gespeicherten Skills: links die Liste, rechts den ausgewählten Skill. Ein Skill ist eine Sammlung von Anweisungen zu einem Thema, die ein [Agent](doc:admin/ai-agents) nur liest, wenn er sie braucht – ein Handbuch im Regal, mit dem Unterschied, dass dieses tatsächlich gelesen wird.

Die Skills, die die Anwendung in ihrer Konfiguration mitbringt, sind hier nicht aufgeführt; Sie bearbeiten sie mit der Konfiguration ihres Dienstes, siehe [Dienste](doc:admin/system/services).

## Die Liste der Skills

Die Tabelle zeigt den Namen und die Beschreibung jedes Skills. Die Spalteneinstellungen der Tabelle bieten auch den Inhalt und die Tools als Spalten an. Die Filterleiste über der Tabelle grenzt die Zeilen ein.

- *Neu* öffnet einen Dialog für einen weiteren Skill. Nur der *Name* ist Pflicht. Nach *Erstellen* ist der angelegte Skill ausgewählt. Hat die Anwendung eigene Arten von Skills, fragt zuerst ein Menü nach der Art; es enthält die, die Sie anlegen dürfen.
- *Löschen* im Menü *Mehr* löscht die ausgewählten Skills, einen oder mehrere auf einmal, nach einer Rückfrage, die sie nennt. Mit den Ankreuzfeldern vor den Zeilen wählen Sie mehrere Skills aus.

Das Formular rechts zeigt einen Skill nur, solange genau einer ausgewählt ist.

## Einen Skill bearbeiten

*Bearbeiten* in der Titelzeile des Formulars öffnet die Felder zur Eingabe, *Speichern* sichert sie.

| Feld | Bedeutung |
|-------|---------|
| *Name* | Der Bezeichner des Skills. Er muss eindeutig sein, darf nicht mit einem Leerzeichen beginnen oder enden und nicht mit `tl-` beginnen, dem Präfix der mit der Plattform ausgelieferten Skills. |
| *Beschreibung* | Was der Skill bereitstellt. Der Agent liest sie, wenn er entscheidet, ob er den Skill lädt. |
| *Inhalt* | Die Anweisungen, die der Agent erhält, wenn er den Skill lädt. |
| *Tools* | Die Tools, die der Skill mitbringt. Der Agent darf sie zusätzlich zu seinen eigenen verwenden, solange der Skill geladen ist. |

Ein gespeicherter Skill tut von sich aus nichts: Ein Agent verwendet ihn, sobald der Skill im Feld *Skills* dieses [Agenten](doc:admin/ai-agents) eingetragen ist.

## Während der Entwicklung

Solange die Anwendung im Entwicklungsmodus läuft, bietet das Menü *Mehr* den Entwicklern der Anwendung zwei weitere Befehle:

- *In Entwicklungsumgebung übernehmen* schreibt alle gespeicherten Skills in die Datei `skills.objects.xml` im Quellbaum der Anwendung. Ein Skill, der Teil eines anderen Objekts der Anwendung ist, zum Beispiel eines Projekts, ist nicht enthalten.
- *Aus Entwicklungsumgebung zurücksetzen* ersetzt die Skills nach einer Rückfrage durch die dieser Datei. Änderungen, die in der Anwendung an diesen Skills vorgenommen wurden, gehen verloren. Ein Skill, den die Datei nicht enthält, bleibt, wie er ist.
