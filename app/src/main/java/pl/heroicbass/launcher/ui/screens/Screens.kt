package pl.heroicbass.launcher.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import pl.heroicbass.launcher.core.download.DownloadState
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.Store
import pl.heroicbass.launcher.core.runtime.CheckStatus
import pl.heroicbass.launcher.core.runtime.DisplayBackend
import pl.heroicbass.launcher.ui.MainViewModel
import pl.heroicbass.launcher.core.runtime.runners.RunnerResolver

@Composable
fun LibraryScreen(vm: MainViewModel) {
    val s by vm.state.collectAsState()
    var selected by remember { mutableStateOf<Game?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Biblioteka", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            OutlinedTextField(
                value = s.filter.query, onValueChange = { vm.setFilter(s.filter.copy(query = it)) },
                leadingIcon = { Icon(Icons.Default.Search, null) }, placeholder = { Text("Szukaj gry") },
                singleLine = true, modifier = Modifier.width(320.dp),
            )
            IconButton(onClick = { vm.refreshLibrary() }) { Icon(Icons.Default.Refresh, "Odśwież") }
            TextButton(onClick = { vm.checkUpdates() }, enabled = !s.checkingUpdates) {
                Text(if (s.checkingUpdates) "Sprawdzanie…" else "Sprawdź aktualizacje")
            }
        }
        var manageCategories by remember { mutableStateOf(false) }
        RunningBar(vm)
        ShelfBar(vm) { manageCategories = true }
        if (manageCategories) CategoriesDialog(vm) { manageCategories = false }
        if (s.shelf == pl.heroicbass.launcher.core.library.Shelf.All && s.filter.query.isBlank()) {
            RecentRow(vm, s.recentGames) { selected = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            FilterChip(s.filter.store == null, { vm.setFilter(s.filter.copy(store = null)) }, { Text("Wszystkie") })
            Store.entries.forEach { st ->
                FilterChip(s.filter.store == st, { vm.setFilter(s.filter.copy(store = st)) }, { Text(st.label) })
            }
            FilterChip(s.filter.onlyInstalled, { vm.setFilter(s.filter.copy(onlyInstalled = !s.filter.onlyInstalled)) }, { Text("Zainstalowane") })
        }
        if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (s.visibleGames.isEmpty() && !s.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Brak gier. Zaloguj się w zakładce Konta i odśwież bibliotekę.")
            }
        }
        LazyVerticalGrid(GridCells.Adaptive(170.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(s.visibleGames, key = { it.key }) { g ->
                GameCard(g, g.key in s.updates, g.key in s.prefs.favourites, g.key in s.prefs.hidden) { selected = g }
            }
        }
    }
    selected?.let { g -> GameDialog(vm, s.games.firstOrNull { it.key == g.key } ?: g, g.key in s.updates) { selected = null } }
    s.install?.let { InstallDialog(vm, it) }
    s.verify?.let { VerifyDialog(vm, it) }
    s.importing?.let { ImportDialog(vm, it) }
    s.tools?.let { ToolsDialog(vm, it) }
}

