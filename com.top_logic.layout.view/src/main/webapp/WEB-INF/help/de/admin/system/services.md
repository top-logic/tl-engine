---
description: Der Reiter Dienste - die Dienste der Anwendung starten, stoppen und neu starten und ihre Konfiguration ändern.
order: 10
translated-from: a4684f07a05755e80c12986589a3dfcbb9d1a3188d769d18af031e0f80e46a6b
---

# Dienste

Eine Anwendung ist ein Team von Diensten: Einer verschickt E-Mails, einer betreibt das Steuerprogramm, einer pflegt den Volltextindex und so weiter. Der Reiter *Dienste* listet sie alle, zeigt, ob jeder läuft, und lässt Sie seine Konfiguration ändern, während die Anwendung weiterläuft.

## Die Liste der Dienste

Die Liste ist nach Kategorien gruppiert; der Tooltip einer Gruppe erklärt die Kategorie. Zu jedem Dienst sehen Sie seinen *Status* (*Läuft*, *Gestoppt* oder *Läuft – Neustart erforderlich*, wenn sich seine Konfiguration seit dem Start geändert hat), das *Modul*, mit dem er kommt, und seine technische *Implementierung*. Die Filterleiste über der Liste durchsucht alle Spalten.

Die Werkzeugleiste wirkt auf den ausgewählten Dienst:

- *Starten* – startet einen gestoppten Dienst.
- *Stoppen* – stoppt einen laufenden Dienst.
- *Neustart* – stoppt den Dienst und startet ihn wieder.
- *Aktualisieren* – liest die Liste neu ein, etwa nachdem ein Kollege in einer anderen Sitzung etwas geändert hat.

Dienste hängen voneinander ab. Hängen andere vom ausgewählten ab, listen *Stoppen* und *Neustart* diese zuerst auf und fragen nach: Sie werden mit ihm zusammen gestoppt und gestartet. Schlägt ein Neustart fehl, können der Dienst und die von ihm abhängigen gestoppt bleiben. Ist die Ursache behoben, bringt *Starten* – oder *Neustart*, wenn der Dienst selbst läuft – auch die abhängigen Dienste zurück, die der fehlgeschlagene Neustart gestoppt zurückgelassen hat. Einen Dienst zu stoppen, den die Anwendung gerade braucht, ist ein zuverlässiger Weg herauszufinden, welche Funktionen von ihm abhängen – aber nicht der empfohlene.

Starten, Stoppen und Neustarten wirken nur auf den Server, an dem Sie angemeldet sind.

## Die Konfiguration eines Dienstes

Ein Doppelklick auf einen Dienst (oder sein Pfeil-Knopf) öffnet seine Konfiguration; *Zurück* führt zur Liste zurück. Das Formular ist schreibgeschützt, bis Sie *Bearbeiten* drücken; *Speichern* legt Ihre Änderungen in der Anwendung ab. Eine gespeicherte Konfiguration ändert den laufenden Dienst nicht – ein Hinweis sagt das, und *Neustart* übernimmt sie. Bei einem gestoppten Dienst tritt *Starten* an die Stelle von *Neustart*: Ist ein Neustart wegen einer falschen Konfiguration fehlgeschlagen, korrigieren und speichern Sie sie und starten den Dienst gleich hier. *Änderungen verwerfen* in dem Hinweis verwirft alles, was seit dem letzten erfolgreichen Start des Dienstes gespeichert wurde; ein laufender Dienst muss dafür nicht neu gestartet werden.

Eine Konfiguration, die den Start des Dienstes verhindern würde, wird nicht gespeichert. Eine Meldung nennt die Gründe, und das Formular bleibt geöffnet, damit Sie es korrigieren können.

*In-App-Konfiguration entfernen* erscheint, sobald hier eine Konfiguration gespeichert wurde. Es entfernt sie, sodass ab dem nächsten Start oder Neustart des Dienstes wieder die mit der Anwendung ausgelieferte Konfiguration gilt. Ein Dienst ohne Einstellungen sagt das, statt ein leeres Formular zu zeigen.

Manche Dienste bieten zusätzliche Befehle für das, was sie pflegen:

- *Neu aufbauen* (Suchindex) baut den Suchindex aus allen indizierten Objekten neu auf. Der bisherige Index beantwortet Suchen, bis der neue bereitsteht; die Seite zeigt, wie viele Objekte der neue Index schon enthält.
- *Sicherheitsspeicher neu aufbauen* berechnet die Rollen aller Benutzer an allen Objekten neu, was einige Minuten dauern kann.
- *Neu laden* liest die Konfiguration neu ein, die der Dienst ohne Neustart übernehmen kann, etwa die Übersetzungen der Oberfläche.

Die lang laufenden Befehle zeigen ihren Fortschritt unter der Werkzeugleiste; solange einer läuft, sind die anderen gesperrt.
