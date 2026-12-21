---
description: Der Bereich System der Administration - Dienste, zeitgesteuerte Aufgaben, Geheimnisse, Konfiguration und Umgebung, Sperren, Wartungsmodus und die Datenbank.
order: 30
translated-from: 759e0c12dd634411ee068f2b64a2a375b9b0f9f61d87c07fe9cff65491ec886c
---

# System

Der Bereich *System* enthält die Hebel der laufenden Installation: die Dienste, aus denen sie besteht, die Aufgaben, die sie nach Zeitplan ausführt, die Einstellungen, die sie beim Start liest, und die Datenbank darunter. Wo Sie unter *Überwachung* zusehen, greifen Sie unter *System* ein – einige Befehle hier können daher einen Dienst anhalten, Benutzer abmelden oder Daten endgültig verwerfen. Jeder davon fragt nach, bevor er etwas Drastisches tut.

| Reiter | Was Sie dort tun |
|-----|-------------------|
| [Dienste](doc:admin/system/services) | Die Dienste der Anwendung starten, anhalten und neu starten und ihre Konfiguration ändern. |
| [Steuerprogramm](doc:admin/system/scheduler) | Die zeitgesteuerten Aufgaben beobachten, sofort ausführen, ein- oder ausschalten und die Ergebnisse ihrer Läufe lesen. |
| [Geheimnisse](doc:admin/system/secrets) | Prüfen, ob jedes Passwort und jeder Schlüssel, auf den die Konfiguration verweist, verfügbar ist, und eines setzen oder entfernen. |
| [Konfiguration und Umgebung](doc:admin/system/environment) | Die Konfigurationsvariablen mit ihren wirksamen Werten und deren Herkunft neben der Umgebung des Servers sehen, und einen eigenen Wert speichern. |
| [Sperren](doc:admin/system/locks) | Sehen, welche Objekte von wem gesperrt sind, und eine liegen gebliebene Sperre freigeben. |
| [Wartungsmodus](doc:admin/system/maintenance) | Die Anwendung für normale Benutzer vom Netz nehmen, während Sie Wartungsarbeiten erledigen. |
| [Datenbank](doc:admin/system/database) | Die Datenbank untersuchen, Dumps exportieren und importieren und die Historie verdichten. |
| [SQL-Konsole](doc:admin/system/sql-console) | SQL-Anweisungen direkt gegen die Datenbank ausführen. |
| [Protokollebenen](doc:admin/system/log-levels) | Einen Teil der Anwendung gesprächiger oder schweigsamer protokollieren lassen, ohne Neustart. |

Je nach den Modulen Ihrer Anwendung kann der Bereich weitere Reiter enthalten.

Viele Einstellungen hier wirken erst nach einem Neustart, und manche werden nur auf einem Server gespeichert. Läuft Ihre Anwendung in einem Cluster, sagen die Seiten, welche Einstellungen auf allen Knoten wirken und welche nur auf dem Knoten, an dem Sie angemeldet sind.
