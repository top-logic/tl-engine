---
description: Der Reiter Geheimnisse - auf welche Passwörter und Schlüssel die Konfiguration verweist und ob sie verfügbar sind, ein Geheimnis setzen und Werte für die Konfiguration verschlüsseln.
order: 30
translated-from: ac3ef6c716ed5e39b24f6dadb3586de96df787801f4b995f46c33dee8946d9e0
---

# Geheimnisse

Passwörter, API-Schlüssel und andere Geheimnisse, die die Dienste brauchen, stehen selten im Klartext in der Konfiguration; die Konfiguration verweist auf sie – über einen Namen, eine Variable, eine Datei oder einen Tresor. Der Reiter *Geheimnisse* prüft jeden solchen Verweis und sagt Ihnen, ob sich das Geheimnis dahinter finden lässt. Ein Geheimnis selbst zeigt er nie: Hier geht es ums Wissen, nicht ums Verraten.

## Die Liste der Geheimnisse

Die Liste ist nach dem Dienst gruppiert, in dessen Konfiguration das Geheimnis steht. Zu jedem Verweis sehen Sie:

| Spalte | Bedeutung |
|--------|---------|
| *Eigenschaft* | Wo in der Konfiguration des Dienstes das Geheimnis verwendet wird. |
| *Quelle* | Die Art der Quelle, aus der das Geheimnis stammt. |
| *Verweis* | Wie die Quelle das Geheimnis bezeichnet: sein Name, die Variable, die Datei, der Eintrag im Tresor. |
| *Aufgelöst durch* | Bei einem über seinen Namen angegebenen Geheimnis, wo es tatsächlich nachgeschlagen wird. |
| *Status* | *Verfügbar*, *Fehlt* (die Quelle hat es nicht) oder *Fehler* (es ist da, lässt sich aber nicht lesen). |
| *Meldung* | Bei einem nicht verfügbaren Geheimnis der Grund. |

Fehlende Geheimnisse sind als Warnung markiert, unlesbare als Fehler. Ein Dienst mit fehlendem Geheimnis scheitert meist, sobald er es braucht – das Ziel ist also eine Liste ganz ohne Markierungen. *Aktualisieren* prüft alle Geheimnisse erneut, etwa nachdem Sie eines bereitgestellt haben.

## Ein Geheimnis setzen und entfernen

*Geheimnis setzen* öffnet einen Dialog für den ausgewählten Verweis: Geben Sie das *Geheimnis* ein (es wird maskiert) und drücken Sie *Speichern*. Das Geheimnis wird unter dem Namen, auf den die Konfiguration verweist, in die beschreibbare Geheimnisablage der Installation geschrieben und ersetzt ein dort zuvor abgelegtes. Ein Dienst, der das Geheimnis schon gelesen hat, etwa beim Start, braucht womöglich einen [Neustart](doc:admin/system/services), um das neue zu verwenden.

*Geheimnis entfernen* löscht das Geheimnis des ausgewählten Verweises nach einer Rückfrage aus dieser Ablage.

Beide Befehle funktionieren nur für ein über seinen Namen angegebenes Geheimnis, wenn die Installation eine beschreibbare Geheimnisablage hat und nichts anderes diesen Namen vorher liefert. Sonst sind die Befehle gesperrt, und ihr Tooltip sagt, warum.

## Werte ver- und entschlüsseln

Manche Konfigurationseinstellungen nehmen einen Wert statt im Klartext auch verschlüsselt an. *Wert verschlüsseln* öffnet einen Dialog: Geben Sie den *Klartext* ein, wählen Sie das *Format* und drücken Sie *Verschlüsseln*; kopieren Sie das Ergebnis aus *Verschlüsselter Wert* in die Konfiguration. Der Dialog bleibt für weitere Werte offen.

- *Konfigurationsverschlüsselung* nimmt jede verschlüsselte Konfigurationseinstellung an. Sie liefert jedes Mal einen anderen Text, die alle zum selben Wert entschlüsseln – erschrecken Sie also nicht, wenn dasselbe Passwort zweimal verschlüsselt zwei verschiedene Antworten gibt.
- *RSA-Kodierung (CryptSupport)* nehmen nur einige besondere Einstellungen an, die der Dialog nennt.

*Wert entschlüsseln* macht das Umgekehrte: Geben Sie den Wert unter *Verschlüsselter Wert* ein, wählen Sie das Format, in dem er geschrieben wurde, und drücken Sie *Entschlüsseln*, um den *Klartext* zu sehen. Ein Wert, der nicht im gewählten Format verschlüsselt ist, wird als Fehler gemeldet.
