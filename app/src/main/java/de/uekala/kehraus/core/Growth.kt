package de.uekala.kehraus.core

import java.io.File
import java.time.Instant
import java.time.ZoneId

/** Eine App in einem Stand: Paketname, Anzeigename und belegter Platz. */
data class AppSize(val pkg: String, val label: String, val bytes: Long)

/** Wie voll welcher Ordner und welche App zu einem Zeitpunkt war. */
data class Snapshot(val at: Long, val folders: Map<String, Long>, val apps: List<AppSize>)

/** Zuwachs eines Ordners oder einer App zwischen zwei Ständen. */
data class Grown(val name: String, val isApp: Boolean, val before: Long, val now: Long) {
    val bytes: Long get() = now - before
}

/** Was seit [since] dazugekommen ist, größter Zuwachs zuerst. */
data class GrowthReport(val since: Long, val grown: List<Grown>)

object Growth {
    /** Kleineres merkt sich ein Stand nicht. */
    private const val KEEP_FROM = Rules.MB

    /** Ab so viel Zuwachs steht etwas in der Liste. */
    const val SHOW_FROM = 10 * Rules.MB

    /**
     * Verbrauch je Ordner, ohne Überschneidung: zwei Ebenen tief, unter `Android/media` bis zu den
     * einzelnen WhatsApp-Ordnern. So steht dort „WhatsApp Video“ und nicht bloß „Android“.
     */
    fun folders(report: Report): Map<String, Long> {
        val sums = HashMap<String, Long>()
        for (f in report.files) {
            val parts = f.parent.removePrefix(report.root).trimStart('/').split('/').filter { it.isNotEmpty() }
            if (parts.any { '\t' in it || '\n' in it }) continue
            val depth = if (parts.size > 1 && parts[0] == "Android" && parts[1] == "media") 6 else 2
            val key = parts.take(depth).joinToString("/")
            if (key.isNotEmpty()) sums[key] = (sums[key] ?: 0) + f.size
        }
        return sums.filterValues { it >= KEEP_FROM }
    }

    /**
     * Vergleicht den neuesten Stand mit dem von vor einer Woche. Gibt es noch keinen so alten, zählt der
     * älteste vorhandene. Null, solange es keine zwei Stände gibt.
     */
    fun compare(all: List<Snapshot>, days: Int = 7): GrowthReport? {
        val sorted = all.sortedBy { it.at }
        val now = sorted.lastOrNull() ?: return null
        val earlier = sorted.dropLast(1)
        // Ein halber Tag Spielraum: Der tägliche Lauf kommt nicht immer zur gleichen Uhrzeit.
        val base = earlier.lastOrNull { it.at <= now.at - days * Rules.DAY_MS + Rules.DAY_MS / 2 } ?: earlier.firstOrNull() ?: return null
        val folders = now.folders.map { (path, bytes) -> Grown(path, false, base.folders[path] ?: 0, bytes) }
        // Fehlen die Apps in einem der Stände, war der Nutzungszugriff aus – dann wäre jede App „neu“.
        val apps = if (base.apps.isEmpty() || now.apps.isEmpty()) emptyList() else {
            val before = base.apps.associate { it.pkg to it.bytes }
            now.apps.map { Grown(it.label, true, before[it.pkg] ?: 0, it.bytes) }
        }
        return GrowthReport(base.at, (folders + apps).filter { it.bytes >= SHOW_FROM }.sortedByDescending { it.bytes })
    }

    fun apps(all: List<AppUsage>): List<AppSize> = all.filter { it.total >= KEEP_FROM }
        .map { AppSize(it.pkg, it.label.replace('\t', ' ').replace('\n', ' '), it.total) }
}

/** Die Stände der letzten Wochen als Textdatei, höchstens einer je Tag. */
class SnapshotStore(private val file: File, private val zone: ZoneId = ZoneId.systemDefault()) {
    fun load(): List<Snapshot> = synchronized(LOCK) {
        if (!file.isFile) return emptyList()
        val out = ArrayList<Snapshot>()
        var folders = HashMap<String, Long>()
        var apps = ArrayList<AppSize>()
        for (line in file.readLines(Charsets.UTF_8)) {
            val p = line.split('\t')
            when {
                p[0] == "S" && p.size == 2 -> {
                    val at = p[1].toLongOrNull() ?: continue
                    folders = HashMap()
                    apps = ArrayList()
                    out += Snapshot(at, folders, apps)
                }
                p[0] == "o" && p.size == 3 -> p[1].toLongOrNull()?.let { folders[p[2]] = it }
                p[0] == "a" && p.size == 4 -> p[1].toLongOrNull()?.let { apps += AppSize(p[2], p[3], it) }
            }
        }
        out
    }

    /** Fügt einen Stand hinzu; einer vom selben Tag wird ersetzt, älter als [keepDays] Tage fällt weg. */
    fun add(s: Snapshot, keepDays: Int = 35) = synchronized(LOCK) {
        val kept = load().filter { day(it.at) != day(s.at) && it.at >= s.at - keepDays * Rules.DAY_MS } + s
        val text = buildString {
            for (x in kept) {
                append("S\t${x.at}\n")
                x.folders.forEach { (path, bytes) -> append("o\t$bytes\t$path\n") }
                x.apps.forEach { append("a\t${it.bytes}\t${it.pkg}\t${it.label}\n") }
            }
        }
        file.parentFile?.mkdirs()
        val fresh = File(file.path + ".neu")
        fresh.writeText(text, Charsets.UTF_8)
        if (!fresh.renameTo(file)) throw java.io.IOException("Stand konnte nicht geschrieben werden")
    }

    private fun day(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

    private companion object {
        val LOCK = Any()
    }
}
