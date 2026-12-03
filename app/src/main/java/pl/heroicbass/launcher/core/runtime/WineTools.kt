package pl.heroicbass.launcher.core.runtime

import kotlinx.serialization.Serializable

/*
 * Narzędzia Wine (Heroic: backend/tools – winetricks, winecfg, runExe) oraz
 * własne zmienne środowiskowe i nakładki (EnvVariablesTable, WrappersTable).
 */

/** Nakładka uruchamiająca grę, np. "gamemoderun" albo własny skrypt – jak "wrapperOptions" w Heroicu. */
@Serializable
data class Wrapper(val exe: String, val args: String = "")

data class EnvProblem(val name: String, val message: String)

object EnvVars {
    private val NAME = Regex("^[A-Za-z_][A-Za-z0-9_]*$")

    /** Zmienne, które aplikacja ustawia sama – nadpisanie jest dozwolone, ale ostrzegamy. */
    val MANAGED = setOf("WINEPREFIX", "WINEDLLOVERRIDES", "LD_LIBRARY_PATH", "PATH", "HOME", "DISPLAY", "WINEARCH")

    fun validate(env: Map<String, String>): List<EnvProblem> = env.flatMap { (k, v) ->
        buildList {
            if (!NAME.matches(k)) add(EnvProblem(k, "Nieprawidłowa nazwa zmiennej"))
            if ('\u0000' in v) add(EnvProblem(k, "Wartość zawiera znak NUL"))
            if (k in MANAGED) add(EnvProblem(k, "Nadpisuje zmienną ustawianą przez aplikację"))
        }
    }

    /** Wiersze "NAZWA=wartość" (jak w polu tekstowym) -> mapa; puste i komentarze pomijane. */
    fun parse(text: String): Map<String, String> = text.lines().map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
        .associate { it.substringBefore('=').trim() to it.substringAfter('=') }

    fun format(env: Map<String, String>): String = env.entries.joinToString("\n") { "${it.key}=${it.value}" }

    /**
     * Rozwija $ZMIENNA i ${ZMIENNA} w wartościach na podstawie środowiska bazowego
     * (np. PATH=$PATH:/moj/katalog), jak robi to powłoka przy uruchamianiu Heroica.
     */
    fun expand(env: Map<String, String>, base: Map<String, String>): Map<String, String> =
        env.mapValues { (_, v) ->
            Regex("\\$\\{([A-Za-z_][A-Za-z0-9_]*)}|\\$([A-Za-z_][A-Za-z0-9_]*)").replace(v) { m ->
                val name = m.groupValues[1].ifEmpty { m.groupValues[2] }
                base[name] ?: ""
            }
        }
}

object Wrappers {
    /** Argumenty nakładek wstawiane przed poleceniem Wine, w kolejności z listy. */
    fun argv(wrappers: List<Wrapper>): List<String> =
        wrappers.filter { it.exe.isNotBlank() }.flatMap { listOf(it.exe.trim()) + pl.heroicbass.launcher.core.download.epic.EpicLaunch.splitArgs(it.args) }
}

/** Programy Wine uruchamiane w prefiksie gry z menu "Narzędzia". */
enum class WineTool(val label: String, val argv: List<String>) {
    WINECFG("Konfiguracja Wine (winecfg)", listOf("winecfg")),
    REGEDIT("Edytor rejestru (regedit)", listOf("regedit")),
    EXPLORER("Menedżer plików (explorer)", listOf("explorer")),
    TASKMGR("Menedżer zadań (taskmgr)", listOf("taskmgr")),
    CMD("Wiersz poleceń (wineconsole cmd)", listOf("wineconsole", "cmd")),
}

object Winetricks {
    const val SCRIPT_URL = "https://raw.githubusercontent.com/Winetricks/winetricks/master/src/winetricks"

    /** Często potrzebne komponenty – szybki wybór w oknie winetricks. */
    val POPULAR = listOf("vcrun2022", "d3dcompiler_47", "dotnet48", "xact", "xna40", "corefonts", "physx", "dxvk")

    private val VERB = Regex("^[a-z0-9][a-z0-9_.=-]*$")

    fun validVerb(v: String) = VERB.matches(v)

    /**
     * Polecenie: bash winetricks -q <komponenty>. Winetricks sam znajdzie Wine przez
     * zmienne WINE i WINESERVER; potrzebuje bash, cabextract, unzip i curl/wget z imagefs.
     */
    fun command(
        bash: String, script: String, verbs: List<String>, wineBinary: String, prefix: String,
        imageFs: String, cacheDir: String, baseEnv: Map<String, String> = emptyMap(),
    ): LaunchCommand {
        require(verbs.isNotEmpty()) { "Podaj co najmniej jeden komponent" }
        verbs.firstOrNull { !validVerb(it) }?.let { throw IllegalArgumentException("Nieprawidłowa nazwa komponentu: $it") }
        val binDir = wineBinary.substringBeforeLast('/')
        val env = LinkedHashMap(baseEnv)
        env["WINE"] = wineBinary
        env["WINESERVER"] = "$binDir/wineserver"
        env["WINEPREFIX"] = prefix
        env["WINETRICKS_LATEST_VERSION_CHECK"] = "disabled"
        env["W_CACHE"] = cacheDir
        env["XDG_CACHE_HOME"] = cacheDir
        env["PATH"] = listOf(binDir, "$imageFs/usr/bin", "$imageFs/bin").joinToString(":")
        return LaunchCommand(listOf(bash, script, "-q") + verbs, env, prefix)
    }

    /** "winetricks list-installed" – lista już zainstalowanych komponentów. */
    fun listInstalled(bash: String, script: String, wineBinary: String, prefix: String, imageFs: String, cacheDir: String): LaunchCommand {
        val c = command(bash, script, listOf("list-installed"), wineBinary, prefix, imageFs, cacheDir)
        return c.copy(argv = listOf(bash, script, "list-installed"))
    }

    /** Wynik list-installed: jedna nazwa na linię, bez komunikatów winetricks. */
    fun parseInstalled(output: String): List<String> =
        output.lines().map { it.trim() }.filter { validVerb(it) && !it.startsWith("warning") && !it.startsWith("executing") }.distinct()
}
