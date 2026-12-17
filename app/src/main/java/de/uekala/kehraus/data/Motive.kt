package de.uekala.kehraus.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import de.uekala.kehraus.core.MotifCache
import de.uekala.kehraus.core.MotifPrint
import de.uekala.kehraus.core.PhotoPrint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Erkennt mit einem kleinen Bildmodell (MobileNet V3, in der App enthalten), was auf einem Foto zu sehen ist.
 * Läuft komplett auf dem Gerät.
 */
object Motive {
    private const val MODEL = "motiv/mobilenet_v3_small.tflite"

    /** Das Modell rechnet mit 224 × 224 Punkten; größer zu laden kostet nur Zeit. */
    private const val SIDE = 224

    /**
     * Motiv-Reihen der Fotos zu [prints]. Bekanntes und seither Unverändertes kommt aus dem Zwischenspeicher.
     * Gelesen wird auf mehreren Kernen, das Modell selbst rechnet nacheinander. Fotos, die sich nicht öffnen
     * lassen, fehlen im Ergebnis. Lässt sich das Modell nicht laden, gibt es eine Ausnahme.
     */
    suspend fun load(ctx: Context, prints: List<PhotoPrint>, onProgress: (done: Int, total: Int) -> Unit): List<MotifPrint> {
        val store = MotifCache(Storage.motifCache(ctx))
        val known = store.load()
        val ready = ArrayList<MotifPrint>()
        val todo = ArrayList<PhotoPrint>()
        for (p in prints) {
            if (p.flat) continue
            val k = known[p.path]
            if (k != null && k.modified == p.modified && k.size == p.size) ready += k else todo += p
        }
        val total = ready.size + todo.size
        onProgress(ready.size, total)
        if (todo.isEmpty()) return ready
        val embedder = ImageEmbedder.createFromOptions(
            ctx,
            ImageEmbedder.ImageEmbedderOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
                .setRunningMode(RunningMode.IMAGE)
                .setL2Normalize(true)
                .setQuantize(true)
                .build(),
        )
        val done = AtomicInteger(ready.size)
        val next = AtomicInteger(0)
        val fresh = ArrayList<MotifPrint>()
        val unsaved = ArrayList<MotifPrint>()
        val lock = Any()
        val model = Any()
        try {
            coroutineScope {
                List(Runtime.getRuntime().availableProcessors().coerceIn(1, 3)) {
                    launch(Dispatchers.Default) {
                        while (true) {
                            ensureActive()
                            val i = next.getAndIncrement()
                            if (i >= todo.size) break
                            val p = todo[i]
                            val bitmap = decode(File(p.path))
                            if (bitmap != null) {
                                val vector = try {
                                    synchronized(model) {
                                        embedder.embed(BitmapImageBuilder(bitmap).build())
                                            .embeddingResult().embeddings().firstOrNull()?.quantizedEmbedding()
                                    }
                                } catch (e: Exception) {
                                    null
                                } finally {
                                    bitmap.recycle()
                                }
                                if (vector != null && vector.isNotEmpty()) {
                                    val m = MotifPrint(p.path, p.modified, p.size, vector)
                                    synchronized(lock) {
                                        fresh += m
                                        unsaved += m
                                        if (unsaved.size >= 50) {
                                            store.add(unsaved)
                                            unsaved.clear()
                                        }
                                    }
                                }
                            }
                            onProgress(done.incrementAndGet(), total)
                        }
                    }
                }.joinAll()
            }
        } finally {
            synchronized(lock) { runCatching { store.add(unsaved) } }
            synchronized(model) { runCatching { embedder.close() } }
        }
        val all = ready + fresh
        if (known.size > all.size + 500) runCatching { store.replace(all) }
        return all
    }

    /** Lädt das Foto klein (kürzere Seite mindestens [SIDE]) und richtig herum gedreht. */
    private fun decode(file: File): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) {
            null
        } else {
            var sample = 1
            while (minOf(w, h) / (sample * 2) >= SIDE) sample *= 2
            val raw = BitmapFactory.decodeFile(
                file.path,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            )
            val turn = Ocr.rotationOf(file)
            if (raw == null || turn == 0) {
                raw
            } else {
                val turned = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(turn.toFloat()) }, true)
                if (turned !== raw) raw.recycle()
                turned
            }
        }
    } catch (e: Throwable) {
        null
    }
}
