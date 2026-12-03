package pl.heroicbass.launcher.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.heroicbass.launcher.android.AndroidSystemProbe
import pl.heroicbass.launcher.android.GameLauncher
import pl.heroicbass.launcher.android.ImageFsInstaller
import pl.heroicbass.launcher.android.container
import pl.heroicbass.launcher.core.library.Library
import pl.heroicbass.launcher.core.library.LibraryFilter
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.GameConfig
import pl.heroicbass.launcher.core.model.Store
import pl.heroicbass.launcher.core.runtime.Check
import pl.heroicbass.launcher.core.runtime.DisplayBackend
import pl.heroicbass.launcher.core.runtime.SystemDiagnostics
import pl.heroicbass.launcher.core.runtime.runners.InstalledRunner
import pl.heroicbass.launcher.core.runtime.runners.RunnerRelease
import pl.heroicbass.launcher.core.runtime.runners.RunnerSource
import pl.heroicbass.launcher.android.androidVulkan
import pl.heroicbass.launcher.core.console.ComboDetector
import pl.heroicbass.launcher.core.console.ConsoleAction
import pl.heroicbass.launcher.core.console.ConsoleNav
import pl.heroicbass.launcher.core.console.ConsoleState
import pl.heroicbass.launcher.core.console.ControllerLayout
import pl.heroicbass.launcher.core.console.Controllers
import pl.heroicbass.launcher.core.console.Direction
import pl.heroicbass.launcher.core.console.PadButton
import pl.heroicbass.launcher.core.console.ShelfRow
import pl.heroicbass.launcher.core.console.StickRepeater
import pl.heroicbass.launcher.core.library.CategoryException
import pl.heroicbass.launcher.core.library.Collections
import pl.heroicbass.launcher.core.library.LibraryPrefs
import pl.heroicbass.launcher.core.library.Shelf
import pl.heroicbass.launcher.core.library.SortOrder
import pl.heroicbass.launcher.core.runtime.WineTool
import pl.heroicbass.launcher.core.saves.SaveStatus
import pl.heroicbass.launcher.data.saves.SyncDirection
import pl.heroicbass.launcher.core.install.ImportResult
import pl.heroicbass.launcher.core.install.InstallInfo
import pl.heroicbass.launcher.core.install.InstallInfos
import pl.heroicbass.launcher.core.install.InstallKind
import pl.heroicbass.launcher.core.install.InstallOptions
import pl.heroicbass.launcher.core.install.VerifyReport

data class RunningInfo(val key: String, val title: String, val startedAt: Long)
data class OpenLog(val entry: pl.heroicbass.launcher.core.logs.LogEntry, val text: String)

data class UiState(
    val games: List<Game> = emptyList(),
    val filter: LibraryFilter = LibraryFilter(),
    val loading: Boolean = false,
    val message: String? = null,
    val checks: List<Check> = emptyList(),
    val backend: DisplayBackend = DisplayBackend.TERMUX_X11,
    val imageFsStatus: String? = null,
    val accountsVersion: Int = 0,
    // --- Menedżer Wine ---
    val runnerSource: RunnerSource = RunnerSource.WINE_KRON4EK_WOW64,
    val releases: List<RunnerRelease> = emptyList(),
    val releasesLoading: Boolean = false,
    val releasesError: String? = null,
    val installedRunners: List<InstalledRunner> = emptyList(),
    val defaultRunnerId: String? = null,
    /** id wydania -> (opis, postęp 0..1) */
    val runnerProgress: Map<String, Pair<String, Float>> = emptyMap(),
    val vulkanOverride: String = "",
    // --- instalacja, aktualizacje, weryfikacja, import ---
    val updates: Set<String> = emptySet(),
    val checkingUpdates: Boolean = false,
    val install: InstallDialogState? = null,
    val verify: VerifyState? = null,
    val importing: ImportState? = null,
    val tools: ToolsState? = null,
    val vulkanDetected: String? = null,
    // --- porządkowanie biblioteki ---
    val prefs: LibraryPrefs = LibraryPrefs(),
    val shelf: Shelf = Shelf.All,
    val sort: SortOrder = SortOrder.TITLE,
    val showHidden: Boolean = false,
    val categoryError: String? = null,
    // --- tryb konsoli ---
    val consoleMode: Boolean = false,
    val console: ConsoleState = ConsoleState(emptyList()),
    val layout: ControllerLayout = ControllerLayout.XBOX,
    val swapSetting: Boolean? = null,
    val startInConsole: Boolean = false,
    // --- działające gry, logi ---
    val running: List<RunningInfo> = emptyList(),
    val logs: List<pl.heroicbass.launcher.core.logs.LogEntry> = emptyList(),
    val openLog: OpenLog? = null,
) {
    val visibleGames: List<Game>
        get() = Collections.sort(prefs, Collections.shelf(prefs, Collections.visible(prefs, Library.filter(games, filter), showHidden), shelf), sort)
    val recentGames: List<Game> get() = Collections.recentGames(prefs, games)
    fun game(key: String?) = games.firstOrNull { it.key == key }
}

