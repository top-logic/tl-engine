---
description: Die Ansicht KI-Modelle im Bereich KI der Administration - die Sprachmodelle, die die konfigurierten Anbieter bereitstellen, mit Grenzen, Preisen und Fähigkeiten aus dem Modellkatalog.
order: 60
translated-from: 55809895b5919e449a5dd510fad2eeab7085a7be77c6de9463848c0a528ecdc8
---

# KI-Modelle

Die Ansicht *KI-Modelle* im Bereich *KI* der [Administration](doc:admin) listet die Sprachmodelle, die die konfigurierten LLM-Anbieter bereitstellen, zusammen mit dem, was die Anwendung über jedes davon weiß: wie viel Text es liest und schreibt, was es kostet und was es kann. Sie beantwortet die Frage, die jede Budgetrunde irgendwann stellt: „Und welches Modell ist das teure?“

## Der Zustand des Katalogs

Die Zeile über der Tabelle sagt, woher die Modell-Metadaten stammen:

- *Remote-Katalog: …* nennt den Zustand des Remote-Katalogs und seine Adresse, und seit wann die verwendeten Metadaten in Gebrauch sind. Die Zustände sind *Deaktiviert* (es wird kein Remote-Katalog geladen, der mitgelieferte Katalog wird verwendet), *Wird geladen* (er wird im Hintergrund geholt, so lange gilt der mitgelieferte Katalog), *Geladen* (er ist in Gebrauch, ergänzt um den mitgelieferten Katalog für Modelle, die er nicht aufführt) und *Fehlgeschlagen* (der mitgelieferte Katalog bleibt in Gebrauch).
- Ist das Laden fehlgeschlagen, sagt eine zweite, als Fehler markierte Zeile, warum.
- *Der LLM-Anbieterdienst läuft nicht.* heißt genau das – es gibt nichts aufzulisten.

*Neu laden* liest Zustand und Modelle neu ein, etwa wenn der Remote-Katalog nach dem Start der Anwendung eingetroffen ist.

## Die Tabelle der Modelle

Die Tabelle hat eine Zeile je konfiguriertem Modell, gruppiert nach Anbieter. Die Filterleiste darüber grenzt die Zeilen ein. Die Spalten:

| Spalte | Bedeutung |
|--------|---------|
| *Modell* | Der Name des Modells. |
| *Herkunft* | Woher die Metadaten stammen: *Mitgelieferter Katalog*, *Remote-Katalog* oder *Modellüberschreibung*. |
| *Kontextfenster*, *Max. Ausgabe* | Wie viele Tokens das Modell höchstens liest und wie viele es in einer Antwort höchstens schreibt. |
| *Eingabe $/M*, *Ausgabe $/M* | US-Dollar pro Million Eingabe- bzw. Ausgabe-Tokens. |
| *Cache-Lesen $/M*, *Cache-Schreiben $/M* | US-Dollar pro Million Tokens, die aus dem Prompt-Cache gelesen bzw. in ihn geschrieben werden. |
| *Reasoning*, *Tool-Aufrufe*, *Anhänge*, *Strukturierte Ausgabe* | Was das Modell unterstützt. |
| *Wissensstand*, *Veröffentlicht*, *Status* | Daten und Status des Modells laut Katalog. |

Eine Zeile mit leerer *Herkunft* ist ein Modell, das der Katalog nicht beschreibt. Es funktioniert trotzdem; die Anwendung kennt nur keine Grenzen und keine Preise dafür.

Eine *Modellüberschreibung* ist ein Eintrag in der Konfiguration des LLM-Anbieterdienstes; sie hat Vorrang vor dem Katalogeintrag desselben Modells. Überschreibungen bearbeiten Sie dort, siehe [Dienste](doc:admin/system/services), nicht in dieser Tabelle.
