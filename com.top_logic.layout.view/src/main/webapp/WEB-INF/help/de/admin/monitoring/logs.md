---
description: Der Reiter Protokolle - die Protokolldateien der Anwendung, sie herunterladen und ihre Einträge durchsuchen.
order: 80
translated-from: 64939e367fc03a80af7eb24afce245e567c8a616f217ec3a5f1c066ccce9fe0c
---

# Protokolle

Der Reiter *Protokolle* liest die Protokolldateien der Anwendung für Sie, damit niemand eine Shell auf dem Server braucht, um herauszufinden, warum etwas schiefgegangen ist. Er hat zwei Teile: links die *Protokolldateien* und daneben ihre *Einträge*.

## Protokolldateien

Die Tabelle listet die Dateien im Protokollordner der Anwendung mit *Datei*, *Größe* und *Zuletzt geändert*. Die Spalte *Herunterladen* speichert eine Datei auf Ihrem Rechner, etwa um sie einer Support-Anfrage beizulegen.

Wählen Sie eine Datei aus, um nur ihre Einträge zu sehen; ohne Auswahl erscheinen die Einträge aller Protokolldateien. Auf einem schmalen Bildschirm ersetzen die Einträge die Liste der Dateien; die Brotkrume *Protokolldateien* führt zurück.

## Einträge

Jeder Eintrag des Protokolls ist eine Zeile:

| Spalte | Bedeutung |
|--------|---------|
| *Zeit* | Wann der Eintrag geschrieben wurde. |
| *Schweregrad* | Wie ernst er ist, etwa ein Fehler, eine Warnung oder nur eine Information. Filtern Sie danach, um nur die Fehler zu sehen. |
| *Protokolldatei* | Die Datei, aus der der Eintrag stammt. |
| *Kategorie* | Der Teil der Anwendung, der ihn geschrieben hat. |
| *Thread* | Der Thread, der ihn geschrieben hat. |
| *Nachricht* | Was passiert ist. |
| *Details* | Weitere Zeilen, meist ein Stack-Trace. Die Zelle zeigt die erste Zeile; ihr Knopf öffnet alle in einem Dialog, aus dem sie sich kopieren lassen. |

Die ernstesten Einträge stehen oben und unter ihnen die neuesten, bis Sie die Tabelle selbst sortieren. Eine weitere Spalte *Protokollart* lässt sich über die Spaltenauswahl der Tabelle hinzufügen.

Die Werkzeugleiste der Einträge bietet:

- *Aktualisieren* liest die Dateien neu ein, sodass seither geschriebene Einträge erscheinen. Die ausgewählte Datei bleibt ausgewählt.
- *Auf Konsole ausgeben* schreibt Nachricht und Details des ausgewählten Eintrags auf die Konsole des Servers – praktisch, wenn jemand die Konsole beobachtet oder ein Werkzeug sie einsammelt.
- *Nach Excel exportieren* speichert die angezeigten Einträge als Excel-Datei.

## Gut zu wissen

- Von einer einzelnen großen Datei wird nur das Ende (die letzten 4 MB) gelesen; die ältesten Einträge einer großen Datei können daher fehlen.
- Die Liste der Dateien wird beim Anzeigen des Reiters gelesen; eine seither angelegte Datei erscheint erst, wenn der Reiter neu angezeigt wird.
- Zu viel oder zu wenig in den Protokollen? Wie gesprächig die Anwendung ist, legen Sie im Reiter [Protokollebenen](doc:admin/system/log-levels) des Bereichs *System* fest.
