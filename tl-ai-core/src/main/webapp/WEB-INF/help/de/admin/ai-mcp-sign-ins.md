---
description: Die Ansicht MCP-Anmeldungen im Bereich KI der Administration - welches Konto sich für die Agenten bei welchem externen Dienst angemeldet hat, wie und wann, und das Entfernen einer Anmeldung.
order: 65
translated-from: 4a7fc53ee00f0c14a445bb2620d04a390ce58963aa65e067f51cb69d6d9150d2
---

# MCP-Anmeldungen

Ein Agent kann die Tools anderer Dienste verwenden, etwa die eines Ticketsystems. Manche dieser Dienste wollen wissen, für wen der Agent arbeitet: Dort meldet sich jeder Benutzer einmal an, und die Agenten verwenden den Dienst danach im Namen dieses Benutzers. Die Ansicht *MCP-Anmeldungen* im Bereich *KI* der [Administration](doc:admin) listet diese Anmeldungen für alle Konten.

| Spalte | Bedeutung |
|--------|---------|
| *Konto* | Das Konto, das sich angemeldet hat. |
| *Dienst* | Der Name des Dienstes, wie ihn die Benutzer sehen. |
| *MCP-Server* | Der Name des Dienstes in der Konfiguration der Anwendung. |
| *Verfahren* | Wie sich das Konto angemeldet hat: mit einem Token des Dienstes oder mit OAuth auf den Seiten des Dienstes. |
| *Angemeldet* | Wann sich das Konto angemeldet hat. |

Das Token einer Anmeldung ist geheim. Keine Ansicht zeigt es, auch einem Administrator nicht.

## Eine Anmeldung entfernen

*Entfernen* löscht die ausgewählte Anmeldung nach einer Rückfrage. Die Agenten dieses Kontos verwenden den Dienst dann nicht mehr in dessen Namen. Braucht einer von ihnen den Dienst das nächste Mal, wird der Benutzer gebeten, sich erneut anzumelden.

Das Entfernen wirkt nur in dieser Anwendung. Beim Dienst bleibt der Zugang gültig, bis er dort widerrufen wird.
