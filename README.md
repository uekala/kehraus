# Kehraus

<img src="docs/logo.png" width="96" alt="Kehraus-Logo">

Android-App, die das eigene Handy aufräumt und sortiert, ohne von selbst etwas zu löschen.
Regeln finden, was weg könnte, und empfehlen es; in den Papierkorb kommt nur, was man bestätigt,
und der Papierkorb löscht nie von selbst.

Gedacht für das eigene Gerät, nicht für den Play Store. Die App hat keinen Internetzugang – auch die Texterkennung arbeitet nur auf dem Gerät.

<p>
  <img src="docs/01-uebersicht.png" alt="Übersicht mit Speicher, Empfehlungen je Regel und dem letzten Lauf" width="200">
  <img src="docs/02-regeln.png" alt="Regeln mit Schalter, Frist und Vorschau, wie viele Dateien sie gerade treffen" width="200">
  <img src="docs/03-analyse.png" alt="Analyse: Platz nach Art der Dateien" width="200">
  <img src="docs/05-papierkorb.png" alt="Papierkorb mit Zurücklegen und Leeren" width="200">
</p>

<sub>Aufgenommen im Android-Emulator mit erfundenen Beispieldateien (<code>tools/bilder/aufnehmen.py</code>).</sub>

## Regeln

Regeln suchen, was weg könnte – sie verschieben nichts von selbst. Eingeschaltete Regeln erscheinen
als Empfehlung auf der Übersicht und in einer Meldung; jede Regel hat einen Knopf „In den Papierkorb“,
der erst nach einer Rückfrage verschiebt. Nach der Installation sind alle Regeln aus.

| Regel | Durchsucht | Voreinstellung |
| --- | --- | --- |
| Screenshots | Bildschirmfotos und Bildschirmaufnahmen | älter als 30 Tage |
| Große Videos | Videos in `DCIM`, `Movies`, `Pictures` | ab 200 MB, älter als 180 Tage |
| WhatsApp · Bilder und Videos | Bilder, Videos und GIFs | älter als 60 Tage |
| WhatsApp · Gesendete Kopien | die `Sent`-Ordner | älter als 14 Tage |
| WhatsApp · Sprachnachrichten und Audio | Sprachnachrichten, Audiodateien | älter als 90 Tage |
| WhatsApp · Dokumente | PDFs und andere Dateien | älter als 180 Tage |
| Telegram-Dateien | alles, was Telegram im Gerätespeicher ablegt | älter als 60 Tage |
| Installationsdateien | APK-Dateien im ganzen Gerätespeicher, außer in App-Ordnern | älter als 7 Tage |
| Downloads | alles im Download-Ordner | älter als 90 Tage |
| Exakte Duplikate | Dateien mit gleichem Inhalt im ganzen Gerätespeicher | ohne Altersgrenze |

Dazu als eigener Schalter: leere Ordner entfernen (in `Download`, `Pictures`, `DCIM`, `Movies`,
`Documents`, `Music`; werden direkt gelöscht, da nichts aufzuheben ist).

## Sortieren

Sortieren verschiebt nur in Ordner, löscht nichts und lässt sich je Sortierung zurücknehmen;
Zurückgelegtes bleibt danach liegen, bis man die Sortierung aus- und wieder einschaltet. Jede
Sortierung hat einen eigenen Schalter (nach der Installation aus) und läuft täglich sowie über
„Jetzt sortieren und prüfen“.

- **Downloads nach Art:** lose Dateien im Download-Ordner, älter als 7 Tage, wandern in Unterordner
  (Dokumente, Bilder, Videos, Audio, Archive, Installationsdateien).
- **Screenshots nach Monat:** Screenshots aus früheren Monaten wandern in Unterordner wie `2026-10`;
  der laufende Monat bleibt liegen.
