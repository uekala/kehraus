package de.uekala.kehraus.core

import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/** Grobe Dateiarten für die Speicher-Analyse. */
enum class Category(val title: String) {
    IMAGE("Bilder"),
    VIDEO("Videos"),
    AUDIO("Audio"),
    DOCUMENT("Dokumente"),
    ARCHIVE("Archive"),
    APK("Installationsdateien"),
    OTHER("Sonstiges");

    companion object {
        private val DOCUMENT_EXT = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "txt", "csv", "epub")
        private val ARCHIVE_EXT = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz")
        private val APK_EXT = setOf("apk", "xapk", "apks", "apkm")

        fun of(name: String): Category = when (Rules.kindOf(name)) {
            Kind.IMAGE -> IMAGE
            Kind.VIDEO -> VIDEO
            Kind.AUDIO -> AUDIO
            Kind.OTHER -> when (Rules.extensionOf(name)) {
                in DOCUMENT_EXT -> DOCUMENT
                in ARCHIVE_EXT -> ARCHIVE
                in APK_EXT -> APK
                else -> OTHER
            }
        }
    }
}

data class FileInfo(val path: String, val size: Long, val modified: Long) {
    val name: String get() = path.substringAfterLast('/')
    val parent: String get() = path.substringBeforeLast('/', "")
}

data class Usage(val bytes: Long, val files: Int)

/** Ergebnis einer Speicher-Analyse. Alle Pfade sind volle Pfade. */
class Report(
    val root: String,
    val files: List<FileInfo>,
    /** Verbrauch je Ordner, jeweils mit allem darunter. */
    val folders: Map<String, Usage>,
    val byCategory: Map<Category, Usage>,
    val largest: List<FileInfo>,
) {
    val total: Usage get() = folders[root] ?: Usage(0, 0)

    private val childFolders: Map<String, List<String>> by lazy {
        folders.keys.filter { it != root }.groupBy { it.substringBeforeLast('/', "") }
    }

    /** Unterordner von [dir], größter zuerst. */
    fun subfolders(dir: String): List<Pair<String, Usage>> =
        childFolders[dir].orEmpty().map { it to folders.getValue(it) }.sortedByDescending { it.second.bytes }

    /** Dateien direkt in [dir], größte zuerst. */
    fun filesIn(dir: String, limit: Int = 50): List<FileInfo> =
        files.filter { it.parent == dir }.sortedByDescending { it.size }.take(limit)
}

object Analysis {
    /** Für andere Apps gesperrt; dort kann Kehraus weder lesen noch aufräumen. */
    private val BLOCKED = listOf("Android/data", "Android/obb")

    /**
     * Geht den ganzen Gerätespeicher unter [root] durch – auch versteckte Dateien, denn die belegen ebenfalls Platz.
     * Der Papierkorb ([exclude]) zählt nicht mit.
     */
    fun scan(root: File, exclude: File? = null, largestCount: Int = 100): Report {
        val rootPath = root.absolutePath
        val skip = (BLOCKED.map { File(root, it).absolutePath } + listOfNotNull(exclude?.absolutePath)).toSet()
        val files = ArrayList<FileInfo>()
        val folderBytes = HashMap<String, Long>()
        val folderFiles = HashMap<String, Int>()
        val catBytes = HashMap<Category, Long>()
        val catFiles = HashMap<Category, Int>()
        folderBytes[rootPath] = 0
        folderFiles[rootPath] = 0

        root.walkTopDown().onEnter { it.absolutePath !in skip }.forEach { f ->
            if (f.isDirectory) {
                folderBytes.putIfAbsent(f.absolutePath, 0)
                folderFiles.putIfAbsent(f.absolutePath, 0)
                return@forEach
            }
            if (!f.isFile) return@forEach
            val size = f.length()
            val info = FileInfo(f.absolutePath, size, f.lastModified())
            files.add(info)
            val cat = Category.of(f.name)
            catBytes[cat] = (catBytes[cat] ?: 0) + size
            catFiles[cat] = (catFiles[cat] ?: 0) + 1
            var dir = info.parent
            while (dir.length >= rootPath.length) {
                folderBytes[dir] = (folderBytes[dir] ?: 0) + size
                folderFiles[dir] = (folderFiles[dir] ?: 0) + 1
                if (dir == rootPath) break
                dir = dir.substringBeforeLast('/', "")
            }
        }
        return Report(
            root = rootPath,
            files = files,
            folders = folderBytes.mapValues { (k, v) -> Usage(v, folderFiles[k] ?: 0) },
            byCategory = catBytes.mapValues { (k, v) -> Usage(v, catFiles[k] ?: 0) },
            largest = files.sortedByDescending { it.size }.take(largestCount),
        )
    }
}

