package de.uekala.kehraus.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

data class Move(val from: String, val to: String)

/**
 * Sortiert lose Dateien im Download-Ordner nach Art in Unterordner. Gelöscht wird dabei nichts,
 * und jede Verschiebung steht in einer Liste, mit der sich die Sortierung zurücknehmen lässt.
 */
object DownloadSorter {
    const val BASE = "Download"

    /** Unterordner je Dateiart. Was in keine Art passt, bleibt liegen. */
    val BUCKETS: Map<Category, String> = mapOf(
        Category.DOCUMENT to "Dokumente",
        Category.IMAGE to "Bilder",
        Category.VIDEO to "Videos",
        Category.AUDIO to "Audio",
        Category.ARCHIVE to "Archive",
        Category.APK to "Installationsdateien",
    )

    /**
     * Was einsortiert würde: Dateien direkt im Download-Ordner, die seit [minAgeDays] Tagen nicht
     * geändert wurden. Frische Downloads bleiben liegen, weil die App, die sie geladen hat, sie
     * dort noch erwartet.
     */
    fun plan(root: File, now: Long, minAgeDays: Int = 7, protection: Protection = Protection()): List<Move> {
        val dir = File(root, BASE)
        if (!dir.isDirectory || protection.coversFolder(dir)) return emptyList()
        val cutoff = now - minAgeDays.coerceAtLeast(0) * Rules.DAY_MS
        return dir.listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith(".") && '\t' !in it.name && '\n' !in it.name }
            .filter { it.lastModified() in 1..cutoff && it.absolutePath !in protection.files }
            .mapNotNull { f ->
                val bucket = BUCKETS[Category.of(f.name)] ?: return@mapNotNull null
                Move(f.absolutePath, File(File(dir, bucket), f.name).absolutePath)
            }
            .sortedBy { it.from }
    }

    /** Führt die Verschiebungen aus und merkt sie sich zum Zurücknehmen. */
    fun apply(moves: List<Move>, journal: File): List<Move> = Journal.apply(moves, journal)

    fun pending(journal: File): Int = Journal.pending(journal)

    fun undo(journal: File): List<Move> = Journal.undo(journal)
}

/**
 * Verschiebungen mit Gedächtnis: Jede ausgeführte Verschiebung steht in einer kleinen Textdatei,
 * damit sie sich später geschlossen zurücknehmen lässt. Gelöscht wird hier nie etwas.
 */
object Journal {
    /** App und Hintergrundlauf dürfen sich beim Schreiben der Liste nicht in die Quere kommen. */
    private val LOCK = Any()

    /** Zurückgelegte Dateien mit ihrer Änderungszeit: Sie bleiben liegen, bis [forgetKept] die Liste verwirft. */
    private fun keptFile(journal: File) = File(journal.path + ".bleibt")

    private fun kept(journal: File): Map<String, Long> {
        val file = keptFile(journal)
        if (!file.isFile) return emptyMap()
        return file.readLines(Charsets.UTF_8).mapNotNull { line ->
            val p = line.split('\t')
            val modified = p[0].toLongOrNull()
            if (p.size == 2 && modified != null) p[1] to modified else null
        }.toMap()
    }

    /** [moves] ohne die Dateien, die der Nutzer schon einmal zurückgelegt hat. */
    fun open(moves: List<Move>, journal: File): List<Move> {
        val kept = kept(journal)
        return if (kept.isEmpty()) moves else moves.filter { kept[it.from] != File(it.from).lastModified() }
    }

    /** Zurückgelegtes darf wieder einsortiert werden. */
    fun forgetKept(journal: File) {
        keptFile(journal).delete()
    }

    /**
     * Führt die Verschiebungen aus und hängt sie an [journal] an. Liefert, was wirklich verschoben wurde.
     * Was der Nutzer zurückgelegt hat, bleibt liegen.
     *
     * Jede Zeile steht schon vor dem Verschieben in der Liste, zunächst als unbestätigt. Bricht der Lauf ab,
     * lässt sich trotzdem alles zurücklegen. Am Ende werden die Zeilen bestätigt und Fehlgeschlagenes gestrichen.
     */
    fun apply(moves: List<Move>, journal: File): List<Move> = synchronized(LOCK) {
        val todo = open(moves, journal)
        if (todo.isEmpty()) return emptyList()
        val before = read(journal)
        // Reste einer beim Abbruch nur halb geschriebenen Zeile entfernen, sonst klebte die nächste daran.
        if (journal.isFile && journal.length() > 0 && !journal.readText(Charsets.UTF_8).endsWith("\n")) save(before, journal)
        val done = ArrayList<Move>()
        var tried = false
        for (m in todo) {
            val from = File(m.from)
            if (!from.isFile) continue
            val target = free(File(m.to))
            target.parentFile?.mkdirs()
            val move = Move(m.from, target.absolutePath)
            try {
                append(Entry(move, from.lastModified(), from.length()), journal)
            } catch (e: IOException) {
                // Ohne Eintrag kein Verschieben. Schon Verschobenes steht in der Liste und wird gemeldet.
                if (done.isEmpty()) throw e
                break
            }
            tried = true
            if (from.renameTo(target)) done.add(move)
        }
        // Klappt das nicht, bleiben die unbestätigten Zeilen stehen; zurücklegen geht damit auch.
        if (tried) runCatching { save(before + done.map { Entry(it) }, journal) }
        done
    }

