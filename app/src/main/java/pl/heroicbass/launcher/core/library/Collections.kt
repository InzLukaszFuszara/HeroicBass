package pl.heroicbass.launcher.core.library

import kotlinx.serialization.Serializable
import pl.heroicbass.launcher.core.model.Game
import java.text.Collator
import java.util.Locale

/*
 * Porządkowanie biblioteki – jak w Heroicu: ulubione, ukryte, własne kategorie
 * (configStore 'games.favourites', 'games.hidden', 'games.customCategories'),
 * ostatnio grane (recent_games) i czas gry (playtime).
 */

@Serializable
data class PlayStats(val totalSeconds: Long = 0, val lastPlayed: Long = 0, val sessions: Int = 0)

@Serializable
data class LibraryPrefs(
    val favourites: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    /** nazwa kategorii -> klucze gier */
    val categories: Map<String, Set<String>> = emptyMap(),
    /** klucze gier, od ostatnio uruchomionej */
    val recent: List<String> = emptyList(),
    val playtime: Map<String, PlayStats> = emptyMap(),
    val maxRecent: Int = 5,
)

enum class SortOrder(val label: String) {
    TITLE("Alfabetycznie"),
    LAST_PLAYED("Ostatnio grane"),
    PLAYTIME("Czas gry"),
    INSTALLED_FIRST("Zainstalowane najpierw"),
}

/** Specjalne "kategorie" na pasku filtrów obok własnych. */
sealed class Shelf {
    data object All : Shelf()
    data object Favourites : Shelf()
    data object Uncategorized : Shelf()
    data class Category(val name: String) : Shelf()
}

class CategoryException(message: String) : Exception(message)

object Collections {
    private val collator = Collator.getInstance(Locale.forLanguageTag("pl-PL")).apply { strength = Collator.PRIMARY }

    fun toggleFavourite(p: LibraryPrefs, key: String) =
        p.copy(favourites = if (key in p.favourites) p.favourites - key else p.favourites + key)

    fun toggleHidden(p: LibraryPrefs, key: String) =
        p.copy(hidden = if (key in p.hidden) p.hidden - key else p.hidden + key)

    private fun cleanName(name: String): String {
        val n = name.trim().replace(Regex("\\s+"), " ")
        if (n.isEmpty()) throw CategoryException("Nazwa kategorii nie może być pusta")
        if (n.length > 40) throw CategoryException("Nazwa kategorii może mieć najwyżej 40 znaków")
        return n
    }

    private fun exists(p: LibraryPrefs, name: String, except: String? = null) =
        p.categories.keys.any { it.equals(name, ignoreCase = true) && !it.equals(except, ignoreCase = true) }

    fun addCategory(p: LibraryPrefs, name: String): LibraryPrefs {
        val n = cleanName(name)
        if (exists(p, n)) throw CategoryException("Kategoria „$n” już istnieje")
        return p.copy(categories = p.categories + (n to emptySet()))
    }

    fun renameCategory(p: LibraryPrefs, old: String, new: String): LibraryPrefs {
        val n = cleanName(new)
        val games = p.categories[old] ?: throw CategoryException("Nie ma kategorii „$old”")
        if (exists(p, n, except = old)) throw CategoryException("Kategoria „$n” już istnieje")
        // zachowujemy kolejność kategorii
        return p.copy(categories = p.categories.entries.associate { (k, v) -> if (k == old) n to games else k to v })
    }

    fun deleteCategory(p: LibraryPrefs, name: String) = p.copy(categories = p.categories - name)

    fun setInCategory(p: LibraryPrefs, category: String, key: String, member: Boolean): LibraryPrefs {
        val games = p.categories[category] ?: throw CategoryException("Nie ma kategorii „$category”")
        return p.copy(categories = p.categories + (category to if (member) games + key else games - key))
    }

    fun categoriesOf(p: LibraryPrefs, key: String): List<String> = p.categories.filterValues { key in it }.keys.toList()

    /** Zapis sesji gry: na początek listy ostatnich (bez powtórzeń, z limitem) i do czasu gry. */
    fun recordSession(p: LibraryPrefs, key: String, startEpochSec: Long, endEpochSec: Long): LibraryPrefs {
        val dur = (endEpochSec - startEpochSec).coerceAtLeast(0)
        val old = p.playtime[key] ?: PlayStats()
        return p.copy(
            recent = (listOf(key) + p.recent.filter { it != key }).take(50),
            playtime = p.playtime + (key to PlayStats(old.totalSeconds + dur, maxOf(old.lastPlayed, endEpochSec), old.sessions + 1)),
        )
    }

    /** Ostatnio grane – tylko gry wciąż obecne i nieukryte, z limitem maxRecent. */
    fun recentGames(p: LibraryPrefs, games: List<Game>): List<Game> {
        val byKey = games.associateBy { it.key }
        return p.recent.mapNotNull { byKey[it] }.filter { it.key !in p.hidden }.take(p.maxRecent)
    }

    fun removeFromRecent(p: LibraryPrefs, key: String) = p.copy(recent = p.recent - key)

    /** Usuwa ślady gier, których nie ma już w bibliotece (np. po wylogowaniu ze sklepu). */
    fun prune(p: LibraryPrefs, existing: Set<String>) = p.copy(
        favourites = p.favourites.intersect(existing),
        hidden = p.hidden.intersect(existing),
        categories = p.categories.mapValues { it.value.intersect(existing) },
        recent = p.recent.filter { it in existing },
    )

    fun shelf(p: LibraryPrefs, games: List<Game>, shelf: Shelf): List<Game> = when (shelf) {
        Shelf.All -> games
        Shelf.Favourites -> games.filter { it.key in p.favourites }
        Shelf.Uncategorized -> { val all = p.categories.values.flatten().toSet(); games.filter { it.key !in all } }
        is Shelf.Category -> { val set = p.categories[shelf.name].orEmpty(); games.filter { it.key in set } }
    }

    fun visible(p: LibraryPrefs, games: List<Game>, showHidden: Boolean) =
        if (showHidden) games else games.filter { it.key !in p.hidden }

    fun sort(p: LibraryPrefs, games: List<Game>, order: SortOrder, favouritesFirst: Boolean = true): List<Game> {
        val byTitle = Comparator<Game> { a, b -> collator.compare(a.title, b.title) }
        val base: Comparator<Game> = when (order) {
            SortOrder.TITLE -> byTitle
            SortOrder.LAST_PLAYED -> compareByDescending<Game> { p.playtime[it.key]?.lastPlayed ?: 0L }.then(byTitle)
            SortOrder.PLAYTIME -> compareByDescending<Game> { p.playtime[it.key]?.totalSeconds ?: 0L }.then(byTitle)
            SortOrder.INSTALLED_FIRST -> compareByDescending<Game> { it.installed }.then(byTitle)
        }
        val cmp = if (favouritesFirst) compareByDescending<Game> { it.key in p.favourites }.then(base) else base
        return games.sortedWith(cmp)
    }

    /** "2 godz. 15 min", "45 min", "mniej niż minuta", "nigdy". */
    fun formatPlaytime(seconds: Long): String = when {
        seconds <= 0 -> "nigdy"
        seconds < 60 -> "mniej niż minuta"
        seconds < 3600 -> "${seconds / 60} min"
        else -> "${seconds / 3600} godz." + ((seconds % 3600) / 60).let { if (it > 0) " $it min" else "" }
    }
}
