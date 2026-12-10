---
description: Der Bereich Modell der Administration - der Modell-Editor mit Modulbaum, Klassendiagramm, Instanztabelle und den Dialogen zum Anlegen von Modulen, Typen, Attributen, Klassifikatoren und Generalisierungen.
order: 40
translated-from: 5345da417c926efa7fe7d9143edb5625bea57c54883181095b9c329acabc3e6b
---

# Modell

Der Bereich *Modell* der [Administration](doc:admin) ist der Modell-Editor: Hier legen Sie die Typen fest, mit denen die Anwendung arbeitet – Module, Klassen, Aufzählungen und ihre Attribute – und sehen sich ihre Instanzen an. Änderungen wirken sofort, für alle Benutzer. Das Modell ist das Fundament, auf dem alles andere steht – gehen Sie also so behutsam vor wie jemand, der das Erdgeschoss umbaut, während das Haus bewohnt ist.

Der Editor hat drei Teile: links den Baum *Modell*, rechts die Reiter *Diagramm* und *Instanzen* und darunter die Details des ausgewählten Elements. Baum und Diagramm teilen sich eine Auswahl: Ein im Baum gewählter Typ wird im Diagramm hervorgehoben und umgekehrt. Auf einem schmalen Bildschirm ersetzt die rechte Seite den Baum, solange etwas ausgewählt ist, mit einer Brotkrume zurück.

## Der Modellbaum

Der Baum listet die Module und unter jedem Modul seine Klassen und Aufzählungen, nach Namen sortiert. Seine Werkzeugleiste bietet:

- *Neues Modul* – öffnet den Dialog *Neues Modul*.
- *Modul löschen* – löscht das ausgewählte Modul mit allem, was darin ist, nach einer Rückfrage.

## Das Diagramm

Das Diagramm zeigt das Modul des ausgewählten Elements als Klassendiagramm:

- Eine Klasse ist ein weißer Kasten mit ihrem Namen (mit «abstract» markiert, wenn sie abstrakt ist) und ihren Attributen als `name : Type`. Ein abgeleitetes Attribut ist grau und beginnt mit `/`. Eine Generalisierung in einem anderen Modul wird als `extends module:Type` notiert.
- Eine Aufzählung ist ein blassgelber Kasten mit der Markierung «enumeration», der ihre Klassifikatoren auflistet.
- Eine Generalisierung ist eine Linie mit geschlossener Pfeilspitze. Eine Referenz zwischen zwei Typen des Moduls ist ein Pfeil mit ihrem Namen und ihrer Kardinalität (`0..1`, `1`, `*`, `1..*`); eine gefüllte Raute markiert eine Komposition, eine offene Raute eine Aggregation. Eine Referenz auf einen Typ eines anderen Moduls erscheint stattdessen als Attributzeile.

Klicken Sie auf einen Kasten, ein Attribut, einen Klassifikator oder eine Linie, um ihn auszuwählen; ein Klick auf die freie Fläche wählt das Modul. Die Werkzeugleiste über dem Diagramm bietet:

- *Neuer Typ* – öffnet den Dialog *Neuer Typ* für das angezeigte Modul.
- *Neues Attribut* – erscheint, solange eine Klasse oder eines ihrer Attribute ausgewählt ist; öffnet den Dialog *Neues Attribut* für diese Klasse.
- *Neuer Klassifikator* – erscheint, solange eine Aufzählung oder einer ihrer Klassifikatoren ausgewählt ist; öffnet den Dialog *Neuer Klassifikator*.
- *Löschen* (auch die Entf-Taste) – löscht das ausgewählte Element nach einer Rückfrage und wählt aus, wozu es gehörte. Ein gelöschter Typ nimmt seine Attribute mit; eine gelöschte Generalisierungslinie entfernt nur die Verbindung. Ein Modul wird nur im Baum gelöscht.

Ein Rechtsklick öffnet dieselben Befehle als Kontextmenü für das Element unter dem Mauszeiger; auf der freien Fläche bietet er *Neue Klasse* und *Neue Aufzählung* an.

### Typen anderer Module

Um zu sehen, wie das Modul mit einem anderen zusammenhängt, ziehen Sie einen Typ des anderen Moduls aus dem Baum ins Diagramm. Er wird mit gestricheltem grauem Rahmen und dem Namen seines Moduls gezeichnet und über seine Generalisierungen und Referenzen mit den Typen des Moduls verbunden. *Ausblenden* in seinem Kontextmenü entfernt ihn wieder, und das Anzeigen eines anderen Moduls lässt ihn verschwinden. Ein solcher Typ lässt sich hier nicht löschen – wählen Sie ihn im Baum aus, um ihn in seinem eigenen Modul zu bearbeiten.

