package de.uekala.kehraus.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.cos
import kotlin.math.sin

class SimilarTest {
    private lateinit var dir: File
    private val root = "/sd"

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("kehraus-aehnlich").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun image(side: Int = Similar.SIDE, f: (x: Int, y: Int) -> Double): Gray =
        Gray(side, side, IntArray(side * side) { i -> f(i % side, i / side).toInt().coerceIn(0, 255) })

    /** Eine „Landschaft“ mit hellen und dunklen Flecken; [shift] verschiebt das Motiv, [gain] macht es heller. */
    private fun scene(shift: Int = 0, gain: Double = 1.0, noise: Int = 0): Gray = image { x, y ->
        val wobble = if (noise == 0) 0 else ((x * 31 + y * 17) % (2 * noise + 1)) - noise
        gain * (128 + 70 * sin((x + shift) / 19.0) * cos(y / 27.0) + 40 * sin((x + shift + 2 * y) / 41.0)) + wobble
    }

    private fun other(): Gray = image { x, y -> 128 + 90 * cos(x / 11.0) * sin(y / 13.0) - 30 * sin((3 * x - y) / 29.0) }

    private fun info(path: String, size: Long = 100_000, modified: Long = 1_000_000) = FileInfo("$root/$path", size, modified)

    private fun print(
        path: String,
        across: Long = 0,
        down: Long = 0,
        modified: Long = 1_000_000,
        size: Long = 100_000,
        width: Int = 4000,
        height: Int = 3000,
        sharpness: Int = 100,
        flat: Boolean = false,
    ) = PhotoPrint("$root/$path", modified, size, width, height, across, down, sharpness, flat)

    /** Die unteren [n] Bits gesetzt – so viele Bits Abstand zu 0. */
    private fun bits(n: Int): Long = if (n == 0) 0 else -1L ushr (64 - n)

    @Test
    fun `Drehen legt das Bild wie in der EXIF-Angabe`() {
        // 1 2 3
        // 4 5 6
        val g = Gray(3, 2, intArrayOf(1, 2, 3, 4, 5, 6))

        val right = g.rotated(90)
        assertEquals(2, right.width)
        assertEquals(3, right.height)
        assertEquals(listOf(4, 1, 5, 2, 6, 3), right.pixels.toList())
        assertEquals(listOf(6, 5, 4, 3, 2, 1), g.rotated(180).pixels.toList())
        assertEquals(listOf(3, 6, 2, 5, 1, 4), g.rotated(270).pixels.toList())
        assertEquals(g.pixels.toList(), g.rotated(90).rotated(270).pixels.toList())
        assertEquals(g.pixels.toList(), g.rotated(0).pixels.toList())
    }

    @Test
    fun `Verkleinern mittelt die Felder`() {
        val g = Gray(4, 2, intArrayOf(10, 20, 100, 200, 30, 40, 100, 200))

        assertEquals(listOf(25, 150), g.scaled(2, 1).pixels.toList())
        assertEquals(listOf(15, 150, 35, 150), g.scaled(2, 2).pixels.toList())
    }

    @Test
    fun `Abdruck übersteht Helligkeit und Rauschen und trennt andere Motive`() {
        val a = Similar.print(info("DCIM/Camera/a.jpg"), scene(), 4000, 3000)
        val brighter = Similar.print(info("DCIM/Camera/b.jpg"), scene(gain = 1.1, noise = 4), 1600, 1200)
        val moved = Similar.print(info("DCIM/Camera/c.jpg"), scene(shift = 4), 4000, 3000)
        val different = Similar.print(info("DCIM/Camera/d.jpg"), other(), 4000, 3000)

        assertEquals(0, Similar.distance(a, a))
        assertTrue("heller: ${Similar.distance(a, brighter)}", Similar.distance(a, brighter) <= Similar.NEAR)
        assertTrue("verschoben: ${Similar.distance(a, moved)}", Similar.distance(a, moved) <= Similar.BURST)
        assertTrue("anderes Motiv: ${Similar.distance(a, different)}", Similar.distance(a, different) > 2 * Similar.BURST)
        assertFalse(a.flat)
        assertEquals(4000, a.width)
        assertEquals(100_000L, a.size)
    }