/** Prüfsumme einer Datei. [full]: über die ganze Datei, sonst nur über den Anfang. */
data class HashKey(val path: String, val size: Long, val modified: Long, val full: Boolean)

/**
 * Merkt sich Prüfsummen, damit nicht jede Vorschau alle Kandidaten neu liest. Nur zum Anzeigen und Zählen:
 * Bevor etwas in den Papierkorb wandert, wird frisch verglichen.
 */
class HashCache(private val file: File) {
    fun load(): Map<HashKey, String> = synchronized(LOCK) {
        if (!file.isFile) return emptyMap()
        val out = HashMap<HashKey, String>()
        for (line in file.readLines(Charsets.UTF_8)) {
            val p = line.split('\t')
            if (p.size != 5) continue
            val modified = p[0].toLongOrNull() ?: continue
            val size = p[1].toLongOrNull() ?: continue
            out[HashKey(p[4], size, modified, p[2] == "1")] = p[3]
        }
        out
    }

    /** Schreibt die Datei neu, nur mit [hashes]. Misslingt das, wird beim nächsten Mal eben neu gelesen. */
    fun save(hashes: Map<HashKey, String>) {
        synchronized(LOCK) {
            runCatching {
                file.parentFile?.mkdirs()
                val fresh = File(file.path + ".neu")
                FileOutputStream(fresh).bufferedWriter(Charsets.UTF_8).use { w ->
                    for ((k, hash) in hashes) {
                        if (k.modified <= 0 || '\t' in k.path || '\n' in k.path || '\r' in k.path) continue
                        w.write("${k.modified}\t${k.size}\t${if (k.full) 1 else 0}\t$hash\t${k.path}\n")
                    }
                }
                fresh.renameTo(file)
            }
        }
    }

    private companion object {
        val LOCK = Any()
    }
}

/** Dateien mit exakt gleichem Inhalt: [keep] bleibt, [copies] können weg. */
data class DupGroup(val size: Long, val keep: FileInfo, val copies: List<FileInfo>) {
    val wasted: Long get() = size * copies.size
}

object Duplicates {
    private const val HEAD = 64 * 1024

    /** Nach so vielen neu gelesenen Dateien wird zwischengespeichert, falls die App beendet wird. */
    private const val SAVE_EVERY = 200

