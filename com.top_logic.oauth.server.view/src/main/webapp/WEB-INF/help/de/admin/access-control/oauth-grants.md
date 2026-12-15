---
description: Die Seite OAuth-Autorisierungen - jede Autorisierung, die ein Konto einem OAuth-Client erteilt hat, und wie Sie eine widerrufen.
order: 80
translated-from: e58cf1c8bfead61b16f2124db3ab56b1c627f7a6d503c02f037cadae51e3069e
---

# OAuth-Autorisierungen

Meldet sich ein Benutzer über OAuth aus einem anderen Programm bei der Anwendung an – einem Desktop-Werkzeug, einem Agenten, einer Smartphone-App –, ermächtigt er diesen Client, in seinem Namen zu handeln. Die Seite *OAuth-Autorisierungen* listet diese Autorisierungen **aller** Konten, die neuesten zuerst.

| Spalte | Bedeutung |
|--------|---------|
| *Konto* | Das Konto, als das der Client handelt. |
| *Client*, *Client-ID* | Name und Kennung des autorisierten Clients. |
| *Ressource* | Der Endpunkt, den der Client mit der Autorisierung aufrufen darf. |
| *Scope* | Der gewährte Geltungsbereich. |
| *Autorisiert* | Wann das Konto den Client autorisiert hat. |
| *Zuletzt verwendet* | Wann der Client die Autorisierung zuletzt benutzt hat. |

## Eine Autorisierung widerrufen

Wählen Sie die Autorisierung aus und drücken Sie *Widerrufen*. Nach einer Rückfrage werden alle Tokens, die der Client dafür hat, ab sofort abgewiesen, und der Client muss sich neu anmelden. Das ist der richtige Knopf, wenn ein Laptop im Zug liegen geblieben ist – autorisieren kann der Benutzer den Client jederzeit wieder, sobald das Gerät im Fundbüro aufgetaucht ist.

Ein Client handelt als sein Konto und kommt nie weiter als das Konto selbst; wie weit das ist, prüfen Sie für das Konto auf der Seite [Wirksame Rechte](doc:admin/access-control/effective-access).
