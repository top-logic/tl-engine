---
description: Der Reiter Dashboard - die Kenngrößen der Anwendung (Speicher, Prozessor, Nutzer, Befehle, Datenbank, Aufgaben, Log) als Diagramme mit Grenzwerten, für einen oder alle Knoten.
order: 5
---

# Dashboard

Der Reiter *Dashboard* beantwortet auf einen Blick die Frage: Wie geht es der Anwendung? Jede Kachel zeigt
ein Diagramm zu einer Sache, die man im Auge behalten sollte - Speicher, Prozessor, Nutzer, Befehle,
Datenbank, Aufgaben, Fehler im Log - und ihren aktuellen Wert. Die Kacheln aktualisieren sich von selbst,
in der Regel einmal pro Minute; *Aktualisieren* in der Werkzeugleiste erledigt es sofort.

## Auswählen, was angezeigt wird

- *Zeitraum* - die letzte *Stunde*, der letzte *Tag*, die letzte *Woche*, der letzte *Monat* oder das letzte
  *Jahr*. Für die letzten Tage gibt es Werte für jede Minute, für ältere Zeiten einen Wert je Stunde. Der
  Verlauf übersteht einen Neustart.
- *Knoten* - erscheint nur, wenn mehrere Clusterknoten Werte aufgezeichnet haben. Ohne Auswahl bekommt jeder
  Knoten eine eigene Linie. Werte verschiedener Knoten werden nie addiert.

## Eine Kachel lesen

- Der Wert oben rechts ist der aktuelle. Bei Dingen, die gezählt werden, z.B. fehlgeschlagenen
  Anmeldungen, ist es die Summe des Zeitraums. Bei mehreren Linien ist es der kritischste Wert
  der ersten Kenngröße oder der Kenngröße, die einen Grenzwert erreicht hat; zeigen Sie
  darauf, um alle zu lesen.
- Die gestrichelten Linien sind Grenzwerte. Ein Wert innerhalb der Grenzen ist grün, ab der Grenze für eine
  Warnung gelb und ab der Grenze für einen Fehler rot. Der Reiter
  [Anwendung](doc:admin/monitoring/application) meldet einen Wert erst, wenn er seine Grenze eine Weile
  überschreitet. Eine kurze Spitze färbt also die Kachel, löst aber keinen Alarm aus.
- Eine Lücke in einer Linie bedeutet, dass nichts aufgezeichnet wurde, z.B. weil die Anwendung nicht lief.

*Langsamste Befehle* nennt die Befehle mit der längsten durchschnittlichen Dauer. Ihre Werte werden je Stunde
gespeichert, die Liste reicht daher mindestens bis zum Beginn der Stunde zurück. *Laufende Befehle* nennt,
womit dieser Knoten gerade beschäftigt ist. Ein Befehl, der auf seinen Nutzer wartet, läuft nicht.

Kenngrößen, die Ihre Anwendung selbst festlegt, z.B. die Zahl der offenen Aufträge, erscheinen als Kacheln am
Ende.

## Die Kacheln anordnen

In der Werkzeugleiste gibt es einen Befehl zum Bearbeiten des Dashboards: Verschieben Sie Kacheln, blenden Sie
nicht benötigte aus und holen Sie sie wieder zurück. Die Anordnung gilt nur für Sie und ist auch nach Ihrer
nächsten Anmeldung noch da.

## Gut zu wissen

- Der Dienst *Kenngrößen* zeichnet die Werte auf. Bleiben die Kacheln leer, prüfen Sie ihn im Reiter
  [Dienste](doc:admin/system/services). Dort ändern Sie auch Grenzwerte, legen Kenngrößen an und lassen beim
  Überschreiten einer Grenze eine Mail verschicken.
- Fehlgeschlagene Anmeldungen werden hier nach ihrer Art gezählt. Wer sich nicht anmelden konnte, steht im Reiter
  [Fehlgeschlagene Anmeldungen](doc:admin/monitoring/failed-logins).
