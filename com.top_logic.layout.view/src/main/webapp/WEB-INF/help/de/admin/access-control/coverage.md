---
description: Die Seite Abdeckung - prüfen, ob jeder Typ eine vollständige Zugriffsdefinition hat, die Befunde mit ihren Lösungen lesen und Zugriffsrechte, Kennzeichnungen, Rollenregeln und Rollenelternregeln bearbeiten.
order: 60
translated-from: d5922710f38427160ae3bd32b0e1954c83eb54f5b3f0c1b74399e533baf2b682
---

# Abdeckung

Die Seite *Abdeckung* prüft, ob die Zugriffsdefinition der Anwendung vollständig ist: Gibt es für jeden Typ einen Weg, auf dem Benutzer Rollen an seinen Objekten bekommen, und darf mindestens eine Rolle sie lesen? Wo etwas fehlt oder ins Leere läuft, sagt sie es und schlägt eine Lösung vor.

## Die Abdeckungstabelle

Die Module der Anwendung mit ihren Typen:

| Spalte | Bedeutung |
|--------|---------|
| *Typ* | Das Modul oder der Typ. |
| *Status* | *Abgedeckt* (vollständig), *Delegiert* (der Typ hat ein Zugriffselternobjekt, das für ihn entscheidet), *Ausgenommen* (intern oder von der Zugriffskontrolle ausgenommen) oder *Unvollständig* (es gibt Befunde). |
| *Leseberechtigte Rollen* | Die Rollen, die Objekte des Typs lesen dürfen. |
| *Rollenregeln*, *Rollenelternobjekte* | Die Regeln, die Benutzern Rollen an den Objekten geben, und die Regeln, die das Objekt benennen, von dem diese ihre Rollen erben. |
| *Zugriffselternobjekt* | Das Objekt, an das der Typ seine Entscheidungen abgibt, falls vorhanden. |
| *Befunde* | Die gefundenen Probleme. Die Spalte ist anfangs ausgeblendet; blenden Sie sie über die Spaltenauswahl der Tabelle ein. |

Befunde, die zu keinem Typ gehören – Prüfungen in der Anwendung, die keinen Typ nennen –, sind in einer eigenen Gruppe nach den Modulen gesammelt.

*Aktualisieren* analysiert die geltende Zugriffsdefinition neu. *Konfiguration anwenden* liest die gespeicherte Definition ein, startet die Zugriffsdienste neu und analysiert erneut (nach einer Rückfrage; das dauert einen Moment).

## Befunde

Wählen Sie einen Typ aus, um rechts seine Befunde zu sehen, jeweils mit den Wegen, sie zu beheben – „Keine Rollenquelle“, „Kein Leserecht“, „Wirkungsloses Recht“ und Konsorten. Die meisten Lösungen nennen den Befehl, der sie umsetzt:

- *Zugriffsrechte…* – bearbeitet die Rechte, die Kennzeichnungen und das Zugriffselternobjekt, die die Anwendung für den ausgewählten Typ festlegt. *Zugriffsrechte des Moduls…* tut dasselbe für alle Typen eines ausgewählten Moduls.
- *Als intern kennzeichnen* / *Kennzeichnung als intern aufheben* – ein interner Typ wird allein vom Anwendungscode verwendet: Er wird nicht geprüft, und kein Benutzer erhält Zugriff auf seine Objekte.
- *Ohne Zugriffskontrolle* / *Mit Zugriffskontrolle* – von der Zugriffskontrolle ausgenommen, darf jeder Benutzer auf die Objekte des Typs zugreifen. Gedacht als Notbehelf, bis die Zugriffsrechte konfiguriert sind, nicht als Lebensstil.

Die Kennzeichnungsbefehle stehen im Überlaufmenü und fragen vorher nach. Eine Kennzeichnung zu setzen entfernt die andere. Eine Kennzeichnung, die der Typ von seinem Modul oder einem allgemeineren Typ erbt, lässt sich nur dort ändern.

## Geltende Regeln

Unter den Befunden stehen die Regeln, die Benutzern Rollen an Objekten des ausgewählten Typs geben, mit Art, Id und Beschreibung:

- *Rollenelternobjekt…* legt eine Regel an, die das Objekt benennt, dessen Rollen die Objekte erben.
- *Rollenregel…* legt eine Regel an, die Benutzern eine Rolle an den Objekten gibt – etwa den Benutzern und Gruppen, auf die eine Referenz des Objekts zeigt, oder den Benutzern, die am Objekt am Ende eines Pfads eine bestimmte Rolle haben.
- *Regel bearbeiten…* öffnet die ausgewählte Regel; *Regel löschen* entfernt sie nach einer Rückfrage.

Die Spalte *Gespeichert* markiert hier angelegte oder bearbeitete Regeln; die übrigen stammen unverändert aus der Konfiguration, mit der die Anwendung ausgeliefert wird.

## Nichts ändert sich, bevor Sie es anwenden

Jeder Befehl dieser Seite speichert seine Änderung in der Anwendungskonfiguration, nicht in der laufenden Anwendung. Ein Hinweis rechts erinnert an gespeicherte, aber noch nicht angewendete Änderungen, und die Spalte *Ausstehende Änderung* zeigt eine Regel als neu, geändert oder gelöscht – während Tabelle und Befunde weiter die geltende Definition zeigen. Drücken Sie *Konfiguration anwenden*, damit die Änderungen zählen.
