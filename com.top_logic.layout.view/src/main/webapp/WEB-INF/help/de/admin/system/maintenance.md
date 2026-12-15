---
description: Der Reiter Wartungsmodus - die Anwendung für normale Benutzer vom Netz nehmen, das vorher ankündigen und zum Normalbetrieb zurückkehren.
order: 60
translated-from: 6e1c058274bd165df37e2ad9f57a16602d1f4f9d867636a0fc63e2d036f0619d
---

# Wartungsmodus

Manche Arbeiten brauchen die Anwendung für Sie allein: einen Dump importieren, die Historie verdichten, den Volltextindex neu aufbauen. Der Wartungsmodus schließt die Türen für normale Benutzer, während Administratoren weiterarbeiten. Der Reiter *Wartungsmodus* zeigt, in welchem Zustand die Anwendung ist:

- *Das System läuft normal.*
- *Der Wartungsmodus wird um … aktiviert.* – die Umschaltung ist geplant.
- *Das System befindet sich im Wartungsmodus.*

*Aktualisieren* liest den Zustand neu ein.

## Den Wartungsmodus aktivieren

*Wartungsmodus aktivieren* öffnet einen Dialog:

- *Verzögerung (Minuten)* – wie lange vor dem Umschalten gewartet wird. Leer oder null schaltet sofort um. Während der Verzögerung werden angemeldete Benutzer informiert, dass eine Wartung bevorsteht.
- *Anmeldung während der Übergangsphase erlauben* – ob sich Benutzer während der Verzögerung noch anmelden dürfen. Ohne dies wird die Anmeldung verweigert, sobald die Umschaltung geplant ist.
- *Nachricht* – eine optionale Nachricht an die angemeldeten Benutzer, etwa warum und wie lange.

Drücken Sie im Dialog *Wartungsmodus aktivieren*, um zu beginnen. Wird der Wartungsmodus aktiv, **werden alle Benutzer abgemeldet** außer den Mitgliedern der während der Wartung zugelassenen Gruppen und den Administratoren, und nur diese können sich bis zum Ende anmelden. Ungespeicherte Arbeit der anderen geht verloren – deshalb sind Verzögerung und Nachricht die zusätzliche Minute wert.

In einem Cluster gilt der Wartungsmodus für alle Knoten. Solange andere Knoten laufen, wartet die Umschaltung auch ohne Verzögerung mindestens die Mindestwartezeit des Clusters (standardmäßig 20 Sekunden), damit die anderen Knoten ihre Benutzer informieren können.

## Abbrechen und beenden

- *Abbrechen* – bricht eine geplante Umschaltung ab, solange die Verzögerung noch läuft, nach einer Rückfrage.
- *Wartungsmodus beenden* – kehrt nach einer Rückfrage zum Normalbetrieb zurück; alle dürfen sich wieder anmelden.

Der Wartungsmodus endet nicht von selbst, auch nicht nach einer [Verdichtung der Historie](doc:admin/system/database#die-historie-verdichten) – denken Sie daran, ihn zu beenden.
