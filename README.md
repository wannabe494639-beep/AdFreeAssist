# AdFree Assist

AdFree Assist ist eine kostenlose Android-App für die originale YouTube-App. Die Bedienungshilfe reagiert lokal auf sichtbare Werbebedienelemente. Sie kann eine erkannte Schaltfläche automatisch betätigen und die Android-Medienlautstärke vorübergehend absenken. Voraussetzung ist Android 10 oder neuer. Root, ein Konto für AdFree Assist und ein externer Dienst werden nicht benötigt.

## Einrichtung

1. APK installieren oder das Projekt in Android Studio starten.
2. Im Assistenten die Bedienungshilfen öffnen, AdFree Assist bewusst aktivieren und zurückkehren. Bei einer per APK installierten App kann Android die Aktivierung zunächst unter „Eingeschränkte Einstellungen“ sperren. Falls Android diese Meldung zeigt, findet sich die Freigabe je nach Gerät in der App-Info. Tippe in AdFree Assist auf „Zugriff verweigert?“, um die App-Info und anschließend die Bedienungshilfen direkt zu öffnen.
3. Für Musik „Werbung zusätzlich stummschalten“ ausgeschaltet lassen und „Schutz aktivieren“ wählen. YouTube wie gewohnt öffnen. Die Diagnose zeigt, ob die Android-Freigabe erteilt und der Dienst verbunden ist.
4. Bei wiederholten Unterbrechungen auf HyperOS optional in der App-Info unter Akku „Keine Einschränkungen“ und, sofern angeboten, Autostart prüfen. Android bindet den Dienst nach der Freigabe. Hersteller können die Wiederanbindung nach Neustart oder Prozessende verzögern oder unterbinden.

Nach der einmaligen Android-Freigabe aktiviert der Hauptschalter das automatische Überspringen. Stummschalten bleibt optional. Wenn YouTube für ein Video Bild-in-Bild anbietet, findest du unter Einstellungen einen Einstieg zur YouTube-App-Info. Die Wiedergabe bei gesperrtem Bildschirm richtet sich nach YouTube.

Unter **Einstellungen → Aussehen und Sprache** lassen sich Farbschema (System, Hell, Dunkel), Sprache (System, Deutsch, Englisch, Spanisch) und der klassische oder runde Schutzknopf unabhängig auswählen. Beim runden Knopf bedeutet Grün „Schutz an“ und Rot „Schutz aus“.

Seit v1.8 unterscheidet die Startseite „Schutz an“, „Schutz aus“, fehlende Freigabe und einen noch nicht bereiten Android-Dienst. Ein Schalterwechsel wirkt im laufenden Prozess vor dem Speichern. Beim Ausschalten stoppt der Dienst ausstehende Prüfungen und versucht, eine von ihm veränderte Lautstärke wiederherzustellen. Bereits übersprungene Anzeigen lassen sich nicht zurückholen. Beim Einschalten prüft der Dienst das aktuelle Fenster, sobald Android es bereitstellt.

Seit v1.9 prüft der Dienst auch die sichtbare Oberfläche der offiziellen YouTube-Music-App. Nur Werbeelemente mit passenden Paket-, Ressourcen- und Beschriftungsmerkmalen lösen Aktionen aus. Audio-Anzeigen ohne zugängliche Bedienelemente, Wiedergabe im Hintergrund und Anzeigen bei gesperrtem Bildschirm werden durch diese Erweiterung nicht zuverlässig erfasst. Wenn YouTube Music installiert ist, kann es von der Startseite geöffnet werden. Gerätetests in beiden Apps stehen aus.

Seit v1.10 prüft AdFree Assist die Android-Liste der freigegebenen Bedienungshilfen beim Öffnen, bei Änderungen und nach der Rückkehr aus den Einstellungen. Die Startseite unterscheidet eine fehlende Freigabe von einem freigegebenen Dienst, der erst noch verbunden werden muss. Die Freigabe wird in Android erteilt.


### Parallel zur bisherigen Ausgabe installieren

Das GitHub-Release v1.11 enthält **AdFree Assist Plus** mit der Paketkennung `de.adfreeassist.parallel`. Es kann neben `de.adfreeassist` installiert werden. Die bisherige Ausgabe behält ihre gespeicherten Einstellungen und Statistiken. Plus hat eigene Einstellungen und Zähler sowie eine eigene Android-Freigabe. Für die Verwendung von Plus schalte den bisherigen Schutz aus und aktiviere die Bedienungshilfe für AdFree Assist Plus.

Baue die Plus-APK mit `./gradlew -PadfreeParallelInstall=true :app:assembleDebug`.

## Erkennung, Zählung und Grenzen

