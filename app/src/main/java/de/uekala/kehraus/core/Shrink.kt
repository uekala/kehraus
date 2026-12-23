package de.uekala.kehraus.core

import java.io.File

/** Was über ein Video bekannt ist; [captureFps] ist bei Zeitlupen höher als [fps]. */
data class VideoInfo(
    val path: String,
    val size: Long,
    val modified: Long,
    val width: Int,
    val height: Int,
    val fps: Double,
    val captureFps: Double,
    val durationMs: Long,
) {
    val name: String get() = path.substringAfterLast('/')
}

/** Vorschlag zum Verkleinern: Zielgröße des Bildes, Datenrate und geschätzte neue Dateigröße. */
data class ShrinkPlan(val video: VideoInfo, val shortSide: Int, val bitrate: Int, val estimate: Long) {
    val saves: Long get() = video.size - estimate
}

object Shrink {
    const val MIN_SIZE = 50 * Rules.MB
    private const val SHORT_SIDE = 1080
    private const val AUDIO = 256_000
    private val BASES = listOf("DCIM/", "Movies/", "Pictures/")

    fun candidates(files: List<FileInfo>, root: String, protection: Protection = Protection()): List<FileInfo> =
        files.filter { f ->
            val rel = f.path.removePrefix(root).trimStart('/')
            f.size >= MIN_SIZE && Rules.kindOf(f.name) == Kind.VIDEO && BASES.any { rel.startsWith(it) } &&
                rel.split('/').none { it.startsWith(".") } && !protection.covers(File(f.path))
        }

    /** Null, wenn sich das Verkleinern nicht lohnt oder Schaden anrichten könnte (Zeitlupen). */
    fun plan(v: VideoInfo): ShrinkPlan? {
        if (v.width <= 0 || v.height <= 0 || v.durationMs < 1000) return null
        if (v.fps > 70 || v.captureFps > 70) return null
        val short = minOf(v.width, v.height)
        val target = minOf(short, SHORT_SIDE)
        val scale = target.toDouble() / short
        val fps = if (v.fps in 1.0..70.0) v.fps else 30.0
        // Rund 0,1 Bit je Bildpunkt reicht für H.265; Bilder über 30 je Sekunde ähneln sich und zählen halb.
        val counted = if (fps > 30) 30 + (fps - 30) / 2 else fps
        val bitrate = (v.width * scale * v.height * scale * counted * 0.1).toInt().coerceAtLeast(2_000_000)
        val estimate = (bitrate + AUDIO).toLong() * v.durationMs / 8000
        val plan = ShrinkPlan(v, target, bitrate, estimate)
        return if (estimate < v.size * 7 / 10 && plan.saves >= 20 * Rules.MB) plan else null
    }

    /** Ob das Ergebnis vollständig ist und sich gelohnt hat. */
    fun good(original: VideoInfo, durationMs: Long, size: Long): Boolean =
        size > 0 && size < original.size * 9 / 10 && Math.abs(durationMs - original.durationMs) <= 1000

    /**
     * Legt das Original in den Papierkorb und [small] an seinen Platz. Klappt das nicht, kommt das Original
     * zurück und das Ergebnis ist null.
     */
    fun swap(trash: Trash, original: File, small: File, rule: String, now: Long): File? {
        small.setLastModified(original.lastModified())
        val entry = trash.add(original, rule, now) ?: return null
        val target = Journal.free(File(original.parentFile, original.nameWithoutExtension + ".mp4"))
        if (small.renameTo(target)) return target
        trash.restore(entry.id)
        return null
    }
}
