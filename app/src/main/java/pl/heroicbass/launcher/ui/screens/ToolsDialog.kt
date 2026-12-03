package pl.heroicbass.launcher.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import pl.heroicbass.launcher.core.runtime.EnvVars
import pl.heroicbass.launcher.core.runtime.WineTool
import pl.heroicbass.launcher.core.runtime.Winetricks
import pl.heroicbass.launcher.core.runtime.Wrapper
import pl.heroicbass.launcher.data.saves.SyncDirection
import pl.heroicbass.launcher.ui.MainViewModel
import pl.heroicbass.launcher.ui.ToolsState

/** Zapisy w chmurze, zmienne środowiskowe, nakładki i narzędzia Wine jednej gry. */
@Composable
fun ToolsDialog(vm: MainViewModel, t: ToolsState) {
    var cfg by remember(t.game.key) { mutableStateOf(vm.config(t.game)) }
    var envText by remember(t.game.key) { mutableStateOf(EnvVars.format(cfg.extraEnv)) }
    val wrappers = remember(t.game.key) { mutableStateListOf<Wrapper>().apply { addAll(cfg.wrappers) } }
    var verbs by remember { mutableStateOf("") }
    var exe by remember { mutableStateOf(t.game.installPath?.let { "$it/" } ?: "") }

    fun save() = vm.saveConfig(t.game, cfg.copy(extraEnv = EnvVars.parse(envText), wrappers = wrappers.filter { it.exe.isNotBlank() }))

    AlertDialog(
        onDismissRequest = { save(); vm.closeTools() },
        title = { Text("Zapisy i narzędzia: ${t.game.title}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 600.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // ---------------- chmura
                Text("Zapisy w chmurze", style = MaterialTheme.typography.titleMedium)
                if (!t.saveSupported) {
                    Text("Ta gra nie obsługuje zapisów w chmurze (albo brakuje danych – odśwież bibliotekę lub zainstaluj ponownie).")
                } else {
                    t.saveLocations.forEach { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                    t.saveStatus?.let { Text(it) }
                    if (t.saveBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.syncSaves(SyncDirection.AUTO) }, enabled = !t.saveBusy) { Text("Synchronizuj") }
                        OutlinedButton(onClick = { vm.syncSaves(SyncDirection.UPLOAD) }, enabled = !t.saveBusy) { Text("Wyślij do chmury") }
                        OutlinedButton(onClick = { vm.syncSaves(SyncDirection.DOWNLOAD) }, enabled = !t.saveBusy) { Text("Pobierz z chmury") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Synchronizuj automatycznie przy starcie i zamknięciu gry", Modifier.weight(1f))
                        Switch(cfg.autoSyncSaves, { cfg = cfg.copy(autoSyncSaves = it) })
                    }
                }
                HorizontalDivider()

                // ---------------- zmienne środowiskowe
                Text("Zmienne środowiskowe", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(envText, { envText = it }, label = { Text("NAZWA=wartość, jedna na linię (np. DXVK_HUD=fps, PATH=\$PATH:/moj)") },
                    minLines = 3, modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
                EnvVars.validate(EnvVars.parse(envText)).forEach {
                    Text("${it.name}: ${it.message}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()

                // ---------------- nakładki
                Text("Nakładki (wrappery)", style = MaterialTheme.typography.titleMedium)
                Text("Programy uruchamiane przed Wine, w podanej kolejności – np. własny skrypt.", style = MaterialTheme.typography.bodySmall)
                wrappers.forEachIndexed { i, w ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(w.exe, { wrappers[i] = w.copy(exe = it) }, label = { Text("Program") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(w.args, { wrappers[i] = w.copy(args = it) }, label = { Text("Parametry") }, singleLine = true, modifier = Modifier.weight(1f))
                        IconButton(onClick = { wrappers.removeAt(i) }) { Icon(Icons.Default.Delete, "Usuń") }
                    }
                }
                TextButton(onClick = { wrappers.add(Wrapper("")) }) { Text("+ Dodaj nakładkę") }
                HorizontalDivider()

                // ---------------- narzędzia Wine
                Text("Narzędzia Wine", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WineTool.entries.forEach { tool -> OutlinedButton(onClick = { vm.runWineTool(tool) }) { Text(tool.label) } }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(exe, { exe = it }, label = { Text("Uruchom plik .exe w prefiksie gry") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { vm.runWineTool(null, exe.trim()) }, enabled = exe.trim().endsWith(".exe", true) || exe.trim().endsWith(".msi", true)) { Text("Uruchom") }
                }

                Text("Winetricks", style = MaterialTheme.typography.titleSmall)
                if (!vm.bashAvailable()) Text("W imagefs nie ma bash – winetricks nie zadziała (docs/IMAGEFS.md).", color = MaterialTheme.colorScheme.error)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Winetricks.POPULAR.forEach { v -> AssistChip(onClick = { verbs = (verbs.split(' ').filter { it.isNotBlank() } + v).distinct().joinToString(" ") }, label = { Text(v) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(verbs, { verbs = it }, label = { Text("Komponenty, np. vcrun2022 d3dcompiler_47") }, singleLine = true, modifier = Modifier.weight(1f))
                    val list = verbs.split(' ').filter { it.isNotBlank() }
                    Button(onClick = { vm.runWinetricks(list) }, enabled = !t.winetricksBusy && list.isNotEmpty() && list.all(Winetricks::validVerb)) { Text("Zainstaluj") }
                    OutlinedButton(onClick = vm::listVerbs, enabled = !t.winetricksBusy) { Text("Zainstalowane") }
                }
                if (t.winetricksBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (t.installedVerbs.isNotEmpty()) Text("Zainstalowane: " + t.installedVerbs.joinToString(", "))
                if (t.output.isNotBlank()) Text(t.output, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        },
        confirmButton = { Button(onClick = { save(); vm.closeTools() }) { Text("Zapisz i zamknij") } },
    )
}
