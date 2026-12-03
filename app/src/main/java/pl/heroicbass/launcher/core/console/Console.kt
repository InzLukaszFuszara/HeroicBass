package pl.heroicbass.launcher.core.console

/*
 * Tryb konsoli (Heroic: screens/ConsoleMode) – obsługa padem na telewizorze.
 * Czysty model: półki z grami, fokus, zdarzenia z pada -> akcje.
 */

enum class ControllerLayout { XBOX, PS4, PS5, NINTENDO, STEAM_DECK }

/** Wykrywanie układu po identyfikatorach producenta USB (jak detectControllerLayout w Heroicu). */
object Controllers {
    fun detect(vendorId: Int, productId: Int, name: String = ""): ControllerLayout = when {
        vendorId == 0x054c && productId == 0x0ce6 -> ControllerLayout.PS5
        vendorId == 0x054c || Regex("ps3|ps4|dualshock", RegexOption.IGNORE_CASE).containsMatchIn(name) -> ControllerLayout.PS4
        vendorId == 0x28de && productId == 0x11ff -> ControllerLayout.STEAM_DECK
        vendorId == 0x057e || Regex("nintendo|switch|joy.?con|pro.?controller", RegexOption.IGNORE_CASE).containsMatchIn(name) -> ControllerLayout.NINTENDO
        else -> ControllerLayout.XBOX
    }

    fun actionLabel(l: ControllerLayout) = if (l == ControllerLayout.PS4 || l == ControllerLayout.PS5) "✕" else "A"
    fun backLabel(l: ControllerLayout) = if (l == ControllerLayout.PS4 || l == ControllerLayout.PS5) "◯" else "B"
    fun menuLabel(l: ControllerLayout) = when (l) {
        ControllerLayout.PS4, ControllerLayout.PS5 -> "Options"; ControllerLayout.NINTENDO -> "+"; else -> "Menu"
    }
    fun selectLabel(l: ControllerLayout) = when (l) {
        ControllerLayout.PS4, ControllerLayout.PS5 -> "Share"; ControllerLayout.NINTENDO -> "-"; else -> "View"
    }

    /**
     * Nintendo ma A i B zamienione fizycznie względem Xboxa. Gdy system zgłasza
     * przyciski pozycyjnie, potwierdzenie i powrót trzeba zamienić (jak w Heroicu).
     * [swapSetting]: null = automatycznie wg układu, true/false = wymuszone.
     */
    fun swapConfirm(l: ControllerLayout, swapSetting: Boolean?) = swapSetting ?: (l == ControllerLayout.NINTENDO)
}

/** Przycisk pada po przetłumaczeniu (pozycyjnie: SOUTH = A na Xboxie). */
enum class PadButton { SOUTH, EAST, WEST, NORTH, L1, R1, SELECT, START, GUIDE, UP, DOWN, LEFT, RIGHT }

enum class Direction { UP, DOWN, LEFT, RIGHT }

sealed class ConsoleAction {
    data class Launch(val key: String) : ConsoleAction()
    data class Details(val key: String) : ConsoleAction()
    data class ToggleFavourite(val key: String) : ConsoleAction()
    data object Back : ConsoleAction()
    data object Exit : ConsoleAction()
    data object None : ConsoleAction()
}

data class ShelfRow(val title: String, val keys: List<String>)

/** Fokus na półkach – wiersz i kolumna; każdy wiersz pamięta swoją ostatnią kolumnę. */
data class ConsoleState(
    val rows: List<ShelfRow>,
    val row: Int = 0,
    val cols: List<Int> = List(rows.size) { 0 },
    val detailsOpen: Boolean = false,
) {
    val focusedKey: String? get() = rows.getOrNull(row)?.keys?.getOrNull(cols.getOrElse(row) { 0 })
    val col: Int get() = cols.getOrElse(row) { 0 }
}

object ConsoleNav {
    /** Półki trybu konsoli: ostatnio grane, ulubione, zainstalowane, reszta – puste pomijane. */
    fun rows(recent: List<String>, favourites: List<String>, installed: List<String>, others: List<String>) = listOf(
        ShelfRow("Ostatnio grane", recent),
        ShelfRow("Ulubione", favourites),
        ShelfRow("Zainstalowane", installed),
        ShelfRow("Biblioteka", others),
    ).filter { it.keys.isNotEmpty() }

    fun move(s: ConsoleState, d: Direction): ConsoleState {
        if (s.rows.isEmpty() || s.detailsOpen) return s
        return when (d) {
            Direction.LEFT -> s.copy(cols = s.cols.toMutableList().also { it[s.row] = (s.col - 1).coerceAtLeast(0) })
            Direction.RIGHT -> s.copy(cols = s.cols.toMutableList().also { it[s.row] = (s.col + 1).coerceAtMost(s.rows[s.row].keys.lastIndex) })
            Direction.UP -> s.copy(row = (s.row - 1).coerceAtLeast(0))
            Direction.DOWN -> s.copy(row = (s.row + 1).coerceAtMost(s.rows.lastIndex))
        }
    }

