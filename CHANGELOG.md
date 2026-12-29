# Änderungen

## 0.7.1

- Duplikate: Kopien wandern nur noch in den Papierkorb, wenn das Original noch da ist. Vor dem Verschieben vergleicht die App den Inhalt neu; bisher konnten Original und Kopie beide im Papierkorb landen, wenn das Original nach der Analyse weggeräumt wurde
- „Zurücknehmen“: Liegt am alten Platz schon eine gleichnamige Datei, bleibt die einsortierte liegen und lässt sich später noch zurücklegen. Die Meldung sagt, wie viele das sind
- Sortieren: Bricht ein Lauf mittendrin ab, lässt sich trotzdem alles zurücknehmen
- Duplikat-Regel: Unveränderte Dateien liest die App nicht mehr bei jedem Öffnen neu. Das spart Akku und Wartezeit

## 0.7.0

- Analyse: gleiches Motiv – Fotos derselben Szene oder Sache, auch aus anderem Winkel, die höchstens 20 Minuten auseinander aufgenommen sind, erscheinen als eigene Gruppen unter den ähnlichen Fotos. Erkannt werden sie von einem kleinen Bildmodell (MobileNet V3), das in der App steckt und ohne Internet läuft. Vorgeschlagen zum Behalten ist das schärfste Foto; was weg soll, wählt man je Gruppe per Häkchen selbst aus, mindestens ein Foto bleibt immer
- „Ähnliche Fotos suchen“ sucht danach gleich mit; beim ersten Mal wird dafür jedes Foto ein zweites Mal gelesen, das Ergebnis merkt sich die App

## 0.6.0

- Fotos durchsehen: Kamerafotos Monat für Monat wischen – links weg, rechts behalten. Verschoben wird erst nach der Zusammenfassung am Ende; Behaltenes kommt nicht noch einmal
- Neu dazugekommen: Die Übersicht zeigt, welche Ordner und Apps in der letzten Woche gewachsen sind
- Belege durchsuchen: nach Laden, Betrag oder Stichwort im erkannten Text. „Kein Beleg“ legt ein falsch erkanntes Foto einzeln zurück
- Analyse: unscharfe Kamerafotos finden, Empfindlichkeit in drei Stufen
- Analyse: große Videos auf dem Handy in Full HD und H.265 umrechnen; das Original kommt in den Papierkorb, Aufnahmedatum bleibt

## 0.5.0

- Regeln: Treffer einzeln auswählen – „Auswählen“ zeigt jetzt alle Dateien einer Regel, nicht nur die 200 größten; angehakte wandern in den Papierkorb oder werden geschützt bzw. behalten
- Dateien öffnen: Videos, PDFs und andere Dateien lassen sich aus der Trefferliste, der Analyse und dem Papierkorb heraus in der passenden App ansehen
- „Zurücknehmen“ hält: Zurückgelegte Dateien räumt der nächste tägliche Lauf nicht wieder weg. Erst wer die Sortierung aus- und wieder einschaltet, lässt sie neu einsortieren
- Übersicht: „Sortieren ist aus“ erscheint nur noch, wenn wirklich jede Sortierung aus ist
- Übersicht und Erinnerung: Dateien, die mehrere Regeln finden, zählen in der Summe nur einmal
- Verlauf: Screenshots und Belege stehen unter eigenem Namen statt unter „Downloads sortiert“

## 0.3.0

