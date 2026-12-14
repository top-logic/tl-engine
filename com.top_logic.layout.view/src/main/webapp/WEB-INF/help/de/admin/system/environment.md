---
description: Der Reiter Konfiguration und Umgebung - die Konfigurationsvariablen mit ihren wirksamen Werten und deren Herkunft, die Umgebungsvariablen, JNDI-Werte, Systemeigenschaften und VM-Argumente des Servers, und einen Wert einer Variablen in der Anwendung speichern.
order: 40
translated-from: d4021d1959388d3224c5a61b13c098693c16b6a39fc56ed0fcd5fe6077fcc974
---

# Konfiguration und Umgebung

Der Reiter *Konfiguration und Umgebung* beantwortet die Frage „Womit genau wurde diese Installation eigentlich gestartet, und wohin schreibt sie?“ – meist gestellt direkt nach „Aber bei mir funktioniert es doch“. Er listet die Konfigurationsvariablen der Anwendung zusammen mit allem, was die Serverumgebung ihr mitgibt, in einer Tabelle.

Konfigurationsvariablen sind die Einstellungen, die sich von Installation zu Installation unterscheiden: der Ablagepfad, die Adresse des Mailservers, ob eine Funktion eingeschaltet ist. Jede davon kann von außerhalb der Anwendung gesetzt werden, über einen JNDI-Wert, eine Java-Systemeigenschaft oder eine Umgebungsvariable, oder durch einen Wert, der in diesem Reiter in der Anwendung gespeichert wird.

## Die Abschnitte

Die Spalte *Abschnitt* sagt, welche Art von Eintrag eine Zeile ist. Die Tabelle ist zu Beginn nach Abschnitten in dieser Reihenfolge sortiert und innerhalb eines Abschnitts nach dem Namen:

| Abschnitt | Was er listet |
|-----------|---------------|
| *Konfigurationsvariablen* | Die Konfigurationsvariablen der Anwendung, etwa `%STORAGE_PATH%`. |
| *Umgebungsvariablen* | Die Umgebungsvariablen des Serverprozesses. |
| *JNDI* | Die JNDI-Werte unter `tl/` des Anwendungskontexts. |
| *Systemeigenschaften* | Die Java-Systemeigenschaften des laufenden Servers. Der Eintrag `tl.resource.path` listet in einer Zeile alle Ordner, aus denen die Anwendung ihre Ressourcen liest. |
| *VM-Argumente* | Die Argumente, mit denen die Java-VM gestartet wurde. Eine auf der Kommandozeile gesetzte Eigenschaft erscheint als `-Dname`; ein Argument, das keine Eigenschaft setzt, etwa eine Speichergrenze, hat keinen eigenen Wert. |

## Die Spalten

| Spalte | Bedeutung |
|--------|-----------|
| *Abschnitt* | Der Abschnitt des Eintrags, siehe oben. |
| *Name* | Der Name der Variablen, der Eigenschaft oder des Arguments. |
| *Wert* | Der Wert. Bei einer Konfigurationsvariablen ist das der Wert, mit dem die Anwendung läuft, mit allen Verweisen auf andere Variablen ersetzt: Eine als `%STORAGE_PATH%/var` definierte Variable zeigt den vollständigen Pfad. |
| *Herkunft* | Nur bei einer Konfigurationsvariablen: woher ihr Wert stammt. *JNDI*, *Systemeigenschaft* oder *Umgebungsvariable* mit dem Namen, der ihn gesetzt hat, *Gespeichert* für einen in diesem Reiter gespeicherten Wert, oder *Definition* mit der Konfigurationsdatei, deren Definition wirksam ist, z. B. *Definition in top-logic.xml*. |
| *Umgebungsnamen* | Nur bei einer Konfigurationsvariablen: die Namen, unter denen die Serverumgebung sie setzen kann, als JNDI-Wert, Systemeigenschaft oder Umgebungsvariable. |
| *Definition* | Nur bei einer Konfigurationsvariablen: ihre Definition im Wortlaut der Konfigurationsdatei. |
| *Standardwert* | Nur bei einer Konfigurationsvariablen: der Wert der Definition, der gilt, wenn nichts anderes die Variable setzt. |
| *Gespeicherter Wert* | Nur bei einer Konfigurationsvariablen: der Wert, der in diesem Reiter in der Anwendung gespeichert wurde. |
| *Neustart erforderlich* | Nur bei einer Konfigurationsvariablen: ob sich ein gespeicherter Wert seit dem Start geändert hat, sodass sich die Variable mit dem nächsten Neustart ändert. Solche Zeilen sind als Warnung markiert. |

Der Filter über der Tabelle sucht in allen Abschnitten zugleich. Die Suche nach einem Namensteil, etwa `storage`, zeigt die Konfigurationsvariable `%STORAGE_PATH%` mit ihrem wirksamen Wert und, falls die Umgebung sie setzt, die Umgebungsvariable oder den JNDI-Wert `tl_storage_path` direkt daneben.

## Verdeckte Werte

Nicht jeder Wert der Umgebung ist für Ihren Bildschirm gedacht:

- Werte, deren Namen die Konfiguration der Anwendung als geschützt markiert, etwa Passwörter, sind in allen Abschnitten geschwärzt.
- Umgebungsvariablen und JNDI-Werte werden alle mit ihrem Namen aufgeführt, ein Wert wird aber nur angezeigt, wenn eine Konfigurationsvariable ihn liest – sein Name also einer der *Umgebungsnamen* einer Variablen ist – und sein Name nicht geschützt ist. Alle anderen Werte sind geschwärzt; so bleiben Geheimnisse anderer Programme, die sich die Umgebung teilen, wo sie sind.

So zeigt die Tabelle, welcher Eintrag der Umgebung welche Variable setzt, ohne sonst etwas auszuplaudern. Diesen Reiter auf einem geteilten Bildschirm zu zeigen ist daher weniger peinlich, als es sein könnte.

## Einen Wert speichern

*Wert setzen* öffnet einen Dialog für die ausgewählte Konfigurationsvariable, vorbelegt mit ihrem gespeicherten oder ihrem aktuellen Wert. Geben Sie den *Wert* ein und drücken Sie *Speichern*. *Gespeicherten Wert entfernen* entfernt nach einer Rückfrage einen früher gespeicherten Wert, sodass die Variable auf ihre Umgebung oder ihre Definition zurückfällt. Beide Befehle wirken nur auf eine Zeile des Abschnitts *Konfigurationsvariablen*. *Aktualisieren* liest die Tabelle neu ein.

Bedenken Sie:

- Ein gespeicherter Wert wirkt erst nach einem **Neustart der Anwendung** – die Spalte *Neustart erforderlich* erinnert Sie daran.
- Ein Wert aus der Umgebung schlägt einen gespeicherten. Deshalb ist *Wert setzen* für eine Variable gesperrt, die die Umgebung setzt; einen gespeicherten Wert, den sie verdeckt, können Sie trotzdem entfernen.
- Eine geschützte Variable wird ausschließlich außerhalb der Anwendung verwaltet.
- Der Wert wird in einer Datei **nur auf diesem Server** gespeichert; der Text über der Tabelle nennt die Datei oder sagt, dass diese Anwendung keine Werte speichern kann. Im Cluster hat jeder Knoten seine eigenen Werte; um eine Variable für den ganzen Cluster zu ändern, setzen Sie sie in der Umgebung jedes Knotens.

Ein gesperrter Befehl sagt in seinem Tooltip, warum. Eine Variable hier zu ändern ist die höfliche Bitte; erst beim Neustart hört die Anwendung tatsächlich zu.