@Composable
private fun GameCard(g: Game, hasUpdate: Boolean, favourite: Boolean, hidden: Boolean, onClick: () -> Unit) {
    Card(Modifier.clickable(onClick = onClick).then(if (hidden) Modifier.alpha(0.45f) else Modifier)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.75f).background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (g.coverUrl != null) AsyncImage(g.coverUrl, g.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Text(g.title, Modifier.align(Alignment.Center).padding(8.dp))
            Text(
                g.store.label, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.7f)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
            if (g.installed) Icon(Icons.Default.CheckCircle, "Zainstalowana", tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
            if (favourite) Text("★", color = androidx.compose.ui.graphics.Color(0xFFFFD54F), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp))
            if (hasUpdate) Text(
                "Aktualizacja", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Text(g.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
    }
}

@Composable
private fun GameDialog(vm: MainViewModel, g: Game, hasUpdate: Boolean, onClose: () -> Unit) {
    var cfg by remember { mutableStateOf(vm.config(g)) }
    var args by remember { mutableStateOf(cfg.launchArgs.joinToString(" ")) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(g.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("${g.store.label}${if (g.developer.isNotBlank()) " · ${g.developer}" else ""}")
                GameOrganizeSection(vm, g)
                if (g.installed) {
                    Text("Wersja: ${g.version.ifBlank { "nieznana" }}" + (g.installPath?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        if (hasUpdate) Button(onClick = { vm.update(g); onClose() }) { Text("Aktualizuj") }
                        OutlinedButton(onClick = { vm.verify(g); onClose() }) { Text("Weryfikuj pliki") }
                        OutlinedButton(onClick = { vm.repair(g); onClose() }) { Text("Napraw") }
                    }
                    OutlinedButton(onClick = { vm.openTools(g); onClose() }, modifier = Modifier.padding(top = 6.dp)) {
                        Text("Zapisy w chmurze i narzędzia Wine")
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Ustawienia gry", style = MaterialTheme.typography.titleMedium)
                Toggle("DXVK (DirectX 9–11 → Vulkan)", cfg.dxvk) { cfg = cfg.copy(dxvk = it) }
                Toggle("VKD3D-Proton (DirectX 12)", cfg.vkd3d) { cfg = cfg.copy(vkd3d = it) }
                Toggle("DXVK-NVAPI (DLSS, Reflex – karty NVIDIA)", cfg.dxvkNvapi) { cfg = cfg.copy(dxvkNvapi = it) }
                RunnerPicker(vm, cfg.runnerId) { cfg = cfg.copy(runnerId = it) }
                Toggle("Esync", cfg.esync) { cfg = cfg.copy(esync = it) }
                Toggle("Licznik FPS", cfg.showFpsHud) { cfg = cfg.copy(showFpsHud = it) }
                OutlinedTextField(cfg.virtualDesktop ?: "", { cfg = cfg.copy(virtualDesktop = it.ifBlank { null }) },
                    label = { Text("Wirtualny pulpit, np. 1920x1080") }, singleLine = true)
                OutlinedTextField(args, { args = it }, label = { Text("Parametry uruchomienia") }, singleLine = true)
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (g.installed) {
                    OutlinedButton(onClick = { vm.uninstall(g); onClose() }) { Text("Odinstaluj") }
                    if (vm.isRunning(g.key)) {
                        Button(onClick = { vm.stop(g.key); onClose() }) { Text("Zatrzymaj grę") }
                    } else Button(onClick = {
                        vm.saveConfig(g, cfg.copy(launchArgs = args.split(' ').filter(String::isNotBlank)))
                        vm.play(g); onClose()
                    }) { Text("Graj") }
                } else {
                    OutlinedButton(onClick = { vm.openImport(g); onClose() }) { Text("Importuj") }
                    Button(onClick = { vm.install(g); onClose() }) { Text("Zainstaluj") }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { vm.saveConfig(g, cfg.copy(launchArgs = args.split(' ').filter(String::isNotBlank))); onClose() }) { Text("Zapisz i zamknij") }
        },
    )
}

@Composable
private fun RunnerPicker(vm: MainViewModel, selected: String?, onSelect: (String?) -> Unit) {
    val s by vm.state.collectAsState()
    var open by remember { mutableStateOf(false) }
    val label = when (selected) {
        null -> "Domyślna (" + (s.installedRunners.firstOrNull { it.id == s.defaultRunnerId }?.let { "${it.label} ${it.version}" } ?: "imagefs") + ")"
        RunnerResolver.BUILTIN_ID -> "Wbudowane (imagefs)"
        else -> s.installedRunners.firstOrNull { it.id == selected }?.let { "${it.label} ${it.version}" } ?: "Usunięta wersja – domyślna"
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("Wersja Wine", Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { open = true }) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            DropdownMenu(open, { open = false }) {
                DropdownMenuItem(text = { Text("Domyślna") }, onClick = { onSelect(null); open = false })
                DropdownMenuItem(text = { Text("Wbudowane (imagefs)") }, onClick = { onSelect(RunnerResolver.BUILTIN_ID); open = false })
                s.installedRunners.forEach { r ->
                    DropdownMenuItem(text = { Text("${r.label} ${r.version}") }, onClick = { onSelect(r.id); open = false })
                }
            }
        }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f)); Switch(value, onChange)
    }
}

@Composable
fun DownloadsScreen(vm: MainViewModel) {
    val list by vm.downloads.collectAsState()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Pobieranie", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = vm::clearFinished) { Text("Wyczyść zakończone") }
        }
        if (list.isEmpty()) Text("Kolejka jest pusta.")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.gameKey }) { t ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(t.title, style = MaterialTheme.typography.titleMedium)
                                Text("${t.store.label} · ${stateLabel(t.state)} · ${t.progressPercent}%" + (t.error?.let { " · $it" } ?: ""))
                            }
                            when (t.state) {
                                DownloadState.DOWNLOADING, DownloadState.QUEUED -> TextButton(onClick = { vm.pause(t.gameKey) }) { Text("Wstrzymaj") }
                                DownloadState.PAUSED -> TextButton(onClick = { vm.resume(t.gameKey) }) { Text("Wznów") }
                                else -> {}
                            }
                            if (t.state !in setOf(DownloadState.DONE, DownloadState.CANCELLED, DownloadState.FAILED)) {
                                TextButton(onClick = { vm.cancel(t.gameKey) }) { Text("Anuluj") }
                            }
                        }
                        LinearProgressIndicator(progress = { t.progressPercent / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    }
                }
            }
        }
    }
}

