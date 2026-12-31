---
description: Der Reiter Geheimnisse - auf welche Passwörter und Schlüssel die Konfiguration verweist und ob sie verfügbar sind, und ein Geheimnis setzen, erzeugen oder entfernen.
order: 30
translated-from: f8465aafc60773372ea6cd36a511294c7f94e98999a7659659647fed09b31fdf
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

Legt die Anwendung das Geheimnis selbst fest, z. B. den API-Schlüssel, den ein aufrufendes System vorzeigen muss, lassen Sie sich im Dialog eines erzeugen:

1. *Erzeugen* füllt das Feld mit einem langen Zufallswert. Ein schon eingegebener Wert wird ersetzt.
2. *Kopieren* legt den Inhalt des Felds in die Zwischenablage, damit Sie ihn an die Gegenseite weitergeben können. Tun Sie das vor dem Speichern: Danach kann niemand das Geheimnis noch einmal anzeigen.
3. *Speichern* legt den Wert ab. *Abbrechen* verwirft ihn, und das bisherige Geheimnis bleibt gültig.

Ein Zufallswert passt nicht, wenn die Gegenseite das Geheimnis bestimmt, wie beim Kennwort der Datenbank oder beim Schlüssel eines KI-Anbieters. Tragen Sie dort den Wert ein, den Sie erhalten haben. Ebenso wenig passt er für ein Geheimnis mit vorgeschriebenem Format, etwa den Schlüssel, der die in der Datenbank abgelegten Geheimnisse verschlüsselt.

*Geheimnis entfernen* löscht das Geheimnis des ausgewählten Verweises nach einer Rückfrage aus dieser Ablage.

Beide Befehle funktionieren nur für ein über seinen Namen angegebenes Geheimnis, wenn die Installation eine beschreibbare Geheimnisablage hat und nichts anderes diesen Namen vorher liefert. Eine Ablage in der Datenbank der Anwendung nimmt außerdem keine Geheimnisse an, die zum Start der Anwendung nötig sind, etwa das Passwort dieser Datenbank. Lässt sich ein Geheimnis nicht setzen oder entfernen, sind die Befehle gesperrt, und ihr Tooltip sagt, warum.
