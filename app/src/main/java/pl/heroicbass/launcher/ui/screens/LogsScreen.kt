package pl.heroicbass.launcher.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import pl.heroicbass.launcher.core.logs.LogEntry
import pl.heroicbass.launcher.ui.MainViewModel
import java.text.DateFormat
import java.util.Date

@Composable
fun LogsScreen(vm: MainViewModel) {
    val s by vm.state.collectAsState()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { vm.refreshLogs() }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Logi", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { vm.refreshLogs(); s.openLog?.let { vm.openLog(it.entry) } }) { Icon(Icons.Default.Refresh, "Odśwież") }
        }
        Text("Udostępniane kopie nie zawierają tokenów ani kodów logowania.", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.padding(4.dp))
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LazyColumn(Modifier.width(300.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (s.logs.isEmpty()) item { Text("Brak logów – pojawią się po uruchomieniu gry.") }
                items(s.logs, key = { it.path }) { e -> LogRow(e, s.openLog?.entry?.path == e.path) { vm.openLog(e) } }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val open = s.openLog
                if (open == null) {
                    Text("Wybierz log z listy.")
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(open.entry.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            val f = vm.exportLog(open.entry)
                            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".logs", f)
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                                .putExtra(Intent.EXTRA_SUBJECT, "Heroic dla Bass OS – ${open.entry.name}")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            ctx.startActivity(Intent.createChooser(send, "Udostępnij log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }) { Icon(Icons.Default.Share, "Udostępnij") }
                        IconButton(onClick = { vm.deleteLog(open.entry) }) { Icon(Icons.Default.Delete, "Usuń") }
                    }
                    SelectionContainer(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
                        Text(open.text.ifBlank { "(pusty)" }, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LogRow(e: LogEntry, selected: Boolean, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = if (selected) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(10.dp)) {
            Text(e.name, style = MaterialTheme.typography.bodyMedium)
            Text("${e.kind.label} · ${e.sizeBytes / 1024} KB · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(e.modified))}",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Pasek działających gier z przyciskiem „Zatrzymaj” (wineserver -k). */
@Composable
fun RunningBar(vm: MainViewModel) {
    val s by vm.state.collectAsState()
    if (s.running.isEmpty()) return
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        s.running.forEach { r ->
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Działa: ${r.title}", modifier = Modifier.weight(1f))
                androidx.compose.material3.OutlinedButton(onClick = { vm.stop(r.key) }) { Text("Zatrzymaj grę") }
            }
        }
    }
}
