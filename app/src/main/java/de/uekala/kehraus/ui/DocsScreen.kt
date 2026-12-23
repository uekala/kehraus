package de.uekala.kehraus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.uekala.kehraus.MainViewModel
import de.uekala.kehraus.core.DocSearch
import java.io.File

/** Einsortierte Belege nach ihrem Text durchsuchen, öffnen oder als „kein Beleg“ zurücklegen. */
@Composable
internal fun DocsScreen(vm: MainViewModel, onClose: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val found = remember(vm.docs, query) { DocSearch.find(vm.docs, query) }
    val unread = vm.docs.count { it.text.isEmpty() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Bg).safeDrawingPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Belege", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                TextButton(onClick = onClose) { Text("Schließen") }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text("Laden, Betrag, Stichwort …") }, modifier = Modifier.fillMaxWidth(),
            )
            Dim("${found.size} von ${vm.docs.size} Belegen", size = 13)
            if (unread > 0) {
                Dim(
                    if (vm.sortDocs) "$unread Belege sind noch nicht gelesen. Das holt der nächste Lauf nach."
                    else "$unread Belege sind noch nicht gelesen. Dafür muss „Belege und Dokumente“ unter „Regeln“ eingeschaltet sein.",
                    size = 12,
                )
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(found, key = { it.doc.path }) { match ->
                    val d = match.doc
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface)
                            .clickable { vm.open(File(d.path)) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Thumb(File(d.path), d.name, 64)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.name, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Dim(dateTime(d.modified).substringBefore(','), size = 12)
                            if (match.snippet.isNotEmpty()) Text(match.snippet, color = TextDim, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (d.path in vm.docsUndoable) {
                                TextButton(onClick = { vm.notADoc(d.path) }, enabled = !vm.busy) { Text("Kein Beleg – zurücklegen") }
                            }
                        }
                    }
                }
            }
        }
    }
}
