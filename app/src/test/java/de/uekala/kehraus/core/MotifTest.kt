package de.uekala.kehraus.core

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class MotifTest {
    private lateinit var dir: File
    private val root = "/sd"
    private val minute = 60 * 1000L

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("kehraus-motiv").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun vector(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** Eine Reihe, die zu [base] die Ähnlichkeit hat, die [mix] vorgibt (0 = nichts gemeinsam, 1 = gleich). */
    private fun near(base: ByteArray, mix: Double): ByteArray {
        val other = ByteArray(base.size) { i -> if (i % 2 == 0) base[i + 1] else (-base[i - 1]).toByte() }
        return ByteArray(base.size) { i -> (base[i] * mix + other[i] * (1 - mix)).toInt().toByte() }
    }

    private val base = ByteArray(64) { i -> ((i * 37) % 101 - 50).toByte() }

    private fun motif(path: String, vector: ByteArray = base, modified: Long = 1_000_000, size: Long = 100_000) =
        MotifPrint("$root/$path", modified, size, vector)

    private fun print(
        path: String,
        modified: Long = 1_000_000,
        size: Long = 100_000,
        sharpness: Int = 100,
        width: Int = 4000,
        height: Int = 3000,
        flat: Boolean = false,
    ) = PhotoPrint("$root/$path", modified, size, width, height, 0, 0, sharpness, flat)

    @Test
    fun `Ähnlichkeit ist 1 bei gleichen und 0 bei senkrechten Reihen`() {
        val a = vector(10, 0, -5, 3)
        assertEquals(1.0, Motifs.similarity(a, a), 1e-9)
        assertEquals(1.0, Motifs.similarity(a, vector(20, 0, -10, 6)), 1e-9)
        assertEquals(0.0, Motifs.similarity(vector(1, 0), vector(0, 1)), 1e-9)
        assertEquals(-1.0, Motifs.similarity(vector(3, 4), vector(-3, -4)), 1e-9)
        assertEquals(0.0, Motifs.similarity(vector(1, 2), vector(1, 2, 3)), 1e-9)
        assertEquals(0.0, Motifs.similarity(vector(0, 0), vector(1, 2)), 1e-9)
    }

    @Test
    fun `Testreihen haben die gewünschte Ähnlichkeit`() {
        assertTrue(Motifs.similarity(base, near(base, 0.9)) > Motifs.SAME)
        assertTrue(Motifs.similarity(base, near(base, 0.3)) < Motifs.SAME)
    }

    @Test
    fun `gleiches Motiv kurz nacheinander bildet eine Gruppe, das schärfste bleibt`() {
        val motifs = listOf(
            motif("DCIM/Camera/a.jpg"),
            motif("DCIM/Camera/b.jpg", near(base, 0.9), modified = 1_000_000 + 2 * minute),
            motif("DCIM/Camera/c.jpg", near(base, 0.3), modified = 1_000_000 + 3 * minute),
        )
        val prints = listOf(
            print("DCIM/Camera/a.jpg", sharpness = 50),
            print("DCIM/Camera/b.jpg", modified = 1_000_000 + 2 * minute, sharpness = 300),
            print("DCIM/Camera/c.jpg", modified = 1_000_000 + 3 * minute),
        )
        val groups = Motifs.find(motifs, prints, root)
        assertEquals(1, groups.size)
        assertEquals("$root/DCIM/Camera/b.jpg", groups[0].keep.path)
        assertEquals(listOf("$root/DCIM/Camera/a.jpg"), groups[0].others.map { it.path })
    }

    @Test
    fun `weit auseinander aufgenommen zählt nicht als Serie`() {
        val later = 1_000_000 + Motifs.WINDOW_MS + minute
        val motifs = listOf(motif("DCIM/a.jpg"), motif("DCIM/b.jpg", modified = later))
        val prints = listOf(print("DCIM/a.jpg"), print("DCIM/b.jpg", modified = later))
        assertTrue(Motifs.find(motifs, prints, root).isEmpty())
    }

    @Test
    fun `Kette über mehrere Fotos innerhalb der Frist`() {
        val step = Motifs.WINDOW_MS * 3 / 4
        val motifs = (0 until 3).map { motif("DCIM/$it.jpg", modified = 1_000_000 + it * step) }
        val prints = (0 until 3).map { print("DCIM/$it.jpg", modified = 1_000_000 + it * step, sharpness = it) }
        val groups = Motifs.find(motifs, prints, root)
        assertEquals(1, groups.size)
        assertEquals("$root/DCIM/2.jpg", groups[0].keep.path)
        assertEquals(2, groups[0].others.size)
    }

    @Test
    fun `eintönige, übersprungene und Fotos ohne Abdruck bleiben außen vor`() {
        val motifs = listOf(motif("a.jpg"), motif("b.jpg"), motif("c.jpg"), motif("d.jpg"))
        val prints = listOf(print("a.jpg"), print("b.jpg", flat = true), print("c.jpg"))
        assertTrue(Motifs.find(motifs, prints, root, skip = setOf("$root/c.jpg")).isEmpty())
        assertEquals(1, Motifs.find(motifs, prints, root).size)
    }

    @Test
    fun `Geschütztes kann bleiben, aber nie weg`() {
        val motifs = listOf(motif("keep/a.jpg"), motif("safe/b.jpg"))
        val prints = listOf(print("keep/a.jpg", sharpness = 500), print("safe/b.jpg"))
        val guard = Protection(folders = setOf("$root/safe"))
        assertTrue(Motifs.find(motifs, prints, root, guard).isEmpty())
        val turned = Protection(folders = setOf("$root/keep"))
        val groups = Motifs.find(motifs, prints, root, turned)
        assertEquals("$root/keep/a.jpg", groups.single().keep.path)
    }

    @Test
    fun `Zwischenspeicher liest zurück, was er geschrieben hat`() {
        val cache = MotifCache(File(dir, "motive.tsv"))
        val a = motif("DCIM/a b.jpg", vector(1, -2, 127, -128))
        cache.add(listOf(a))
        cache.add(listOf(motif("DCIM/c.jpg", vector(5))))
        val loaded = cache.load()
        assertEquals(2, loaded.size)
        val back = loaded.getValue(a.path)
        assertEquals(a.modified, back.modified)
        assertEquals(a.size, back.size)
        assertArrayEquals(a.vector, back.vector)
        cache.replace(listOf(a))
        assertEquals(setOf(a.path), cache.load().keys)
    }

    @Test
    fun `kaputte Zeilen im Zwischenspeicher werden übersprungen`() {
        val file = File(dir, "motive.tsv")
        file.writeText("1\t2\t###\t/sd/x.jpg\nnur Unsinn\n1\t2\tAQI=\t/sd/y.jpg\n")
        assertEquals(setOf("/sd/y.jpg"), MotifCache(file).load().keys)
    }
}
