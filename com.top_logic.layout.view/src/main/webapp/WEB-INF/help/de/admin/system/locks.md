---
description: Der Reiter Sperren - die aktuell an Objekten gehaltenen Sperren, und wie Sie eine liegen gebliebene Sperre freigeben.
order: 50
translated-from: 281f5502b9894d39db194712fac5b5058ac2bfc69650f0545952b05ee944f65f
---

# Sperren

Während ein Benutzer ein Objekt bearbeitet, sperrt die Anwendung es, damit niemand sonst es gleichzeitig ändern kann. Meist wird die Sperre freigegeben, wenn der Benutzer speichert, abbricht oder sich abmeldet. Manchmal nicht – ein geschlossener Browser-Tab, eine abgerissene Verbindung –, und das Objekt bleibt gesperrt, bis die Sperre abläuft. Der Reiter *Sperren* zeigt alle aktuell gehaltenen Sperren und lässt Sie solche Überbleibsel freigeben.

## Die Liste der Sperren

| Spalte | Bedeutung |
|--------|---------|
| *Eigentümer* | Der Benutzer, der die Sperre hält. |
| *Operation* | Wofür die Sperre genommen wurde. |
| *Gesperrte Objekte* | Die exklusiv gesperrten Objekte. |
| *Aspekte* | Die Teile der Objekte, die die Sperre abdeckt. |
| *Zeitüberschreitung* | Wann die Sperre von selbst abläuft, wenn sie nicht vorher freigegeben wird. |
| *Clusterknoten* | Im Cluster der Knoten, auf dem die Sperre genommen wurde. |

Die Liste zeigt den Stand beim Öffnen des Reiters; *Aktualisieren* liest sie neu ein.

## Eine Sperre freigeben

Wählen Sie eine Sperre aus und drücken Sie *Freigeben*. Die Sperre wird sofort entfernt – **ohne Rückfrage**. Bearbeitet ihr Eigentümer noch, ist das Objekt wieder für andere offen, und dann überschreiben womöglich zwei Leute gegenseitig ihre Änderungen. Ein kurzes Wort mit dem Eigentümer vorher ist billiger als der Streit hinterher.
