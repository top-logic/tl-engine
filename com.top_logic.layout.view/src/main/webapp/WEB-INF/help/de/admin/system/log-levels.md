---
description: Der Reiter Protokollebenen - Teile der Anwendung während des Betriebs ausführlicher oder knapper protokollieren lassen.
order: 90
translated-from: 8cb640b144c3748b6c2dbfce196d7e102a8fe035e2be3e2d12cccc023607faa9
---

# Protokollebenen

Die Anwendung schreibt in ihr Protokoll, was sie tut, und jeder ihrer Teile tut das über einen benannten *Logger*. Die Ebene eines Loggers entscheidet, wie gesprächig dieser Teil ist: von nur Fehlern bis zu jedem Detail. Wenn Sie einem Problem nachjagen, können Sie im Reiter *Protokollebenen* genau für den verdächtigen Teil die Lautstärke aufdrehen – und sie wieder herunterdrehen, bevor die Protokolldatei die Platte füllt.

## Die Liste der Logger

Die Liste zeigt die Logger, die eine eigene Ebene haben, mit *Protokollierer* (dem Namen des Loggers) und *Stufe*. `<root>` ist der Wurzel-Logger; jeder Logger ohne eigene Ebene erbt die Ebene seines übergeordneten Loggers, bis hinauf zur Wurzel. Wählen Sie in der Liste eine andere Ebene, und sie gilt **sofort**.

- *Logger hinzufügen* – öffnet einen Dialog, um einem weiteren Logger eine eigene Ebene zu geben. Geben Sie den *Logger-Name* ein – die Kategorie, die bei den Einträgen des Protokolls steht, oder ihren vorderen Teil, um eine ganze Familie von Loggern zu erfassen – und drücken Sie *Hinzufügen*. Der Logger beginnt mit der Ebene INFO; stellen Sie danach in der Liste die gewünschte Ebene ein.
- *Entfernen* – entfernt nach einer Rückfrage die Ebene des ausgewählten Loggers, sodass er wieder von seinem übergeordneten Logger erbt. Für den Wurzel-Logger, der immer eine Ebene hat, wird es nicht angeboten.
- *Aktualisieren* – liest die Logger neu ein.

## Gut zu wissen

Eine hier gesetzte Ebene gilt nur auf dem Server, an dem Sie angemeldet sind, und übersteht keinen Neustart: Danach gelten wieder die konfigurierten Ebenen. Das macht den Reiter zu einem sicheren Ort für Experimente – und zu einem schlechten für dauerhafte Änderungen.

Was die Logger geschrieben haben, lesen Sie im Reiter [Protokolle](doc:admin/monitoring/logs) des Bereichs *Überwachung*.