private fun stateLabel(s: DownloadState) = when (s) {
    DownloadState.QUEUED -> "w kolejce"; DownloadState.DOWNLOADING -> "pobieranie"
    DownloadState.PAUSED -> "wstrzymane"; DownloadState.DONE -> "gotowe"
    DownloadState.FAILED -> "błąd"; DownloadState.CANCELLED -> "anulowane"
}

@Composable
fun AccountsScreen(vm: MainViewModel) {
    val s by vm.state.collectAsState()
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Konta", style = MaterialTheme.typography.headlineMedium)
        // accountsVersion wymusza ponowne odczytanie stanu logowania po zmianie.
        androidx.compose.runtime.key(s.accountsVersion) { vm.clients.forEach { client ->
            var pasted by remember(client.store) { mutableStateOf("") }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(client.store.label, style = MaterialTheme.typography.titleLarge)
                    when {
                        client.isLoggedIn() -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Zalogowano" + (client.displayName()?.let { " jako $it" } ?: ""), Modifier.weight(1f))
                            OutlinedButton(onClick = { vm.logout(client.store) }) { Text("Wyloguj") }
                        }
                        client.loginUrl == null -> Text("Obsługa w przygotowaniu.")
                        else -> {
                            Text(
                                if (client.store == Store.EPIC) "1. Zaloguj się w przeglądarce. 2. Skopiuj całą wyświetloną odpowiedź JSON (albo sam kod authorizationCode). 3. Wklej poniżej."
                                else "1. Zaloguj się w przeglądarce. 2. Skopiuj adres strony, na którą zostaniesz przekierowany (zawiera code=…). 3. Wklej poniżej."
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(client.loginUrl))) }) { Text("Otwórz logowanie") }
                                OutlinedTextField(pasted, { pasted = it }, label = { Text("Wklej kod / adres") }, singleLine = true, modifier = Modifier.weight(1f))
                                Button(onClick = { vm.login(client.store, pasted) }, enabled = pasted.isNotBlank()) { Text("Zaloguj") }
                            }
                        }
                    }
                }
            }
        } }
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val s by vm.state.collectAsState()
    var url by remember { mutableStateOf("") }
    var sha by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Ustawienia", style = MaterialTheme.typography.headlineMedium)

        Text("Diagnostyka systemu", style = MaterialTheme.typography.titleLarge)
        s.checks.forEach { c ->
            Row(verticalAlignment = Alignment.Top) {
                val (icon, tint) = when (c.status) {
                    CheckStatus.OK -> Icons.Default.CheckCircle to MaterialTheme.colorScheme.secondary
                    CheckStatus.WARNING -> Icons.Default.Warning to MaterialTheme.colorScheme.tertiary
                    CheckStatus.ERROR -> Icons.Default.Error to MaterialTheme.colorScheme.error
                }
                Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Column { Text(c.title, style = MaterialTheme.typography.titleSmall); Text(c.message) }
            }
        }
        OutlinedButton(onClick = { vm.runDiagnostics() }) { Text("Sprawdź ponownie") }

        Text("Vulkan (wybór wersji DXVK i VKD3D)", style = MaterialTheme.typography.titleLarge)
        Text("Wykryto: ${s.vulkanDetected ?: "nieznana"}. Jak w Heroicu: Vulkan ≥1.4 – najnowszy DXVK, 1.3 – DXVK 2.7.1, 1.1–1.2 – DXVK 1.10.3 i VKD3D 2.6.")
        OutlinedTextField(s.vulkanOverride, { vm.setVulkanOverride(it) }, label = { Text("Wymuś wersję Vulkana, np. 1.3 (puste = automatycznie)") },
            singleLine = true, modifier = Modifier.fillMaxWidth())

        Text("Tryb konsoli", style = MaterialTheme.typography.titleLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Uruchamiaj aplikację w trybie konsoli (telewizor, pad)", Modifier.weight(1f))
            Switch(s.startInConsole, { vm.setStartInConsole(it) })
        }
        Text("Wykryty pad: ${s.layout.name.replace('_', ' ')}. Przycisk potwierdzenia:")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(s.swapSetting == null, { vm.setSwapSetting(null) }, { Text("Automatycznie") })
            FilterChip(s.swapSetting == false, { vm.setSwapSetting(false) }, { Text("Dolny (A / ✕)") })
            FilterChip(s.swapSetting == true, { vm.setSwapSetting(true) }, { Text("Prawy (styl Nintendo)") })
        }
        Text("Skrót Select + Start włącza i wyłącza tryb konsoli.", style = MaterialTheme.typography.bodySmall)

        Text("Wyświetlanie gier", style = MaterialTheme.typography.titleLarge)
        DisplayBackend.entries.forEach { b ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.setBackend(b) }) {
                RadioButton(s.backend == b, { vm.setBackend(b) }); Text(b.label)
            }
        }

        Text("Środowisko Wine (imagefs)", style = MaterialTheme.typography.titleLarge)
        Text("Archiwum z glibc, Wine, Mesa (RADV dla AMD) i PulseAudio, budowane w GitHub Actions projektu. Instrukcja: docs/IMAGEFS.md.")
        Button(onClick = { vm.installLatestImageFs() }) { Text("Pobierz najnowsze z GitHuba") }
        Text("Albo własne archiwum:", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(url, { url = it }, label = { Text("Adres archiwum imagefs (.tar.xz)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(sha, { sha = it }, label = { Text("SHA-256 (opcjonalnie)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { vm.installImageFs(url, sha) }, enabled = url.startsWith("https://")) { Text("Pobierz i zainstaluj") }
            s.imageFsStatus?.let { Text(it) }
        }
        Text("Heroic dla Bass OS 0.8.0 – nieoficjalny projekt inspirowany Heroic Games Launcher (GPL-3.0).",
            style = MaterialTheme.typography.bodySmall)
    }
}

