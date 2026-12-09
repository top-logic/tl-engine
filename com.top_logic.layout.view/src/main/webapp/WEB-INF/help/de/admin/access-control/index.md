---
description: Der Bereich Zugriffskontrolle - Konten, Gruppen und Rollen, und wie Rollen und Rechte gemeinsam bestimmen, wer was darf.
order: 10
translated-from: 25086c1b2e439751eabde5eb63c706ab3f86576db73e10c7d460ce6425bcfe96
---

# Zugriffskontrolle

Der Bereich *Zugriffskontrolle* beantwortet zwei Fragen, die jede Anwendung früher oder später klären muss: Wer darf sich anmelden, und was darf er tun, wenn er einmal drin ist?

## Die Bausteine

| Konzept | Was es ist |
|---------|------------|
| [Konto](doc:admin/access-control/accounts) | Ein Login: Benutzername, Passwort, Sprache, zweiter Faktor. |
| [Gruppe](doc:admin/access-control/groups) | Eine Menge von Konten. Rollen werden an Gruppen vergeben, und jedes Mitglied erhält sie. |
| [Rolle](doc:admin/access-control/roles) | Eine benannte Zuständigkeit wie „Prüfer“ oder „Projektleiter“. Ein Benutzer hat eine Rolle *an einem Objekt*. |
| [Recht](doc:admin/access-control/grants) | Die Erlaubnis einer Rolle, eine Operation (Lesen, Schreiben, Anlegen, Löschen, …) an den Objekten eines Typs auszuführen. |

## Wie Rollen und Rechte zusammenwirken

Ein Benutzer darf eine Operation an einem Objekt ausführen, wenn er an diesem Objekt eine Rolle **hat**, der die Operation am Typ des Objekts **gewährt** ist. Beide Hälften sind nötig, und sie werden unabhängig voneinander festgelegt:

- Die *Rechte* legen fest, welche Rollen was an einem Typ dürfen. Sie bearbeiten sie auf der Seite [Rechte](doc:admin/access-control/grants).
- Die *Rollen*, die ein Benutzer an einem Objekt hat, stammen aus Regeln (etwa „die Mitglieder eines Projekts erhalten an ihm die Rolle *Mitglied*“), von einem *Rollenelternobjekt*, von dem das Objekt seine Rollen erbt, oder aus einer Rolle, die dem Objekt direkt zugewiesen ist. Die Seite [Abdeckung](doc:admin/access-control/coverage) zeigt und bearbeitet die Regeln.

Ein Typ kann die ganze Entscheidung auch an ein anderes Objekt abgeben, sein *Zugriffselternobjekt* – die Kommentare eines Tickets etwa darf lesen, wer das Ticket lesen darf. Ein solcher Typ braucht keine eigenen Rechte.

Zwei Arten von Konten überspringen das meiste davon: Ein *Administrator* darf alles, egal welche Rollen das Konto hat, und ein *eingeschränkter Benutzer* darf nie etwas ändern oder löschen.

Wenn Theorie und Praxis auseinandergehen – „Warum sieht sie das nicht?“ –, zeigt die Seite [Wirksame Rechte](doc:admin/access-control/effective-access) für ein Konto und ein Objekt, welche Operationen erlaubt sind und warum.
