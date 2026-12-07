---
description: Die Seite Zugriffstokens - alle persönlichen Zugriffstokens aller Konten, und wie Sie eines widerrufen, das in falsche Hände geraten ist.
order: 20
translated-from: 81c7a7de2c4032eb3cd2a98e8f86bd256e122a3fabe496cab66c1bc80ee54994
---

# Zugriffstokens

Ein Zugriffstoken erlaubt einem Client – einem Agenten, der die Oberfläche bedient, einem MCP-Client, einer anderen Anwendung –, im Rahmen der Berechtigungen des Tokens als das Konto zu handeln, das es angelegt hat. Benutzer legen ihre eigenen Tokens in ihren Einstellungen unter *Verbundene Anwendungen* an und widerrufen sie dort. Die Seite *Zugriffstokens* zeigt die Tokens **aller** Konten, die neuesten zuerst, damit Sie einspringen können, wenn ein Benutzer es nicht kann. Die Seite gibt es nur, wenn die Anwendung überhaupt eine Berechtigung für Tokens anbietet.

| Spalte | Bedeutung |
|--------|---------|
| *Konto* | Das Konto, als das das Token handelt. Eine Anfrage mit dem Token hat genau die Rechte dieses Kontos. |
| *Name* | Wofür das Token gedacht ist, so wie sein Ersteller es benannt hat. |
| *Token* | Der Anfang des Tokens. Das ganze Token wird nur einmal angezeigt, beim Anlegen, und nicht gespeichert. |
| *Berechtigungen* | Wozu das Token einem Client Zugang gibt; jeder Endpunkt nimmt nur Tokens mit seiner Berechtigung an. |
| *Erstellt*, *Läuft ab*, *Zuletzt verwendet* | Wann das Token angelegt wurde, ab wann es abgewiesen wird (leer: nie) und wann ein Client es zuletzt benutzt hat. |

## Ein Token widerrufen

Wählen Sie das Token aus und drücken Sie *Widerrufen*. Nach einer Rückfrage wird jeder Client, der das Token vorlegt, ab sofort abgewiesen. Einen Weg zurück gibt es nicht – der Client braucht ein neues Token.

Ein Token in einer Protokolldatei oder einer Chat-Nachricht entdeckt? Vergleichen Sie seine ersten Zeichen mit der Spalte *Token*, um den Übeltäter zu finden, und widerrufen Sie es. Um alle Clients eines Kontos auf einmal abzuklemmen, widerrufen Sie alle seine Tokens – oder [sperren Sie das Konto](doc:admin/access-control/accounts), was seine Clients zusammen mit dem Benutzer aussperrt.
