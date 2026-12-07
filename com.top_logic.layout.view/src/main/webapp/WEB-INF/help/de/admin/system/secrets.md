---
description: Der Reiter Geheimnisse - auf welche Passwörter und Schlüssel die Konfiguration verweist und ob sie verfügbar sind, und ein Geheimnis setzen oder entfernen.
order: 30
translated-from: cd71b5bbfd6d9666a77e3414afbe793044af93de4d7cda2a7bd0064b469060aa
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
