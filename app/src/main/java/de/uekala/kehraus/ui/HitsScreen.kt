package de.uekala.kehraus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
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
import de.uekala.kehraus.core.RuleId
import de.uekala.kehraus.core.Rules
import de.uekala.kehraus.data.Opener

/** Alle Treffer einer Regel: einzeln ansehen, öffnen und auswählen, was in den Papierkorb soll. */
@Composable
internal fun HitsScreen(vm: MainViewModel, id: RuleId, onClose: () -> Unit) {
    val now = remember { System.currentTimeMillis() }
    val preview = vm.previews[id]
    val hits = remember(preview, vm.gone) { preview?.hits.orEmpty().filter { it.file.path !in vm.gone } }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    // Zwischendurch Geschütztes oder Verschobenes zählt nicht mehr mit.
    val picked = remember(hits, chosen) { hits.filter { it.file.absolutePath in chosen } }
    val paths = picked.map { it.file.absolutePath }.toSet()
    val all = hits.isNotEmpty() && picked.size == hits.size
    val keep = id == RuleId.WHATSAPP

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Bg).safeDrawingPadding()) {
            Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        id.fullTitle, color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    TextButton(onClick = onClose) { Text("Schließen") }
                }
                Dim(
                    "Häkchen wählen aus, ein Tipp auf die Datei öffnet sie. " +
                        if (keep) "„Behalten“ legt Bilder ins Album „WhatsApp behalten“, dort empfiehlt sie keine Regel mehr."
                        else "„Schützen“ nimmt Dateien dauerhaft von allen Regeln aus.",
                    size = 12,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dim("${files(hits.size)} · größte zuerst", Modifier.weight(1f), size = 13)
                    TextButton(
                        onClick = { chosen = if (all) emptySet() else hits.map { it.file.absolutePath }.toSet() },
                        enabled = hits.isNotEmpty(),
                    ) { Text(if (all) "Keine auswählen" else "Alle auswählen") }
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp)) {
                if (hits.isEmpty()) item { Dim("Hier ist nichts mehr zu tun.", Modifier.padding(8.dp)) }
                items(hits, key = { it.file.path }) { hit ->
                    val path = hit.file.absolutePath
                    HitRow(vm, hit, now, path in chosen) { on -> chosen = if (on) chosen + path else chosen - path }
                }
            }
            Column(
                Modifier.fillMaxWidth().background(Surface).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (picked.isEmpty()) "Nichts ausgewählt" else "${files(picked.size)} · ${vm.size(picked.sumOf { it.size })} ausgewählt",
                    color = if (picked.isEmpty()) TextDim else Accent,
                    fontSize = 14.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { if (keep) vm.keepFiles(paths) else vm.protectFiles(paths); chosen = emptySet() },
                        enabled = picked.isNotEmpty() && !vm.busy,
                    ) { Text(if (keep) "Behalten" else "Schützen") }
                    // Schließt die Liste, damit „Rückgängig“ in der Meldung zu sehen ist.
                    Button(
                        onClick = { vm.trashHits(id, paths); onClose() },
                        enabled = picked.isNotEmpty() && !vm.busy,
                        modifier = Modifier.weight(1f),
                    ) { Text("In den Papierkorb") }
                }
            }
        }
    }
}

@Composable
private fun HitRow(vm: MainViewModel, hit: Hit, now: Long, checked: Boolean, onCheck: (Boolean) -> Unit) {
    val name = hit.file.name
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Checkbox(checked = checked, onCheckedChange = onCheck, modifier = Modifier.semantics { contentDescription = "$name auswählen" })
        }
        Row(
            Modifier.weight(1f).clickable(enabled = Opener.canOpen(name)) { vm.open(hit.file) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Thumb(hit.file, name, 48)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(name, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val age = ((now - hit.modified) / Rules.DAY_MS).toInt()
                Dim("${vm.size(hit.size)} · ${days(age)} alt · ${hit.file.parentFile?.name.orEmpty()}", size = 12)
            }
        }
    }
}
