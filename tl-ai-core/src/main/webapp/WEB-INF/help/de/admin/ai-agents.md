---
description: Die Ansicht Agenten im Bereich KI der Administration - Anlegen, Bearbeiten und Löschen der in der Anwendung gespeicherten Agenten mit Prompt, Tools, MCP-Servern, Skills und Delegationen.
order: 40
translated-from: e27f09ddc2f02f0e2c8a9c3aa81cc48b8a0df158d42f91e9a6e8fc0f208caf42
---

# Agenten

Die Ansicht *Agenten* im Bereich *KI* der [Administration](doc:admin) enthält die in der Anwendung gespeicherten KI-Agenten: links die Liste, rechts den ausgewählten Agenten. Ein Agent ist eine Stellenbeschreibung für ein Sprachmodell – wer er ist, was er darf und wen er um Hilfe bitten kann. Anders als bei menschlichen Kollegen wird eine Änderung der Stellenbeschreibung ohne Besprechung wirksam.

Die Agenten, die die Anwendung in ihrer Konfiguration mitbringt, sind hier nicht aufgeführt; Sie bearbeiten sie mit der Konfiguration ihres Dienstes, siehe [Dienste](doc:admin/system/services).

## Die Liste der Agenten

Die Tabelle zeigt den Namen, den Anzeigenamen und die Beschreibung jedes Agenten. Die Spalteneinstellungen der Tabelle bieten auch die übrigen Eigenschaften als Spalten an. Die Filterleiste über der Tabelle grenzt die Zeilen ein.

- *Neu* öffnet einen Dialog für einen weiteren Agenten. Nur der *Name* ist Pflicht. Nach *Erstellen* ist der angelegte Agent ausgewählt. Hat die Anwendung eigene Arten von Agenten, fragt zuerst ein Menü nach der Art; es enthält die, die Sie anlegen dürfen.
- *Löschen* im Menü *Mehr* löscht die ausgewählten Agenten, einen oder mehrere auf einmal, nach einer Rückfrage, die sie nennt. Mit den Ankreuzfeldern vor den Zeilen wählen Sie mehrere Agenten aus.

Das Formular rechts zeigt einen Agenten nur, solange genau einer ausgewählt ist.

## Einen Agenten bearbeiten

*Bearbeiten* in der Titelzeile des Formulars öffnet die Felder zur Eingabe, *Speichern* sichert sie.

| Feld | Bedeutung |
|-------|---------|
| *Name* | Der Bezeichner des Agenten. Er muss eindeutig sein, darf nicht mit einem Leerzeichen beginnen oder enden und nicht mit `TL_` beginnen, dem Präfix der mit der Plattform ausgelieferten Agenten. |
| *Anzeigename* | Wie der Agent gegenüber dem Benutzer heißt. Ohne Anzeigenamen wird der Name gezeigt. |
| *Beschreibung* | Was der Agent tut. Andere Agenten lesen sie, wenn sie entscheiden, an wen sie delegieren. |
| *Kurzbeschreibung* | Eine Zeile, die dem Benutzer bei der Auswahl sagt, wofür dieser Agent da ist. |
| *Infrastruktur-Agent* | Kennzeichnet einen Agenten, den die Anwendung für den Benutzer ausführt. Ein solcher Agent wird in keinem Menü angeboten. |
| *System-Prompt* | Die Anweisungen, die das Sprachmodell zu Beginn jeder Konversation erhält. Ein Platzhalter in doppelten geschweiften Klammern, den die Anwendung nicht kennt, wird abgelehnt. |
| *Tools* | Die Tools, die der Agent verwenden darf. |
| *MCP-Server* | Die MCP-Server, deren Tools der Agent verwenden darf. |
| *Skills* | Die [Skills](doc:admin/ai-skills), die der Agent bei Bedarf laden kann. |
| *Delegationen* | Die Agenten, an die dieser Agent Aufgaben weitergeben darf. Ein Infrastruktur-Agent wird nicht angeboten. |

Ein eigenes Sprachmodell hat ein Agent nicht: Die Modelle kommen von den konfigurierten Anbietern, siehe [KI-Modelle](doc:admin/ai-models).

## Während der Entwicklung

Solange die Anwendung im Entwicklungsmodus läuft, bietet das Menü *Mehr* den Entwicklern der Anwendung zwei weitere Befehle:

- *In Entwicklungsumgebung übernehmen* schreibt alle gespeicherten Agenten in die Datei `agents.objects.xml` im Quellbaum der Anwendung. Ein Agent, der Teil eines anderen Objekts der Anwendung ist, zum Beispiel eines Projekts, ist nicht enthalten.
- *Aus Entwicklungsumgebung zurücksetzen* ersetzt die Agenten nach einer Rückfrage durch die dieser Datei. Änderungen, die in der Anwendung an diesen Agenten vorgenommen wurden, gehen verloren. Ein Agent, den die Datei nicht enthält, bleibt, wie er ist.
