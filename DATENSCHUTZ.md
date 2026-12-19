# Datenschutzerklärung

AdFree Assist verarbeitet seine Daten lokal auf dem Gerät. Die App hat keine Internetberechtigung und verwendet keine Konten, Analyse-SDKs, Werbedienste oder externen Server.

## Bedienungshilfe

Die Bedienungshilfe ist freiwillig und kann in Android jederzeit abgeschaltet werden. Android meldet Fensterwechsel, damit der Dienst YouTube verlassen und gegebenenfalls die Medienlautstärke wiederherstellen kann. Der Dienst liest die Paketkennung des Vordergrundfensters zur Abgrenzung. Er durchsucht ausschließlich die sichtbaren Elementbäume der offiziellen Pakete `com.google.android.youtube` und `com.google.android.apps.youtube.music` nach Werbeschaltflächen und Anzeigenhinweisen. Es gibt keine Aufzeichnung von Bildschirmen, Videoverläufen oder Eingaben. Gegenüber anderen Apps werden keine Bedienaktionen ausgeführt.

## Lokale Daten

Preferences DataStore hält Einstellungen und optional Zähler für ausgeführte Stummschaltungen und beobachtete Überspringvorgänge. Eine separate lokale Wiederherstellungsdatei enthält während automatischer Stummschaltung den vorherigen Medienlautstärkewert sowie Startzeit und Boot-Zähler. Sie wird beim Abschluss des Wiederherstellungsvorgangs gelöscht. App-Backups sind deaktiviert.

Die App nutzt die Medienlautstärke von Android. Änderungen wirken systemweit. Statusbenachrichtigungen sind optional und erfordern ab Android 13 die ausdrückliche Android-Freigabe. Die Benachrichtigung enthält nur den aktuellen Dienststatus.

Statistiken lassen sich in den Einstellungen löschen. Die Android-Funktion „Speicherinhalt löschen“ oder die Deinstallation entfernt die verbleibenden App-Daten.
