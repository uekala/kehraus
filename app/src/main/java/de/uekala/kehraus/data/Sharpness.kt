package de.uekala.kehraus.data

import android.content.Context
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import de.uekala.kehraus.core.Blur
import de.uekala.kehraus.core.FileInfo
import de.uekala.kehraus.core.Gray
import de.uekala.kehraus.core.SharpCache
import de.uekala.kehraus.core.SharpScore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Misst, wie scharf Fotos sind. */
object Sharpness {
    /** Bekanntes kommt aus dem Zwischenspeicher. Bricht die Suche ab, bleibt das Gelesene gespeichert. */
    suspend fun load(ctx: Context, files: List<FileInfo>, onProgress: (done: Int, total: Int) -> Unit): List<SharpScore> {
        val cache = SharpCache(Storage.sharpCache(ctx))
        val known = cache.load()
        val (ready, todo) = files.partition { f -> known[f.path]?.let { it.modified == f.modified && it.size == f.size } == true }
        val out = ArrayList(ready.map { known.getValue(it.path) })
        val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
        onProgress(out.size, files.size)
        var done = ready.size
        for (part in todo.chunked(cores * 4)) {
            val fresh = coroutineScope {
                part.chunked(4).map { few -> async(Dispatchers.Default) { few.mapNotNull(::measure) } }.awaitAll().flatten()
            }
            cache.add(fresh)
            out += fresh
            done += part.size
            onProgress(done, files.size)
        }
        return out
    }

    private fun measure(f: FileInfo): SharpScore? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        val long = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (long / (sample * 2) >= Blur.SIDE) sample *= 2
        val raw = if (long <= 0) null else BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
        if (raw == null) null else {
            val factor = minOf(1f, Blur.SIDE.toFloat() / maxOf(raw.width, raw.height))
            val w = (raw.width * factor).toInt().coerceAtLeast(1)
            val h = (raw.height * factor).toInt().coerceAtLeast(1)
            val small = raw.scale(w, h)
            val argb = IntArray(w * h)
            small.getPixels(argb, 0, w, 0, 0, w, h)
            if (small !== raw) small.recycle()
            raw.recycle()
            val gray = Gray(w, h, IntArray(argb.size) { i ->
                val c = argb[i]
                (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
            })
            SharpScore(f.path, f.modified, f.size, Blur.score(gray), Blur.flat(gray))
        }
    } catch (e: Throwable) {
        null
    }
}
