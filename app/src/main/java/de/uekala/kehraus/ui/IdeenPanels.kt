package de.uekala.kehraus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.uekala.kehraus.MainViewModel
import de.uekala.kehraus.MainViewModel.Companion.files
import de.uekala.kehraus.core.Blur
import de.uekala.kehraus.core.ShrinkPlan
import java.io.File

/** Übersicht: was in der letzten Woche gewachsen ist. */
@Composable
internal fun GrowthPanel(vm: MainViewModel) {
    Panel("Neu dazugekommen") {
        val g = vm.growth
        when {
            g == null -> Dim("Kehraus merkt sich jetzt täglich, wie voll Ordner und Apps sind. Ab morgen steht hier, was gewachsen ist.")
            g.grown.isEmpty() -> Dim("Seit dem ${dateTime(g.since).substringBefore(',')} ist nichts nennenswert gewachsen.")
            else -> {
                Dim("Zuwachs seit dem ${dateTime(g.since).substringBefore(',')}", size = 13)
                g.grown.take(6).forEach { x ->
                    KeyValue(if (x.isApp) "App ${x.name}" else x.name.substringAfterLast('/'), "+ ${vm.size(x.bytes)}")
                }
                if (!vm.usageAccess) Dim("Mit dem Nutzungszugriff (Reiter „Apps“) stehen hier auch Apps.", size = 12)
            }
        }
    }
}

/** Übersicht: Einstieg zum Durchsehen der Kamerafotos und zur Belegsuche. */
@Composable
internal fun PhotosPanel(vm: MainViewModel) {
    var review by rememberSaveable { mutableStateOf(false) }
    var docs by rememberSaveable { mutableStateOf(false) }
    val open = vm.months.sumOf { it.open.size }
    if (vm.months.isNotEmpty()) {
        Panel("Fotos durchsehen") {
            Dim(if (open == 0) "Alle Kamerafotos sind durchgesehen." else "${files(open)} aus der Kamera noch nicht angesehen. Monat für Monat wischen: behalten oder weg.")
            OutlinedButton(onClick = { review = true }, enabled = open > 0, modifier = Modifier.fillMaxWidth()) { Text("Durchsehen") }
        }
    }
    if (vm.docs.isNotEmpty()) {
        Panel("Belege") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dim("${vm.docs.size} einsortierte Belege", Modifier.weight(1f))
                TextButton(onClick = { docs = true }) { Text("Durchsuchen") }
            }
        }
    }
    if (review) ReviewScreen(vm) { review = false }
    if (docs) DocsScreen(vm) { docs = false }
}

/** Analyse: unscharfe Kamerafotos, Empfindlichkeit umschaltbar. */
@Composable
internal fun BlurPanel(vm: MainViewModel) {
    var level by rememberSaveable { mutableStateOf(Blur.Level.STRICT) }
    var pick by remember { mutableStateOf(false) }
    val scores = vm.sharpness
    val progress = vm.sharpProgress
    val hits = remember(scores, level, vm.gone, vm.protection) {
        Blur.find(scores.orEmpty(), level, vm.protection).filter { it.file.path !in vm.gone }
    }
    Panel("Unscharfe Fotos") {
        Dim("Verwackelte und unscharfe Fotos aus dem Kameraordner. Gemessen werden nur die Kanten im Bild, bitte jedes Foto ansehen.", size = 12)
        if (progress != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dim(progress, Modifier.weight(1f))
                TextButton(onClick = { vm.cancelBlurry() }) { Text("Abbrechen") }
            }
        } else if (scores == null) {
            OutlinedButton(onClick = { vm.findBlurry() }, enabled = vm.analyzing == null) { Text("Unscharfe Fotos suchen") }
            Dim("Beim ersten Mal wird jedes Foto einmal gelesen, das dauert bei vielen Fotos einige Minuten.", size = 12)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Blur.Level.entries.forEach { l -> FilterChip(selected = l == level, onClick = { level = l }, label = { Text(l.title, fontSize = 12.sp) }) }
            }
            if (hits.isEmpty()) Dim("Keine unscharfen Fotos gefunden.") else Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${files(hits.size)} · ${vm.size(hits.sumOf { it.size })}", color = Accent, modifier = Modifier.weight(1f))
                TextButton(onClick = { pick = true }) { Text("Auswählen") }
            }
        }
    }
    if (pick) {
        PickScreen(
            vm, title = "Unscharfe Fotos", hint = "„Schützen“ nimmt Fotos dauerhaft aus.", order = "unschärfste zuerst",
            all = hits, keepLabel = "Schützen", onKeep = { vm.protectFiles(it) },
            onTrash = { vm.trashFiles(it.toList(), MainViewModel.BLURRY) }, onClose = { pick = false }, thumbDp = 96,
        )
    }
}

/** Analyse: große Videos in kleinerer Fassung speichern. */
@Composable
internal fun ShrinkPanel(vm: MainViewModel) {
    var ask by remember { mutableStateOf<ShrinkPlan?>(null) }
    val plans = vm.shrinkPlans
    Panel("Große Videos verkleinern") {
        Dim("Rechnet Videos auf dem Handy in Full HD und H.265 um. Das kostet etwas Bildqualität. Das Original kommt in den Papierkorb, Platz wird erst beim Leeren frei.", size = 12)
        if (vm.shrinking != null) {
            // Im Hintergrund hielte Android das Umrechnen an.
            val view = LocalView.current
            DisposableEffect(view) {
                view.keepScreenOn = true
                onDispose { view.keepScreenOn = false }
            }
            Text("${File(vm.shrinking.orEmpty()).name}: ${vm.shrinkPercent} %", color = TextMain, fontSize = 14.sp)
            LinearProgressIndicator(progress = { vm.shrinkPercent / 100f }, modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Track)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dim("Bitte Kehraus so lange geöffnet lassen.", Modifier.weight(1f), size = 12)
                TextButton(onClick = { vm.cancelShrink() }) { Text("Abbrechen") }
            }
        }
        val left = plans.orEmpty().filter { it.video.path !in vm.gone }
        when {
            vm.checkingVideos -> Dim("Videos werden geprüft …")
            plans == null -> OutlinedButton(onClick = { vm.checkVideos() }, enabled = vm.shrinking == null) { Text("Videos prüfen") }
            left.isEmpty() -> Dim("Kein Video, bei dem es sich lohnt.")
            else -> {
                Text("${files(left.size)} · etwa ${vm.size(left.sumOf { it.saves })} einsparbar", color = Accent)
                left.take(20).forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Thumb(File(p.video.path), p.video.name, 48)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.video.name, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Dim("${vm.size(p.video.size)}, danach etwa ${vm.size(p.estimate)}", size = 12)
                        }
                        TextButton(onClick = { ask = p }, enabled = vm.shrinking == null) { Text("Verkleinern") }
                    }
                }
                if (left.size > 20) Dim("… und ${left.size - 20} weitere", size = 12)
            }
        }
    }
    ask?.let { p ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text("Video verkleinern?") },
            text = {
                Text(
                    "„${p.video.name}“ wird von ${vm.size(p.video.size)} auf etwa ${vm.size(p.estimate)} umgerechnet. Das kann einige Minuten dauern. " +
                        "Das Original bleibt im Papierkorb, bis du ihn leerst – sieh dir das neue Video vorher an.",
                )
            },
            confirmButton = { Button(onClick = { vm.shrink(p); ask = null }) { Text("Verkleinern") } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Abbrechen") } },
        )
    }
}
