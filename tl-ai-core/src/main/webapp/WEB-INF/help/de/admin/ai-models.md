---
description: Der Bereich KI-Modelle der Administration - die Sprachmodelle, die die konfigurierten Anbieter bereitstellen, mit ihren Grenzen, Preisen und Fähigkeiten, woher diese Daten stammen und wie Sie eigene Daten für ein Modell eintragen.
order: 60
---

# KI-Modelle

Der Bereich *KI-Modelle* der [Administration](doc:admin) listet die Sprachmodelle, die die konfigurierten LLM-Anbieter bereitstellen, zusammen mit dem, was die Anwendung über jedes davon weiß: wie viel Text es liest und schreibt, was es kostet und was es kann. Hier tragen Sie auch eigene Daten für ein Modell ein, zum Beispiel für ein Modell eines lokalen Servers.

Die Daten stammen aus dem öffentlichen Modellkatalog models.dev. Die Anwendung kennt zwei Fassungen davon:

- Der *mitgelieferte Katalog* ist eine Kopie, die mit der Anwendung ausgeliefert wird. Er ist so alt wie das Release der Anwendung.
- Der *aktuelle Katalog* wird nach dem Start aus dem Internet geladen, wenn die Einstellung *Aktuellen Katalog laden* des LLM-Anbieterdienstes eingeschaltet ist, siehe [Dienste](doc:admin/system/services).

## Der Zustand des Katalogs

Die Zeile über der Tabelle sagt, welcher Katalog verwendet wird:

- *Aktueller Katalog: …* nennt den Zustand des aktuellen Katalogs und seine Adresse, und seit wann die verwendeten Modelldaten in Gebrauch sind. Die Zustände sind *Deaktiviert* (der aktuelle Katalog wird nicht geladen, der mitgelieferte Katalog wird verwendet), *Wird geladen* (er wird im Hintergrund geholt, so lange gilt der mitgelieferte Katalog), *Geladen* (er ist in Gebrauch, ergänzt um den mitgelieferten Katalog für Modelle, die er nicht aufführt) und *Fehlgeschlagen* (der mitgelieferte Katalog bleibt in Gebrauch).
- Ist das Laden fehlgeschlagen, sagt eine zweite, als Fehler markierte Zeile, warum.
- *Der LLM-Anbieterdienst läuft nicht.* heißt genau das: Es gibt nichts aufzulisten.

*Neu laden* liest Zustand und Modelle neu ein, zum Beispiel wenn der aktuelle Katalog nach dem Start der Anwendung eingetroffen ist.

## Die Tabelle der Modelle

Der Schalter *Anzeige* über der Tabelle wählt die Zeilen:

- *Konfigurierte Modelle* zeigt eine Zeile für jedes Modell jedes Anbieters, so wie sie im Feld *Modelle* der Anbieter eingetragen sind. Die Werte sind die, die die Anwendung verwendet.
- *Alle Modelle des Katalogs* zeigt jedes Modell des verwendeten Katalogs, mehrere tausend Zeilen, auch die Modelle, mit denen kein Anbieter konfiguriert ist. Die Werte sind die, die der Katalog nennt, auch für ein Modell mit eigenen Daten. Schlagen Sie hier ein Modell nach, bevor Sie es bei einem Anbieter eintragen.

Die Zeilen sind nach Anbieter gruppiert. Die Filterleiste über der Tabelle grenzt die Zeilen ein. Die Spalten:

| Spalte | Bedeutung |
|--------|---------|
| *Modell* | Der Name des Modells. |
| *Datenquelle* | Woher die Daten stammen: *Mitgelieferter Katalog*, *Aktueller Katalog*, *Eigene Daten* oder *Keine Daten*. |
| *Kontextfenster*, *Max. Ausgabe* | Wie viele Tokens das Modell höchstens liest und wie viele es in einer Antwort höchstens schreibt. |
| *Eingabe $/M*, *Ausgabe $/M* | US-Dollar pro Million Eingabe- bzw. Ausgabe-Tokens. |
| *Cache-Lesen $/M*, *Cache-Schreiben $/M* | US-Dollar pro Million Tokens, die aus dem Prompt-Cache gelesen bzw. in ihn geschrieben werden. |
| *Reasoning*, *Tool-Aufrufe*, *Temperatur*, *Anhänge*, *Strukturierte Ausgabe* | Was das Modell unterstützt. Eine leere Zelle bei *Anhänge* heißt: Es ist nicht bekannt, ob das Modell Anhänge annimmt. |
| *Wissensstand*, *Veröffentlicht*, *Status* | Daten und Status des Modells laut Katalog. |

