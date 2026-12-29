package de.uekala.kehraus.data

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import de.uekala.kehraus.core.Engine
import de.uekala.kehraus.core.HashCache
import de.uekala.kehraus.core.History
import de.uekala.kehraus.core.Trash
import java.io.File

data class StorageInfo(val free: Long, val total: Long) {
    /** Weniger als ein Zehntel frei. */
    val low: Boolean get() = total > 0 && free < total / 10
}

/** Zugang zum Gerätespeicher. */
object Storage {
    val root: File get() = Environment.getExternalStorageDirectory()

    fun trash(): Trash = Trash(File(root, "Kehraus/Papierkorb"))
    fun engine(ctx: Context): Engine = Engine(root, trash(), hashCache(ctx))

    fun history(ctx: Context): History = History(File(ctx.filesDir, "verlauf.tsv"))

    /** Merkt sich, was beim Sortieren der Downloads wohin verschoben wurde. */
    fun sortJournal(ctx: Context): File = File(ctx.filesDir, "sortierung.tsv")
    fun screenshotJournal(ctx: Context): File = File(ctx.filesDir, "screenshots-monate.tsv")
    fun docJournal(ctx: Context): File = File(ctx.filesDir, "dokumente.tsv")

    /** Welche Fotos die Texterkennung schon gesehen hat und was dabei herauskam. */
    fun docCache(ctx: Context): File = File(ctx.filesDir, "texterkennung.tsv")

    /** Abdrücke der Fotos für den Vergleich ähnlicher Bilder. Die Zahl steigt, wenn sich die Berechnung ändert. */
    fun printCache(ctx: Context): File = File(ctx.filesDir, "fotoabdruecke-1.tsv")

    /** Prüfsummen für die Duplikat-Suche, nur zum Anzeigen und Zählen. */
    fun hashCache(ctx: Context): HashCache = HashCache(File(ctx.filesDir, "pruefsummen-1.tsv"))

    /** Motiv-Reihen des Bildmodells; neue Datei, wenn sich das Modell ändert. */
    fun motifCache(ctx: Context): File = File(ctx.filesDir, "motive-mobilenet-v3-small-1.tsv")

    /** Erkannter Text der einsortierten Belege, für die Suche. */
    fun docTexts(ctx: Context): File = File(ctx.filesDir, "belegtexte.tsv")

    /** Wie voll Ordner und Apps an den letzten Tagen waren. */
    fun snapshots(ctx: Context): File = File(ctx.filesDir, "staende.tsv")

    /** Beim Durchsehen behaltene Fotos. */
    fun reviewed(ctx: Context): File = File(ctx.filesDir, "durchgesehen.tsv")

    /** Schärfe-Messwerte der Kamerafotos. Die Zahl steigt, wenn sich die Messung ändert. */
    fun sharpCache(ctx: Context): File = File(ctx.filesDir, "schaerfe-1.tsv")

    /** Halbfertige Videos; im Papierkorb-Ordner, weil den keine Regel und keine Analyse betritt. */
    val workDir: File get() = File(root, "Kehraus/Papierkorb/arbeit")

    /** Pfad ohne den Gerätespeicher davor, zur Anzeige. */
    fun relative(path: String): String = path.removePrefix(root.absolutePath).trimStart('/').ifEmpty { "Gerätespeicher" }

    fun hasAccess(): Boolean = Environment.isExternalStorageManager()

    /** Öffnet die Systemseite „Zugriff auf alle Dateien" für diese App. */
    fun openAccessSettings(ctx: Context) {
        val forApp = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
        val general = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        runCatching { ctx.startActivity(forApp) }.onFailure { runCatching { ctx.startActivity(general) } }
    }

    fun info(): StorageInfo? = runCatching {
        val s = StatFs(root.path)
        StorageInfo(s.availableBytes, s.totalBytes)
    }.getOrNull()

    /** Sagt der Mediathek des Geräts, dass sich an diesen Pfaden etwas geändert hat. */
    fun rescan(ctx: Context, paths: List<String>) {
        if (paths.isEmpty()) return
        runCatching { MediaScannerConnection.scanFile(ctx.applicationContext, paths.toTypedArray(), null, null) }
    }
}
