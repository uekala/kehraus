package de.uekala.kehraus.core

import java.io.File
import kotlin.math.abs

/** Graustufenbild, zeilenweise, Werte 0 bis 255. */
class Gray(val width: Int, val height: Int, val pixels: IntArray) {
    init {
        require(width > 0 && height > 0 && pixels.size == width * height) { "Bildgröße passt nicht" }
    }

    operator fun get(x: Int, y: Int): Int = pixels[y * width + x]

    /** Im Uhrzeigersinn gedreht, wie es die EXIF-Angabe eines Fotos verlangt (0, 90, 180, 270). */
    fun rotated(degrees: Int): Gray = when (((degrees % 360) + 360) % 360) {
        90 -> Gray(height, width, IntArray(pixels.size) { i -> this[i / height, height - 1 - i % height] })
        180 -> Gray(width, height, IntArray(pixels.size) { i -> pixels[pixels.size - 1 - i] })
        270 -> Gray(height, width, IntArray(pixels.size) { i -> this[width - 1 - i / height, i % height] })
        else -> this
    }

    /** Verkleinert auf [w] × [h]; jeder neue Punkt ist der Mittelwert seines Feldes. */
    fun scaled(w: Int, h: Int): Gray {
        require(w in 1..width && h in 1..height) { "Nur verkleinern" }
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val y0 = y * height / h
            val y1 = (y + 1) * height / h
            for (x in 0 until w) {
                val x0 = x * width / w
                val x1 = (x + 1) * width / w
                var sum = 0L
                for (yy in y0 until y1) for (xx in x0 until x1) sum += this[xx, yy]
                out[y * w + x] = (sum / ((y1 - y0) * (x1 - x0))).toInt()
            }
        }
        return Gray(w, h, out)
    }
}

/**
 * Abdruck eines Fotos: 128 Bit, die beschreiben, wo es von links nach rechts und von oben nach unten heller
 * wird. Fast gleiche Bilder unterscheiden sich in wenigen Bits, verschiedene in etwa der Hälfte.
 * [flat] heißt: zu wenig Helligkeitsunterschiede (Wand, Himmel, Nachtaufnahme) – der Abdruck taugt nicht zum Vergleichen.
 */
data class PhotoPrint(
    val path: String,
    val modified: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    val across: Long,
    val down: Long,
    val sharpness: Int,
    val flat: Boolean,
) {
    val name: String get() = path.substringAfterLast('/')
    val parent: String get() = path.substringBeforeLast('/', "")
    val pixels: Long get() = width.toLong() * height
}

/** Fotos, die sich ähnlich sehen: [keep] ist das beste, [others] können weg – beste zuerst. */
data class SimilarGroup(val keep: PhotoPrint, val others: List<PhotoPrint>) {
    val bytes: Long get() = others.sumOf { it.size }

    /**
     * Die Gruppe ohne die Fotos unter [gone] und ohne inzwischen Geschütztes unter denen, die weg können.
     * Null, wenn danach nichts mehr weg kann.
     */
    fun without(gone: Set<String>, protection: Protection = Protection()): SimilarGroup? {
        val left = (listOf(keep) + others).filter { it.path !in gone }
        val rest = left.drop(1).filter { !protection.covers(File(it.path)) }
        return if (rest.isEmpty()) null else SimilarGroup(left.first(), rest)
    }
}

/** Merkt sich die Abdrücke, damit jedes Foto nur einmal gelesen werden muss. */
class PrintCache(private val file: File) {
    fun load(): Map<String, PhotoPrint> =
        if (!file.isFile) emptyMap()
        else file.readLines(Charsets.UTF_8).mapNotNull(::parse).associateBy { it.path }

    fun add(prints: List<PhotoPrint>) {
        if (prints.isEmpty()) return
        file.parentFile?.mkdirs()
        file.appendText(prints.joinToString("") { line(it) }, Charsets.UTF_8)
    }

    /** Schreibt die Datei neu, nur mit [prints] – so verschwinden Einträge gelöschter Fotos. */
    fun replace(prints: List<PhotoPrint>) {
        file.parentFile?.mkdirs()
        val fresh = File(file.path + ".neu")
        fresh.writeText(prints.joinToString("") { line(it) }, Charsets.UTF_8)
        if (!fresh.renameTo(file)) {
            file.delete()
            fresh.renameTo(file)
        }
    }

    private fun line(p: PhotoPrint): String = listOf(
        p.modified, p.size, p.width, p.height, java.lang.Long.toHexString(p.across), java.lang.Long.toHexString(p.down),
        p.sharpness, if (p.flat) 1 else 0, p.path,
    ).joinToString("\t") + "\n"

    private fun parse(line: String): PhotoPrint? {
        val p = line.split('\t')
        if (p.size != 9) return null
        return try {
            PhotoPrint(
                path = p[8], modified = p[0].toLong(), size = p[1].toLong(), width = p[2].toInt(), height = p[3].toInt(),
                across = java.lang.Long.parseUnsignedLong(p[4], 16), down = java.lang.Long.parseUnsignedLong(p[5], 16),
                sharpness = p[6].toInt(), flat = p[7] == "1",
            )
        } catch (e: NumberFormatException) {
            null
        }
    }
}

/** Findet Fotos, die sich ähnlich sehen: Serienbilder und dasselbe Bild in anderer Größe oder Qualität. */
object Similar {
    /** Kantenlänge, auf die ein Foto vor dem Vergleich gebracht wird. */
    const val SIDE = 128