Eine Zeile mit der Datenquelle *Keine Daten* ist ein Modell, das weder der Katalog noch eigene Daten beschreiben. Es funktioniert trotzdem: Die Anwendung verwendet Standardgrenzen dafür (Kontextfenster 128.000 Tokens, maximale Ausgabe 16.384 Tokens), und ein Lauf darauf kostet in einem Geldbudget nichts. Tragen Sie für ein solches Modell eigene Daten ein.

## Die Daten eines Modells ändern

Wählen Sie eine Zeile aus und dann *Modelldaten ändern*. Der Dialog zeigt das Kontextfenster, die maximale Ausgabe, die Fähigkeiten und die Preise des Modells. Die Grenzen und die Fähigkeiten sind mit den verwendeten Werten gefüllt. *Speichern* legt sie als *eigene Daten* des Modells ab. Die Anwendung verwendet eigene Daten sofort, ein Neustart ist nicht nötig. Ein Lauf, der schon läuft, behält die Grenzen, mit denen er gestartet wurde.

Eigene Daten gelten für das Modell dieses Namens bei jedem Anbieter, der es bereitstellt. Ihre Grenzen und die Fähigkeiten *Unterstützt Reasoning*, *Unterstützt Tool-Aufrufe* und *Unterstützt Temperatur* ersetzen die des Katalogs. Alles andere, was der Katalog über das Modell weiß, bleibt, zum Beispiel sein Wissensstand.

**Anhänge.** Das Feld *Unterstützt Anhänge (Bilder, PDF)* hat drei Werte:

- *Standard*: Sie machen keine Angabe, es gilt der Wert des Katalogs. Kennt der Katalog das Modell nicht, ist nichts bekannt. Dateien werden dann an das Modell übergeben, und der Anbieter des Modells antwortet, ob es sie annimmt.
- *Ja*: Das Modell nimmt Bilder und PDF an, auch wenn der Katalog etwas anderes sagt.
- *Nein*: Das Modell nimmt keine Anhänge an, auch wenn der Katalog etwas anderes sagt. Ein Werkzeug zeigt dem Modell dann kein Bild und kein PDF. Der Chat nimmt für dieses Modell keine Datei an: Der Eintrag *Datei hochladen* ist gesperrt, und eine Nachricht mit Dateien wird mit dem Hinweis abgelehnt, dass das Modell keine Anhänge annimmt.

Das Feld steht auf *Standard*, außer das Modell hat schon eine eigene Angabe.

**Preise.** Die Preisfelder sind leer, außer das Modell hat schon eigene Preise:

- Lassen Sie sie leer, um die Preise des Katalogs zu behalten. Eine spätere Preisänderung des Katalogs gilt dann für das Modell.
- Wenn Sie einen Eingabe- oder Ausgabepreis eintragen, ersetzen die eingetragenen Preise alle Preise des Katalogs für dieses Modell, und eine spätere Preisänderung des Katalogs gilt dafür nicht mehr. Tragen Sie dann alle Preise ein, die Sie brauchen. Ein leerer Cache-Preis bedeutet den Eingabepreis, ein leerer Reasoning-Preis den Ausgabepreis.

*Eigene Daten entfernen* entfernt die eigenen Daten des ausgewählten Modells. Die Anwendung verwendet dann wieder die Daten des Katalogs dafür, oder Standardwerte, wenn der Katalog das Modell nicht kennt.

Beide Befehle brauchen ein konfiguriertes Modell. In der Anzeige *Alle Modelle des Katalogs* sind sie für ein Modell deaktiviert, mit dem kein Anbieter konfiguriert ist: Eigene Daten dafür würden für nichts gelten. *Eigene Daten entfernen* ist auch für ein Modell ohne eigene Daten deaktiviert. Der deaktivierte Befehl zeigt den Grund.

Die eigenen Daten werden in der Konfiguration des LLM-Anbieterdienstes gespeichert, in der Liste *Eigene Modelldaten* des Abschnitts *Modellkatalog*, siehe [Dienste](doc:admin/system/services).
