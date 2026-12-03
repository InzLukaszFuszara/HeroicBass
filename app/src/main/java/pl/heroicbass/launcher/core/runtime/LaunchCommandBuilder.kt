package pl.heroicbass.launcher.core.runtime

import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.GameConfig
import pl.heroicbass.launcher.core.model.Platform
import pl.heroicbass.launcher.core.runtime.runners.InstalledRunner

/**
 * Układ katalogów środowiska uruchomieniowego.
 *
 * imagefs to minimalny rootfs z glibc, Wine (np. Wine-GE / Proton-GE x86_64), DXVK,
 * VKD3D-Proton i Mesa (sterowniki Intel/AMD/llvmpipe). Musi być zbudowany z prefiksem
 * równym [imageFs] (np. /data/data/pl.heroicbass.launcher/files/imagefs), bo ścieżka
 * interpretera ELF i ścieżki bibliotek są wkompilowane – tak samo robi Winlator.
 * Na Bass OS (x86_64) nie ma emulacji CPU: Box64/FEX nie są potrzebne.
 */
data class RuntimePaths(
    val imageFs: String,
    val wineDir: String = "$imageFs/opt/wine",
    val prefixesDir: String,
    val tmpDir: String = "$imageFs/tmp",
)

enum class DisplayBackend(val label: String) {
    /** Zewnętrzny serwer X: aplikacja Termux:X11 (najprostsze na start). */
    TERMUX_X11("Termux:X11"),
    /** Własny serwer X w aplikacji (jak w Winlatorze) – do zrobienia. */
    BUILTIN_X("Wbudowany serwer X (TODO)"),
}

data class LaunchCommand(
    val argv: List<String>,
    val env: Map<String, String>,
    val workingDir: String,
)

/**
 * [runtimeEnv] – zmienne imagefs (sterowniki Vulkana, czcionki, PULSE_SERVER) z [ImageFsEnv.base].
 */
class LaunchCommandBuilder(private val paths: RuntimePaths, private val runtimeEnv: Map<String, String> = emptyMap()) {

    fun prefixFor(game: Game): String = "${paths.prefixesDir}/${game.store.name.lowercase()}_${sanitize(game.id)}"

    /**
     * [storeArgs] – parametry od sklepu (Epic: kod wymiany, -epicapp itd.), wstawiane
     * przed parametrami użytkownika, tak jak w Legendary.
     */
    fun build(
        game: Game,
        config: GameConfig,
        backend: DisplayBackend = DisplayBackend.TERMUX_X11,
        storeArgs: List<String> = emptyList(),
        /** Wersja Wine z Menedżera Wine; null = Wine z imagefs. */
        runner: InstalledRunner? = null,
        /** Gotowe WINEDLLOVERRIDES z DLL skopiowanych do prefiksu (PrefixTools). */
        toolOverrides: String? = null,
    ): LaunchCommand {
        require(game.installed) { "Gra „${game.title}” nie jest zainstalowana" }
        val installPath = requireNotNull(game.installPath) { "Brak katalogu instalacji" }
        val exeRel = requireNotNull(game.executable) { "Nie wskazano pliku wykonywalnego gry" }
        val exe = "$installPath/${exeRel.replace('\\', '/').trimStart('/')}"
        val workDir = exe.substringBeforeLast('/')

        val env = linkedMapOf<String, String>()
        env["HOME"] = "${paths.imageFs}/home/xuser"
        // Stała nazwa użytkownika => stały katalog drive_c/users/xuser (ścieżki zapisów w chmurze).
        env["USER"] = "xuser"
        env["TMPDIR"] = paths.tmpDir
        val wineBin = runner?.wineBinary ?: "${paths.wineDir}/bin/wine"
        env["PATH"] = "${wineBin.substringBeforeLast('/')}:${paths.imageFs}/usr/bin:${paths.imageFs}/bin"
        env["LD_LIBRARY_PATH"] = ImageFsEnv.libraryPath(paths.imageFs, runner?.libDirs ?: emptyList())
        env.putAll(runtimeEnv)
        env["DISPLAY"] = ":0"
        if (backend == DisplayBackend.TERMUX_X11) {
            env["XDG_RUNTIME_DIR"] = paths.tmpDir
        }

        if (game.platform == Platform.LINUX) {
            env.putAll(EnvVars.expand(config.extraEnv, env))
            return LaunchCommand(Wrappers.argv(config.wrappers) + listOf(exe) + storeArgs + config.launchArgs, env, workDir)
        }

        env["WINEPREFIX"] = prefixFor(game)
        env["WINEARCH"] = "win64"
        env["WINEDEBUG"] = "-all"
        if (config.esync) env["WINEESYNC"] = "1"

        if (toolOverrides != null) {
            env["WINEDLLOVERRIDES"] = listOf(toolOverrides, "winemenubuilder.exe=d").filter { it.isNotBlank() }.joinToString(";")
        } else {
            val overrides = mutableListOf<String>()
            if (config.dxvk) overrides += "d3d8,d3d9,d3d10core,d3d11,dxgi=n,b"
            if (config.vkd3d) overrides += "d3d12,d3d12core=n,b"
            overrides += "winemenubuilder.exe=d"
            env["WINEDLLOVERRIDES"] = overrides.joinToString(";")
        }
        if (config.dxvkNvapi) env["DXVK_ENABLE_NVAPI"] = "1"

        if (config.showFpsHud) {
            if (config.dxvk) env["DXVK_HUD"] = "fps,frametimes"
            env["MESA_VK_HUD"] = "1"
        }
        env.putAll(EnvVars.expand(config.extraEnv, env))

        val argv = Wrappers.argv(config.wrappers).toMutableList()
        argv += wineBin
        config.virtualDesktop?.let { res ->
            require(Regex("^\\d{3,5}x\\d{3,5}$").matches(res)) { "Zła rozdzielczość pulpitu: $res" }
            argv += listOf("explorer", "/desktop=heroic,$res")
        }
        argv += exe
        argv += storeArgs
        argv += config.launchArgs
        return LaunchCommand(argv, env, workDir)
    }

    /**
     * Uruchomienie dowolnego programu Windows w prefiksie gry (instalatory redist,
     * prereq Epic, winecfg). Bez wirtualnego pulpitu i parametrów gry.
     */
    fun buildInPrefix(
        game: Game, config: GameConfig, programArgv: List<String>, workDir: String, runner: InstalledRunner? = null,
    ): LaunchCommand {
        val base = build(
            game.copy(installed = true, installPath = game.installPath ?: workDir, executable = game.executable ?: "x.exe",
                platform = pl.heroicbass.launcher.core.model.Platform.WINDOWS),
            config.copy(virtualDesktop = null, launchArgs = emptyList()),
            runner = runner,
        )
        val wine = base.argv[Wrappers.argv(config.wrappers).size]
        return LaunchCommand(listOf(wine) + programArgv, base.env, workDir)
    }

    private fun sanitize(s: String) = s.replace(Regex("[^A-Za-z0-9._-]"), "_")
}
