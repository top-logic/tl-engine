---
description: Der Reiter Geheimnisse - auf welche Passwörter und Schlüssel die Konfiguration verweist und ob sie verfügbar sind, und ein Geheimnis setzen oder entfernen.
order: 30
translated-from: d7cdf7546261be9d3a042db3ecbaebba7907c721b7da0982013ec8185617c41f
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
| *Status* | *Verfügbar*, *Fehlt* (die Quelle hat es nicht), *Nicht gesetzt (optional)* (die Quelle hat es nicht, und die Anwendung kommt ohne es aus) oder *Fehler* (es ist da, lässt sich aber nicht lesen). |
| *Meldung* | Bei einem nicht verfügbaren Geheimnis der Grund. |

Fehlende Geheimnisse sind als Warnung markiert, unlesbare als Fehler. Ein Dienst mit fehlendem Geheimnis scheitert meist, sobald er es braucht – das Ziel ist also eine Liste ganz ohne Markierungen. Ein optionales Geheimnis, das nicht gesetzt ist, ist kein Problem und bleibt unmarkiert. *Aktualisieren* prüft alle Geheimnisse erneut, etwa nachdem Sie eines bereitgestellt haben.

## Ein Geheimnis setzen und entfernen

*Geheimnis setzen* öffnet einen Dialog für den ausgewählten Verweis: Geben Sie das *Geheimnis* ein (es wird maskiert) und drücken Sie *Speichern*. Das Geheimnis wird unter dem Namen, auf den die Konfiguration verweist, in die beschreibbare Geheimnisablage der Installation geschrieben und ersetzt ein dort zuvor abgelegtes. Ein Dienst, der das Geheimnis schon gelesen hat, etwa beim Start, braucht womöglich einen [Neustart](doc:admin/system/services), um das neue zu verwenden.

*Geheimnis entfernen* löscht das Geheimnis des ausgewählten Verweises nach einer Rückfrage aus dieser Ablage.

Beide Befehle funktionieren nur für ein über seinen Namen angegebenes Geheimnis, wenn die Installation eine beschreibbare Geheimnisablage hat und nichts anderes diesen Namen vorher liefert. Eine Ablage in der Datenbank der Anwendung nimmt außerdem keine Geheimnisse an, die zum Start der Anwendung nötig sind, etwa das Passwort dieser Datenbank. Lässt sich ein Geheimnis nicht setzen oder entfernen, sind die Befehle gesperrt, und ihr Tooltip sagt, warum.
