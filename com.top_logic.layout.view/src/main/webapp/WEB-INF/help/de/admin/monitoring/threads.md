---
description: Der Reiter Threads - die Threads des Servers und der aktuelle Stack-Trace eines ausgewählten Threads.
order: 30
translated-from: 45cc93a6a9a84201bfc530419206e3c945645ba60c0ba61aa21c1f03542106e0
---

# Threads

Der Reiter *Threads* zeigt, womit der Server beschäftigt ist. Hier sehen Sie nach, wenn die Anwendung hängt oder eine Anfrage ewig dauert: Irgendwo hier steckt ein Thread fest – oder ist sehr, sehr beschäftigt.

## Die Liste der Threads

Die Tabelle links listet jeden Thread des Servers:

| Spalte | Bedeutung |
|--------|---------|
| *Name* | Der Name des Threads, oft ein Hinweis darauf, wofür er da ist. |
| *Zustand* | Was der Thread gerade tut, z. B. `RUNNABLE` (arbeitet), `WAITING` oder `TIMED_WAITING` (wartet auf etwas), `BLOCKED` (wartet auf eine Sperre, die ein anderer Thread hält). |
| *Priorität* | Die Priorität des Threads. |
| *Art* | *Daemon* für einen Helfer im Hintergrund, sonst *Normal*. |
| *Gruppe* | Die Thread-Gruppe, zu der er gehört. |

## Der Stack-Trace

Wählen Sie einen Thread aus, zeigt die Tabelle daneben seinen *Stack-Trace*: Die erste Zeile nennt den Thread und seinen Zustand, jede weitere Zeile einen Methodenaufruf, der innerste Aufruf zuerst. Auf einem schmalen Bildschirm ersetzt der Stack-Trace die Liste; die Brotkrume *Threads* führt zurück.

## Gut zu wissen

- Die Liste ist eine Momentaufnahme vom Anzeigen des Reiters. Seitdem gestartete Threads fehlen, und ein inzwischen beendeter Thread bleibt in der Liste.
- Der Stack-Trace wird in dem Moment gelesen, in dem Sie den Thread auswählen. Wählen Sie einen anderen Thread und dann wieder diesen, um zu sehen, ob er weitergekommen ist – ein Thread, der im Abstand von einigen Sekunden denselben Trace zeigt, ist ein guter Verdächtiger.
- Viele Threads im Zustand `BLOCKED` an derselben Stelle bedeuten meist, dass sie alle auf einen einzigen anderen Thread warten. Finden Sie den, der sie aufhält.
