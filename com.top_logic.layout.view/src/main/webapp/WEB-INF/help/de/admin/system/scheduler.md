---
description: Der Reiter Steuerprogramm - die zeitgesteuerten Aufgaben der Anwendung, sie sofort ausführen, ein- und ausschalten, und die Ergebnisse ihrer Durchläufe.
order: 20
translated-from: 457614cc1e250944660e5f4b49620f69d3904cf5b11fbe40c61525e2707b4482
---

# Steuerprogramm

Das Steuerprogramm ist die Nachtschicht der Anwendung: Es führt Aufgaben wie Aufräumarbeiten, Importe oder Berichte nach Zeitplan aus, ob jemand zusieht oder nicht. Im Reiter *Steuerprogramm* sehen Sie zu.

## Die Liste der Aufgaben

Die Aufgaben erscheinen als Baum: Eine zusammengesetzte Aufgabe listet ihre Unteraufgaben unter sich. Die Spalten zeigen:

| Spalte | Bedeutung |
|--------|---------|
| *Aufgabe* | Der Name der Aufgabe. |
| *Zustand* | Ob die Aufgabe nach ihrem Zeitplan läuft: *Aktiv (konfiguriert)*, *Aktiv (Administrator)*, *Aktiv, Unteraufgabe inaktiv*, *Inaktiv (konfiguriert)* oder *Inaktiv (Administrator)*. „Administrator“ heißt, dass jemand sie hier umgeschaltet und damit die Konfiguration übersteuert hat. |
| *Zeitplan* | Die Art des Zeitplans, z. B. täglich, in festen Abständen oder zu Terminen aus den Daten der Anwendung. Eine Unteraufgabe hat keinen; sie läuft mit ihrer übergeordneten Aufgabe. |
| *Letzte Ausführung*, *Nächste Ausführung* | Wann der letzte abgeschlossene Durchlauf begann und wann der nächste geplant ist. |
| *Letztes Ergebnis* | Wie der letzte Durchlauf geendet hat. |
| *Ausführung* | Ob die Aufgabe gerade läuft. |
| *Clustersperre* | Im Cluster der Knoten, der die Sperre der Aufgabe hält, während er sie ausführt. |

Die Spalten *Technischer Name* und *Implementierung* sind anfangs ausgeblendet und lassen sich bei Bedarf einblenden. Die Filterleiste über der Liste durchsucht die Spalten.

## Befehle

Jeder Befehl erscheint nur, wo er auf die ausgewählte Aufgabe passt:

- *Jetzt ausführen* – startet eine Aufgabe der obersten Ebene sofort, ob sie aktiv ist oder nicht.
- *Stoppen* – fordert eine laufende Aufgabe auf anzuhalten. Die Aufgabe hält an der nächsten Stelle an, an der sie nach der Aufforderung sieht, was einen Moment dauern kann.
- *Aktivieren* / *Deaktivieren* – lässt die Aufgabe nach ihrem Zeitplan laufen oder hält sie davon ab. Das gilt für alle Clusterknoten und übersteht einen Neustart. Deaktivieren stoppt keinen laufenden Durchlauf, und eine deaktivierte Aufgabe lässt sich weiterhin mit *Jetzt ausführen* starten. Eine Aufgabe, die sich merkt, bis wann alles erledigt ist, überspringt die Termine, die verstreichen, während sie inaktiv ist, und weist beim Aktivieren darauf hin; um sie nachzuholen, setzen Sie den Stand auf den Zeitpunkt der Deaktivierung zurück.
- *Auf konfigurierten Zustand zurücksetzen* – vergisst Ihr Aktivieren oder Deaktivieren, sodass die Aufgabe so aktiv oder inaktiv ist, wie konfiguriert.
- *Stand zurücksetzen* – nur bei einer Aufgabe, die sich merkt, bis wann alles erledigt ist, etwa einer, die Erinnerungen verschickt. Die Aufgabe bearbeitet ab dem Zeitpunkt, den Sie eingeben, alles noch einmal, auch das bereits Erledigte: Erinnerungen werden ein zweites Mal verschickt. Während die Aufgabe läuft oder inaktiv ist, ist der Befehl gesperrt.
- *Clustersperre freigeben* – gibt die Sperre frei, die ein Clusterknoten hält, während er die Aufgabe ausführt, etwa eine, die ein abgestürzter Knoten hinterlassen hat. Läuft die Aufgabe dort in Wahrheit noch, startet ein anderer Knoten sie womöglich ein zweites Mal, was Daten beschädigen kann. Die Rückfrage nennt den Knoten, der die Sperre hält, und die Freigabe wird mit Ihrem Namen protokolliert – wählen Sie weise.
- *Konfiguration* – öffnet die Konfiguration des Steuerprogramms und seiner Aufgaben im Reiter [Dienste](doc:admin/system/services).
- *Aktualisieren* – liest die Aufgaben neu ein, etwa um einen inzwischen begonnenen oder beendeten Durchlauf zu sehen.

## Die Details einer Aufgabe

Ein Doppelklick auf eine Aufgabe (oder ihr Pfeil-Knopf) öffnet ihre Details. Die Werkzeugleiste bietet die Befehle der Liste für diese Aufgabe, außer *Konfiguration*, und *Zurück*, um zur Liste zurückzukehren.

- Der Reiter *Eigenschaften* zeigt den Zustand der Aufgabe, ihren technischen Namen und ihre Implementierung, bis wann alles erledigt ist (*Alles erledigt bis*, falls die Aufgabe es sich merkt), ob sie *Läuft auf jedem Clusterknoten*, ob sie *Persistent* ist und ob sie den Wartungsmodus braucht (*Benötigt Wartungsmodus*), darunter die Konfiguration der Aufgabe samt ihren Zeitplänen. Die Konfiguration ist hier schreibgeschützt; ändern Sie sie über den Befehl *Konfiguration* der Liste.
- Der Reiter *Durchläufe* listet die Ergebnisse ihrer Durchläufe, die neuesten zuerst, mit Beginn, Ende, Dauer, Ergebnis, Clusterknoten, Meldung und Warnungen; das Ergebnis eines fehlgeschlagenen Durchlaufs ist als Fehler markiert, das eines Durchlaufs mit Warnungen als Warnung. Ein Doppelklick auf einen Durchlauf öffnet alle seine Details: die vollständige Meldung, die Warnungen, den Stack-Trace eines Fehlers und die Protokolldatei des Durchlaufs zum Herunterladen, sofern er eine geschrieben hat und sie noch existiert.
