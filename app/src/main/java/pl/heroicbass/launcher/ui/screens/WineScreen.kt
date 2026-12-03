package pl.heroicbass.launcher.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.heroicbass.launcher.core.runtime.runners.RunnerSource
import pl.heroicbass.launcher.ui.MainViewModel

private fun mb(bytes: Long) = if (bytes <= 0) "" else "%.0f MB".format(bytes / 1_048_576.0)

/** Menedżer Wine – jak "Wine Manager" w Heroicu. */
@Composable
fun WineScreen(vm: MainViewModel) {
    val s by vm.state.collectAsState()
    LaunchedEffect(Unit) { if (s.releases.isEmpty()) vm.loadReleases() }
    var url by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Menedżer Wine", style = MaterialTheme.typography.headlineMedium)

        Text("Zainstalowane", style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Wbudowane (imagefs)", Modifier.weight(1f))
                    if (s.defaultRunnerId == null) Icon(Icons.Default.Star, "Domyślne", tint = MaterialTheme.colorScheme.secondary)
                    else TextButton(onClick = { vm.setDefaultRunner(null) }) { Text("Ustaw domyślne") }
                }
                s.installedRunners.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${r.label} – ${r.version}")
                            Text(mb(r.sizeOnDisk), style = MaterialTheme.typography.bodySmall)
                        }
                        if (s.defaultRunnerId == r.id) Icon(Icons.Default.Star, "Domyślne", tint = MaterialTheme.colorScheme.secondary)
                        else TextButton(onClick = { vm.setDefaultRunner(r.id) }) { Text("Ustaw domyślne") }
                        TextButton(onClick = { vm.removeRunner(r.id) }) { Text("Usuń") }
                    }
                }
            }
        }

        Text("Do pobrania", style = MaterialTheme.typography.titleLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            RunnerSource.entries.forEach { src ->
                FilterChip(s.runnerSource == src, { vm.selectRunnerSource(src) }, { Text(src.label) })
            }
            IconButton(onClick = { vm.loadReleases() }) { Icon(Icons.Default.Refresh, "Odśwież") }
        }
        Text(s.runnerSource.note, style = MaterialTheme.typography.bodySmall)
        if (s.releasesLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        s.releasesError?.let { Text("Błąd: $it", color = MaterialTheme.colorScheme.error) }

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(s.releases, key = { it.id }) { r ->
                val installed = s.installedRunners.any { it.id == r.id }
                val progress = s.runnerProgress[r.id]
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.version, style = MaterialTheme.typography.titleSmall)
                                Text(listOf(mb(r.size), r.publishedAt.take(10), if (r.checksumUrl != null) "SHA-512" else "").filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            when {
                                installed -> Text("Zainstalowane", color = MaterialTheme.colorScheme.secondary)
                                progress != null -> Text(progress.first)
                                else -> Button(onClick = { vm.installRunner(r) }) { Text("Pobierz") }
                            }
                        }
                        progress?.let { LinearProgressIndicator(progress = { it.second }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) }
                    }
                }
            }
        }

        Text("Własne archiwum (np. Wine zbudowane pod imagefs)", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(url, { url = it }, label = { Text("Adres .tar.xz / .tar.gz") }, singleLine = true, modifier = Modifier.weight(2f))
            OutlinedTextField(label, { label = it }, label = { Text("Nazwa") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { vm.installRunnerFromUrl(url, label) }, enabled = url.startsWith("https://")) { Text("Zainstaluj") }
        }
        s.runnerProgress[url]?.let { Text(it.first) }
    }
}