data class InstallDialogState(
    val game: Game,
    val info: InstallInfo? = null,
    val options: InstallOptions,
    val error: String? = null,
    val freeBytes: Long = Long.MAX_VALUE,
)

data class VerifyState(val game: Game, val done: Int = 0, val total: Int = 0, val report: VerifyReport? = null, val error: String? = null)

data class ToolsState(
    val game: Game,
    val saveSupported: Boolean = false,
    val saveStatus: String? = null,
    val saveLocations: List<String> = emptyList(),
    val saveBusy: Boolean = false,
    val winetricksBusy: Boolean = false,
    val output: String = "",
    val installedVerbs: List<String> = emptyList(),
)

data class ImportState(val game: Game, val path: String = "", val busy: Boolean = false, val error: String? = null)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    val downloads = c.downloads
    val clients get() = c.clients

    init {
        c.onSessionEnded = { reloadPrefs() }
        c.running.addListener { list -> _state.update { it.copy(running = list.map { g -> RunningInfo(g.gameKey, g.title, g.startedAt) }) } }
        reloadPrefs()
        _state.update {
            it.copy(
                sort = runCatching { SortOrder.valueOf(c.storage.setting("sort") ?: "TITLE") }.getOrDefault(SortOrder.TITLE),
                startInConsole = c.storage.setting("startInConsole") == "true",
                consoleMode = c.storage.setting("startInConsole") == "true",
                swapSetting = c.storage.setting("swapConfirm")?.toBooleanStrictOrNull(),
            )
        }
        c.onInstalled = { key -> reloadInstalled(); _state.update { it.copy(updates = it.updates - key) } }
        refreshRunners()
        _state.update { it.copy(vulkanOverride = c.tools.vulkanOverride ?: "", vulkanDetected = androidVulkan(app)?.toString()) }
        _state.update { it.copy(games = Library.merge(listOf(c.storage.cachedLibrary().values.toList()), c.storage.installed())) }
        runDiagnostics()
    }

    fun setFilter(f: LibraryFilter) = _state.update { it.copy(filter = f) }
    fun dismissMessage() = _state.update { it.copy(message = null) }
    private fun msg(m: String) = _state.update { it.copy(message = m) }

    fun refreshLibrary() = viewModelScope.launch(Dispatchers.IO) {
        _state.update { it.copy(loading = true) }
        var anyFailed = false
        val lists = c.clients.filter { it.isLoggedIn() }.map { client ->
            runCatching { client.library() }.getOrElse { anyFailed = true; msg("${client.store.label}: ${it.message}"); emptyList() }
        }
        val merged = Library.merge(lists, c.storage.installed())
        c.storage.saveLibrary(merged)
        _state.update { it.copy(games = merged, loading = false) }
        // Czyścimy ulubione/kategorie tylko gdy wszystkie sklepy odpowiedziały – inaczej
        // chwilowy błąd jednego sklepu skasowałby ustawienia jego gier.
        if (!anyFailed && merged.isNotEmpty()) updatePrefs { Collections.prune(it, merged.map { g -> g.key }.toSet()) }
    }

    fun login(store: Store, pasted: String) = viewModelScope.launch(Dispatchers.IO) {
        runCatching { c.client(store).login(pasted) }
            .onSuccess { msg("Zalogowano do ${store.label}"); refreshLibrary() }
            .onFailure { msg(it.message ?: "Błąd logowania") }
        _state.update { it.copy(accountsVersion = it.accountsVersion + 1) }
    }

    fun logout(store: Store) {
        c.client(store).logout()
        _state.update { s -> s.copy(games = s.games.filter { it.store != store || it.installed }, accountsVersion = s.accountsVersion + 1) }
    }

    fun install(game: Game) = openInstall(game)
    fun pause(key: String) = c.queue.pause(key)
    fun resume(key: String) = c.queue.resume(key)
    fun cancel(key: String) = c.queue.cancel(key)
    fun clearFinished() = c.queue.clearFinished()

    fun config(game: Game): GameConfig = c.storage.config(game.key)
    fun saveConfig(game: Game, cfg: GameConfig) = c.storage.saveConfig(game.key, cfg)

    fun uninstall(game: Game) = viewModelScope.launch(Dispatchers.IO) {
        c.uninstall(game)
        _state.update { s -> s.copy(games = s.games.map { if (it.key == game.key) it.copy(installed = false, installPath = null) else it }) }
    }

    fun play(game: Game) = viewModelScope.launch(Dispatchers.IO) {
        val installed = c.storage.installed()[game.key] ?: game
        runCatching { GameLauncher(c).launch(installed, config(game), state.value.backend) { s -> msg(s) } }
            .onSuccess { msg("Uruchomiono „${game.title}”"); reloadPrefs() }
            .onFailure { msg(it.message ?: "Nie udało się uruchomić gry") }
    }

    fun stop(key: String) = viewModelScope.launch(Dispatchers.IO) {
        val title = state.value.running.firstOrNull { it.key == key }?.title ?: key
        msg("Zatrzymywanie „$title”…")
        val r = c.running.stop(key)
        msg(when (r) {
            pl.heroicbass.launcher.core.runtime.StopOutcome.NOT_RUNNING -> "„$title” już nie działa"
            pl.heroicbass.launcher.core.runtime.StopOutcome.KILLED -> "„$title” zamknięta siłą"
            else -> "Zatrzymano „$title”"
        })
    }

    fun isRunning(key: String) = state.value.running.any { it.key == key }

    // --- logi ---
    fun refreshLogs() = viewModelScope.launch(Dispatchers.IO) {
        _state.update { it.copy(logs = pl.heroicbass.launcher.core.logs.GameLogs.list(c.logDir)) }
    }

    fun openLog(e: pl.heroicbass.launcher.core.logs.LogEntry) = viewModelScope.launch(Dispatchers.IO) {
        _state.update { it.copy(openLog = OpenLog(e, pl.heroicbass.launcher.core.logs.GameLogs.tail(java.io.File(e.path)))) }
    }

    fun deleteLog(e: pl.heroicbass.launcher.core.logs.LogEntry) = viewModelScope.launch(Dispatchers.IO) {
        java.io.File(e.path).delete()
        _state.update { s -> s.copy(openLog = s.openLog?.takeIf { it.entry.path != e.path }) }
        refreshLogs()
    }

    /** Kopia bez sekretów w cache/shared-logs – udostępniana przez FileProvider. */
    fun exportLog(e: pl.heroicbass.launcher.core.logs.LogEntry): java.io.File =
        pl.heroicbass.launcher.core.logs.GameLogs.exportRedacted(java.io.File(e.path), java.io.File(java.io.File(getApplication<Application>().cacheDir, "shared-logs"), e.name))

    fun setBackend(b: DisplayBackend) { _state.update { it.copy(backend = b) }; runDiagnostics() }

    fun runDiagnostics() = viewModelScope.launch(Dispatchers.IO) {
        val checks = SystemDiagnostics.run(AndroidSystemProbe(getApplication()), state.value.backend)
        _state.update { it.copy(checks = checks) }
    }

    // ---------------- instalacja, aktualizacje, weryfikacja, import ----------------

    private fun reloadInstalled() = _state.update { s ->
        s.copy(games = Library.merge(listOf(s.games.map { g -> if (g.installed) g.copy(installed = false, installPath = null) else g }), c.storage.installed()))
    }

    fun openInstall(game: Game) {
        val opts = c.defaultOptions(game)
        _state.update { it.copy(install = InstallDialogState(game, options = opts, freeBytes = c.freeSpace(opts.baseDir))) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { c.installInfo(game) }
                .onSuccess { info ->
                    _state.update { s -> s.install?.let { d ->
                        val lang = if (info.languages.isEmpty()) d.options.language else InstallInfos.pickLanguage(info.languages, d.options.language)
                        s.copy(install = d.copy(info = info, options = d.options.copy(language = lang,
                            dlcIds = info.dlcs.filter { it.owned }.map { it.id }.toSet())))
                    } ?: s }
                }
                .onFailure { e -> _state.update { s -> s.copy(install = s.install?.copy(error = e.message ?: "Błąd")) } }
        }
    }

    fun updateInstallOptions(o: InstallOptions) = _state.update { s ->
        s.copy(install = s.install?.copy(options = o, freeBytes = c.freeSpace(o.baseDir)))
    }

    fun closeInstall() = _state.update { it.copy(install = null) }

    fun confirmInstall() {
        val d = state.value.install ?: return
        val size = d.info?.sizes(d.options)?.second ?: 0
        c.install(d.game, d.options, InstallKind.INSTALL, size)
        _state.update { it.copy(install = null) }
        msg("Dodano do kolejki: ${d.game.title}")
    }

    fun checkUpdates() = viewModelScope.launch(Dispatchers.IO) {
        _state.update { it.copy(checkingUpdates = true) }
        val keys = runCatching { c.checkUpdates() }.getOrElse { msg("Sprawdzanie aktualizacji: ${it.message}"); emptySet() }
        _state.update { it.copy(updates = keys, checkingUpdates = false) }
        msg(if (keys.isEmpty()) "Wszystkie gry są aktualne" else "Aktualizacje dostępne: ${keys.size}")
    }

    fun update(game: Game) {
        val g = c.storage.installed()[game.key] ?: game
        c.install(g, c.defaultOptions(g), InstallKind.UPDATE, g.sizeBytes)
        msg("Aktualizacja w kolejce: ${game.title}")
    }

    fun verify(game: Game) {
        val g = c.storage.installed()[game.key] ?: game
        _state.update { it.copy(verify = VerifyState(g)) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { c.verify(g) { d, t -> _state.update { s -> s.copy(verify = s.verify?.copy(done = d, total = t)) } } }
                .onSuccess { r -> _state.update { s -> s.copy(verify = s.verify?.copy(report = r)) } }
                .onFailure { e -> _state.update { s -> s.copy(verify = s.verify?.copy(error = e.message)) } }
        }
    }

    fun repair(game: Game) {
        val g = c.storage.installed()[game.key] ?: game
        c.install(g, c.defaultOptions(g), InstallKind.REPAIR, g.sizeBytes)
        _state.update { it.copy(verify = null) }
        msg("Naprawa w kolejce: ${game.title}")
    }

    fun closeVerify() = _state.update { it.copy(verify = null) }

    fun openImport(game: Game) = _state.update { it.copy(importing = ImportState(game, c.gamesDir.absolutePath + "/")) }
    fun setImportPath(p: String) = _state.update { it.copy(importing = it.importing?.copy(path = p, error = null)) }
    fun closeImport() = _state.update { it.copy(importing = null) }

    fun confirmImport() {
        val st = state.value.importing ?: return
        _state.update { it.copy(importing = st.copy(busy = true, error = null)) }
        viewModelScope.launch(Dispatchers.IO) {
            val r = runCatching { c.import(st.game, st.path.trim()) }.getOrElse { ImportResult.Error(it.message ?: "Błąd") }
            when (r) {
                is ImportResult.Ok -> {
                    _state.update { it.copy(importing = null) }
                    reloadInstalled()
                    msg("Zaimportowano „${st.game.title}”")
                    if (r.needsVerify) verify(st.game)
                }
                is ImportResult.Error -> _state.update { it.copy(importing = st.copy(busy = false, error = r.reason)) }
            }
        }
    }

    // ---------------- ulubione, ukryte, kategorie, sortowanie ----------------

    fun reloadPrefs() = _state.update { s -> s.copy(prefs = c.storage.libraryPrefs()).let { it.copy(console = ConsoleNav.refresh(it.console, consoleRows(it))) } }

    private fun updatePrefs(f: (LibraryPrefs) -> LibraryPrefs) {
        try {
            val p = c.storage.updateLibraryPrefs(f)
            _state.update { s -> s.copy(prefs = p, categoryError = null).let { it.copy(console = ConsoleNav.refresh(it.console, consoleRows(it))) } }
        } catch (e: CategoryException) {
            _state.update { it.copy(categoryError = e.message) }
        }
    }

    fun toggleFavourite(key: String) = updatePrefs { Collections.toggleFavourite(it, key) }
    fun toggleHidden(key: String) = updatePrefs { Collections.toggleHidden(it, key) }
    fun addCategory(name: String) = updatePrefs { Collections.addCategory(it, name) }
    fun renameCategory(old: String, new: String) {
        updatePrefs { Collections.renameCategory(it, old, new) }
        val sh = state.value.shelf
        if (sh is Shelf.Category && sh.name == old && state.value.categoryError == null) setShelf(Shelf.Category(new.trim()))
    }
    fun deleteCategory(name: String) { updatePrefs { Collections.deleteCategory(it, name) }; if (state.value.shelf == Shelf.Category(name)) setShelf(Shelf.All) }
    fun setInCategory(category: String, key: String, member: Boolean) = updatePrefs { Collections.setInCategory(it, category, key, member) }
    fun removeFromRecent(key: String) = updatePrefs { Collections.removeFromRecent(it, key) }
    fun clearCategoryError() = _state.update { it.copy(categoryError = null) }

    fun setShelf(s: Shelf) = _state.update { it.copy(shelf = s) }
    fun setSort(o: SortOrder) { c.storage.saveSetting("sort", o.name); _state.update { it.copy(sort = o) } }
    fun setShowHidden(v: Boolean) = _state.update { it.copy(showHidden = v) }

    // ---------------- tryb konsoli ----------------

    private fun consoleRows(s: UiState): List<ShelfRow> {
        val visible = Collections.visible(s.prefs, s.games, false)
        val titleSorted = Collections.sort(s.prefs, visible, SortOrder.TITLE, favouritesFirst = false)
        return ConsoleNav.rows(
            recent = s.recentGames.map { it.key },
            favourites = titleSorted.filter { it.key in s.prefs.favourites }.map { it.key },
            installed = titleSorted.filter { it.installed }.map { it.key },
            others = titleSorted.filter { !it.installed }.map { it.key },
        )
    }

    fun setConsoleMode(on: Boolean) = _state.update { s -> s.copy(consoleMode = on, console = ConsoleNav.refresh(s.console, consoleRows(s))) }

    fun setStartInConsole(v: Boolean) { c.storage.saveSetting("startInConsole", v.toString()); _state.update { it.copy(startInConsole = v) } }
    fun setSwapSetting(v: Boolean?) { c.storage.saveSetting("swapConfirm", v?.toString()); _state.update { it.copy(swapSetting = v) } }

    private val combo = ComboDetector()
    private val stick = StickRepeater()

    /** Zdarzenie z pada; zwraca true, jeśli zostało obsłużone (Activity nie przekazuje go dalej). */
    fun onPad(button: PadButton, down: Boolean, layout: ControllerLayout): Boolean {
        if (!down) { combo.onUp(button); return state.value.consoleMode }
        if (layout != state.value.layout) _state.update { it.copy(layout = layout) }
        if (combo.onDown(button)) { setConsoleMode(!state.value.consoleMode); return true }
        if (!state.value.consoleMode) return false
        val s = state.value
        val (next, action) = ConsoleNav.press(s.console, button, Controllers.swapConfirm(layout, s.swapSetting))
        _state.update { it.copy(console = next) }
        when (action) {
            is ConsoleAction.Launch -> s.game(action.key)?.let { g ->
                if (g.installed) play(g) else { c.install(g); msg("Dodano do kolejki: ${g.title}") }
            }
            is ConsoleAction.ToggleFavourite -> toggleFavourite(action.key)
            ConsoleAction.Exit -> setConsoleMode(false)
            else -> {}
        }
        return true
    }

    fun onStick(x: Float, y: Float, layout: ControllerLayout): Boolean {
        if (!state.value.consoleMode) return false
        val d = stick.feed(x, y, android.os.SystemClock.uptimeMillis()) ?: return true
        val b = when (d) { Direction.UP -> PadButton.UP; Direction.DOWN -> PadButton.DOWN; Direction.LEFT -> PadButton.LEFT; Direction.RIGHT -> PadButton.RIGHT }
        return onPad(b, true, layout)
    }

    fun consoleFocus(row: Int, col: Int) = _state.update { s ->
        s.copy(console = s.console.copy(row = row, cols = s.console.cols.toMutableList().also { if (row in it.indices) it[row] = col }))
    }

    // ---------------- zapisy w chmurze i narzędzia Wine ----------------

    private fun tools(f: (ToolsState) -> ToolsState) = _state.update { s -> s.copy(tools = s.tools?.let(f)) }
    private fun prefixOf(g: Game) = java.io.File(pl.heroicbass.launcher.core.runtime.LaunchCommandBuilder(c.paths).prefixFor(g))

    fun openTools(game: Game) {
        val g = c.storage.installed()[game.key] ?: game
        _state.update { it.copy(tools = ToolsState(g, saveSupported = c.cloudSaves.supported(g))) }
        if (c.cloudSaves.supported(g)) refreshSaveStatus()
    }

    fun closeTools() = _state.update { it.copy(tools = null) }

    fun refreshSaveStatus() {
        val g = state.value.tools?.game ?: return
        tools { it.copy(saveBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val locs = c.cloudSaves.locations(g, prefixOf(g)).map { "${it.name}: ${it.path}" }
                val st = when (c.cloudSaves.status(g, prefixOf(g))) {
                    SaveStatus.NO_SAVE -> "Brak zapisów lokalnie i w chmurze"
                    SaveStatus.LOCAL_NEWER -> "Lokalny zapis jest nowszy"
                    SaveStatus.REMOTE_NEWER -> "Zapis w chmurze jest nowszy"
                    SaveStatus.SAME_AGE -> "Zapisy są zsynchronizowane"
                }
                locs to st
            }.onSuccess { (locs, st) -> tools { it.copy(saveLocations = locs, saveStatus = st, saveBusy = false) } }
                .onFailure { e -> tools { it.copy(saveStatus = "Błąd: ${e.message}", saveBusy = false) } }
        }
    }

    fun syncSaves(direction: SyncDirection) {
        val g = state.value.tools?.game ?: return
        tools { it.copy(saveBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { c.cloudSaves.sync(g, prefixOf(g), direction) }
                .onSuccess { r -> tools { it.copy(saveStatus = r.message, saveBusy = false) } }
                .onFailure { e -> tools { it.copy(saveStatus = "Błąd: ${e.message}", saveBusy = false) } }
        }
    }

    fun runWinetricks(verbs: List<String>) {
        val g = state.value.tools?.game ?: return
        tools { it.copy(winetricksBusy = true, output = "Winetricks: ${verbs.joinToString(" ")}…") }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { c.wineTools.winetricks(g, verbs) }
                .onSuccess { out -> tools { it.copy(winetricksBusy = false, output = out) } }
                .onFailure { e -> tools { it.copy(winetricksBusy = false, output = "Błąd: ${e.message}") } }
        }
    }

    fun listVerbs() {
        val g = state.value.tools?.game ?: return
        tools { it.copy(winetricksBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { c.wineTools.installedVerbs(g) }
                .onSuccess { v -> tools { it.copy(winetricksBusy = false, installedVerbs = v, output = if (v.isEmpty()) "Brak komponentów winetricks" else "") } }
                .onFailure { e -> tools { it.copy(winetricksBusy = false, output = "Błąd: ${e.message}") } }
        }
    }

    fun runWineTool(tool: WineTool?, exe: String? = null) {
        val g = state.value.tools?.game ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { c.wineTools.launch(g, tool, exe) }
                .onSuccess { msg("Uruchomiono ${tool?.label ?: exe}") }
                .onFailure { msg(it.message ?: "Błąd") }
        }
    }

    fun bashAvailable() = c.wineTools.bash() != null

    // ---------------- Menedżer Wine ----------------

    fun refreshRunners() = _state.update { it.copy(installedRunners = c.runners.installed(), defaultRunnerId = c.runners.defaultRunnerId) }

    fun selectRunnerSource(src: RunnerSource) {
        _state.update { it.copy(runnerSource = src, releases = emptyList(), releasesError = null) }
        loadReleases()
    }

    fun loadReleases() = viewModelScope.launch(Dispatchers.IO) {
        val src = state.value.runnerSource
        _state.update { it.copy(releasesLoading = true, releasesError = null) }
        runCatching { c.runners.available(src) }
            .onSuccess { list -> _state.update { it.copy(releases = list, releasesLoading = false) } }
            .onFailure { e -> _state.update { it.copy(releasesLoading = false, releasesError = e.message) } }
    }

    fun installRunner(r: RunnerRelease) = viewModelScope.launch(Dispatchers.IO) {
        fun progress(text: String, f: Float) = _state.update { it.copy(runnerProgress = it.runnerProgress + (r.id to (text to f))) }
        progress("Start…", 0f)
        runCatching { c.runners.install(r, ::progress) }
            .onSuccess { msg("Zainstalowano ${it.label} ${it.version}") }
            .onFailure { msg("Instalacja ${r.version}: ${it.message}") }
        _state.update { it.copy(runnerProgress = it.runnerProgress - r.id) }
        refreshRunners(); runDiagnostics()
    }

    fun installRunnerFromUrl(url: String, label: String) = viewModelScope.launch(Dispatchers.IO) {
        runCatching { c.runners.installFromUrl(url, label) { t, f -> _state.update { it.copy(runnerProgress = it.runnerProgress + (url to (t to f))) } } }
            .onSuccess { msg("Zainstalowano ${it.version}") }
            .onFailure { msg(it.message ?: "Błąd instalacji") }
        _state.update { it.copy(runnerProgress = it.runnerProgress - url) }
        refreshRunners()
    }

    fun removeRunner(id: String) = viewModelScope.launch(Dispatchers.IO) { c.runners.remove(id); refreshRunners() }
    fun setDefaultRunner(id: String?) { c.runners.defaultRunnerId = id; refreshRunners() }

    fun setVulkanOverride(v: String) { c.tools.vulkanOverride = v; _state.update { it.copy(vulkanOverride = v) } }

    /** Najnowsze imagefs z wydań projektu na GitHubie (budowane w Actions). */
    fun installLatestImageFs() = viewModelScope.launch(Dispatchers.IO) {
        runCatching {
            _state.update { it.copy(imageFsStatus = "Szukanie wydania…") }
            fun get(url: String) = c.http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}"); r.body!!.string()
            }
            val rel = pl.heroicbass.launcher.core.runtime.ImageFsReleases.latest(get(pl.heroicbass.launcher.core.runtime.ImageFsReleases.API_URL))
                ?: throw IllegalStateException("Brak wydań imagefs na GitHubie")
            val sha = rel.sha256Url?.let { pl.heroicbass.launcher.core.runtime.ImageFsReleases.parseSha256(get(it)) }
                ?: throw IllegalStateException("Wydanie imagefs ${rel.version} nie ma sumy SHA-256")
            ImageFsInstaller(c).install(rel.archiveUrl, sha) { s -> _state.update { it.copy(imageFsStatus = "imagefs ${rel.version}: $s") } }
        }.onSuccess { runDiagnostics() }.onFailure { e -> _state.update { it.copy(imageFsStatus = "Błąd: ${e.message}") } }
    }

    fun installImageFs(url: String, sha256: String) = viewModelScope.launch(Dispatchers.IO) {
        runCatching { ImageFsInstaller(c).install(url, sha256) { s -> _state.update { it.copy(imageFsStatus = s) } } }
            .onFailure { e -> _state.update { it.copy(imageFsStatus = "Błąd: ${e.message}") } }
        runDiagnostics()
    }
}