## Die Instanzen

Der Reiter *Instanzen* listet alle Objekte der ausgewählten Klasse, die ihrer Unterklassen eingeschlossen – eine abstrakte Klasse zeigt also die Objekte ihrer konkreten Unterklassen. Ohne ausgewählte Klasse bittet er Sie, eine auszuwählen.

- *Bearbeiten* schaltet die Tabelle in den Bearbeitungsmodus: Die ausgewählten Zeilen lassen sich bearbeiten, neue Zeilen hinzufügen – bei einer abstrakten Klasse wählen Sie die konkrete Unterklasse aus einem Menü – und Zeilen entfernen. *Speichern* übernimmt die Änderungen; entfernte Zeilen werden gelöscht.
- *Nach Excel exportieren* lädt die Tabelle als Excel-Datei herunter.
- *Instanzen exportieren* lädt die ausgewählten Instanzen als XML-Datei herunter.
- *Instanzen importieren* öffnet einen Dialog, der eine mit *Instanzen exportieren* geschriebene XML-*Datei* entgegennimmt; *Importieren* legt ihre Objekte samt den darin enthaltenen Objekten an. Geht dabei etwas schief, wird nichts importiert.

## Die Details

Der Bereich unter dem Diagramm zeigt die Eigenschaften des ausgewählten Elements. *Bearbeiten* macht sie bearbeitbar, *Speichern* übernimmt sie.

| Ausgewählt | Felder |
|----------|--------|
| Modul | Name, Annotationen |
| Klasse | Name, abstrakt, final, Annotationen und die Tabelle *Generalisierungen* |
| Attribut | Name, verpflichtend, mehrfach, Annotationen |
| Referenz | Name und Annotationen; *Art und Gegenrichtung*, schreibgeschützt; *Kardinalität* (verpflichtend, mehrfach) |
| Generalisierungslinie | Die Spezialisierung und die Generalisierung, schreibgeschützt |
| Alles andere (Aufzählung, Klassifikator, …) | Name, Annotationen |

Art und Gegenrichtung einer Referenz werden beim Anlegen festgelegt: Eine bestehende Referenz in eine Komposition zu verwandeln hieße, ihre Daten zu migrieren – legen Sie stattdessen eine neue Referenz an.

Der Bereich *Beschriftung und Beschreibung* zeigt die Texte des Elements in jeder Sprache der Anwendung und speichert Änderungen daran.

In der Tabelle *Generalisierungen* einer Klasse öffnet *Generalisierung hinzufügen* einen Dialog, in dem Sie die *Generalisierung* wählen; *Hinzufügen* fügt sie hinzu. *Generalisierung entfernen* entfernt die in der Tabelle ausgewählte. Eine finale Klasse lässt sich nicht als Generalisierung hinzufügen, ebenso wenig eine, die die Klasse zu ihrer eigenen Generalisierung machen würde.

## Die Dialoge zum Anlegen von Elementen

Jeder Dialog legt sein Element mit *Anlegen* an und wählt es aus; *Abbrechen* schließt ihn ohne Änderung. Die *Beschriftung* wird mit einer aus dem Namen abgeleiteten Beschriftung gefüllt, bis Sie eine eigene eintippen.

- *Neues Modul* – der *Modulname* und seine *Beschriftung*.
- *Neuer Typ* – *Name*, *Beschriftung* und *Art*: *Klasse* (die Vorgabe) oder *Aufzählung*.
- *Neuer Klassifikator* – *Name* und *Beschriftung* des Klassifikators, der der Aufzählung hinzugefügt wird.
- *Neues Attribut* – *Name*, *Beschriftung*, der Werte-*Typ* und ob es *Pflicht* und *Mehrwertig* ist. Ein primitiver Typ ergibt ein einfaches Attribut, eine Klasse oder Aufzählung eine Referenz. Bei einer Referenz auf eine Klasse erscheinen zwei weitere Felder: *Referenzart* (*Normal*, *Komposition* oder *Aggregation*) und *Gegenrichtung* – der Name einer in der Zielklasse angelegten Referenz, die zurückzeigt.

Der Editor weist zurück, was das Modell nicht fassen kann: einen Namen, den der Typ schon verwendet, mehrere Werte für einen primitiven Typ, der das nicht unterstützt, eine Referenz, die etwas anderem als einer Klasse gehört, und eine Komposition oder Aggregation auf etwas anderes als eine Klasse.
