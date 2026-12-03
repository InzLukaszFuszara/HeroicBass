package pl.heroicbass.launcher.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.heroicbass.launcher.ui.ImportState
import pl.heroicbass.launcher.ui.InstallDialogState
import pl.heroicbass.launcher.ui.MainViewModel
import pl.heroicbass.launcher.ui.VerifyState
import java.util.Locale

fun formatSize(bytes: Long): String = when {
    bytes <= 0 -> "0 MB"
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    else -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
}

private fun languageName(tag: String): String =
    Locale.forLanguageTag(tag).getDisplayName(Locale.forLanguageTag("pl")).replaceFirstChar { it.uppercase() }.ifBlank { tag }

/** Okno instalacji – jak DownloadDialog w Heroicu: język, DLC, komponenty, ścieżka, rozmiar. */
@Composable
fun InstallDialog(vm: MainViewModel, d: InstallDialogState) {
    val info = d.info
    val o = d.options
    AlertDialog(
        onDismissRequest = vm::closeInstall,
        title = { Text("Instalacja: ${d.game.title}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    d.error != null -> Text("Nie udało się pobrać informacji: ${d.error}", color = MaterialTheme.colorScheme.error)
                    info == null -> { Text("Pobieranie informacji o grze…"); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    else -> {
                        Text("Wersja: ${info.version}", style = MaterialTheme.typography.bodySmall)
                        if (info.languages.isNotEmpty()) {
                            var open by remember { mutableStateOf(false) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Język", Modifier.weight(1f))
                                Box {
                                    OutlinedButton(onClick = { open = true }) { Text(languageName(o.language)) }
                                    DropdownMenu(open, { open = false }) {
                                        info.languages.forEach { l ->
                                            DropdownMenuItem(text = { Text(languageName(l)) }, onClick = { vm.updateInstallOptions(o.copy(language = l)); open = false })
                                        }
                                    }
                                }
                            }
                        }
                        if (info.dlcs.isNotEmpty()) {
                            Text("Dodatki (DLC)", style = MaterialTheme.typography.titleSmall)
                            info.dlcs.forEach { dlc ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable(enabled = dlc.owned) {
                                    vm.updateInstallOptions(o.copy(dlcIds = if (dlc.id in o.dlcIds) o.dlcIds - dlc.id else o.dlcIds + dlc.id))
                                }) {
                                    Checkbox(dlc.id in o.dlcIds, null, enabled = dlc.owned)
                                    Text(dlc.name.ifBlank { dlc.id }, Modifier.weight(1f))
                                    Text(if (dlc.owned) formatSize(dlc.diskSize) else "nieposiadane", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        if (info.optionalTags.isNotEmpty()) {
                            Text("Komponenty", style = MaterialTheme.typography.titleSmall)
                            val selected = o.epicTags ?: info.optionalTags.toSet()
                            info.optionalTags.forEach { tag ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable {
                                    val next = if (tag in selected) selected - tag else selected + tag
                                    vm.updateInstallOptions(o.copy(epicTags = if (next == info.optionalTags.toSet()) null else next))
                                }) { Checkbox(tag in selected, null); Text(tag) }
                            }
                        }
                        OutlinedTextField(o.baseDir, { vm.updateInstallOptions(o.copy(baseDir = it)) },
                            label = { Text("Katalog instalacji (powstanie w nim „${info.folderName}”)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        val (download, disk) = info.sizes(o)
                        Text("Do pobrania: ${formatSize(download)} · Na dysku: ${formatSize(disk)} · Wolne: ${if (d.freeBytes == Long.MAX_VALUE) "?" else formatSize(d.freeBytes)}")
                        val missing = info.missingSpace(o, d.freeBytes)
                        if (missing > 0) Text("Brakuje ${formatSize(missing)} miejsca", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            val ready = info != null && info.missingSpace(o, d.freeBytes) == 0L && o.baseDir.isNotBlank()
            Button(onClick = vm::confirmInstall, enabled = ready) { Text("Zainstaluj") }
        },
        dismissButton = { TextButton(onClick = vm::closeInstall) { Text("Anuluj") } },
    )
}

/** Weryfikacja plików i naprawa (Heroic: "Verify and repair"). */
@Composable
fun VerifyDialog(vm: MainViewModel, v: VerifyState) {
    AlertDialog(
        onDismissRequest = vm::closeVerify,
        title = { Text("Weryfikacja: ${v.game.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val r = v.report
                when {
                    v.error != null -> Text("Błąd: ${v.error}", color = MaterialTheme.colorScheme.error)
                    r == null -> {
                        Text("Sprawdzanie plików ${v.done} / ${if (v.total == 0) "?" else v.total}")
                        LinearProgressIndicator(progress = { if (v.total == 0) 0f else v.done / v.total.toFloat() }, modifier = Modifier.fillMaxWidth())
                    }
                    r.ok -> Text("Wszystkie pliki (${r.checked}) są poprawne.")
                    else -> {
                        Text("Sprawdzono ${r.checked} plików. Brakujące: ${r.missing.size}, uszkodzone: ${r.corrupted.size}.")
                        (r.missing.map { "brak: $it" } + r.corrupted.map { "uszkodzony: $it" }).take(8).forEach {
                            Text(it, style = MaterialTheme.typography.bodySmall)
                        }
                        if (r.problems > 8) Text("… i ${r.problems - 8} innych", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            if (v.report?.ok == false) Button(onClick = { vm.repair(v.game) }) { Text("Napraw") }
            else TextButton(onClick = vm::closeVerify) { Text("Zamknij") }
        },
        dismissButton = { if (v.report?.ok == false) TextButton(onClick = vm::closeVerify) { Text("Zamknij") } },
    )
}

/** Import gry z katalogu na dysku (Heroic: "Import Game"). */
@Composable
fun ImportDialog(vm: MainViewModel, st: ImportState) {
    AlertDialog(
        onDismissRequest = vm::closeImport,
        title = { Text("Import: ${st.game.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Wskaż katalog, w którym gra jest już zainstalowana (np. skopiowana z komputera z Windowsem).")
                OutlinedTextField(st.path, vm::setImportPath, label = { Text("Ścieżka do katalogu gry") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                st.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (st.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        },
        confirmButton = { Button(onClick = vm::confirmImport, enabled = !st.busy && st.path.isNotBlank()) { Text("Importuj") } },
        dismissButton = { TextButton(onClick = vm::closeImport) { Text("Anuluj") } },
    )
}
