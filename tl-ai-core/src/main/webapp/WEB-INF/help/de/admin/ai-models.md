---
description: Die Ansicht KI-Modelle im Bereich KI der Administration - die Sprachmodelle, die die konfigurierten Anbieter bereitstellen, mit Grenzen, Preisen und Fähigkeiten aus dem Modellkatalog, und die Aktualisierung dieses Katalogs von models.dev.
order: 60
translated-from: 5f49367b4323ad6863df91858f02d17ce68eb422623fc7b9a930c261caa16c5b
---

# KI-Modelle

Die Ansicht *KI-Modelle* im Bereich *KI* der [Administration](doc:admin) listet die Sprachmodelle, die die konfigurierten LLM-Anbieter bereitstellen, zusammen mit dem, was die Anwendung über jedes davon weiß: wie viel Text es liest und schreibt, was es kostet und was es kann. Sie beantwortet die Frage, die jede Budgetrunde irgendwann stellt: „Und welches Modell ist das teure?“

## Welcher Katalog gilt

Die Zeile über der Tabelle sagt, woher die Modell-Metadaten stammen:

- *Es gilt der mit dem Release ausgelieferte Modellkatalog.* Die Anwendung verwendet die Kopie des Katalogs von [models.dev](https://models.dev), mit der sie ausgeliefert wurde. Die Zeile nennt die Adresse, von der eine Aktualisierung den Katalog herunterlädt.
- *Der Modellkatalog wurde am … von … aktualisiert.* Ein Administrator hat den Katalog aktualisiert; die Zeile nennt, wann und woher er heruntergeladen wurde.
- *Der LLM-Anbieterdienst läuft nicht.* heißt genau das – es gibt nichts aufzulisten.

## Den Katalog aktualisieren

Neue Modelle und geänderte Preise erscheinen im Katalog von models.dev lange vor dem nächsten Release der Anwendung. *Katalog aktualisieren* lädt den aktuellen Katalog herunter und speichert ihn in der Datenbank der Installation. Er gilt sofort und auch nach einem Neustart. Das Herunterladen dauert einige Sekunden, höchstens eine Minute; eine Anzeige unter der Statuszeile verfolgt es und zeigt das Ergebnis. Lässt sich der Katalog nicht herunterladen, sagt die Anzeige, warum, und der verwendete Katalog bleibt, wie er war.

Die Anwendung fragt den Katalog bei models.dev nur an, wenn Sie *Katalog aktualisieren* anklicken – nie von sich aus. Die Anfrage geht an die Adresse in der Konfiguration des LLM-Anbieterdienstes (`https://models.dev/api.json`, sofern nicht anders konfiguriert); das Netzwerk der Installation muss der Anwendung also erlauben, sie zu erreichen.

Ein Modell, das der aktualisierte Katalog nicht aufführt, behält die Daten des mit dem Release ausgelieferten Katalogs.

*Ausgelieferten Katalog verwenden* entfernt nach einer Rückfrage den aktualisierten Katalog, und es gilt wieder der mit dem Release ausgelieferte Katalog; die Anzeige einer früheren Aktualisierung verschwindet. Der Befehl ist deaktiviert, solange der ausgelieferte Katalog ohnehin gilt.

In einem Cluster übernehmen die anderen Knoten einen aktualisierten oder entfernten Katalog, wenn ihr LLM-Anbieterdienst das nächste Mal startet. *Neu laden* liest den Katalog und die Modelle dieses Knotens neu ein, etwa nachdem der LLM-Anbieterdienst mit geänderter Konfiguration neu gestartet wurde.

## Die Tabelle der Modelle

Die Tabelle hat eine Zeile je konfiguriertem Modell, gruppiert nach Anbieter. Die Filterleiste darüber grenzt die Zeilen ein. Die Spalten:

| Spalte | Bedeutung |
|--------|---------|
| *Modell* | Der Name des Modells. |
| *Herkunft* | Woher die Metadaten stammen: *Ausgelieferter Katalog*, *Aktualisierter Katalog* oder *Modellüberschreibung*. |
| *Kontextfenster*, *Max. Ausgabe* | Wie viele Tokens das Modell höchstens liest und wie viele es in einer Antwort höchstens schreibt. |
| *Eingabe $/M*, *Ausgabe $/M* | US-Dollar pro Million Eingabe- bzw. Ausgabe-Tokens. |
| *Cache-Lesen $/M*, *Cache-Schreiben $/M* | US-Dollar pro Million Tokens, die aus dem Prompt-Cache gelesen bzw. in ihn geschrieben werden. |
| *Reasoning*, *Tool-Aufrufe*, *Anhänge*, *Strukturierte Ausgabe* | Was das Modell unterstützt. |
| *Wissensstand*, *Veröffentlicht*, *Status* | Daten und Status des Modells laut Katalog. |

Eine Zeile mit leerer *Herkunft* ist ein Modell, das der Katalog nicht beschreibt. Es funktioniert trotzdem; die Anwendung kennt nur keine Grenzen und keine Preise dafür.

Eine *Modellüberschreibung* ist ein Eintrag in der Konfiguration des LLM-Anbieterdienstes; sie hat Vorrang vor dem Katalogeintrag desselben Modells, im mit dem Release ausgelieferten Katalog wie in einem aktualisierten. Überschreibungen bearbeiten Sie dort, siehe [Dienste](doc:admin/system/services), nicht in dieser Tabelle.
