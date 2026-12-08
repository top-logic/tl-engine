---
description: Der Reiter Konfigurationsvariablen - woher jede Konfigurationsvariable ihren Wert bezieht, und einen eigenen Wert in der Anwendung speichern.
order: 40
translated-from: 0d1ea6a0f64dde2a43796198eb77b51bc0f3e4ddfa6f615be07a817a496c727e
---

# Konfigurationsvariablen

Konfigurationsvariablen sind die Einstellungen, die sich von Installation zu Installation unterscheiden: der Ablagepfad, die Adresse des Mailservers, ob eine Funktion eingeschaltet ist. Der Reiter *Konfigurationsvariablen* zeigt jede davon mit ihrem Wert und der Herkunft dieses Werts.

## Die Liste der Variablen

| Spalte | Bedeutung |
|--------|---------|
| *Variable* | Der Name der Variablen. |
| *Umgebungsnamen* | Die Namen, unter denen die Serverumgebung die Variable setzen kann: ein JNDI-Wert, eine Java-Systemeigenschaft oder eine Umgebungsvariable. |
| *Quelle* | Woher der aktuelle Wert stammt: *Definition*, *Umgebungsvariable*, *JNDI*, *Systemeigenschaft* oder *Gespeichert* (hier gesetzt), mit dem Umgebungsnamen, der ihn geliefert hat. |
| *Wert* | Der Wert, mit dem die Anwendung läuft. |
| *Standardwert* | Der Wert der Definition, der gilt, wenn nichts anderes die Variable setzt. |
| *Gespeicherter Wert* | Der Wert, der in diesem Reiter in der Anwendung gespeichert wurde. |
| *Neustart erforderlich* | Ob sich ein gespeicherter Wert seit dem Start geändert hat, sodass sich die Variable mit dem nächsten Neustart ändert. Solche Zeilen sind als Warnung markiert. |

Der Wert einer geschützten Variablen – typischerweise einer, die ein Passwort enthält – ist in jeder Spalte geschwärzt. Der Text über der Liste sagt, wo gespeicherte Werte abgelegt werden, oder dass diese Anwendung keine speichern kann. *Aktualisieren* liest die Variablen neu ein.

## Einen Wert speichern

*Wert setzen* öffnet einen Dialog für die ausgewählte Variable, vorbelegt mit ihrem gespeicherten oder ihrem aktuellen Wert. Geben Sie den *Wert* ein und drücken Sie *Speichern*. *Gespeicherten Wert entfernen* entfernt nach einer Rückfrage einen früher gespeicherten Wert, sodass die Variable auf ihre Umgebung oder ihre Definition zurückfällt.

Bedenken Sie:

- Ein gespeicherter Wert wirkt erst nach einem **Neustart der Anwendung** – die Spalte *Neustart erforderlich* erinnert Sie daran.
- Ein Wert aus der Umgebung schlägt einen gespeicherten. Deshalb ist *Wert setzen* für eine Variable gesperrt, die die Umgebung setzt; einen gespeicherten Wert, den sie verdeckt, können Sie trotzdem entfernen.
- Eine geschützte Variable wird ausschließlich außerhalb der Anwendung verwaltet.
- Der Wert wird in einer Datei **nur auf diesem Server** gespeichert. Im Cluster hat jeder Knoten seine eigenen Werte; um eine Variable für den ganzen Cluster zu ändern, setzen Sie sie in der Umgebung jedes Knotens.

Ein gesperrter Befehl sagt in seinem Tooltip, warum. Eine Variable hier zu ändern ist die höfliche Bitte; erst beim Neustart hört die Anwendung tatsächlich zu.
