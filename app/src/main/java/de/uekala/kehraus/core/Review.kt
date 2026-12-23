package de.uekala.kehraus.core

import java.io.File
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** Ein Monat Kamerafotos und -videos: [open] ist noch nicht durchgesehen, älteste zuerst. */
data class ReviewMonth(val month: YearMonth, val open: List<Hit>, val total: Int)

/** Fotos Monat für Monat durchsehen: behalten oder in den Papierkorb. */
object Review {
    const val BASE = "DCIM"
    private val SKIP = setOf("Screenshots", "Screen recordings")

    /** Alle Monate mit Kamerafotos, neuester zuerst. Geschütztes fragt die Durchsicht nicht ab. */
    fun months(
        root: File,
        reviewed: Map<String, Long>,
        protection: Protection = Protection(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<ReviewMonth> {
        val base = File(root, BASE)
        if (!base.isDirectory || protection.coversFolder(base)) return emptyList()
        return base.walkTopDown()
            .onEnter { d -> d == base || (!d.name.startsWith(".") && d.name !in SKIP && d.absolutePath !in protection.folders) }
            .filter { it.isFile && !it.name.startsWith(".") && Rules.kindOf(it.name) in setOf(Kind.IMAGE, Kind.VIDEO) }
            .filter { it.absolutePath !in protection.files && '\t' !in it.path && '\n' !in it.path }
            .map { Hit(it, it.length(), it.lastModified()) }
            .filter { it.modified > 0 }
            .groupBy { YearMonth.from(Instant.ofEpochMilli(it.modified).atZone(zone)) }
            .map { (month, all) ->
                ReviewMonth(month, all.filter { reviewed[it.file.absolutePath] != it.modified }.sortedBy { it.modified }, all.size)
            }
            .sortedByDescending { it.month }
    }
}

/** Merkt sich, welche Fotos der Nutzer beim Durchsehen behalten hat. */
class ReviewedStore(private val file: File) {
    fun load(): Map<String, Long> =
        if (!file.isFile) emptyMap()
        else file.readLines(Charsets.UTF_8).mapNotNull { line ->
            val p = line.split('\t')
            val modified = p[0].toLongOrNull()
            if (p.size == 2 && modified != null) p[1] to modified else null
        }.toMap()

    fun add(hits: List<Hit>) {
        if (hits.isEmpty()) return
        file.parentFile?.mkdirs()
        file.appendText(hits.joinToString("") { "${it.modified}\t${it.file.absolutePath}\n" }, Charsets.UTF_8)
    }
}
