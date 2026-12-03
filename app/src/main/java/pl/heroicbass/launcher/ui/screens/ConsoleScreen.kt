package pl.heroicbass.launcher.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import pl.heroicbass.launcher.core.console.Controllers
import pl.heroicbass.launcher.core.library.Collections
import pl.heroicbass.launcher.ui.MainViewModel

/** Tryb konsoli – duże okładki na półkach, sterowanie padem (Heroic: ConsoleMode). */
@Composable
fun ConsoleScreen(vm: MainViewModel) {
    val s by vm.state.collectAsState()
    val c = s.console
    val l = s.layout
    val swap = Controllers.swapConfirm(l, s.swapSetting)
    val confirm = if (swap) Controllers.backLabel(l) else Controllers.actionLabel(l)
    val back = if (swap) Controllers.actionLabel(l) else Controllers.backLabel(l)
    val colState = rememberLazyListState()
    LaunchedEffect(c.row) { if (c.rows.isNotEmpty()) colState.animateScrollToItem(c.row) }

    Box(Modifier.fillMaxSize().background(Color(0xFF07080C))) {
        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Heroic dla Bass OS", style = MaterialTheme.typography.headlineMedium, color = Color.White, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.setConsoleMode(false) }) { Text("Wyjdź z trybu konsoli") }
            }
            Spacer(Modifier.height(12.dp))
            if (c.rows.isEmpty()) {
                Text("Biblioteka jest pusta. Zaloguj się do sklepu w zwykłym trybie.", color = Color.White)
            }
            LazyColumn(state = colState, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                itemsIndexed(c.rows, key = { _, r -> r.title }) { ri, row ->
                    val rowState = rememberLazyListState()
                    val focusedCol = c.cols.getOrElse(ri) { 0 }
                    LaunchedEffect(focusedCol) { rowState.animateScrollToItem((focusedCol - 1).coerceAtLeast(0)) }
                    Column {
                        Text(row.title, style = MaterialTheme.typography.titleLarge, color = if (ri == c.row) Color.White else Color(0xFF9AA0B0))
                        Spacer(Modifier.height(8.dp))
                        LazyRow(state = rowState, horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 10.dp, horizontal = 6.dp)) {
                            itemsIndexed(row.keys, key = { _, k -> "${row.title}-$k" }) { ci, key ->
                                val g = s.game(key) ?: return@itemsIndexed
                                val focused = ri == c.row && ci == focusedCol
                                val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "skala")
                                Column(
                                    Modifier.width(200.dp).scale(scale).clickable { vm.consoleFocus(ri, ci); if (focused) vm.play(g) },
                                ) {
                                    Box(
                                        Modifier.fillMaxWidth().aspectRatio(0.75f).clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF1C1F2A))
                                            .then(if (focused) Modifier.border(3.dp, MaterialTheme.colorScheme.secondary, RoundedCornerShape(10.dp)) else Modifier),
                                    ) {
                                        g.coverUrl?.let { AsyncImage(it, g.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                                            ?: Text(g.title, color = Color.White, modifier = Modifier.align(Alignment.Center).padding(8.dp))
                                        if (key in s.prefs.favourites) Text("★", color = Color(0xFFFFD54F), modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
                                        if (key in s.updates) Text("Aktualizacja", color = Color.White, style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).background(MaterialTheme.colorScheme.primary).padding(4.dp))
                                    }
                                    Text(g.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                        }
                    }
                }
            }

            // szczegóły gry pod fokusem
            s.game(c.focusedKey)?.let { g ->
                val stats = s.prefs.playtime[g.key]
                Text(
                    "${g.title} · ${g.store.label} · " + (if (g.installed) "zainstalowana" else "niezainstalowana") +
                        " · czas gry: ${Collections.formatPlaytime(stats?.totalSeconds ?: 0)}",
                    color = Color(0xFFCDD2DF), modifier = Modifier.padding(vertical = 8.dp),
                )
            }

            // podpowiedzi przycisków dla wykrytego pada
            val focusedInstalled = s.game(c.focusedKey)?.installed == true
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Hint(confirm, if (focusedInstalled) "Graj" else "Zainstaluj")
                Hint(back, "Wyjdź")
                Hint(if (l.name.startsWith("PS")) "△" else if (l.name == "NINTENDO") "X" else "Y", "Ulubiona")
                Hint("L1/R1", "Przewijanie")
                Hint("${Controllers.selectLabel(l)} + ${Controllers.menuLabel(l)}", "Tryb konsoli")
            }
        }
    }
}

@Composable
private fun Hint(button: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF2A2E3B)).padding(horizontal = 10.dp, vertical = 4.dp)) {
            Text(button, color = Color.White)
        }
        Text(" $label", color = Color(0xFFCDD2DF))
    }
}
