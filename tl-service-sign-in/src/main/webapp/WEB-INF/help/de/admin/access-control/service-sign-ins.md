---
description: Die Ansicht Dienst-Anmeldungen im Bereich Zugriffskontrolle der Administration - welches Konto sich bei welchem externen Dienst angemeldet hat, wie und wann, und das Entfernen einer Anmeldung.
order: 85
---

# Dienst-Anmeldungen

Die Anwendung kann andere Dienste im Namen eines Benutzers verwenden, etwa ein Ticketsystem, dessen Tools ein Agent aufruft. Dort meldet sich jeder Benutzer einmal mit seinem eigenen Konto an. Die Ansicht *Dienst-Anmeldungen* im Bereich *Zugriffskontrolle* der [Administration](doc:admin) listet diese Anmeldungen für alle Konten.

| Spalte | Bedeutung |
|--------|---------|
| *Konto* | Das Konto der Anwendung, das sich angemeldet hat. |
| *Name* | Der Name des Dienstes, wie ihn die Benutzer sehen. |
| *Art* | Was für ein Dienst es ist und wie sich das Konto angemeldet hat: mit einem Token des Dienstes oder mit OAuth auf den Seiten des Dienstes. |
| *Dienst* | Der Name des Dienstes in der Konfiguration der Anwendung. |
| *Konto beim Dienst* | Das Konto dort, bei einem Dienst, bei dem sich ein Benutzer mit mehreren Konten anmelden kann, sonst *-*. |
| *Angemeldet* | Wann sich das Konto angemeldet hat. |

Das Token einer Anmeldung ist geheim. Keine Ansicht zeigt es, auch einem Administrator nicht.

## Eine Anmeldung entfernen

*Entfernen* löscht die ausgewählte Anmeldung nach einer Rückfrage. Die Anwendung verwendet den Dienst dann nicht mehr im Namen dieses Kontos. Braucht sie den Dienst das nächste Mal, wird der Benutzer gebeten, sich erneut anzumelden.

Das Entfernen wirkt nur in dieser Anwendung. Beim Dienst bleibt der Zugang gültig, bis er dort widerrufen wird.
