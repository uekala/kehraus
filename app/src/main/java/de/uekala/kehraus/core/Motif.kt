package de.uekala.kehraus.core

import java.io.File
import java.util.Base64
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Was ein Bildmodell auf einem Foto sieht, als Zahlenreihe ([vector], je Zahl ein Byte). Fotos derselben
 * Szene haben ähnliche Reihen, auch aus anderem Winkel oder mit anderem Ausschnitt.
 */
class MotifPrint(val path: String, val modified: Long, val size: Long, val vector: ByteArray)

/** Merkt sich die Motiv-Reihen, damit jedes Foto nur einmal durch das Bildmodell muss. */
class MotifCache(private val file: File) {
    fun load(): Map<String, MotifPrint> =
        if (!file.isFile) emptyMap()
        else file.readLines(Charsets.UTF_8).mapNotNull(::parse).associateBy { it.path }

    fun add(motifs: List<MotifPrint>) {
        if (motifs.isEmpty()) return
        file.parentFile?.mkdirs()
        file.appendText(motifs.joinToString("") { line(it) }, Charsets.UTF_8)
    }

    /** Schreibt die Datei neu, nur mit [motifs] – so verschwinden Einträge gelöschter Fotos. */
    fun replace(motifs: List<MotifPrint>) {
        file.parentFile?.mkdirs()
        val fresh = File(file.path + ".neu")
        fresh.writeText(motifs.joinToString("") { line(it) }, Charsets.UTF_8)
        if (!fresh.renameTo(file)) {
            file.delete()
            fresh.renameTo(file)
        }
    }

    private fun line(m: MotifPrint): String =
        listOf(m.modified, m.size, Base64.getEncoder().encodeToString(m.vector), m.path).joinToString("\t") + "\n"

    private fun parse(line: String): MotifPrint? {
        val p = line.split('\t')
        if (p.size != 4) return null
        return try {
            val vector = Base64.getDecoder().decode(p[2])
            if (vector.isEmpty()) null else MotifPrint(p[3], p[0].toLong(), p[1].toLong(), vector)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}

/**
 * Findet Fotos mit gleichem Motiv: dieselbe Szene oder Sache, auch aus anderem Winkel. Verglichen werden nur
 * Fotos, die kurz nacheinander entstanden sind – so landen nicht alle Strandfotos aus zehn Jahren in einer Gruppe.
 */
object Motifs {
    /** Ab dieser Ähnlichkeit (Kosinus, 1 = gleich) zeigen zwei Fotos dasselbe Motiv. */
    const val SAME = 0.75

    /** Höchstens so weit auseinander aufgenommen. */
    const val WINDOW_MS = 20 * 60 * 1000L

    /** Ähnlichkeit zweier Motiv-Reihen: 1 heißt gleich, um 0 heißt nichts gemeinsam. */
    fun similarity(a: ByteArray, b: ByteArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var dot = 0L
        var na = 0L
        var nb = 0L
        for (i in a.indices) {
            val x = a[i].toLong()
            val y = b[i].toLong()
            dot += x * y
            na += x * x
            nb += y * y
        }
        if (na == 0L || nb == 0L) return 0.0
        return dot / (sqrt(na.toDouble()) * sqrt(nb.toDouble()))
    }

    /**
     * Bildet Gruppen von Fotos mit gleichem Motiv, die mit dem meisten einsparbaren Platz zuerst. Vorgeschlagen
     * zum Behalten wird das schärfste Foto, bei gleicher Schärfe das mit der höchsten Auflösung – das ist nur ein
     * Vorschlag, ausgesucht wird in der Gruppe. [prints] liefern Schärfe und Größe; Fotos ohne Abdruck oder mit
     * eintönigem Abdruck bleiben außen vor. Fotos unter [skip] (schon bei den ähnlichen Fotos) ebenso.
     */
    fun find(
        motifs: List<MotifPrint>,
        prints: List<PhotoPrint>,
        root: String,
        protection: Protection = Protection(),
        skip: Set<String> = emptySet(),
    ): List<SimilarGroup> {
        val byPath = prints.associateBy { it.path }
        val usable = motifs.filter { m ->
            val p = byPath[m.path]
            m.path !in skip && p != null && !p.flat && p.width > 0 && p.height > 0
        }.sortedWith(compareBy<MotifPrint> { it.modified }.thenBy { it.path })
        val parent = IntArray(usable.size) { it }
        fun rootOf(i: Int): Int {
            var r = i
            while (parent[r] != r) r = parent[r]
            var c = i
            while (parent[c] != r) {
                val next = parent[c]
                parent[c] = r
                c = next
            }
            return r
        }
        for (i in usable.indices) {
            val a = usable[i]
            var j = i + 1
            while (j < usable.size && abs(usable[j].modified - a.modified) <= WINDOW_MS) {
                if (similarity(a.vector, usable[j].vector) >= SAME) {
                    val ri = rootOf(i)
                    val rj = rootOf(j)
                    if (ri != rj) parent[rj] = ri
                }
                j++
            }
        }
        val best = compareByDescending<PhotoPrint> { it.sharpness }.thenByDescending { it.pixels }
            .thenBy { Duplicates.rank(it.path.removePrefix(root).trimStart('/')) }.thenBy { it.modified }.thenBy { it.path }
        return usable.indices.groupBy { rootOf(it) }.values.filter { it.size > 1 }.mapNotNull { members ->
            val sorted = members.map { byPath.getValue(usable[it].path) }.sortedWith(best)
            val others = sorted.drop(1).filter { !protection.covers(File(it.path)) }
            if (others.isEmpty()) null else SimilarGroup(sorted.first(), others)
        }.sortedWith(compareByDescending<SimilarGroup> { it.bytes }.thenBy { it.keep.path })
    }
}