    /** Wie viele Verschiebungen sich zurücknehmen lassen. */
    fun pending(journal: File): Int = targets(journal).size

    /** Volle Pfade der einsortierten Dateien, die sich zurücklegen lassen. */
    fun targets(journal: File): Set<String> = read(journal).filter { it.inPlace() }.map { it.move.to }.toSet()

    /**
     * Legt alles zurück, was noch an seinem einsortierten Platz liegt. Dateien, die inzwischen
     * weiterbewegt oder gelöscht wurden, werden übersprungen. Leer gewordene Zielordner verschwinden.
     * Ist der alte Platz belegt, bleibt die Datei liegen und in der Liste, für einen späteren Versuch.
     * Zurückgelegtes merkt sich die Sortierung, sonst räumte es der nächste Lauf gleich wieder weg.
     * Mit [only] (volle Pfade am einsortierten Platz) nur diese Dateien; der Rest bleibt einsortiert.
     */
    fun undo(journal: File, only: Set<String>? = null): List<Move> = synchronized(LOCK) {
        val undone = ArrayList<Move>()
        val left = ArrayList<Entry>()
        for (e in read(journal).asReversed()) {
            if (only != null && e.move.to !in only) {
                left.add(e)
                continue
            }
            if (!e.inPlace()) continue
            val now = File(e.move.to)
            val back = File(e.move.from)
            if (back.exists()) {
                left.add(e)
                continue
            }
            back.parentFile?.mkdirs()
            if (now.renameTo(back)) {
                undone.add(e.move)
                now.parentFile?.let { if (it.list()?.isEmpty() == true) it.delete() }
            } else {
                left.add(e)
            }
        }
        if (undone.isNotEmpty()) {
            keptFile(journal).appendText(undone.joinToString("") { "${File(it.from).lastModified()}\t${it.from}\n" }, Charsets.UTF_8)
        }
        save(left.asReversed(), journal)
        undone
    }

    /**
     * Eine Zeile der Liste. [modified] und [size] stehen nur in unbestätigten Zeilen: Dort ist nicht sicher, ob
     * die Datei noch verschoben wurde, also muss die am Ziel wirklich dieselbe sein.
     */
    private data class Entry(val move: Move, val modified: Long? = null, val size: Long? = null) {
        fun inPlace(): Boolean {
            val f = File(move.to)
            return f.isFile && (modified == null || (f.lastModified() == modified && f.length() == size))
        }

        fun line(): String = "${move.from}\t${move.to}" + (if (modified == null) "" else "\t$modified\t$size") + "\n"
    }

    private fun read(journal: File): List<Entry> =
        if (!journal.isFile) emptyList()
        else journal.readLines(Charsets.UTF_8).mapNotNull { line ->
            val p = line.split('\t')
            when (p.size) {
                2 -> Entry(Move(p[0], p[1]))
                4 -> Entry(Move(p[0], p[1]), p[2].toLongOrNull() ?: return@mapNotNull null, p[3].toLongOrNull() ?: return@mapNotNull null)
                else -> null
            }
        }

    private fun append(entry: Entry, journal: File) {
        journal.parentFile?.mkdirs()
        FileOutputStream(journal, true).use { out ->
            out.write(entry.line().toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
    }

    private fun save(entries: List<Entry>, journal: File) {
        if (entries.isEmpty()) {
            journal.delete()
            return
        }
        val tmp = File(journal.path + ".neu")
        FileOutputStream(tmp).use { out ->
            out.write(entries.joinToString("") { it.line() }.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (!tmp.renameTo(journal)) throw IOException("Sortierliste konnte nicht geschrieben werden")
    }

    /** Liegt am Ziel schon etwas, bekommt die Datei eine Nummer: „a (2).pdf". */
    fun free(wanted: File): File {
        if (!wanted.exists()) return wanted
        val ext = wanted.extension.let { if (it.isEmpty()) "" else ".$it" }
        var n = 2
        while (true) {
            val candidate = File(wanted.parentFile, "${wanted.nameWithoutExtension} ($n)$ext")
            if (!candidate.exists()) return candidate
            n++
        }
    }
}