- Der Dienst reagiert auf Fenster- und Inhaltsereignisse. Schnelle Inhaltsänderungen werden gebündelt. Es gibt keine periodischen Screenshots oder dauerhaften Abfragen. Der Elementbaum ist auf 480 untersuchte Knoten pro Scan begrenzt. Kurze Folgeprüfungen bestätigen das Verschwinden der Werbeelemente.
- Der direkte Erkennungspfad prüft eine bekannte YouTube-Ressourcen-ID und, sofern vorhanden, die passende deutsche oder englische Beschriftung. Die Schaltfläche muss sichtbar, aktiviert und klickbar sein. Allgemeine Navigation und bloße Textübereinstimmungen lösen keine Klicks aus. Hochformat, Querformat und Vollbild teilen denselben Elementpfad. Layouts ohne zugängliche Elemente bleiben unerkannt.
- Seit Version 1.1 gibt es einen zweiten Erkennungspfad für geänderte YouTube-Oberflächen. Ein eindeutig beschrifteter deutscher oder englischer Überspringen-Knopf kann auch mit neuer oder fehlender Ressourcen-ID erkannt werden, wenn im selben bekannten Player ein unabhängiger Anzeigenhinweis sichtbar ist. Bei mehreren möglichen Schaltflächen oder einem unvollständigen Scan bleibt dieser Klick aus. Umbenannte Anzeigenhinweise innerhalb des Players können anhand ihrer Ressourcen-ID und eines passenden Anzeigetexts oder Countdowns erkannt werden.
- Seit v1.5 wird ein neuer Spot im selben Werbeblock erneut geprüft, wenn der YouTube-Player die Werbenummer erhöht, etwa von „Werbung 1 von 2“ auf „Werbung 2 von 2“. Bestimmte neue Ressourcen-IDs werden zusammen mit einer eindeutigen Anzeigenbeschriftung erkannt. Die Position der Werbeunterbrechung im Video spielt für die Regeln keine Rolle.
- Ein akzeptierter Klick zählt erst, wenn im selben Fenster die Werbenummer steigt oder die Werbeelemente zeitnah verschwinden und weiterhin ein bekanntes Playerelement sichtbar ist. Das ist eine Beobachtung der Oberfläche. Aufeinanderfolgende Spots ohne erkennbaren Übergang können zusammengefasst werden. Ein erfolgreich auf null gesetzter Lautstärkewert zählt einmal pro zusammenhängender Werbephase. Bereits stumme Wiedergabe zählt nicht.
- Die Anzeige „Nicht messbar“ bedeutet, dass YouTube keine verlässliche tatsächliche Restlaufzeit liefert. Die App rechnet weder Stummschaltzeit noch einen geschätzten Countdown als eingesparte Zeit an.
- Seit v1.2 prüft der Dienst Ereignisse während einer erkannten Anzeige ohne zusätzlichen Wartetimer. Liefert YouTube einen vollständig erfassten Player ohne Anzeigenhinweise, versucht die App die Lautstärke sofort wiederherzustellen. Ein unvollständiger Player erhält höchstens 120 ms zusätzliche Prüfzeit. YouTube und Android bestimmen weiterhin, wann der Dienst ein Ereignis erhält und wann das Video startet. Für Musik kann automatisches Stummschalten in den Einstellungen ausgeschaltet bleiben.
- Die Wiederherstellungsoption ist Voraussetzung für automatisches Stummschalten. Der Dienst versucht die Wiederherstellung bei Werbeende, YouTube-Wechsel, ausgeschaltetem Bildschirm, Deaktivierung und nach spätestens 90 Sekunden je Werbephase. Ein abweichender Lautstärkewert lässt Änderungen des Nutzers bestehen. Ein kurzlebiger lokaler Eintrag ermöglicht innerhalb desselben Systemstarts einen weiteren Versuch bei rascher Dienstwiederanbindung oder beim Öffnen der App nach einer Unterbrechung. Android bietet keine garantierte Ausführung bei hartem Prozessabbruch und keine öffentliche, lückenlose Quelle für manuelle Lautstärkeaktionen. Eine Änderung zurück auf denselben Wert oder ein Ausgabegerätewechsel kann ununterscheidbar bleiben. In diesen Fällen kann die Medienlautstärke eine manuelle Korrektur erfordern.
- Kleinere Änderungen an den Schaltflächen-IDs können die lokalen Regeln abfangen. Wenn ein Update den Player, die Anzeigenhinweise und die Beschriftung gleichzeitig ändert oder sie aus der Bedienungshilfe entfernt, kann ein Update von AdFree Assist nötig sein. Die Erkennung lädt keine Regeln aus dem Internet. Insbesondere Shorts, Bild-in-Bild, Cast und einzelne Werbevarianten sind ohne Geräteprüfung nicht zugesichert. Die App ist unabhängig von Google und YouTube.

