package de.uekala.kehraus.core

import java.io.File

/** Wie scharf ein Foto ist. [score] ist höher, je schärfer; [flat] heißt: zu wenig Kontrast für ein Urteil. */
data class SharpScore(val path: String, val modified: Long, val size: Long, val score: Int, val flat: Boolean)

/** Findet unscharfe Fotos: Kanten eines scharfen Bildes sind steil, die eines unscharfen weich. */
object Blur {
    /** Längste Seite, auf die ein Foto vor dem Messen verkleinert wird. */
    const val SIDE = 800
    private const val TILES = 4
    private const val MIN_CONTRAST = 12.0

    /**
     * Empfindlichkeit. An Beispielbildern mit künstlicher Unschärfe eingestellt (scharfe Fotos liegen dort
     * über 200), nicht an echten Handyfotos – deshalb umschaltbar.
     */
    enum class Level(val title: String, val below: Int) {
        STRICT("nur deutlich", 25), NORMAL("mittel", 60), LOOSE("auch leicht", 150)
    }

    /**
     * Misst die Kantenstärke in 16 Feldern und nimmt das zweitbeste. So gilt ein Porträt mit weichem
     * Hintergrund nicht als unscharf, und ein einzelnes Feld (Schrift, Datumsstempel) rettet kein verwackeltes Foto.
     */
    fun score(image: Gray): Int {
        if (image.width < TILES * 3 || image.height < TILES * 3) return 0
        val tiles = ArrayList<Double>()
        for (ty in 0 until TILES) for (tx in 0 until TILES) {
            val x0 = maxOf(1, tx * image.width / TILES)
            val x1 = minOf(image.width - 1, (tx + 1) * image.width / TILES)
            val y0 = maxOf(1, ty * image.height / TILES)
            val y1 = minOf(image.height - 1, (ty + 1) * image.height / TILES)
            var sum = 0L
            var squares = 0L
            for (y in y0 until y1) for (x in x0 until x1) {
                val l = image[x - 1, y] + image[x + 1, y] + image[x, y - 1] + image[x, y + 1] - 4 * image[x, y]
                sum += l
                squares += l.toLong() * l
            }
            val n = ((x1 - x0) * (y1 - y0)).toDouble()
            tiles += squares / n - (sum / n) * (sum / n)
        }
        return tiles.sortedDescending()[1].toInt()
    }

    fun flat(image: Gray): Boolean {
        val mean = image.pixels.average()
        return Math.sqrt(image.pixels.sumOf { (it - mean) * (it - mean) } / image.pixels.size) < MIN_CONTRAST
    }

    /** Fotos aus dem Kameraordner; Bilder aus Chats sind oft schon vom Verkleinern weich. */
    fun candidates(files: List<FileInfo>, root: String): List<FileInfo> =
        Similar.candidates(files, root).filter { it.path.startsWith("$root/DCIM/") }

    /** Was unter der Schwelle liegt, unschärfstes zuerst. */
    fun find(scores: List<SharpScore>, level: Level, protection: Protection = Protection()): List<Hit> =
        scores.filter { !it.flat && it.score < level.below && !protection.covers(File(it.path)) }
            .sortedWith(compareBy<SharpScore> { it.score }.thenBy { it.path })
            .map { Hit(File(it.path), it.size, it.modified) }
}

/** Merkt sich die Messwerte, damit jedes Foto nur einmal gelesen werden muss. */
class SharpCache(private val file: File) {
    fun load(): Map<String, SharpScore> =
        if (!file.isFile) emptyMap()
        else file.readLines(Charsets.UTF_8).mapNotNull { line ->
            val p = line.split('\t')
            if (p.size != 5) return@mapNotNull null
            SharpScore(
                p[4], p[0].toLongOrNull() ?: return@mapNotNull null, p[1].toLongOrNull() ?: return@mapNotNull null,
                p[2].toIntOrNull() ?: return@mapNotNull null, p[3] == "1",
            )
        }.associateBy { it.path }

    fun add(scores: List<SharpScore>) {
        if (scores.isEmpty()) return
        file.parentFile?.mkdirs()
        file.appendText(
            scores.joinToString("") { "${it.modified}\t${it.size}\t${it.score}\t${if (it.flat) 1 else 0}\t${it.path}\n" },
            Charsets.UTF_8,
        )
    }
}
