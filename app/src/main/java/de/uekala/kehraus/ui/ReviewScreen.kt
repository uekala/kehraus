package de.uekala.kehraus.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ThumbnailUtils
import android.util.Size
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.uekala.kehraus.MainViewModel
import de.uekala.kehraus.MainViewModel.Companion.files
import de.uekala.kehraus.core.Hit
import de.uekala.kehraus.core.Kind
import de.uekala.kehraus.core.ReviewMonth
import de.uekala.kehraus.core.Rules
import de.uekala.kehraus.data.Ocr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val MONTH = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.GERMANY)

/** Fotos durchsehen: erst den Monat wählen, dann Bild für Bild wischen. */
@Composable
internal fun ReviewScreen(vm: MainViewModel, onClose: () -> Unit) {
    // Beim Öffnen eingefroren: Ein Hintergrund-Neuladen darf den Stapel nicht unter dem Finger tauschen.
    var month by remember { mutableStateOf<ReviewMonth?>(null) }
    val m = month
    if (m == null) MonthList(vm, onPick = { month = it }, onClose = onClose)
    else Deck(vm, m, onDone = { month = null; onClose() }, onBack = { month = null })
}

@Composable
private fun FullScreen(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Bg).safeDrawingPadding().padding(16.dp)) { content() }
    }
}

@Composable
private fun TopRow(title: String, action: String, onAction: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title, color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun MonthList(vm: MainViewModel, onPick: (ReviewMonth) -> Unit, onClose: () -> Unit) = FullScreen(onClose) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TopRow("Fotos durchsehen", "Schließen", onClose)
        Dim("Monat wählen und Bild für Bild entscheiden. Was du behältst, kommt nicht noch einmal.", size = 13)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (vm.months.isEmpty()) item { Dim("Keine Kamerafotos gefunden.") }
            items(vm.months, key = { it.month.toString() }) { m ->
                val open = m.open.isNotEmpty()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).background(Surface)
                        .clickable(enabled = open) { onPick(m) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(MONTH.format(m.month), color = if (open) TextMain else TextDim)
                        Dim(if (open) "${m.open.size} von ${m.total} offen · ${vm.size(m.open.sumOf { it.size })}" else "alles durchgesehen", size = 12)
                    }
                    if (open) Text("›", color = TextDim, fontSize = 20.sp)
                }
            }
        }
    }
}

@Composable
private fun Deck(vm: MainViewModel, m: ReviewMonth, onDone: () -> Unit, onBack: () -> Unit) {
    var decisions by remember { mutableStateOf(emptyList<Boolean>()) } // true = behalten
    var summary by remember { mutableStateOf(false) }
    val i = decisions.size
    val end = summary || i >= m.open.size
    val away = m.open.take(i).filterIndexed { n, _ -> !decisions[n] }
    val keep = m.open.take(i).filterIndexed { n, _ -> decisions[n] }

    FullScreen(onDismiss = { if (decisions.isEmpty()) onBack() else summary = true }) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (end) {
                TopRow(MONTH.format(m.month), "Verwerfen", onBack)
                Text("${files(keep.size)} behalten", color = TextMain)
                Text("${files(away.size)} (${vm.size(away.sumOf { it.size })}) in den Papierkorb", color = if (away.isEmpty()) TextDim else Accent)
                Dim("Bis hierher ist nichts verschoben. „Verwerfen“ vergisst diese Durchsicht.", size = 13)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(away.chunked(4)) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { Thumb(it.file, it.file.name, 72) } }
                    }
                }
                if (i < m.open.size) {
                    OutlinedButton(onClick = { summary = false }, modifier = Modifier.fillMaxWidth()) { Text("Weiter durchsehen") }
                }
                Button(onClick = { vm.finishReview(keep, away); onDone() }, enabled = !vm.busy && i > 0, modifier = Modifier.fillMaxWidth()) {
                    Text(if (away.isEmpty()) "Fertig" else "In den Papierkorb verschieben")
                }
            } else {
                val hit = m.open[i]
                TopRow("${i + 1} von ${m.open.size}", "Fertig") { if (decisions.isEmpty()) onBack() else summary = true }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    // Das nächste Bild liegt schon darunter und ist damit geladen, wenn es dran ist.
                    listOfNotNull(m.open.getOrNull(i + 1), hit).forEach { h ->
                        key(h.file.path) { Card(vm, h, active = h === hit) { keepIt -> decisions = decisions + keepIt } }
                    }
                }
                Text(hit.file.name, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dim("${vm.size(hit.size)} · nach links wischen: weg, nach rechts: behalten", Modifier.weight(1f), size = 12)
                    TextButton(onClick = { decisions = decisions.dropLast(1) }, enabled = i > 0) { Text("Zurück") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { decisions = decisions + false }, modifier = Modifier.weight(1f)) { Text("Weg", color = Bad) }
                    Button(onClick = { decisions = decisions + true }, modifier = Modifier.weight(1f)) { Text("Behalten") }
                }
            }
        }
    }
}

@Composable
private fun Card(vm: MainViewModel, hit: Hit, active: Boolean, onDecide: (keep: Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(1) }
    var decided by remember { mutableStateOf(false) }
    val video = Rules.kindOf(hit.file.name) == Kind.VIDEO
    val image by produceState<ImageBitmap?>(null, hit.file.path) {
        value = withContext(Dispatchers.IO) { runCatching { load(hit.file, video) }.getOrNull() }
    }
    Box(
        Modifier.fillMaxSize().onSizeChanged { width = it.width.coerceAtLeast(1) }
            .graphicsLayer {
                translationX = offset.value
                rotationZ = offset.value / width * 8
            }
            .clip(RoundedCornerShape(18.dp)).background(SurfaceHigh)
            .draggable(
                state = rememberDraggableState { d -> scope.launch { offset.snapTo(offset.value + d) } },
                orientation = Orientation.Horizontal,
                enabled = active && !decided,
                onDragStopped = {
                    if (abs(offset.value) > width * 0.25f) {
                        decided = true
                        val right = offset.value > 0
                        offset.animateTo(if (right) width * 1.5f else -width * 1.5f)
                        onDecide(right)
                    } else {
                        offset.animateTo(0f)
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val b = image
        if (b != null) Image(b, contentDescription = hit.file.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        else Dim("Wird geladen …")
        if (video) Button(onClick = { vm.open(hit.file) }) { Text("Video abspielen") }
        if (active && offset.value != 0f) {
            val right = offset.value > 0
            Text(
                if (right) "Behalten" else "Weg",
                color = if (right) Accent else Bad, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(if (right) Alignment.TopStart else Alignment.TopEnd).padding(16.dp)
                    .clip(RoundedCornerShape(10.dp)).background(Surface).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** Bildschirmgroß und aufrecht, wie es die EXIF-Angabe verlangt. */
private fun load(file: File, video: Boolean): ImageBitmap? {
    if (video) return ThumbnailUtils.createVideoThumbnail(file, Size(1280, 1280), null).asImageBitmap()
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1280) sample *= 2
    val raw = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val turn = Ocr.rotationOf(file)
    if (turn == 0) return raw.asImageBitmap()
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(turn.toFloat()) }, true).asImageBitmap()
}