    @Test
    fun `Eintönige Bilder gelten als nicht vergleichbar`() {
        val wall = Similar.print(info("DCIM/Camera/wand.jpg"), image { x, y -> 120.0 + (x + y) % 3 }, 4000, 3000)

        assertTrue(wall.flat)
        assertEquals(emptyList<SimilarGroup>(), Similar.find(listOf(wall, wall.copy(path = "$root/DCIM/Camera/wand2.jpg")), root))
    }

    @Test
    fun `Schärfe sinkt, wenn das Bild verwischt`() {
        val sharp = image { x, y -> if ((x / 4 + y / 4) % 2 == 0) 220.0 else 30.0 }
        val blurred = image { x, y ->
            var sum = 0
            for (dy in -2..2) for (dx in -2..2) sum += sharp[(x + dx).coerceIn(0, 127), (y + dy).coerceIn(0, 127)]
            sum / 25.0
        }

        assertTrue(Similar.sharpness(sharp) > 4 * Similar.sharpness(blurred))
        assertEquals(0, Similar.sharpness(image { _, _ -> 99.0 }))
    }

    @Test
    fun `Fast gleiche Fotos finden sich über Ordner und Zeit hinweg`() {
        val camera = print("DCIM/Camera/IMG_1.jpg", size = 4_000_000)
        val whatsapp = print(
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/IMG-WA1.jpg",
            across = bits(Similar.NEAR), modified = 900_000_000, size = 300_000, width = 1600, height = 1200,
        )
        val unrelated = print("DCIM/Camera/IMG_2.jpg", across = bits(40), down = bits(30))

        val groups = Similar.find(listOf(whatsapp, unrelated, camera), root)

        assertEquals(1, groups.size)
        assertEquals("IMG_1.jpg", groups[0].keep.name)
        assertEquals(listOf("IMG-WA1.jpg"), groups[0].others.map { it.name })
        assertEquals(300_000L, groups[0].bytes)
    }

    @Test
    fun `Serienbilder brauchen denselben Ordner und kurze Abstände`() {
        val first = print("DCIM/Camera/a.jpg", modified = 1_000_000)
        val burst = print("DCIM/Camera/b.jpg", across = bits(Similar.BURST), modified = 1_000_000 + Similar.BURST_MS)
        val late = print("DCIM/Camera/c.jpg", down = bits(Similar.BURST), modified = 1_000_000 + Similar.BURST_MS + 1)
        val elsewhere = print("Pictures/d.jpg", down = bits(Similar.NEAR + 1), modified = 1_000_000)
        val tooFar = print("DCIM/Camera/e.jpg", across = bits(Similar.BURST + 1) shl 30, modified = 1_000_000)

        val groups = Similar.find(listOf(first, burst, late, elsewhere, tooFar), root)

        assertEquals(1, groups.size)
        assertEquals(setOf("a.jpg", "b.jpg"), (groups[0].others + groups[0].keep).map { it.name }.toSet())
    }

    @Test
    fun `Es bleibt die höchste Auflösung, dann das schärfste Foto`() {
        val small = print("DCIM/Camera/klein.jpg", width = 1600, height = 1200, sharpness = 900)
        val soft = print("DCIM/Camera/weich.jpg", sharpness = 100)
        val crisp = print("Download/scharf.jpg", sharpness = 500)

        val group = Similar.find(listOf(small, soft, crisp), root).single()

        assertEquals("scharf.jpg", group.keep.name)
        assertEquals(listOf("weich.jpg", "klein.jpg"), group.others.map { it.name })
    }

    @Test
    fun `Bei Gleichstand bleibt das Foto am besseren Platz`() {
        val download = print("Download/x.jpg")
        val camera = print("DCIM/Camera/x.jpg")

        assertEquals("$root/DCIM/Camera/x.jpg", Similar.find(listOf(download, camera), root).single().keep.path)
    }

