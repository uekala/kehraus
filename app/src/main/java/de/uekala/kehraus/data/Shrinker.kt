package de.uekala.kehraus.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.Mp4TimestampData
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.InAppMp4Muxer
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import de.uekala.kehraus.core.FileInfo
import de.uekala.kehraus.core.ShrinkPlan
import de.uekala.kehraus.core.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Rechnet Videos auf dem Gerät kleiner (H.265). Das Original fasst diese Klasse nicht an. */
@OptIn(UnstableApi::class)
object Shrinker {
    fun info(f: FileInfo): VideoInfo? = read(f.path) { r ->
        fun number(key: Int) = r.extractMetadata(key)?.toDoubleOrNull() ?: 0.0
        val ms = number(MediaMetadataRetriever.METADATA_KEY_DURATION).toLong()
        val frames = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
        VideoInfo(
            path = f.path, size = f.size, modified = f.modified,
            width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt(),
            height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt(),
            fps = if (ms > 0) frames * 1000 / ms else 0.0,
            captureFps = number(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE),
            durationMs = ms,
        )
    }

    /** Ob [file] Ton hat; null, wenn sich die Datei nicht lesen lässt. */
    fun hasAudio(file: File): Boolean? =
        read(file.path) { it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes" }

    /** Aufnahmezeit laut Video, sonst die Änderungszeit – sonst rutschte es in der Galerie auf heute. */
    private fun takenAt(v: VideoInfo): Long = read(v.path) { r ->
        val text = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE) ?: return@read null
        OffsetDateTime.parse(text, DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss.SSSX")).withOffsetSameInstant(ZoneOffset.UTC)
            .takeIf { it.year > 1990 }?.toInstant()?.toEpochMilli()
    } ?: v.modified

    private fun <T> read(path: String, block: (MediaMetadataRetriever) -> T?): T? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(path)
            block(r)
        } catch (e: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    /** Schreibt die kleinere Fassung nach [out]. Wirft bei Fehlern; Abbrechen hält auch den Umrechner an. */
    suspend fun export(ctx: Context, plan: ShrinkPlan, out: File, onProgress: (percent: Int) -> Unit) {
        val taken = withContext(Dispatchers.IO) { takenAt(plan.video) }
        withContext(Dispatchers.Main) {
            coroutineScope {
                val seconds = Mp4TimestampData.unixTimeToMp4TimeSeconds(taken)
                val muxer = InAppMp4Muxer.Factory { entries ->
                    entries.removeAll { it is Mp4TimestampData }
                    entries.add(Mp4TimestampData(seconds, seconds))
                }
                val encoder = DefaultEncoderFactory.Builder(ctx)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(plan.bitrate).build())
                    .build()
                val transformer = Transformer.Builder(ctx)
                    .setVideoMimeType(MimeTypes.VIDEO_H265)
                    .setEncoderFactory(encoder)
                    .setMuxerFactory(muxer)
                    .build()
                val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(File(plan.video.path))))
                    .setEffects(Effects(emptyList(), listOf(Presentation.createForShortSide(plan.shortSide))))
                    .build()
                val poll = launch {
                    val holder = ProgressHolder()
                    while (true) {
                        delay(500)
                        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress)
                    }
                }
                try {
                    suspendCancellableCoroutine { c ->
                        transformer.addListener(object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                if (c.isActive) c.resume(Unit)
                            }

                            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                if (c.isActive) c.resumeWithException(exportException)
                            }
                        })
                        c.invokeOnCancellation { Handler(Looper.getMainLooper()).post { transformer.cancel() } }
                        transformer.start(item, out.path)
                    }
                } finally {
                    poll.cancel()
                }
            }
        }
    }
}