    /** So viele der 128 Bits dürfen abweichen, damit zwei Fotos überall auf dem Gerät als gleich gelten. */
    const val NEAR = 10

    /** Großzügiger für Serien: Fotos aus demselben Ordner, höchstens [BURST_MS] auseinander. */
    const val BURST = 24
    const val BURST_MS = 2 * 60 * 1000L

    /** Hell und Dunkel liegen im verkleinerten Bild weniger als so weit auseinander: zu eintönig. */
    private const val MIN_CONTRAST = 30
    private const val MIN_SIZE = 20 * 1024L
    private val EXT = setOf("jpg", "jpeg", "png", "webp", "heic", "heif")

    /**
     * Welche Dateien verglichen werden: Fotos an denselben Orten wie bei den exakten Duplikaten. Screenshots
     * und einsortierte Belege bleiben außen vor – sie sehen sich ähnlich, ohne dasselbe zu zeigen.
     */
    fun candidates(files: List<FileInfo>, root: String): List<FileInfo> = files.filter { f ->
        val rel = f.path.removePrefix(root).trimStart('/')
        val low = rel.lowercase()
        f.size >= MIN_SIZE && Rules.extensionOf(f.name) in EXT && '\t' !in f.path && '\n' !in f.path &&
            Duplicates.eligible(rel) && "screenshot" !in low && "/whatsapp stickers/" !in "/$low" &&
            !rel.startsWith(Documents.TARGET + "/")
    }

    /** Abdruck aus dem auf [SIDE] × [SIDE] gebrachten, richtig herum gedrehten Bild; [width] und [height] sind die des Fotos. */
    fun print(file: FileInfo, image: Gray, width: Int, height: Int): PhotoPrint {
        val wide = image.scaled(9, 8)
        val tall = image.scaled(8, 9)
        var across = 0L
        for (y in 0 until 8) for (x in 0 until 8) across = (across shl 1) or (if (wide[x, y] < wide[x + 1, y]) 1L else 0L)
        var down = 0L
        for (y in 0 until 8) for (x in 0 until 8) down = (down shl 1) or (if (tall[x, y] < tall[x, y + 1]) 1L else 0L)
        val contrast = wide.pixels.max() - wide.pixels.min()
        return PhotoPrint(file.path, file.modified, file.size, width, height, across, down, sharpness(image), contrast < MIN_CONTRAST)
    }

    /** Wie stark sich benachbarte Punkte unterscheiden: Je größer, desto schärfer. Nur unter ähnlichen Fotos vergleichbar. */
    fun sharpness(image: Gray): Int {
        if (image.width < 3 || image.height < 3) return 0
        var sum = 0L
        var squares = 0L
        var n = 0
        for (y in 1 until image.height - 1) for (x in 1 until image.width - 1) {
            val v = 4L * image[x, y] - image[x - 1, y] - image[x + 1, y] - image[x, y - 1] - image[x, y + 1]
            sum += v
            squares += v * v
            n++
        }
        val mean = sum.toDouble() / n
        return (squares.toDouble() / n - mean * mean).toInt()
    }

    fun distance(a: PhotoPrint, b: PhotoPrint): Int =
        java.lang.Long.bitCount(a.across xor b.across) + java.lang.Long.bitCount(a.down xor b.down)

    private fun alike(a: PhotoPrint, b: PhotoPrint): Boolean {
        val d = distance(a, b)
        if (d > BURST) return false
        // Gleiches Seitenverhältnis (auf 10 %): Hoch- und Querformat zeigen nie dasselbe Bild.
        val ra = a.width.toLong() * b.height
        val rb = b.width.toLong() * a.height
        if (abs(ra - rb) * 10 > maxOf(ra, rb)) return false
        return d <= NEAR || (a.parent == b.parent && abs(a.modified - b.modified) <= BURST_MS)
    }

    /**
     * Bildet Gruppen ähnlicher Fotos, die mit dem meisten einsparbaren Platz zuerst. Es bleibt das Foto mit der
     * höchsten Auflösung, bei gleicher Auflösung das schärfste. Was auf der Schutzliste steht, kann das Foto
     * sein, das bleibt, aber nie eines, das weg kann.
     */
    fun find(
        prints: List<PhotoPrint>,
        root: String,
        protection: Protection = Protection(),
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<SimilarGroup> {
        val usable = prints.filter { !it.flat && it.width > 0 && it.height > 0 }.sortedBy { it.path }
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
            for (j in i + 1 until usable.size) {
                if (alike(a, usable[j])) {
                    val ri = rootOf(i)
                    val rj = rootOf(j)
                    if (ri != rj) parent[rj] = ri
                }
            }
            if (i % 200 == 0) onProgress(i, usable.size)
        }
        onProgress(usable.size, usable.size)
        val best = compareByDescending<PhotoPrint> { it.pixels }.thenByDescending { it.sharpness }
            .thenBy { Duplicates.rank(it.path.removePrefix(root).trimStart('/')) }.thenBy { it.modified }.thenBy { it.path }
        return usable.indices.groupBy { rootOf(it) }.values.filter { it.size > 1 }.mapNotNull { members ->
            val sorted = members.map { usable[it] }.sortedWith(best)
            val others = sorted.drop(1).filter { !protection.covers(File(it.path)) }
            if (others.isEmpty()) null else SimilarGroup(sorted.first(), others)
        }.sortedWith(compareByDescending<SimilarGroup> { it.bytes }.thenBy { it.keep.path })
    }
}
