---
description: Der Reiter Datenbank - die Datenbank und die Historie, die sie führt, einen Dump aller Daten exportieren und importieren, und die Historie verdichten.
order: 70
translated-from: 568e05beccd60de07aeeedb87ec9a1adbb699d50a5e5b2e0728e48254059e286
---

# Datenbank

Der Reiter *Datenbank* zeigt die Datenbank der Anwendung und bietet das schwere Gerät dafür: alle Daten hinauskopieren, Daten hineinladen und die Historie stutzen. Zwei dieser Befehle sind unwiderruflich und beenden jede Sitzung, Ihre eingeschlossen – das ist der Reiter, auf dem Sie die Dialoge zweimal lesen.

## Der Zustand der Datenbank

Der Abschnitt *Datenbank* nennt das *Produkt*, seine *Produktversion*, den *JDBC-Treiber* und den *SQL-Dialekt*. Der Abschnitt *Historie* zeigt den Bereich der Revisionen, den die Anwendung aufbewahrt: die *Aktuelle Revision* und wann sie festgeschrieben wurde, sowie die *Älteste erhaltene Revision* und wann diese festgeschrieben wurde. Die älteste Revision rückt vor, wenn die Historie verdichtet wird. Eine Anwendung ohne Historie sagt das. *Aktualisieren* liest den Zustand neu ein.

## Einen Dump exportieren

*Dump exportieren* lädt alle Daten der Anwendung als komprimierte XML-Datei herunter. Ein solcher Dump lässt sich in eine leere Datenbank laden, etwa um die Daten auf ein Testsystem zu kopieren, und er ist eine gute Sicherung vor jedem der folgenden Befehle.

## Einen Dump importieren

*Dump importieren* öffnet einen Dialog, in dem Sie einen mit *Dump exportieren* geschriebenen *Dump* hochladen (`.gz` oder `.xml`). Der Dialog zeigt seine *Datenversion* und die beim Laden angewendete *Migration*, die ältere Daten auf den Stand dieser Anwendung bringt – oder warum der Dump nicht geladen werden kann. Dann wählen Sie:

- *SQL-Skript* – lädt den Dump umgewandelt in ein SQL-Skript herunter, das die Daten in eine leere Datenbank der Art lädt, die diese Anwendung verwendet.
- *SQL\*Loader-Skripte* – lädt den Dump umgewandelt in Steuerdateien des Oracle SQL\*Loader als ZIP-Archiv herunter, etwa für einen großen Dump.
- *Alle Daten ersetzen* – ersetzt alle Daten **dieser** Anwendung durch die Daten des Dumps.

Das Ersetzen löscht jedes Objekt und die ganze Historie unwiderruflich. Es braucht einen aktiven [Wartungsmodus](doc:admin/system/maintenance) und, im Cluster, dass dieser Knoten der einzige aktive ist. Sie werden gefragt, bevor der Dump umgewandelt wird, und noch einmal, bevor die Daten gelöscht werden. Danach wird die Persistenzschicht neu gestartet, was alle Sitzungen beendet, auch Ihre: Melden Sie sich wieder an, sobald die Anwendung verfügbar ist.

## Die Historie verdichten

Die Anwendung bewahrt jeden früheren Zustand ihrer Daten auf. Über die Jahre kommt da einiges an Historie zusammen, und *Historie verdichten* lässt Sie den alten Teil verwerfen. Wählen Sie im Dialog die *Grenze* – ein *Datum* oder eine *Revision* – und geben Sie *Historie verwerfen vor* bzw. *Historie verwerfen vor Revision* an. Darunter sagt Ihnen der Dialog, in welche Revision die Historie zusammengefasst wird und wie viele Revisionen verworfen werden, bevor irgendetwas passiert.

- *Analysieren* – zählt, was eine Verdichtung ändern würde, ohne etwas zu ändern.
- *Verdichten* – fasst alle Revisionen vor der Grenze zu einer zusammen. Der Zustand dieser Revision und jeder neueren bleibt erhalten; alle Zustände dazwischen sind endgültig weg, legen Sie also vorher eine Datenbanksicherung an.

Die Verdichtung braucht einen aktiven [Wartungsmodus](doc:admin/system/maintenance) und, im Cluster, dass dieser Knoten der einzige aktive ist. Ist sie fertig, wird ihr Bericht angezeigt; das Schließen des Berichts startet die Persistenzschicht neu und beendet alle Sitzungen, Ihre eingeschlossen. Der Wartungsmodus bleibt danach aktiv – beenden Sie ihn selbst, wenn Sie fertig sind.

Die Umwandlungen und die Verdichtung laufen im Hintergrund; ihr Fortschritt erscheint im Dialog und unter der Werkzeugleiste des Reiters, und solange kann kein zweiter Vorgang gestartet werden.
