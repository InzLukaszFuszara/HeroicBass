package pl.heroicbass.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import pl.heroicbass.launcher.core.library.Collections
import pl.heroicbass.launcher.core.library.Shelf
import pl.heroicbass.launcher.core.library.SortOrder
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.ui.MainViewModel

/** Pasek półek: Wszystkie, Ulubione, własne kategorie, Bez kategorii + sortowanie i ukryte. */
@Composable
fun ShelfBar(vm: MainViewModel, onManage: () -> Unit) {
    val s by vm.state.collectAsState()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(s.shelf == Shelf.All, { vm.setShelf(Shelf.All) }, { Text("Wszystkie") })
        FilterChip(s.shelf == Shelf.Favourites, { vm.setShelf(Shelf.Favourites) }, { Text("★ Ulubione (${s.prefs.favourites.size})") })
        s.prefs.categories.forEach { (name, keys) ->
            FilterChip(s.shelf == Shelf.Category(name), { vm.setShelf(Shelf.Category(name)) }, { Text("$name (${keys.size})") })
        }
        if (s.prefs.categories.isNotEmpty()) FilterChip(s.shelf == Shelf.Uncategorized, { vm.setShelf(Shelf.Uncategorized) }, { Text("Bez kategorii") })
        TextButton(onClick = onManage) { Text("Kategorie…") }
        var open by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { open = true }) { Text("Sortuj: ${s.sort.label}") }
            DropdownMenu(open, { open = false }) {
                SortOrder.entries.forEach { o -> DropdownMenuItem(text = { Text(o.label) }, onClick = { vm.setSort(o); open = false }) }
            }
        }
        FilterChip(s.showHidden, { vm.setShowHidden(!s.showHidden) }, { Text("Pokaż ukryte (${s.prefs.hidden.size})") })
        OutlinedButton(onClick = { vm.setConsoleMode(true) }) {
            Icon(Icons.Default.SportsEsports, null); Text(" Tryb konsoli")
        }
    }
}

/** Ostatnio grane – poziomy pasek nad biblioteką. */
@Composable
fun RecentRow(vm: MainViewModel, games: List<Game>, onOpen: (Game) -> Unit) {
    val s by vm.state.collectAsState()
    if (games.isEmpty()) return
    Column {
        Text("Ostatnio grane", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 4.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(games, key = { "recent-" + it.key }) { g ->
                Card(Modifier.width(220.dp).clickable { onOpen(g) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        g.coverUrl?.let { AsyncImage(it, g.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    }
                    Column(Modifier.padding(8.dp)) {
                        Text(g.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Collections.formatPlaytime(s.prefs.playtime[g.key]?.totalSeconds ?: 0), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

/** Sekcja w oknie gry: ulubiona, ukryta, kategorie, czas gry. */
@Composable
fun GameOrganizeSection(vm: MainViewModel, g: Game) {
    val s by vm.state.collectAsState()
    val p = s.prefs
    val stats = p.playtime[g.key]
    Text("Czas gry: ${Collections.formatPlaytime(stats?.totalSeconds ?: 0)}" +
        (stats?.lastPlayed?.takeIf { it > 0 }?.let { " · ostatnio " + java.text.SimpleDateFormat("d.MM.yyyy HH:mm").format(java.util.Date(it * 1000)) } ?: "") +
        (stats?.sessions?.takeIf { it > 0 }?.let { " · sesji: $it" } ?: ""),
        style = MaterialTheme.typography.bodySmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(g.key in p.favourites, { vm.toggleFavourite(g.key) }, { Text(if (g.key in p.favourites) "★ Ulubiona" else "☆ Do ulubionych") })
        FilterChip(g.key in p.hidden, { vm.toggleHidden(g.key) }, { Text(if (g.key in p.hidden) "Ukryta" else "Ukryj") })
        if (g.key in p.recent) TextButton(onClick = { vm.removeFromRecent(g.key) }) { Text("Usuń z ostatnio granych") }
    }
    if (p.categories.isNotEmpty()) {
        Text("Kategorie", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            p.categories.forEach { (name, keys) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.setInCategory(name, g.key, g.key !in keys) }) {
                    Checkbox(g.key in keys, null); Text(name, Modifier.padding(end = 12.dp))
                }
            }
        }
    }
}

/** Zarządzanie kategoriami: dodawanie, zmiana nazwy, usuwanie (Heroic: CategoriesManager). */
@Composable
fun CategoriesDialog(vm: MainViewModel, onClose: () -> Unit) {
    val s by vm.state.collectAsState()
    var newName by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { vm.clearCategoryError(); onClose() },
        title = { Text("Kategorie") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (s.prefs.categories.isEmpty()) Text("Nie masz jeszcze kategorii.")
                s.prefs.categories.forEach { (name, keys) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (editing == name) {
                            OutlinedTextField(editName, { editName = it }, singleLine = true, modifier = Modifier.weight(1f))
                            TextButton(onClick = { vm.renameCategory(name, editName); editing = null }) { Text("Zapisz") }
                        } else {
                            Text("$name (${keys.size})", Modifier.weight(1f))
                            IconButton(onClick = { editing = name; editName = name }) { Icon(Icons.Default.Edit, "Zmień nazwę") }
                            IconButton(onClick = { vm.deleteCategory(name) }) { Icon(Icons.Default.Delete, "Usuń") }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(newName, { newName = it; vm.clearCategoryError() }, label = { Text("Nowa kategoria") }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(onClick = { vm.addCategory(newName); newName = "" }, enabled = newName.isNotBlank()) { Text("Dodaj") }
                }
                s.categoryError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { vm.clearCategoryError(); onClose() }) { Text("Zamknij") } },
    )
}
