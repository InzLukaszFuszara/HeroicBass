package pl.heroicbass.launcher.core.runtime

/** Uchwyt procesu – w aplikacji java.lang.Process, w testach atrapa. */
interface GameProcess {
    val isAlive: Boolean
    fun waitFor(millis: Long): Boolean
    fun destroy()
    fun destroyForcibly()
}

data class RunningGame(
    val gameKey: String,
    val title: String,
    val process: GameProcess,
    /** Polecenie, którym gra została uruchomiona (env z WINEPREFIX). */
    val command: LaunchCommand,
    /** bin/wine – null dla gier linuksowych. */
    val wineBinary: String?,
    val startedAt: Long,
)

enum class StopOutcome { NOT_RUNNING, WINESERVER, TERMINATED, KILLED }

/**
 * Działające gry i ich zatrzymywanie. Wine najpierw dostaje „wineserver -k” (zamyka
 * wszystkie procesy prefiksu, także te odłączone od launchera gry), potem – gdy
 * to nie wystarczy – proces jest kończony sygnałem.
 */
class RunningGames(
    /** Uruchamia polecenie i czeka na koniec (w aplikacji ProcessBuilder). */
    private val exec: (LaunchCommand) -> Unit,
    private val graceMillis: Long = 5_000,
) {
    private val games = LinkedHashMap<String, RunningGame>()
    private val listeners = mutableListOf<(List<RunningGame>) -> Unit>()

    @Synchronized fun list(): List<RunningGame> = games.values.toList()
    @Synchronized fun isRunning(key: String) = games[key]?.process?.isAlive == true

    fun addListener(l: (List<RunningGame>) -> Unit) { synchronized(this) { listeners += l }; l(list()) }

    fun register(game: RunningGame) {
        synchronized(this) { games[game.gameKey] = game }
        notifyListeners()
    }

    /** Wołane, gdy proces gry się skończył (sam albo po zatrzymaniu). */
    fun finished(key: String) {
        val removed = synchronized(this) { games.remove(key) }
        if (removed != null) notifyListeners()
    }

    fun stop(key: String): StopOutcome {
        val g = synchronized(this) { games[key] } ?: return StopOutcome.NOT_RUNNING
        if (!g.process.isAlive) { finished(key); return StopOutcome.NOT_RUNNING }
        val outcome = run {
            stopCommand(g)?.let { cmd ->
                runCatching { exec(cmd) }
                if (g.process.waitFor(graceMillis)) return@run StopOutcome.WINESERVER
            }
            g.process.destroy()
            if (g.process.waitFor(graceMillis)) return@run StopOutcome.TERMINATED
            g.process.destroyForcibly()
            StopOutcome.KILLED
        }
        finished(key)
        return outcome
    }

    private fun notifyListeners() {
        val (snapshot, ls) = synchronized(this) { games.values.toList() to listeners.toList() }
        ls.forEach { it(snapshot) }
    }

    companion object {
        /** wineserver -k z tym samym WINEPREFIX i bibliotekami co gra. */
        fun stopCommand(g: RunningGame): LaunchCommand? {
            val wine = g.wineBinary ?: return null
            val prefix = g.command.env["WINEPREFIX"] ?: return null
            val keep = setOf("WINEPREFIX", "LD_LIBRARY_PATH", "PATH", "HOME", "TMPDIR", "USER")
            val env = g.command.env.filterKeys { it in keep } + ("WINEPREFIX" to prefix)
            return LaunchCommand(listOf("${wine.substringBeforeLast('/')}/wineserver", "-k"), env, prefix)
        }
    }
}