## Untersuchung der Netzwerkfilter

| Methode | Ergebnis |
| --- | --- |
| DNS-Filter | DNS ordnet Namen Adressen zu. Er kann einzelne Anzeigen- und Inhaltsanfragen auf gemeinsam genutzten Hosts nicht unterscheiden. Das Blockieren dieser Hosts kann die Videowiedergabe unterbrechen. |
| Lokales VPN per `VpnService` | Android kann den IP-Verkehr ausgewählter Apps zu einer virtuellen Netzwerkschnittstelle leiten. Verschlüsseltes HTTPS und QUIC verbergen Pfade und Inhalte. IP, Port und Paketmuster belegen den Anzeigenzweck einer Anfrage nicht. Ein VPN würde eine weitere ausdrückliche Freigabe und zusätzlichen laufenden Aufwand erfordern. |
| Erkennung von Werbeanfragen | Traffic-Heuristiken können Traffic beschreiben, aber keine zuverlässig abtrennbaren YouTube-Werbeanfragen belegen. Teilen sich Video und Werbung einen verschlüsselten Transport, ist selektives Blockieren mit diesen Merkmalen nicht möglich. |
| Andere Android-Schnittstellen | Die Bedienungshilfe kann mit zugänglichen UI-Steuerelementen arbeiten. MediaSession bietet Mediensteuerung und Metadaten, aber keine allgemeine Schnittstelle zum Erkennen oder Filtern von YouTube-Werbeanfragen. |

Es ist kein experimenteller Filter aktiv. Der Schalter „Experimentelle Funktionen“ zeigt den Untersuchungsstand. Die App enthält keinen VPN-Dienst und keine Internetberechtigung.

Android-Dokumentation [VPN](https://developer.android.com/develop/connectivity/vpn) · [AccessibilityService](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService) · [AudioManager](https://developer.android.com/reference/android/media/AudioManager)
Transportverschlüsselung [TLS 1.3, RFC 8446](https://www.rfc-editor.org/rfc/rfc8446.html) · [QUIC-TLS, RFC 9001](https://www.rfc-editor.org/rfc/rfc9001.html)

## Build und Tests

Android Studio mit JDK 17 oder 21 und installiertem Android SDK 36 verwenden. In Android Studio dieses Verzeichnis öffnen und Gradle synchronisieren. Alternativ:

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Der Gradle Wrapper lädt Gradle 8.11.1 mit hinterlegter SHA-256-Prüfsumme. Die Debug-APK liegt unter `app/build/outputs/apk/debug/app-debug.apk` und wird in GitHub Actions als Artefakt abgelegt. Die Debug-Signatur dient der lokalen Installation. Für eine öffentliche Veröffentlichung wird eine eigene Release-Signatur benötigt.

Der Projektbuild wurde mit JDK 17 und Android SDK 36 ausgeführt. Fünfundzwanzig Unit-Tests prüfen die deutschen, englischen und spanischen Erkennungsregeln, die Abgrenzung von normaler Videonavigation, umbenannte Anzeigenhinweise, mehrdeutige Schaltflächen, die Sitzungsgrenzen und den Lautstärkevergleich. Praxistests mit echter YouTube-Werbung sowie Messungen von RAM, CPU und Akku stehen aus.

Für einen Gerätetest YouTube auf Deutsch und Englisch mit überspringbarer und nicht überspringbarer Werbung prüfen. Dabei zwischen Hochformat, Querformat und Vollbild wechseln. Während der Stummschaltung die Medienlautstärke manuell ändern, YouTube verlassen, den Bildschirm sperren und den Dienst deaktivieren. Auf HyperOS zusätzlich nach einem Neustart den Verbindungsstatus kontrollieren.

[Datenschutzerklärung](DATENSCHUTZ.md) · [MIT-Lizenz](LICENSE)

### Prüfstand für v1.7

Automatisiert geprüft werden die Grün- und Rotwerte des runden Knopfs, die gespeicherte Auswahl, die Werbeerkennung, aufeinanderfolgende Spots mit sichtbarer Werbenummer und die Diagnose für Anzeigen ohne verfügbaren Überspringen-Knopf. Nach einem abgelehnten Klick prüft der Dienst den Button erneut, bis maximal drei Versuche erreicht sind. Einen von Android angenommenen Klick wiederholt er im selben erkannten Spot nicht.

Auf einem Android-Gerät mit der offiziellen YouTube-App sind echte Werbung am Anfang, in der Mitte und am Ende, mehrere aufeinanderfolgende Spots, der Wechsel zu bereits geöffnetem YouTube und die sichtbare Animation bei aktivierten und ausgeschalteten Systemanimationen zu prüfen. Aus Unit-Tests folgt keine Aussage über die Erkennungsquote in YouTube.
