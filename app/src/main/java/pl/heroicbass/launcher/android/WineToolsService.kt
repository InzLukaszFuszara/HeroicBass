package pl.heroicbass.launcher.android

import okhttp3.Request
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.GameConfig
import pl.heroicbass.launcher.core.runtime.LaunchCommand
import pl.heroicbass.launcher.core.runtime.LaunchCommandBuilder
import pl.heroicbass.launcher.core.runtime.WineTool
import pl.heroicbass.launcher.core.runtime.Winetricks
import pl.heroicbass.launcher.data.runtime.isBuiltin
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Winetricks, winecfg, regedit i uruchamianie dowolnego .exe w prefiksie gry. */
class WineToolsService(private val c: AppContainer) {
    private val script get() = File(c.context.filesDir, "tools/winetricks")
    private val cacheDir get() = File(c.context.cacheDir, "winetricks")

    /** bash z imagefs – winetricks to skrypt powłoki. */
    fun bash(): File? = listOf("usr/bin/bash", "bin/bash").map { File(c.paths.imageFs, it) }.firstOrNull { it.isFile }

    private fun ensureScript(): File {
        if (script.isFile && System.currentTimeMillis() - script.lastModified() < 7L * 24 * 3600 * 1000) return script
        c.http.newCall(Request.Builder().url(Winetricks.SCRIPT_URL).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Pobieranie winetricks: HTTP ${r.code}")
            script.parentFile?.mkdirs()
            script.writeBytes(r.body!!.bytes())
        }
        script.setExecutable(true, false)
        return script
    }

    private fun context(game: Game): Triple<LaunchCommandBuilder, GameConfig, pl.heroicbass.launcher.core.runtime.runners.InstalledRunner?> {
        val cfg = c.storage.config(game.key)
        return Triple(LaunchCommandBuilder(c.paths), cfg, c.runners.resolve(cfg.runnerId).takeUnless { it.isBuiltin() })
    }

    private fun run(cmd: LaunchCommand, log: File, timeoutMin: Long): String {
        File(cmd.workingDir).mkdirs()
        log.parentFile?.mkdirs()
        val p = ProcessBuilder(cmd.argv).directory(File(cmd.workingDir)).redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(log))
            .apply { environment().putAll(cmd.env) }.start()
        if (!p.waitFor(timeoutMin, TimeUnit.MINUTES)) { p.destroy(); throw IOException("Przekroczono czas ($timeoutMin min)") }
        return log.readLines().takeLast(40).joinToString("\n")
    }

    private fun logFile(game: Game, name: String) = File(c.context.filesDir, "logs/${game.key.replace(':', '_')}-$name.log")

    fun winetricks(game: Game, verbs: List<String>): String {
        val bash = bash() ?: throw IllegalStateException("W imagefs nie ma bash – winetricks go wymaga")
        val (builder, cfg, runner) = context(game)
        val base = builder.buildInPrefix(game, cfg, emptyList(), File(builder.prefixFor(game)).path, runner)
        val cmd = Winetricks.command(bash.path, ensureScript().path, verbs, base.argv.first(), builder.prefixFor(game),
            c.paths.imageFs, cacheDir.path, base.env)
        return run(cmd, logFile(game, "winetricks"), 60)
    }

    fun installedVerbs(game: Game): List<String> {
        val bash = bash() ?: return emptyList()
        val (builder, cfg, runner) = context(game)
        val base = builder.buildInPrefix(game, cfg, emptyList(), File(builder.prefixFor(game)).path, runner)
        val cmd = Winetricks.listInstalled(bash.path, ensureScript().path, base.argv.first(), builder.prefixFor(game), c.paths.imageFs, cacheDir.path)
        val log = logFile(game, "winetricks-list").apply { delete() }
        return Winetricks.parseInstalled(run(cmd.copy(env = base.env + cmd.env), log, 5))
    }

    /** Narzędzie Wine lub dowolny program – nie czekamy na zamknięcie okna. */
    fun launch(game: Game, tool: WineTool? = null, exe: String? = null) {
        val (builder, cfg, runner) = context(game)
        val prefix = builder.prefixFor(game)
        val argv = tool?.argv ?: listOf(exe ?: throw IllegalArgumentException("Podaj plik .exe"))
        val workDir = exe?.let { File(it).parent } ?: prefix
        val cmd = builder.buildInPrefix(game, cfg, argv, workDir, runner)
        File(prefix).mkdirs()
        ProcessBuilder(cmd.argv).directory(File(workDir)).redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile(game, "tools").apply { parentFile?.mkdirs() }))
            .apply { environment().putAll(cmd.env) }.start()
    }
}
