---
description: Der Reiter Anwendung - der Status der Anwendung, ihr aktueller Speicher, die Java-VM und der Host, auf dem sie läuft.
order: 20
translated-from: ffc2697c5d1323ba5d473edd973ef5d4beab3297be5c7df5bc93052733795750
---

# Anwendung

Der Reiter *Anwendung* ist der schnelle Gesundheitscheck: eine Tabelle, gruppiert nach der Spalte *Abschnitt*, mit einem *Name* und einem *Wert* je Zeile.

| Abschnitt | Zeilen |
|---------|------|
| *Status* | Eine Zeile je Meldung der eingebauten Monitore der Anwendung: der Name des Monitors und was er meldet. |
| *Speicher* | *Belegt*, *Frei*, *Reserviert*, *Verfügbar* und *Maximal*: belegter, freier, reservierter, noch verfügbarer und maximaler Speicher der Java-VM, in MB. |
| *Java-VM* | *Name*, *Version*, *Hersteller* und *Info* der Java-VM. |
| *System* | Die *Anwendung* und ihre Version, der Name des Servers (*Rechner*), seine *Zeitzone*, wann die Anwendung *Gestartet* wurde, und die *Aktuelle Uhrzeit* des Servers. |

## Die Speicherzeilen lesen

- *Reserviert* ist der Speicher, den sich die Java-VM bisher vom Betriebssystem genommen hat; *Belegt* und *Frei* teilen ihn auf in Speicher, den Daten belegen, und Speicher, der für neue Daten bereitsteht.
- *Verfügbar* ist, wie viel sich die VM noch nehmen darf, bis zum Wert *Maximal*, mit dem sie gestartet wurde.

Ein hoher Wert bei *Belegt* allein ist kein Grund zur Panik – die Java-VM räumt gemächlich auf. Wenn Sie lieber den Trend als eine Momentaufnahme sehen wollen, suchen Sie neben diesem Reiter einen Reiter *Speicher*: Wo Ihre Anwendung ihn anbietet, zeigt er den Speicherverbrauch im Zeitverlauf.

## Gut zu wissen

- Die Zahlen sind eine Momentaufnahme vom Anzeigen der Tabelle; sie laufen nicht mit, während Sie zusehen.
- *Gestartet* und *Aktuelle Uhrzeit* stehen in der Zeitzone des Servers, nicht in Ihrer.
