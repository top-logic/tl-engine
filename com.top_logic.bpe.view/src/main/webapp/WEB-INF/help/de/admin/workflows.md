---
description: Der Bereich Workflows der Administration - Workflow-Definitionen und ihre BPMN-Diagramme anlegen, bearbeiten, freigeben und abkündigen.
order: 50
translated-from: 8d7cdb40393baa96d98a745cd4a578cc0baff26f2148716fd1b74d20ccc9a35e
---

# Workflows

Der Bereich *Workflows* der [Administration](doc:admin) verwaltet die Workflow-Definitionen der Anwendung: die BPMN-Diagramme, aus denen Prozesse gestartet werden. Drei Bereiche stehen nebeneinander – die Liste der Workflows, das *Diagramm* des ausgewählten und die *Eigenschaften* des im Diagramm ausgewählten Elements. Auf einem schmalen Bildschirm folgen sie stattdessen aufeinander, mit einer Brotkrumen-Navigation zurück.

## Das Leben eines Workflows

Jeder Workflow hat einen Workflow-Status, den die Liste in der Spalte *Status* zeigt:

| Status | Bedeutung |
|-------|---------|
| In Arbeit | Der Workflow wird bearbeitet und kann noch nicht gestartet werden. |
| Aktiv | Aus ihm lassen sich Prozesse starten; bearbeiten lässt er sich nicht mehr. |
| Abgekündigt | Laufende Prozesse laufen weiter, neue lassen sich nicht mehr starten. |

*Freigeben* setzt einen Workflow, der in Arbeit oder abgekündigt ist, auf *Aktiv*; *Zurückziehen* kündigt einen aktiven ab. Jeder Knopf erscheint nur, wo er passt. Um einen aktiven Workflow zu ändern, *Kopieren* Sie ihn – die Kopie beginnt in Arbeit.

## Die Liste der Workflows

Die Werkzeugleiste der Liste bietet:

- *Neu* – öffnet den Dialog *Neuer Workflow*: Geben Sie einen *Name* ein und drücken Sie *Anlegen*. Der Workflow beginnt mit einem Standarddiagramm.
- *BPML-Datei hochladen* – importiert eine `.bpmn`-, `.bpml`- oder `.xml`-Datei als neuen Workflow. Ein Workflow ohne Namen in der Datei wird nach der Datei benannt. Ein Timer in der Datei muss eine feste Dauer haben, ein Timer mit einem Datum oder einer Wiederholung wird abgelehnt.
- *Kopieren* – öffnet den Dialog *Workflow kopieren*. *Name der Kopie* ist mit dem Namen des Originals plus „(Kopie)“ vorbelegt; die Kopie ist unabhängig vom Original und in Arbeit.
- *Freigeben* und *Zurückziehen* – siehe oben.
- *Aus BPML-Datei aktualisieren* – öffnet einen Dialog, der den ausgewählten Workflow strukturell einer hochgeladenen *BPML-Datei* angleicht. Seine Elemente behalten ihre Identität über ihre BPMN-ID. Die anwendungsspezifischen Einstellungen der Elemente (Formulare, Akteure, Schrittansichten, …) bleiben erhalten, es sei denn, Sie kreuzen *Auch die Erweiterungen aktualisieren* an.
- *BPML-Datei exportieren* – lädt den Workflow als BPMN-Datei herunter, samt seinen anwendungsspezifischen Einstellungen.
- *Löschen* – löscht den Workflow nach einer Rückfrage. Löschen lässt sich nur ein Workflow, aus dem nie ein Prozess gestartet wurde; einen benutzten ziehen Sie stattdessen zurück.

## Das Diagramm

Das Diagramm zeigt den ausgewählten Workflow. Ein Klick auf ein Element zeigt seine Eigenschaften; ein Klick auf die freie Fläche wählt den Workflow selbst aus.

*Diagramm bearbeiten* wechselt in den Editor – nur bei einem Workflow, der in Arbeit ist. *Diagramm speichern* speichert die Änderungen, *Abbrechen* verwirft sie; beide beenden das Bearbeiten. Solange das Diagramm ungespeicherte Änderungen hat, sind *Freigeben*, *Zurückziehen* und *Aus BPML-Datei aktualisieren* gesperrt, und die Auswahl eines anderen Workflows fragt, was mit den Änderungen geschehen soll. Der Editor ist geduldig, aber er lässt Sie nicht einfach weiterziehen und vergessen.

## Die Eigenschaften

Das Formular *Eigenschaften* bearbeitet das im Diagramm ausgewählte Element und zeigt nur die Felder, die diese Art von Element hat: Name, Akteure, Regeln, Formulare, Texte und so weiter. Bei einem Timer-Ereignis ist *Wartezeit* die Zeit, die der Prozess dort wartet, z. B. `2h 30min`. Nutzen Sie *Bearbeiten* und *Speichern* wie in jedem Formular; das Speichern legt auch eine ausstehende Änderung des Diagramms ab, sodass keine von beiden verloren geht.

Bei einer manuellen Aufgabe öffnet *Schrittansicht gestalten* den View-Designer auf der Ansicht, die der Benutzer sieht, der diese Aufgabe bearbeitet. Eine Aufgabe ohne Schrittansicht beginnt mit einem Formular, das den Prozess zeigt.