    @Test
    fun `Hoch- und Querformat gehören nie zusammen`() {
        val wide = print("DCIM/Camera/quer.jpg", width = 4000, height = 3000)
        val tall = print("DCIM/Camera/hoch.jpg", width = 3000, height = 4000)
        val cropped = print("DCIM/Camera/fastgleich.jpg", width = 4000, height = 2900)

        val group = Similar.find(listOf(wide, tall, cropped), root).single()

        assertEquals(setOf("quer.jpg", "fastgleich.jpg"), (group.others + group.keep).map { it.name }.toSet())
    }

    @Test
    fun `Geschützte Fotos können bleiben, aber nie weg`() {
        val best = print("DCIM/Camera/a.jpg", sharpness = 900)
        val guarded = print("DCIM/Camera/b.jpg", sharpness = 500)
        val plain = print("DCIM/Camera/c.jpg", sharpness = 100)

        val group = Similar.find(listOf(best, guarded, plain), root, Protection(files = setOf(guarded.path))).single()
        assertEquals("a.jpg", group.keep.name)
        assertEquals(listOf("c.jpg"), group.others.map { it.name })

        val folder = Protection(folders = setOf("$root/DCIM"))
        assertEquals(emptyList<SimilarGroup>(), Similar.find(listOf(best, guarded, plain), root, folder))
    }

    @Test
    fun `Gruppe ohne verschobene und inzwischen geschützte Fotos`() {
        val a = print("DCIM/Camera/a.jpg")
        val b = print("DCIM/Camera/b.jpg")
        val c = print("DCIM/Camera/c.jpg")
        val group = SimilarGroup(a, listOf(b, c))

        assertEquals(group, group.without(emptySet()))
        assertEquals(SimilarGroup(a, listOf(c)), group.without(setOf(b.path)))
        assertEquals(SimilarGroup(b, listOf(c)), group.without(setOf(a.path)))
        assertNull(group.without(setOf(b.path, c.path)))
        assertEquals(SimilarGroup(a, listOf(c)), group.without(emptySet(), Protection(files = setOf(b.path))))
        assertEquals(group, group.without(emptySet(), Protection(files = setOf(a.path))))
        assertNull(group.without(setOf(c.path), Protection(files = setOf(b.path))))
    }

    @Test
    fun `Verglichen werden nur Fotos, keine Screenshots, Belege und Sticker`() {
        val files = listOf(
            info("DCIM/Camera/IMG_1.jpg"),
            info("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/IMG-WA1.jpg"),
            info("Pictures/Urlaub/strand.HEIC"),
            info("Pictures/Screenshots/Screenshot_1.png"),
            info("DCIM/Screenshots/2026-10/Screenshot_2.jpg"),
            info("Pictures/Dokumente/rechnung.jpg"),
            info("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Stickers/s.webp"),
            info("Android/media/com.andere.app/bild.jpg"),
            info("DCIM/.thumbnails/t.jpg"),
            info("DCIM/Camera/winzig.jpg", size = 5_000),
            info("DCIM/Camera/film.mp4"),
            info("Download/animation.gif"),
        )

        assertEquals(
            listOf("IMG_1.jpg", "IMG-WA1.jpg", "strand.HEIC"),
            Similar.candidates(files, root).map { it.name },
        )
    }

    @Test
    fun `Abdrücke überstehen Speichern und Laden`() {
        val cache = PrintCache(File(dir, "abdruecke.tsv"))
        val a = print("DCIM/Camera/a b.jpg", across = -1L, down = Long.MIN_VALUE, sharpness = 1234)
        val b = print("DCIM/Camera/ö.jpg", across = 0x1234, flat = true)

        assertEquals(emptyMap<String, PhotoPrint>(), cache.load())
        cache.add(listOf(a, b))
        cache.add(listOf(b.copy(modified = 7)))
        assertEquals(mapOf(a.path to a, b.path to b.copy(modified = 7)), cache.load())

        cache.replace(listOf(a))
        assertEquals(mapOf(a.path to a), cache.load())
        assertEquals(listOf("abdruecke.tsv"), dir.list()!!.toList())
    }
}