    /**
     * Sucht unter den [files] Gruppen mit gleichem Inhalt. Verglichen wird erst die Größe, dann der Anfang,
     * dann die ganze Datei – so werden nur echte Kandidaten vollständig gelesen.
     *
     * Nicht angefasst werden versteckte Dateien, Ordner anderer Apps unter `Android/` (außer WhatsApp und
     * Telegram) und alles auf der Schutzliste: Solche Dateien können das Original sein, aber nie die Kopie.
     *
     * Mit [cache] kommen Prüfsummen unveränderter Dateien aus dem Speicher – nur für Anzeige und Zählen.
     */
    fun find(
        files: List<FileInfo>,
        root: String,
        protection: Protection = Protection(),
        minSize: Long = 16 * 1024,
        cache: HashCache? = null,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<DupGroup> {
        val bySize = files.filter { it.size >= minSize && eligible(relative(it.path, root)) }
            .groupBy { it.size }.values.filter { it.size > 1 }
        val total = bySize.sumOf { it.size }
        var done = 0
        val known = cache?.load().orEmpty()
        val used = HashMap<HashKey, String>()
        var fresh = 0
        fun hash(f: FileInfo, full: Boolean): String? {
            val key = HashKey(f.path, f.size, f.modified, full)
            val value = known[key] ?: hash(f.path, if (full) Long.MAX_VALUE else HEAD.toLong())?.also { fresh++ } ?: return null
            if (cache != null) {
                used[key] = value
                if (fresh >= SAVE_EVERY) {
                    cache.save(known + used)
                    fresh = 0
                }
            }
            return value
        }
        val groups = ArrayList<DupGroup>()
        for (sameSize in bySize) {
            val sameHead = sameSize.groupBy { hash(it, full = false) }.filter { it.key != null && it.value.size > 1 }
            for (candidates in sameHead.values) {
                val identical = if (candidates.first().size <= HEAD) listOf(candidates)
                else candidates.groupBy { hash(it, full = true) }.filter { it.key != null && it.value.size > 1 }.values
                for (same in identical) {
                    val keep = same.sortedWith(
                        compareBy<FileInfo> { rank(relative(it.path, root)) }.thenBy { it.modified }.thenBy { it.path.length }.thenBy { it.path }
                    ).first()
                    val copies = same.filter { it !== keep && !protection.covers(File(it.path)) }
                    if (copies.isNotEmpty()) groups.add(DupGroup(keep.size, keep, copies.sortedBy { it.path }))
                }
            }
            done += sameSize.size
            onProgress(done, total)
        }
        // Nur behalten, was noch gebraucht wird – Einträge gelöschter Dateien fallen so weg.
        if (cache != null && used != known) cache.save(used)
        return groups.sortedByDescending { it.wasted }
    }

    /**
     * Die Kopien aus [group], die jetzt noch weg dürfen: Das Original liegt an seinem Platz, und der Inhalt ist
     * frisch gelesen gleich. Seit der Analyse kann das Original im Papierkorb gelandet oder geändert worden sein.
     */
    fun confirmed(group: DupGroup, protection: Protection = Protection()): List<FileInfo> {
        val keep = File(group.keep.path)
        if (!keep.isFile) return emptyList()
        val size = keep.length()
        val candidates = group.copies.filter { c ->
            val f = File(c.path)
            c.path != group.keep.path && f.isFile && f.length() == size && !protection.covers(f)
        }
        if (candidates.isEmpty()) return emptyList()
        val wanted = hash(group.keep.path, Long.MAX_VALUE) ?: return emptyList()
        return candidates.filter { hash(it.path, Long.MAX_VALUE) == wanted }
    }

    private fun relative(path: String, root: String): String = path.removePrefix(root).trimStart('/')

    internal fun eligible(rel: String): Boolean {
        if (rel.split('/').any { it.startsWith(".") }) return false
        if (!rel.startsWith("Android/")) return true
        return rel.startsWith("Android/media/com.whatsapp/") || rel.startsWith("Android/media/org.telegram.messenger/")
    }

    /** Je kleiner, desto eher ist das der Platz, an dem die Datei bleiben soll. */
    internal fun rank(rel: String): Int {
        val p = rel.lowercase()
        return when {
            "/whatsapp/" in "/$p" && "/sent/" in p -> 9
            "/whatsapp/" in "/$p" -> 8
            "telegram" in p -> 7
            p.startsWith("pictures/screenshots/") || p.startsWith("dcim/screenshots/") -> 6
            p.startsWith("download/") -> 5
            p.startsWith("dcim/camera/") -> 0
            p.startsWith("dcim/") -> 1
            p.startsWith("pictures/") -> 2
            p.startsWith("documents/") || p.startsWith("movies/") || p.startsWith("music/") -> 3
            else -> 4
        }
    }

    /** SHA-256 über die ersten [limit] Bytes; null, wenn die Datei nicht lesbar ist. */
    private fun hash(path: String, limit: Long): String? = try {
        val md = MessageDigest.getInstance("SHA-256")
        File(path).inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            var left = limit
            while (left > 0) {
                val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                if (n < 0) break
                md.update(buffer, 0, n)
                left -= n
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (e: Exception) {
        null
    }
}

/** Ein Ordner unter `Android/media`, dessen App nicht mehr installiert ist. */
data class Orphan(val pkg: String, val path: String, val usage: Usage)

object Orphans {
    private const val MEDIA = "Android/media"

    /**
     * Ordner unter `Android/media`, die wie ein App-Paket heißen, aber zu keiner installierten App gehören.
     * Ist die Liste der installierten Apps verdächtig kurz, wird nichts gemeldet – dann stimmt eher die
     * Liste nicht, als dass alle Apps fehlen.
     */
    fun find(report: Report, installed: Set<String>): List<Orphan> {
        if (installed.size < 20) return emptyList()
        val media = report.root + "/" + MEDIA
        return report.subfolders(media)
            .map { (path, usage) -> Orphan(path.substringAfterLast('/'), path, usage) }
            .filter { '.' in it.pkg && !it.pkg.startsWith(".") && it.pkg !in installed && it.usage.files > 0 }
    }

    /** Alle Dateien eines solchen Ordners. */
    fun filesOf(report: Report, orphan: Orphan): List<FileInfo> =
        report.files.filter { it.path.startsWith(orphan.path + "/") }
}
