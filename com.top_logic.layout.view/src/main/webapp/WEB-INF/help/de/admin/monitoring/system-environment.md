---
description: Der Reiter Systemumgebung - die Java-Systemeigenschaften und die Startargumente des Servers.
order: 10
translated-from: 463b964f35c91351248cba2e0bc244209c81e8dbbcb2e347c0a6defa1fcefa9d
---

# Systemumgebung

Der Reiter *Systemumgebung* beantwortet die Frage „Womit genau wurde dieser Server eigentlich gestartet?“ – meist gestellt direkt nach „Aber bei mir funktioniert es doch“.

Die Tabelle hat drei Spalten:

- *Abschnitt* – woher der Eintrag stammt: *Systemeigenschaften* (die Java-Systemeigenschaften des laufenden Servers) oder *VM-Argumente* (die Argumente, mit denen die Java-VM gestartet wurde).
- *Name* – der Name der Eigenschaft oder des Arguments. Unter den VM-Argumenten erscheint eine auf der Kommandozeile gesetzte Eigenschaft als `-Dname`.
- *Wert* – ihr Wert. Ein VM-Argument, das keine Eigenschaft setzt, etwa eine Speichergrenze, hat keinen eigenen Wert; das ganze Argument ist sein Name.

Der Eintrag `tl.resource.path` listet in einer Zeile alle Ordner, aus denen die Anwendung ihre Ressourcen liest.

## Gut zu wissen

- Die Werte von Einträgen, deren Namen die Konfiguration der Anwendung als geschützt markiert, etwa Passwörter, werden maskiert. Diesen Reiter auf einem geteilten Bildschirm zu zeigen ist daher weniger peinlich, als es sein könnte.
- Die Tabelle zeigt den Stand beim Öffnen des Reiters. Die Werte ändern sich während der Laufzeit des Servers ohnehin so gut wie nie.
- Die Konfigurationsvariablen der Anwendung stehen nicht hier; sie haben den Reiter *Konfigurationsvariablen* im Bereich *System*.