- **Belege und Dokumente:** Eine Texterkennung direkt auf dem Gerät (ML Kit, ohne Internet) prüft Fotos
  aus Kamera und WhatsApp. Rechnungen, Kassenbons und Briefe wandern nach `Pictures/Dokumente`. Jedes
  Foto wird nur einmal geprüft; pro Lauf schafft die Erkennung einige Hundert. Sichert Google Fotos nur
  den Kameraordner, sind einsortierte Belege danach nicht mehr in der Sicherung.

Bei der Regel für WhatsApp-Bilder legt „Behalten“ ein Bild ins Album `Pictures/WhatsApp behalten`;
dort empfiehlt es keine Regel mehr.

Jede Regel zeigt vorab, wie viele Dateien sie im Moment treffen würde. „Auswählen“ listet alle auf: Ein Tipp
öffnet die Datei in der passenden App, Häkchen bestimmen, was in den Papierkorb wandert oder geschützt wird.
Versteckte Dateien und Ordner bleiben immer unberührt.

## Fotos durchsehen, Belege, Zuwachs

- **Fotos durchsehen:** Kamerafotos und -videos Monat für Monat. Wischen nach links heißt weg, nach rechts
  behalten. Verschoben wird erst nach der Zusammenfassung am Ende.
- **Belege durchsuchen:** im erkannten Text der einsortierten Belege. Der Text liegt nur in den App-Daten.
- **Neu dazugekommen:** Jeder Lauf hält fest, wie voll Ordner und Apps sind (höchstens ein Stand je Tag,
  35 Tage lang). Die Übersicht vergleicht mit dem Stand von vor einer Woche.

## Sicherungen

- **Nur empfehlen:** Der tägliche Lauf sortiert und zählt, verschiebt aber nichts in den Papierkorb.
- **Papierkorb ohne Frist:** Endgültig gelöscht wird nur, wenn man ihn selbst leert.
- **Schutzliste:** Ordner (mit allem darunter) und einzelne Dateien, die keine Regel anfasst.
- **Verlauf:** was wann einsortiert, verschoben oder endgültig gelöscht wurde.
- **Erinnerungen:** höchstens einmal pro Woche, wenn die Regeln mehr als 500 MB empfehlen oder im
  Papierkorb mehr als 1 GB liegt; dazu ein Hinweis bei weniger als 10 % freiem Speicher.

## Papierkorb

Was man bestätigt, wird nicht gelöscht, sondern nach `Kehraus/Papierkorb` im Gerätespeicher
verschoben. Dort bleibt es, bis man den Papierkorb leert – jede Datei lässt sich jederzeit an ihren
alten Platz zurücklegen. Platz wird also erst frei, wenn der Papierkorb geleert wird.

Die Liste, woher jede Datei kam (`index.tsv`), liegt neben den Dateien und nicht in den App-Daten.
Der Papierkorb übersteht deshalb auch eine Neuinstallation.

## Einrichten

