---
description: Die Ansicht Sicherheit im Bereich KI der Administration - welche Tools die Agenten haben und welche Rollen sie erreichen, was die Agenten eines Kontos oder einer Rolle verwenden dürfen und welche Regel entschieden hat, und wo die Richtlinie bearbeitet wird.
order: 57
translated-from: 900d4223823d85fd0651cf618a820935d62d25c3ded1ee82bf06d85101a56ff3
---

# Sicherheit

Die Ansicht *Sicherheit* im Bereich *KI* der [Administration](doc:admin) beantwortet zwei Fragen zu den
[Agenten](doc:admin/ai-agents) der Anwendung: welche Tools es gibt und wer sie erreicht, und was die Agenten
eines bestimmten Kontos verwenden dürfen. Sie zeigt nur an; ändern lässt sich hier nichts.

## Zwei Ebenen

Ein Agent arbeitet für ein Konto und bekommt nie mehr, als diesem Konto zusteht. Darüber entscheiden zwei
getrennte Einstellungen:

- Die *Tool-Richtlinie* legt fest, welche Tools die Agenten eines Kontos aufrufen dürfen und welche Agenten,
  Modelle und MCP-Server das Konto verwenden darf. Das ist es, was die Ansicht zeigt.
- Die *Modellrechte* legen fest, welche Daten ein Tool dann sieht und ändert. Sie gelten für die Agenten genau
  so wie für das Konto selbst, siehe [Zugriffskontrolle](doc:admin/access-control).

Beide müssen zusammenpassen. Eine Rolle, die die Tools zum Lesen von Daten aufrufen darf, liest ohne Leserecht
trotzdem nichts, und ein Leserecht nützt einem Agenten nichts ohne Tool.

## Tool-Katalog

Der Tab führt alle Tools der Anwendung auf. Tools werden gruppenweise gewährt: Eine Rolle erhält eine *Gruppe*
und damit alle Tools dieser Gruppe.

| Spalte | Bedeutung |
|--------|-----------|
| *Gruppe* | Die Gruppe des Tools. Ein Tool ohne Gruppe ist für alle gesperrt. |
| *Besonderheit* | Was die Gruppe besonders macht: Sie kann jede andere Berechtigung ausdrücken, sie sendet Daten nach außen, oder jedes Konto hält sie. |
| *Herkunft der Gruppe* | Ob das Tool seine Gruppe mitbringt oder die Richtlinie sie zuordnet. |
| *Erreichbar für* | Die Rollen, die das Tool erreichen. Administratoren erreichen jedes Tool und sind nicht aufgeführt. |

Tools ohne Gruppe stehen zuerst und sind hervorgehoben. Sie lassen sich erst verwenden, wenn die Richtlinie sie
einer Gruppe zuordnet.

## Effektive Rechte

Wählen Sie ein Konto oder eine Rolle und den Modus:

- *interaktiv* ist ein Lauf mit einem Benutzer, der eine Rückfrage des Agenten beantworten kann.
- *Hintergrund* ist ein Lauf, den niemand beaufsichtigt. Ihn begrenzt zusätzlich die *Obergrenze für
  unbeaufsichtigte Läufe* in der Richtlinie.

Die Tabelle zeigt dann, was die Agenten verwenden dürfen: zuerst die Agenten, Modelle und MCP-Server, dann die
Gruppen mit ihren Tools. *Entscheidende Regel* nennt die Regel, die entschieden hat. Sagt eine andere Regel etwas
anderes, wird sie ebenfalls genannt, etwa die Zuweisung einer Rolle, die von der Obergrenze für
unbeaufsichtigte Läufe überstimmt wird.

Die Hinweise unter der Tabelle gehören zur Auswahl. Eine Warnung weist zum Beispiel darauf hin, dass eine Rolle
Tools für Daten aufrufen darf, aber kein Recht an Daten hat.

Für einen Administrator sagt die Tabelle nichts über die Richtlinie aus, denn Administratoren sind durch sie
nicht eingeschränkt. Wählen Sie ein Konto ohne Administratorrechte, um die Richtlinie zu überprüfen.

## Richtlinie ändern

Die Richtlinie ist Teil der Konfiguration des Dienstes, der sie anwendet. *Richtlinie bearbeiten* öffnet diesen
Dienst in der [Verwaltung der Dienste](doc:admin/system/services).

Eine geänderte Richtlinie wird mit dem Neustart des Dienstes wirksam. Bis dahin meldet die Ansicht, dass eine
gespeicherte Richtlinie noch nicht wirksam ist: Der Tool-Katalog zeigt bereits die gespeicherte Richtlinie, die
effektiven Rechte zeigen noch die wirksame.

Eine Richtlinie, mit der der Dienst nicht starten könnte, wird beim Speichern mit Angabe des Grundes abgelehnt.
