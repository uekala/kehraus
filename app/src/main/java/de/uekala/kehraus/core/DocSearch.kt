package de.uekala.kehraus.core

import java.io.File
import java.text.Normalizer

/** Ein einsortierter Beleg mit seinem erkannten Text; leer, solange er noch nicht gelesen wurde. */
data class Doc(val path: String, val size: Long, val modified: Long, val text: String) {
    val name: String get() = path.substringAfterLast('/')
}

/** Fundstelle: der Beleg und ein Stück Text drumherum. */
data class DocMatch(val doc: Doc, val snippet: String)

/**
 * Der erkannte Text der Belege, nur in den App-Daten. Schlüssel sind Änderungszeit und Größe statt des Pfads:
 * Beides bleibt gleich, wenn die Datei einsortiert, umbenannt oder zurückgelegt wird.
 */
class DocTexts(private val file: File) {
    fun load(): Map<String, String> =
        if (!file.isFile) emptyMap()
        else file.readLines(Charsets.UTF_8).mapNotNull { line ->
            val i = line.indexOf('\t')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
        }.toMap()

    fun add(texts: Map<String, String>) {
        if (texts.isEmpty()) return
        file.parentFile?.mkdirs()
        file.appendText(texts.entries.joinToString("") { "${it.key}\t${clean(it.value)}\n" }, Charsets.UTF_8)
    }

    companion object {
        private val SPACE = Regex("\\s+")

        fun key(f: File): String = "${f.lastModified()}-${f.length()}"

        internal fun clean(text: String): String = text.replace(SPACE, " ").trim().take(6000)
    }
}

object DocSearch {
    /** Alle Belege im Dokumente-Ordner, neueste zuerst. */
    fun docs(root: File, texts: Map<String, String>): List<Doc> =
        images(root).map { Doc(it.absolutePath, it.length(), it.lastModified(), texts[DocTexts.key(it)].orEmpty()) }
            .sortedByDescending { it.modified }

    /** Einsortierte Belege, deren Text noch fehlt – etwa aus der Zeit vor der Suche. */
    fun unread(root: File, texts: Map<String, String>): List<File> =
        images(root).filter { DocTexts.key(it) !in texts }.sortedByDescending { it.lastModified() }

    private fun images(root: File): List<File> =
        File(root, Documents.TARGET).listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith(".") && Rules.kindOf(it.name) == Kind.IMAGE }

    /** Belege, in deren Text oder Namen jedes Wort der [query] vorkommt. Groß/klein und Akzente sind egal. */
    fun find(docs: List<Doc>, query: String): List<DocMatch> {
        val words = fold(query).split(' ').filter { it.isNotBlank() }
        return docs.mapNotNull { d ->
            val hay = fold(d.text)
            val name = fold(d.name)
            if (!words.all { it in hay || it in name }) null
            else DocMatch(d, snippet(d.text, hay, words.map { hay.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: 0))
        }
    }

    private fun snippet(text: String, folded: String, at: Int): String {
        // Beim Vereinfachen kann sich die Länge ändern (ß → ss); dann nur ungefähr treffen.
        val pos = if (folded.isEmpty()) 0 else (at.toLong() * text.length / folded.length).toInt()
        val from = (pos - 30).coerceAtLeast(0)
        val to = (from + 110).coerceAtMost(text.length)
        return (if (from > 0) "… " else "") + text.substring(from, to).trim() + if (to < text.length) " …" else ""
    }

    private val MARKS = Regex("\\p{Mn}+")

    internal fun fold(s: String): String =
        Normalizer.normalize(s.lowercase().replace("ß", "ss"), Normalizer.Form.NFD).replace(MARKS, "")
}