    /** L1/R1 – skok o pięć gier, jak przewijanie stron. */
    fun page(s: ConsoleState, forward: Boolean): ConsoleState {
        if (s.rows.isEmpty()) return s
        val last = s.rows[s.row].keys.lastIndex
        val c = if (forward) (s.col + 5).coerceAtMost(last) else (s.col - 5).coerceAtLeast(0)
        return s.copy(cols = s.cols.toMutableList().also { it[s.row] = c })
    }

    /**
     * Obsługa przycisku. [swap] – zamiana potwierdzenia i powrotu (Nintendo).
     * Zwraca nowy stan i akcję dla aplikacji.
     */
    fun press(s: ConsoleState, b: PadButton, swap: Boolean): Pair<ConsoleState, ConsoleAction> {
        val confirm = if (swap) PadButton.EAST else PadButton.SOUTH
        val back = if (swap) PadButton.SOUTH else PadButton.EAST
        val key = s.focusedKey
        return when (b) {
            PadButton.UP -> move(s, Direction.UP) to ConsoleAction.None
            PadButton.DOWN -> move(s, Direction.DOWN) to ConsoleAction.None
            PadButton.LEFT -> move(s, Direction.LEFT) to ConsoleAction.None
            PadButton.RIGHT -> move(s, Direction.RIGHT) to ConsoleAction.None
            PadButton.L1 -> page(s, false) to ConsoleAction.None
            PadButton.R1 -> page(s, true) to ConsoleAction.None
            confirm -> when {
                key == null -> s to ConsoleAction.None
                s.detailsOpen -> s.copy(detailsOpen = false) to ConsoleAction.Launch(key)
                else -> s to ConsoleAction.Launch(key)
            }
            back -> if (s.detailsOpen) s.copy(detailsOpen = false) to ConsoleAction.Back else s to ConsoleAction.Exit
            PadButton.NORTH -> if (key != null) s to ConsoleAction.ToggleFavourite(key) else s to ConsoleAction.None
            PadButton.START, PadButton.WEST -> if (key != null) s.copy(detailsOpen = true) to ConsoleAction.Details(key) else s to ConsoleAction.None
            else -> s to ConsoleAction.None
        }
    }

    /** Po zmianie biblioteki – zachowujemy fokus na tej samej grze, jeśli jest. */
    fun refresh(old: ConsoleState, rows: List<ShelfRow>): ConsoleState {
        val key = old.focusedKey
        val cols = rows.mapIndexed { i, r -> old.cols.getOrElse(i) { 0 }.coerceIn(0, (r.keys.size - 1).coerceAtLeast(0)) }.toMutableList()
        var row = old.row.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        if (key != null) {
            val r = rows.indexOfFirst { key in it.keys }
            if (r >= 0 && rows.getOrNull(row)?.keys?.contains(key) != true) { row = r }
            if (r >= 0) cols[row] = rows[row].keys.indexOf(key).coerceAtLeast(0)
        }
        return ConsoleState(rows, row, cols, old.detailsOpen && key != null)
    }
}

/**
 * Gałka analogowa -> kierunki z powtarzaniem (Heroic: gamepadDeadzone,
 * gamepadInitialRepeatDelay, gamepadRepeatDelay).
 */
class StickRepeater(
    private val deadzone: Float = 0.5f,
    private val initialDelayMs: Long = 400,
    private val repeatMs: Long = 120,
) {
    private var held: Direction? = null
    private var nextAt = 0L

    fun direction(x: Float, y: Float): Direction? {
        if (kotlin.math.abs(x) < deadzone && kotlin.math.abs(y) < deadzone) return null
        return if (kotlin.math.abs(x) >= kotlin.math.abs(y)) { if (x > 0) Direction.RIGHT else Direction.LEFT }
        else { if (y > 0) Direction.DOWN else Direction.UP }
    }

    /** Zwraca kierunek do wykonania teraz albo null (czekamy na powtórzenie / gałka w spoczynku). */
    fun feed(x: Float, y: Float, nowMs: Long): Direction? {
        val d = direction(x, y)
        if (d == null) { held = null; return null }
        if (d != held) { held = d; nextAt = nowMs + initialDelayMs; return d }
        if (nowMs >= nextAt) { nextAt = nowMs + repeatMs; return d }
        return null
    }
}

/** Skrót Select + Start (przytrzymane razem) – wejście/wyjście z trybu konsoli. */
class ComboDetector(private val combo: Set<PadButton> = setOf(PadButton.SELECT, PadButton.START)) {
    private val down = mutableSetOf<PadButton>()
    private var fired = false

    /** true, gdy właśnie wciśnięto cały skrót (raz na przytrzymanie). */
    fun onDown(b: PadButton): Boolean {
        down += b
        if (!fired && down.containsAll(combo)) { fired = true; return true }
        return false
    }

    fun onUp(b: PadButton) { down -= b; if (!down.containsAll(combo)) fired = false }
}