- Helles Farbschema: Die App folgt der Systemeinstellung (hell oder dunkel).
- Der Knopf „Weg“ heißt jetzt „In den Papierkorb“ (Duplikate, ähnliche Fotos, Reste gelöschter Apps). Rückgängig bleibt wie bisher.
- Fehlermeldungen sagen ohne Systemtext, was schiefging und was hilft.
- Antippbare Zeilen in Ordner-, Datei- und App-Listen sind höher und leichter zu treffen; kleine Beschriftungen sind etwas größer.
- Analyse: ähnliche Fotos – Serienbilder und fast gleiche Bilder (etwa dasselbe Foto aus Kamera und WhatsApp) erscheinen als Gruppen mit Vorschaubildern; es bleibt das Foto mit der höchsten Auflösung, bei gleicher Auflösung das schärfste
- Rückfrage „Alles Empfohlene verschieben?“: Der Hinweis nannte eine Frist, nach der der Papierkorb löscht. Die gibt es nicht – er löscht nur beim Leeren, wie überall sonst in der App steht
- „Rückgängig“ in der Meldung, nachdem Regeln, Duplikate oder einzelne Dateien in den Papierkorb gewandert sind
- Rückfrage vor „Endgültig löschen“ einer einzelnen Datei
- Zurück-Taste führt aus jedem Reiter erst zur Übersicht; im Ordner-Browser der Analyse geht sie erst einen Ordner hoch
- Schmaler Ladebalken oben, solange etwas läuft
- Zähler am Reiter „Papierkorb“
- Schalter: die ganze Zeile ist antippbar; −/+ größer und mit Beschriftung für TalkBack
- Übersicht: „Alles Empfohlene in den Papierkorb“ mit Rückfrage und Rückgängig – kein Umweg mehr über „Regeln“
- Übersicht: doppelte Dateien aus der letzten Analyse erscheinen als Empfehlung, auch wenn die Duplikat-Regel aus ist
- Übersicht kürzer: „Automatik“ steht jetzt oben bei „Regeln“, der Verlauf im Papierkorb
- Passendere Symbole: Liste für „Regeln“, Raster für „Apps“

## 0.2.0

- Neuer Signaturschlüssel mit Schlüsselrotation: Das Update installiert sich über die vorhandene App, Einstellungen und Verlauf bleiben; ab Android 13 gilt danach nur noch der neue Schlüssel
- Releases nur noch gezielt (Tag `mobile-vX.Y.Z`) statt bei jedem Push; Updates am einfachsten über Obtainium
- Testversion „Kehraus Test“ (`de.uekala.kehraus.test`) läuft neben der echten App

## 0.1

- Regeln für Screenshots, WhatsApp-Medien, Downloads und große Videos, jeweils mit Vorschau
- Papierkorb mit Frist, Zurücklegen und endgültigem Löschen
- Täglicher Lauf im Hintergrund, Meldung nach dem Aufräumen
- Weitere Regeln: WhatsApp (gesendete Kopien, Sprachnachrichten, Dokumente), Telegram, Installationsdateien
- Leere Ordner entfernen
- Schutzliste für Ordner und einzelne Dateien
- Notbremse bei ungewöhnlich großen Mengen, Verlauf, Hinweis bei knappem Speicher
- Analyse: Speicher nach Dateiart und Ordner, größte Dateien, exakte Duplikate
- Papierkorb nach Zeitpunkt und Name sortiert
- Apps: Größe, Cache und letzte Nutzung; lange nicht genutzte Apps als Vorschlag
- Downloads nach Art in Unterordner sortieren, mit Zurücknehmen
- Installationsdateien werden im ganzen Gerätespeicher gefunden
- Apps-Reiter: Vorschlag ohne vorinstallierte Apps, größter Cache zuerst
- Reste entfernter Apps in der Analyse
- Erinnerung bei viel App-Cache, Cache-Summe auf der Übersicht
- Exakte Duplikate als eigene Regel für den täglichen Lauf
- Apps: eigene Liste für Apps mit vielen Daten außerhalb des Caches
- Nichts wird mehr von selbst gelöscht: Regeln empfehlen nur noch, verschoben wird erst nach Bestätigung je Regel
- Der Papierkorb löscht nie von selbst, die Frist entfällt; Erinnerung ab 1 GB im Papierkorb
- Übersicht mit Empfehlungen; „Jetzt sortieren und prüfen“ statt „Jetzt aufräumen“
- Eigenes Logo (Besen mit Funkeln), mit einfarbiger Fassung für Themen-Symbole
- Screenshots nach Monat in Unterordner sortieren, mit Zurücknehmen
- Belege und Dokumente per Texterkennung auf dem Gerät erkennen und nach Pictures/Dokumente sortieren, mit Zurücknehmen
- WhatsApp-Bilder per „Behalten“ in ein eigenes Album legen; Vorschaubilder in der Trefferliste
