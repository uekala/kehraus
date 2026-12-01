package de.uekala.kehraus.data

import android.content.Context
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import de.uekala.kehraus.core.FileInfo
import de.uekala.kehraus.core.Gray
import de.uekala.kehraus.core.PhotoPrint
import de.uekala.kehraus.core.PrintCache
import de.uekala.kehraus.core.Similar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Liest Fotos ein und berechnet ihre Abdrücke für den Vergleich ähnlicher Bilder. */
object Prints {
    /**
     * Abdrücke der [files]. Was schon bekannt und seither unverändert ist, kommt aus dem Zwischenspeicher;
     * der Rest wird auf mehreren Kernen gelesen. Fotos, die sich nicht öffnen lassen, fehlen im Ergebnis.
     * Bricht sauber ab, wenn die Suche abgebrochen wird – das bis dahin Gelesene bleibt gespeichert.
     */
    suspend fun load(ctx: Context, files: List<FileInfo>, onProgress: (done: Int, total: Int) -> Unit): List<PhotoPrint> {
        val store = PrintCache(Storage.printCache(ctx))
        val known = store.load()
        val ready = ArrayList<PhotoPrint>()
        val todo = ArrayList<FileInfo>()
        for (f in files) {
            val k = known[f.path]
            if (k != null && k.modified == f.modified && k.size == f.size) ready += k else todo += f
        }
        val done = AtomicInteger(ready.size)
        val next = AtomicInteger(0)
        val fresh = ArrayList<PhotoPrint>()
        val unsaved = ArrayList<PhotoPrint>()
        val lock = Any()
        onProgress(done.get(), files.size)
        try {
            coroutineScope {
                List(Runtime.getRuntime().availableProcessors().coerceIn(1, 4)) {
                    launch(Dispatchers.Default) {
                        while (true) {
                            ensureActive()
                            val i = next.getAndIncrement()
                            if (i >= todo.size) break
                            val print = of(todo[i])
                            if (print != null) {
                                synchronized(lock) {
                                    fresh += print
                                    unsaved += print
                                    if (unsaved.size >= 50) {
                                        store.add(unsaved)
                                        unsaved.clear()
                                    }
                                }
                            }
                            onProgress(done.incrementAndGet(), files.size)
                        }
                    }
                }.joinAll()
            }
        } finally {
            synchronized(lock) { runCatching { store.add(unsaved) } }
        }
        val all = ready + fresh
        // Einträge längst gelöschter Fotos gelegentlich wegräumen.
        if (known.size > all.size + 500) runCatching { store.replace(all) }
        return all
    }

    private fun of(f: FileInfo): PhotoPrint? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) {
            null
        } else {
            val side = Similar.SIDE
            var sample = 1
            while (minOf(w, h) / (sample * 2) >= side) sample *= 2
            val raw = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
            if (raw == null) {
                null
            } else {
                val small = raw.scale(side, side)
                val argb = IntArray(side * side)
                small.getPixels(argb, 0, side, 0, 0, side, side)
                if (small !== raw) small.recycle()
                raw.recycle()
                val gray = IntArray(argb.size) { i ->
                    val c = argb[i]
                    (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
                }
                // Manche Kameras speichern quer und merken sich die Drehung nur in den EXIF-Daten.
                val turn = Ocr.rotationOf(File(f.path))
                val upright = turn == 0 || turn == 180
                Similar.print(f, Gray(side, side, gray).rotated(turn), if (upright) w else h, if (upright) h else w)
            }
        }
    } catch (e: Throwable) {
        null
    }
}
