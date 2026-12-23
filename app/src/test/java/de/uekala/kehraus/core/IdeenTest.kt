package de.uekala.kehraus.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.YearMonth
import java.time.ZoneOffset

/** Zuwachs, Belegsuche, Durchsehen, Unschärfe und Videos verkleinern. */
class IdeenTest {
    private lateinit var root: File
    private val now = 1_800_000_000_000L
    private val day = Rules.DAY_MS
    private val mb = Rules.MB

    @Before
    fun setUp() {
        root = Files.createTempDirectory("kehraus-ideen").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun file(path: String, at: Long = now, bytes: Int = 10): File {
        val f = File(root, path)
        f.parentFile!!.mkdirs()
        f.writeBytes(ByteArray(bytes))
        f.setLastModified(at)
        return f
    }

    // ---------- Zuwachs ----------

    private fun app(pkg: String, bytes: Long) = AppSize(pkg, pkg.uppercase(), bytes)

    @Test
    fun `Zuwachs vergleicht mit dem Stand von vor einer Woche`() {
        val all = listOf(
            Snapshot(now - 20 * day, mapOf("DCIM/Camera" to 1 * mb), listOf(app("a", mb))),
            Snapshot(now - 7 * day, mapOf("DCIM/Camera" to 100 * mb, "Download" to 50 * mb), listOf(app("a", 30 * mb))),
            Snapshot(now - 1 * day, mapOf("DCIM/Camera" to 390 * mb), listOf(app("a", 30 * mb))),
            Snapshot(now, mapOf("DCIM/Camera" to 400 * mb, "Download" to 55 * mb), listOf(app("a", 50 * mb), app("b", 80 * mb))),
        )
        val r = Growth.compare(all)!!
        assertEquals(now - 7 * day, r.since)
        assertEquals(listOf("DCIM/Camera" to 300 * mb, "B" to 80 * mb, "A" to 20 * mb), r.grown.map { it.name to it.bytes })
    }

    @Test
    fun `ohne App-Zahlen im alten Stand gilt keine App als neu`() {
        assertNull(Growth.compare(listOf(Snapshot(now, emptyMap(), emptyList()))))
        val r = Growth.compare(listOf(Snapshot(now - 2 * day, emptyMap(), emptyList()), Snapshot(now, emptyMap(), listOf(app("a", 900 * mb)))))!!
        assertTrue(r.grown.isEmpty())
    }

    @Test
    fun `Stände überstehen das Speichern, je Tag bleibt einer`() {
        val store = SnapshotStore(File(root, "app/staende.tsv"), ZoneOffset.UTC)
        store.add(Snapshot(now - 50 * day, mapOf("X" to mb), emptyList()))
        store.add(Snapshot(now - day, mapOf("DCIM/Camera" to mb), listOf(app("a", mb))))
        store.add(Snapshot(now - 1000, mapOf("DCIM/Camera" to 2 * mb), emptyList()))
        val last = Snapshot(now, mapOf("DCIM/Camera" to 3 * mb), listOf(app("a", 2 * mb)))
        store.add(last)
        assertEquals(listOf(now - day, now), store.load().map { it.at })
        assertEquals(last, store.load().last())
    }

    @Test
    fun `Ordner zählen ohne Überschneidung, WhatsApp einzeln`() {
        file("DCIM/Camera/a.jpg", bytes = 2 * mb.toInt())
        file("DCIM/Camera/tief/b.jpg", bytes = mb.toInt())
        file("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/Sent/c.mp4", bytes = 2 * mb.toInt())
        file("Download/klein.txt")
        assertEquals(
            mapOf("DCIM/Camera" to 3 * mb, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video" to 2 * mb),
            Growth.folders(Analysis.scan(root)),
        )
    }

    // ---------- Belege ----------

    @Test
    fun `Belegsuche findet alle Wörter ohne Rücksicht auf Akzente`() {
        val texts = DocTexts(File(root, "app/texte.tsv"))
        val a = file("Pictures/Dokumente/a.jpg", now - day)
        val b = file("Pictures/Dokumente/b.jpg", now, bytes = 20)
        texts.add(mapOf(DocTexts.key(a) to "Bäckerei Müller\nGroße Straße 3\tSumme 4,20 €", DocTexts.key(b) to "Baumarkt Rechnung"))
        file("Pictures/Dokumente/neu.jpg", now - 2 * day, bytes = 30)

        val docs = DocSearch.docs(root, texts.load())
        assertEquals(listOf("b.jpg", "a.jpg", "neu.jpg"), docs.map { it.name })
        assertEquals(listOf("neu.jpg"), DocSearch.unread(root, texts.load()).map { it.name })
        assertEquals(listOf("a.jpg"), DocSearch.find(docs, "strasse MULLER").map { it.doc.name })
        assertTrue(DocSearch.find(docs, "summe").single().snippet.contains("Summe 4,20"))
        assertTrue(DocSearch.find(docs, "müller rechnung").isEmpty())
        assertEquals(3, DocSearch.find(docs, " ").size)
    }

    @Test
    fun `ein einzelner Beleg lässt sich zurücklegen und bleibt dann liegen`() {
        val journal = File(root, "app/dokumente.tsv")
        val a = file("DCIM/Camera/a.jpg")
        val b = file("DCIM/Camera/b.jpg")
        val moves = listOf(a, b).map { Move(it.absolutePath, File(root, "Pictures/Dokumente/${it.name}").absolutePath) }
        Journal.apply(moves, journal)

        assertEquals(1, Journal.undo(journal, setOf(moves[0].to)).size)

        assertTrue(a.isFile && !b.exists())
        assertEquals(setOf(moves[1].to), Journal.targets(journal))
        assertEquals(0, Journal.apply(moves, journal).size)
    }

    // ---------- Durchsehen ----------

    @Test
    fun `Durchsehen gruppiert nach Monat und überspringt Behaltenes und Geschütztes`() {
        val nov = 1_795_000_000_000L // November 2026
        val a = file("DCIM/Camera/a.jpg", nov)
        val b = file("DCIM/Camera/b.mp4", nov + 1000)
        file("DCIM/Camera/c.jpg", now)
        val guarded = file("DCIM/Camera/d.jpg", now)
        file("DCIM/Screenshots/s.png", now)
        file("DCIM/.thumbnails/t.jpg", now)
        val store = ReviewedStore(File(root, "app/durchgesehen.tsv"))
        store.add(listOf(Hit(a, 10, nov)))

        val months = Review.months(root, store.load(), Protection(files = setOf(guarded.absolutePath)), ZoneOffset.UTC)

        assertEquals(listOf(YearMonth.of(2027, 1), YearMonth.of(2026, 11)), months.map { it.month })
        assertEquals(1, months[0].total)
        assertEquals(listOf(b), months[1].open.map { it.file })
        assertEquals(2, months[1].total)
    }

    // ---------- Unschärfe ----------

    @Test
    fun `weiche Kanten ergeben weniger als harte, ein scharfes Motiv reicht`() {
        val w = 160
        fun image(f: (Int, Int) -> Int) = Gray(w, w, IntArray(w * w) { f(it % w, it / w) })
        val hard = image { x, y -> if ((x / 8 + y / 8) % 2 == 0) 220 else 30 }
        val soft = image { x, y -> (125 + 95 * Math.sin(x / 12.0) * Math.cos(y / 12.0)).toInt() }
        val portrait = image { x, y -> if (x < 80) hard[x, y] else soft[x, y] }

        assertTrue(Blur.score(hard) > Blur.Level.LOOSE.below)
        assertTrue(Blur.score(portrait) > Blur.Level.LOOSE.below)
        assertTrue(Blur.score(soft) < Blur.Level.STRICT.below)
        assertTrue(Blur.flat(image { x, _ -> 100 + x % 3 }))
        assertFalse(Blur.flat(soft))
    }

    @Test
    fun `Unscharfes kommt nach Schwelle, unschärfstes zuerst`() {
        fun s(name: String, score: Int, flat: Boolean = false) = SharpScore("/x/$name", 1, 1, score, flat)
        val all = listOf(s("a", 50), s("b", 10), s("c", 100), s("wand", 1, flat = true))
        assertEquals(listOf("b"), Blur.find(all, Blur.Level.STRICT).map { it.file.name })
        assertEquals(listOf("b", "a", "c"), Blur.find(all, Blur.Level.LOOSE).map { it.file.name })
        assertEquals(listOf("a"), Blur.find(all, Blur.Level.NORMAL, Protection(files = setOf("/x/b"))).map { it.file.name })
        val cache = SharpCache(File(root, "app/schaerfe.tsv"))
        cache.add(all)
        assertEquals(all.toSet(), cache.load().values.toSet())
    }

    // ---------- Videos ----------

    private fun video(w: Int, h: Int, fps: Double, seconds: Int, mbit: Int, capture: Double = 0.0) =
        VideoInfo("/x/v.mp4", mbit * 1_000_000L / 8 * seconds, 1, w, h, fps, capture, seconds * 1000L)

    @Test
    fun `4K wird vorgeschlagen, sparsame Videos und Zeitlupen nicht`() {
        val p = Shrink.plan(video(2160, 3840, 30.0, 120, 48))!!
        assertEquals(1080, p.shortSide)
        assertTrue(p.bitrate in 5_500_000..7_000_000)
        assertTrue(p.saves > p.video.size / 2)
        assertNull(Shrink.plan(video(1920, 1080, 30.0, 120, 6)))
        assertNull(Shrink.plan(video(1920, 1080, 30.0, 120, 48, capture = 240.0)))
        assertNotNull(Shrink.plan(video(1920, 1080, 60.0, 300, 28)))
    }

    @Test
    fun `abgebrochene oder kaum kleinere Ergebnisse gelten nicht`() {
        val v = video(3840, 2160, 30.0, 100, 48)
        assertTrue(Shrink.good(v, 100_400, v.size / 4))
        assertFalse(Shrink.good(v, 60_000, v.size / 4))
        assertFalse(Shrink.good(v, 100_000, v.size))
    }

    @Test
    fun `das kleine Video übernimmt Platz und Datum, das Original liegt im Papierkorb`() {
        val trash = Trash(File(root, "Kehraus/Papierkorb"))
        val original = file("DCIM/Camera/v.mp4", now - 300 * day, bytes = 100)
        val small = file("Kehraus/Papierkorb/arbeit/x.mp4", now, bytes = 20)

        val target = Shrink.swap(trash, original, small, "SHRUNK", now)!!

        assertEquals(original.absolutePath, target.absolutePath)
        assertEquals(20L, target.length())
        assertEquals(now - 300 * day, target.lastModified())
        assertEquals(100L, trash.entries().single().size)
        assertNull(Shrink.swap(trash, target, File(root, "fehlt.mp4"), "SHRUNK", now))
        assertEquals(20L, target.length())
    }
}
