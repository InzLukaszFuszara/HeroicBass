package pl.heroicbass.launcher.core.library

import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.Store
import java.text.Collator
import java.util.Locale

data class LibraryFilter(
    val store: Store? = null,
    val onlyInstalled: Boolean = false,
    val query: String = "",
)

/** Scala biblioteki ze wszystkich sklepów w jedną listę, jak widok "Biblioteka" w Heroicu. */
object Library {
    private val collator: Collator = Collator.getInstance(Locale.forLanguageTag("pl-PL")).apply {
        strength = Collator.PRIMARY
    }

    /**
     * Łączy listy ze sklepów. Gra o tym samym kluczu (sklep + id) występuje raz;
     * stan instalacji z [installed] ma pierwszeństwo przed danymi ze sklepu.
     */
    fun merge(fromStores: List<List<Game>>, installed: Map<String, Game> = emptyMap()): List<Game> {
        val byKey = LinkedHashMap<String, Game>()
        fromStores.flatten().forEach { g -> byKey.putIfAbsent(g.key, g) }
        installed.forEach { (key, inst) ->
            val base = byKey[key]
            // Dane instalacji (ścieżka, exe, redist, wersja) z lokalnego zapisu,
            // tytuł i okładka – aktualne ze sklepu.
            byKey[key] = base?.let {
                inst.copy(
                    installed = true,
                    title = it.title,
                    coverUrl = it.coverUrl ?: inst.coverUrl,
                    developer = it.developer.ifBlank { inst.developer },
                    namespace = inst.namespace ?: it.namespace,
                    catalogItemId = inst.catalogItemId ?: it.catalogItemId,
                )
            } ?: inst.copy(installed = true)
        }
        return byKey.values.sortedWith { a, b -> collator.compare(a.title, b.title) }
    }

    fun filter(games: List<Game>, f: LibraryFilter): List<Game> {
        val q = f.query.trim()
        return games.filter { g ->
            (f.store == null || g.store == f.store) &&
                (!f.onlyInstalled || g.installed) &&
                (q.isEmpty() || normalize(g.title).contains(normalize(q)))
        }
    }

    /** Wyszukiwanie bez rozróżniania wielkości liter i polskich znaków ("zolw" znajdzie "Żółw"). */
    fun normalize(s: String): String {
        val map = mapOf(
            'ą' to 'a', 'ć' to 'c', 'ę' to 'e', 'ł' to 'l', 'ń' to 'n',
            'ó' to 'o', 'ś' to 's', 'ź' to 'z', 'ż' to 'z',
        )
        return s.lowercase(Locale.ROOT).map { map[it] ?: it }.joinToString("")
    }
}