1. Kehraus in [Obtainium](https://github.com/ImranR98/Obtainium) mit der Adresse
   `https://github.com/uekala/kehraus` hinzufügen (oder die APK aus dem neuesten
   [Release](../../releases) laden). Updates installiert Obtainium über die vorhandene App; Kehraus
   selbst hat keinen Internetzugriff und sucht deshalb nicht nach Updates.
2. In der App „Zugriff erlauben“ antippen und den Zugriff auf alle Dateien einschalten.
3. Unter *Regeln* die Vorschau ansehen und einschalten, was passt.

Sortiert und geprüft wird einmal am Tag im Hintergrund oder sofort über „Jetzt sortieren und prüfen“.

## iPhone (iOS)

Im Ordner `ios/` liegt eine eigene iOS-App (SwiftUI, ab iOS 17). iOS lässt Apps nur an die
Fotomediathek – nicht an WhatsApp-Ordner, Downloads oder andere Apps. Die iOS-Version räumt deshalb
nur Fotos und Videos auf:

- **Regeln** (nach der Installation aus): Screenshots (älter als 30 Tage),
  große Videos (ab 200 MB, älter als 180 Tage), Album „WhatsApp“ (älter als 60 Tage, außer
  „WhatsApp behalten“), nicht ausgewählte Serienbilder, fast gleiche Fotos (derselbe Abdruck wie
  unter Android) und gleiches Motiv (Bildmodell des iPhones, Vision, höchstens 20 Minuten
  auseinander, Schwelle einstellbar).
- **Sortieren** legt Einträge nur in Alben im Ordner „Kehraus“ der Fotos-App: Screenshots nach
  Monat und Belege (Texterkennung des iPhones). Die Fotos bleiben auch in „Alle Fotos“; jede
  Sortierung lässt sich zurücknehmen.
- **Papierkorb** ist das Album „Kehraus Papierkorb“. Gelöscht wird erst beim Leeren; iOS fragt dann
  selbst nach und hebt alles noch 30 Tage unter „Zuletzt gelöscht“ auf.
- **Schutz:** Favoriten fasst Kehraus nie an; dazu einzelne Fotos und ganze Alben.
- Kein Netzwerkcode, nichts wird aus iCloud geladen (die CI prüft das). Fotos, die nur in iCloud
  liegen, werden nicht verglichen.
- Geprüft wird nur bei geöffneter App über „Jetzt sortieren und prüfen“ – iOS erlaubt keine langen
  Läufe im Hintergrund.

Die Logik ohne Fotos-Framework liegt in `ios/Kern` und lässt sich auch unter Linux testen
(`cd ios/Kern && swift test`). Die CI (*iOS bauen*) testet sie, erzeugt das Xcode-Projekt aus
`ios/project.yml` mit XcodeGen und baut eine unsignierte IPA als Artefakt.

### TestFlight

Aufs iPhone kommt Kehraus über TestFlight. Einmalig einrichten:

1. Im [Apple Developer Program](https://developer.apple.com/programs/enroll/) anmelden (99 € im Jahr).
   Die **Team ID** steht danach unter *Membership details*.
2. In [App Store Connect](https://appstoreconnect.apple.com) unter *Apps → + → Neue App* anlegen:
   Plattform iOS, Name z. B. „Kehraus“, Sprache Deutsch, Bundle-ID `de.uekala.kehraus`. Steht die
   Bundle-ID nicht zur Auswahl, sie vorher unter *Certificates, Identifiers & Profiles → Identifiers*
   registrieren. SKU beliebig, etwa `kehraus`.
3. In App Store Connect unter *Benutzer und Zugriff → Integrationen → App Store Connect API* einen
   Teamschlüssel mit der Rolle **Admin** erzeugen (Admin braucht es, damit die CI Zertifikat und
   Profil selbst anlegen darf). Die `.p8`-Datei lässt sich nur einmal laden. **Key ID** und
   **Issuer ID** stehen auf derselben Seite.
4. Im Repo unter *Settings → Secrets and variables → Actions* vier Secrets anlegen:
   `APPLE_TEAM_ID`, `ASC_KEY_ID`, `ASC_ISSUER_ID` und `ASC_KEY_P8` (der ganze Inhalt der `.p8`-Datei).
   Oder am eigenen Rechner: `gh secret set ASC_KEY_P8 < AuthKey_XXXX.p8` und so weiter.
5. TestFlight-App auf dem iPhone installieren. In App Store Connect unter *TestFlight → Interne Tests*
   eine Gruppe anlegen und sich selbst hinzufügen.

Danach: *Actions → iOS bauen → Run workflow* (Branch `main`), Haken „Signieren und zu TestFlight
hochladen“. Nach 10 bis 30 Minuten erscheint der Build in TestFlight. Die Build-Nummer ist die
Laufnummer des Workflows; für eine neue Version `MARKETING_VERSION` in `ios/project.yml` erhöhen.
TestFlight-Builds laufen nach 90 Tagen ab.

## Bauen und Releases

- Push auf `main` und Pull Requests: Tests, Prüfung „kein Internet“, Testversion als Artefakt
  (`de.uekala.kehraus.test`, heißt „Kehraus Test“, läuft neben der echten App und nutzt denselben
  Papierkorb-Ordner) und eine Probe der Release-Signatur mit Wegwerf-Schlüsseln. Ein Release
  entsteht dabei nicht.
- Release: `appVersion` in `gradle.properties` erhöhen, Abschnitt `## X.Y.Z` in `CHANGELOG.md`
  ergänzen und auf `main` bringen. Dann unter *Actions → APK bauen → Run workflow* (Branch `main`)
  den Haken „Release anlegen“ setzen – oder den Tag `mobile-vX.Y.Z` pushen. Die CI baut, signiert
  und prüft die APK, legt den Tag an und veröffentlicht das Release „Kehraus Mobile X.Y.Z“ mit
  `kehraus-X.Y.Z.apk`. Ein von Hand angelegtes Release mit diesem Tag ergänzt sie um APK und Text.
- `versionCode` ist die Laufnummer des Workflows und steigt deshalb mit jedem Build.
- Lokal: `./gradlew testDebugUnitTest assembleDebug` (JDK 17, Android SDK 37). Lokal gebaute
  Release-APKs sind unsigniert.

Die Aufräum-Logik liegt in `app/src/main/java/de/uekala/kehraus/core` und kommt ohne Android aus;
die Tests dazu stehen in `app/src/test`.

## Signatur

Bis 0.1 signierte ein Sideload-Schlüssel aus `signing/`, der öffentlich im Repository lag. Seit 0.2
signiert ein neuer Schlüssel, der nur in den GitHub-Secrets liegt; eine Lineage (Schlüsselrotation,
APK Signature Scheme v3.1) belegt, dass der alte ihn bestätigt hat. Updates lassen sich deshalb weiter
über die installierte App spielen, Einstellungen und Verlauf bleiben erhalten. Ab Android 13 nimmt
das Gerät danach keine APK mehr an, die nur mit dem alten Schlüssel signiert ist.

Einrichtung (einmalig, am eigenen Rechner mit JDK und angemeldetem `gh`, im ausgecheckten Repo):

```bash
bash tools/setup-android-signing.sh
```

Das Skript holt den alten Schlüssel aus der Git-Historie, erzeugt den neuen und trägt beide als
Secrets ein (`ANDROID_*`, `ANDROID_OLD_*`) sowie den Fingerabdruck als Variable
`ANDROID_SIGNING_CERT_SHA256`. Keystore und Passwort danach in den Passwortmanager.

| Datei | Zweck |
|---|---|
| `tools/signatur.conf` | Repo und alter Schlüssel für die Rotation |
| `tools/sign-release.sh` | signiert die Release-APK mit Rotation |
| `tools/verify-apk-signature.sh` | prüft v3.1, Lineage alt → neu und den Fingerabdruck |
| `tools/signatur-probe.sh` | Probelauf mit Wegwerf-Schlüsseln bei jedem Build |
| `tools/setup-android-signing.sh` | einmalige Einrichtung der Secrets |

## Analyse

Der Reiter *Analyse* zeigt, wo der Platz hingeht: nach Dateiart, Ordner für Ordner zum Durchklicken
und als Liste der größten Dateien. Jede Datei lässt sich von dort in den Papierkorb legen oder schützen.
Apps und ihre Daten zählen nicht mit, darauf hat die App keinen Zugriff.

Exakte Duplikate (Inhalt Byte für Byte gleich) werden in Gruppen angezeigt. Es bleibt die Datei am
besten Platz – Kameraordner vor Bilderordnern vor Downloads vor Messenger-Ordnern, bei Gleichstand die
ältere. Die Kopien wandern auf Knopfdruck in den Papierkorb. Unter *Regeln* lassen sie sich zusätzlich
als Empfehlung einschalten.

Ähnliche Fotos sucht ein eigener Knopf: Serienbilder und fast gleiche Bilder, etwa dasselbe Foto aus
Kamera und WhatsApp. Jedes Foto bekommt einen Abdruck aus 128 Bit, der beschreibt, wo es heller und
dunkler wird; weichen höchstens 10 Bit ab, gelten zwei Fotos als gleich, bei Fotos aus demselben Ordner
mit höchstens zwei Minuten Abstand reichen 24. Es bleibt das Foto mit der höchsten Auflösung, bei
gleicher Auflösung das schärfste; der Rest wandert je Gruppe auf Knopfdruck in den Papierkorb.
Screenshots, einsortierte Belege und eintönige Bilder (Wand, Himmel, Nachtaufnahme) werden nicht
verglichen. Beim ersten Mal wird jedes Foto einmal gelesen, das dauert bei vielen Fotos einige Minuten;
die Abdrücke merkt sich die App. Verglichen wird dabei das Aussehen, nicht das Motiv.

Im selben Lauf sucht die App nach Fotos mit gleichem Motiv: dieselbe Szene oder Sache, auch aus
anderem Winkel oder mit anderem Ausschnitt. Dafür beschreibt ein kleines Bildmodell (MobileNet V3 small,
gut 4 MB, über MediaPipe) jedes Foto mit 1024 Zahlen; ähneln sich zwei Beschreibungen zu mindestens
75 % (Kosinus) und liegen die Aufnahmen höchstens 20 Minuten auseinander, landen die Fotos in einer
Gruppe. Das Modell steckt in der App, die Erkennung läuft komplett auf dem Gerät und ohne Internet.
Fotos, die schon bei den ähnlichen Fotos weg können, und eintönige Bilder bleiben außen vor.
Vorgeschlagen zum Behalten ist das schärfste Foto; was weg soll, wählt man je Gruppe per Häkchen
selbst aus, mindestens ein Foto bleibt immer. Beim ersten Mal wird dafür jedes Foto ein zweites Mal
gelesen, das Ergebnis merkt sich die App.

Das Modell stammt von Google (MediaPipe, Apache-2.0) und liegt unter
`app/src/main/assets/motiv/mobilenet_v3_small.tflite`
(SHA-256 `bbbb4c51a55a53905af1daec995ca1aae355046f8839bb8c9f5ce9271394bc40`, Quelle:
`storage.googleapis.com/mediapipe-models/image_embedder/mobilenet_v3_small/float32/latest/`).

Unscharfe Fotos sucht ein weiterer Knopf, nur im Kameraordner. Gemessen wird, wie steil die Kanten im Bild
sind; ein scharfes Motiv vor weichem Hintergrund gilt als scharf. Die drei Stufen der Empfindlichkeit sind an
Beispielbildern eingestellt, nicht an echten Handyfotos.

Große Videos (ab 50 MB) lassen sich in Full HD und H.265 umrechnen, direkt auf dem Gerät. Vorgeschlagen wird
nur, was mindestens 30 % und 20 MB spart; Zeitlupen bleiben außen vor. Kehraus muss dabei geöffnet bleiben. Erst
wenn das neue Video vollständig ist, kommt das Original in den Papierkorb.

Ebenfalls dort: Reste entfernter Apps – Ordner unter `Android/media`, deren App nicht mehr
installiert ist.

## Apps

Der Reiter *Apps* listet die installierten Apps mit Größe (App, Daten, Cache) und letzter Nutzung:
lange nicht genutzte Apps, die größten Caches und alle Apps nach Größe. Ein Tipp öffnet die
Systemseite der App mit „Cache leeren" und „Deinstallieren" – selbst kann die App fremde Apps weder
leeren noch entfernen. Sammeln sich mehr als 5 GB Cache an, erinnert die App höchstens einmal pro Woche daran. Nötig ist dafür einmalig der Nutzungsdatenzugriff in den Systemeinstellungen.

Ist der Schalter dort grau („eingeschränkte Einstellung"): unter *Einstellungen → Apps → Kehraus* oben
rechts auf die drei Punkte tippen und „Eingeschränkte Einstellungen zulassen" wählen. Android sperrt
solche Schalter bei Apps, die nicht aus einem Store kommen, zunächst.

## Geplant

- Fotos nach Thema sortieren (Essen, Tiere, Dokumente, Landschaft), mit Bildlabels auf dem Gerät
