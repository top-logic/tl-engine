---
description: Der Reiter Währungen - die Währungen der Anwendung und ihre Umrechnungsfaktoren, eine Währung anlegen, ändern und löschen.
order: 45
translated-from: bac8c375238d8004818bda24352ac49f98d997b6d6a8e214a308bab0ef1c2b9c
---

# Währungen

Der Reiter *Währungen* listet die Währungen, in denen Beträge angegeben werden können, und was jede von ihnen wert ist. Mit den Umrechnungsfaktoren rechnet die Anwendung einen Betrag von einer Währung in eine andere um – ein falscher Faktor macht also jeden umgerechneten Betrag falsch.

## Der Umrechnungsfaktor

Alle Faktoren beziehen sich auf eine Währung, die *Systemwährung* der Anwendung. Das ist der Euro, sofern die Konfiguration des Dienstes *Währungssystem* im Reiter [Dienste](doc:admin/system/services) keine andere nennt. Der *Umrechnungsfaktor* einer Währung sagt, wie viele Einheiten der Systemwährung eine Einheit dieser Währung wert ist:

| Währung | Umrechnungsfaktor | Bedeutung |
|----------|--------|---------|
| EUR | 1 | Die Systemwährung selbst. |
| USD | 0,92 | Ein Dollar ist 0,92 Euro wert, 100 Dollar sind also 92 Euro. |

Viele Quellen geben den Kurs andersherum an, als Anzahl der Dollar für einen Euro. Geben Sie dann den Kehrwert ein: Bei 1,087 Dollar für einen Euro ist der Faktor 1 / 1,087 = 0,92. Geben Sie einen Faktor mit dem Dezimaltrennzeichen Ihres Zahlenformats ein, als 0,92 oder als 0.92; das jeweils andere Trennzeichen wird abgelehnt.

Lassen Sie den Faktor der Systemwährung auf 1, denn an ihr werden alle anderen Faktoren gemessen. Die Anwendung legt ihre Währungen mit dem Faktor 1 an; tragen Sie daher für jede Währung, die Sie verwenden, den tatsächlichen Wert ein.

## Eine Währung ändern

Wählen Sie eine Währung in der Liste aus, um sie im Formular daneben zu sehen. *Bearbeiten* setzt den Cursor in den Umrechnungsfaktor.

| Feld | Bedeutung |
|-------|---------|
| *Name* | Der dreistellige Code der Währung, z. B. USD. An diesem Code erkennt die Anwendung eine Währung, daher gibt es jeden Code nur einmal. |
| *Umrechnungsfaktor* | Der Wert der Währung, siehe [oben](#der-umrechnungsfaktor). Er muss größer als null sein und wird mit allen Nachkommastellen angezeigt und eingegeben. |
| *Grundwährung* | Die Währung, auf die sich der Faktor bezieht: die Systemwährung. |
| *Format* | Das Zahlenformat, in dem Beträge in dieser Währung angezeigt und eingegeben werden, z. B. `#,##0.00`: Das Komma gruppiert die Tausender, der Punkt steht für das Dezimaltrennzeichen. Geschrieben werden Beträge mit den Trennzeichen des Zahlenformats des jeweiligen Benutzers. |
| *Sortierungsreihenfolge* | Eine Zahl, nach der eine Anwendung Währungen sortieren kann. Diese Liste und Auswahllisten sind nach dem Namen sortiert. |

Ein neuer Faktor gilt, sobald er gespeichert ist.

## Eine Währung anlegen und löschen

*Neue Währung* öffnet einen Dialog mit denselben Feldern. *Löschen* entfernt die ausgewählte Währung nach einer Rückfrage. Eine Währung, die andere als ihre *Grundwährung* nennen, lässt sich nicht löschen; die Meldung nennt diese Währungen.

Die Systemwährung lässt sich weder löschen noch umbenennen, weil der Dienst *Währungssystem* sie an ihrem Namen erkennt. Ihre übrigen Werte können Sie ändern.

Welche dieser Befehle Ihnen angeboten werden, hängt von Ihren Rechten an den Währungen ab. Ohne das Recht, sie zu ändern, sehen Sie die Währungen, aber kein *Bearbeiten*.
