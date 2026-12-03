package pl.heroicbass.launcher.android

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.Request
import pl.heroicbass.launcher.core.download.DownloadState
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.GameConfig
import pl.heroicbass.launcher.core.runtime.DisplayBackend
import pl.heroicbass.launcher.core.runtime.LaunchCommandBuilder
import pl.heroicbass.launcher.core.runtime.SystemDiagnostics
import pl.heroicbass.launcher.core.runtime.SystemProbe
import pl.heroicbass.launcher.core.runtime.CheckStatus
import pl.heroicbass.launcher.core.runtime.GameSetup
import pl.heroicbass.launcher.core.runtime.LaunchCommand
import pl.heroicbass.launcher.core.runtime.GameProcess
import pl.heroicbass.launcher.core.runtime.GpuVendor
import pl.heroicbass.launcher.core.runtime.ImageFsEnv
import pl.heroicbass.launcher.core.runtime.RunningGame
import pl.heroicbass.launcher.core.logs.GameLogs
import pl.heroicbass.launcher.core.download.epic.EpicLaunch
import pl.heroicbass.launcher.core.download.gog.GogRedist
import pl.heroicbass.launcher.core.model.Store
import pl.heroicbass.launcher.data.saves.SyncDirection
import pl.heroicbass.launcher.core.model.Platform
import pl.heroicbass.launcher.core.runtime.tools.PrefixTools
import pl.heroicbass.launcher.core.runtime.tools.ToolKind
import pl.heroicbass.launcher.core.runtime.tools.VulkanVersion
import pl.heroicbass.launcher.core.util.TarExtractor
import pl.heroicbass.launcher.data.runtime.isBuiltin
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class HeroicBassApp : Application() {
    lateinit var container: AppContainer
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as HeroicBassApp).container

/** Usługa pierwszoplanowa – trzyma proces przy życiu, dopóki coś się pobiera. */
class DownloadService : Service() {
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Pobieranie gier", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, notification("Przygotowanie pobierania…", 0))
        if (job == null) job = container.scope.launch {
            container.downloads.collectLatest { list ->
                val active = list.firstOrNull { it.state == DownloadState.DOWNLOADING }
                if (active == null && list.none { it.state == DownloadState.QUEUED }) {
                    stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
                } else if (active != null) {
                    nm.notify(1, notification(active.title, active.progressPercent))
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() { job?.cancel(); super.onDestroy() }

    private fun notification(text: String, progress: Int): Notification =
        Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Heroic dla Bass OS")
            .setContentText(text)
            .setProgress(100, progress, progress == 0)
            .setOngoing(true)
            .build()

    companion object { const val CHANNEL = "downloads" }
}

/** Wersja Vulkana zgłaszana przez Androida – tylko podpowiedź (gry używają Mesa z imagefs). */
fun androidVulkan(ctx: Context): VulkanVersion? =
    ctx.packageManager.systemAvailableFeatures
        .firstOrNull { it.name == android.content.pm.PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }
        ?.let { VulkanVersion.fromAndroid(it.version) }

class AndroidSystemProbe(private val ctx: Context) : SystemProbe {
    override val supportedAbis: List<String> = Build.SUPPORTED_ABIS.toList()
    override val sdkInt: Int = Build.VERSION.SDK_INT
    override val targetSdk: Int = ctx.applicationInfo.targetSdkVersion
    override val isSystemApp: Boolean = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
    override val osName: String = "${Build.DISPLAY} (Android ${Build.VERSION.RELEASE})"
    override fun canAccess(path: String) = File(path).let { it.exists() && it.canRead() && it.canWrite() }
    override fun isPackageInstalled(pkg: String) =
        runCatching { ctx.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)
    override fun imageFsInstalled() = File(ctx.container.paths.wineDir, "bin/wine").exists()
    override fun exists(path: String) = File(path).exists()
    override fun pulseAudioInstalled() = File(ctx.container.paths.imageFs, "usr/bin/pulseaudio").exists()
}

/** Pobiera i rozpakowuje imagefs (tar.xz) z adresu podanego w Ustawieniach. */
class ImageFsInstaller(private val c: AppContainer) {
    fun install(url: String, sha256: String?, onProgress: (String) -> Unit) {
        val target = File(c.paths.imageFs)
        val tmp = File(c.context.cacheDir, "imagefs.tar.xz")
        onProgress("Pobieranie…")
        c.http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            tmp.outputStream().use { r.body!!.byteStream().copyTo(it) }
        }
        if (!sha256.isNullOrBlank()) {
            onProgress("Sprawdzanie sumy…")
            val md = MessageDigest.getInstance("SHA-256")
            tmp.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
            val got = md.digest().joinToString("") { "%02x".format(it) }
            if (!got.equals(sha256.trim(), true)) throw IOException("Zła suma SHA-256 archiwum")
        }
        onProgress("Rozpakowywanie…")
        target.deleteRecursively(); target.mkdirs()
        TarExtractor.extract(tmp, target)
        File(target, "tmp").mkdirs()
        tmp.delete()
        onProgress("Gotowe")
    }
}

/**
 * Uruchamia grę: przy pierwszym uruchomieniu instaluje redist (GOG) lub prereq (Epic)
 * w prefiksie, potem buduje polecenie Wine (z parametrami Epic) i startuje proces z logiem.
 */
class GameLauncher(private val c: AppContainer) {
    fun launch(game: Game, config: GameConfig, backend: DisplayBackend, onStatus: (String) -> Unit = {}): Process {
        val checks = SystemDiagnostics.run(AndroidSystemProbe(c.context), backend)
        if (!SystemDiagnostics.canPlay(checks)) {
            throw IllegalStateException(checks.filter { it.status == CheckStatus.ERROR }.joinToString("\n") { it.message })
        }
        if (backend == DisplayBackend.TERMUX_X11) {
            c.context.packageManager.getLaunchIntentForPackage(SystemDiagnostics.TERMUX_X11_PACKAGE)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let(c.context::startActivity)
        }
        if (c.running.isRunning(game.key)) throw IllegalStateException("„${game.title}” już działa")
        // --- dźwięk: PulseAudio z imagefs -> AudioTrack ---
        val pulse = runCatching { c.audio.start() }.getOrNull()
        if (pulse == null) onStatus("Dźwięk niedostępny (brak PulseAudio w imagefs)")
        val vendor = gpuVendor()
        val icds = File(c.paths.imageFs, "usr/share/vulkan/icd.d").listFiles()?.map { it.absolutePath }.orEmpty()
        val builder = LaunchCommandBuilder(c.paths, ImageFsEnv.base(c.paths.imageFs, icds, vendor, pulse))
        val logDir = c.logDir
        GameLogs.prune(logDir)
        val logName = game.key.replace(':', '_')

        // --- wersja Wine, prefiks, DXVK/VKD3D ---
        val runner = c.runners.resolve(config.runnerId).takeUnless { it.isBuiltin() }
        runner?.let { r -> runCatching { c.runners.ensurePatched(r) }.onFailure { onStatus("Wine ${r.version}: ${it.message}") } }
        var toolOverrides: String? = null
        if (game.platform == Platform.WINDOWS) {
            val prefix = File(builder.prefixFor(game))
            if (!PrefixTools.isInitialized(prefix)) {
                onStatus("Tworzenie prefiksu Wine…")
                prefix.mkdirs()
                val init = builder.buildInPrefix(game, config, listOf("wineboot", "--init"), prefix.path, runner)
                prepare(init)
                start(init, File(logDir, "$logName-setup.log"), append = true).waitFor(5, java.util.concurrent.TimeUnit.MINUTES)
            }
            if (PrefixTools.isInitialized(prefix)) {
                toolOverrides = runCatching {
                    c.tools.applyToPrefix(
                        prefix,
                        mapOf(ToolKind.DXVK to config.dxvk, ToolKind.VKD3D to config.vkd3d, ToolKind.DXVK_NVAPI to config.dxvkNvapi),
                        c.tools.vulkan(androidVulkan(c.context)), onStatus,
                    )
                }.onFailure { onStatus("DXVK/VKD3D niedostępne: ${it.message}") }.getOrNull()
            }
        }

        // --- pierwsze uruchomienie ---
        if (!game.setupDone) {
            val redistCmds = if (game.store == Store.GOG && game.dependencies.isNotEmpty()) {
                runCatching { GogRedist.installCommands(c.gogDownloader.redistRepository(), game.dependencies, c.redistDir.absolutePath) }
                    .getOrDefault(emptyList())
            } else emptyList()
            val steps = GameSetup.steps(game, redistCmds, c.redistDir.absolutePath)
            steps.forEach { step ->
                onStatus(step.label)
                val cmd = builder.buildInPrefix(game, config, step.argv, step.workDir, runner)
                prepare(cmd)
                val p = start(cmd, File(logDir, "$logName-setup.log"), append = true)
                // Instalatory potrafią wisieć na oknie dialogowym – limit 10 min na krok.
                if (!p.waitFor(10, java.util.concurrent.TimeUnit.MINUTES)) p.destroy()
            }
            c.storage.markInstalled(game.copy(setupDone = true))
        }

        // --- parametry sklepu ---
        val storeArgs = when (game.store) {
            Store.EPIC -> {
                onStatus("Logowanie gry do Epic…")
                val code = runCatching { c.epic.exchangeCode() }.getOrNull() // brak sieci = tryb offline
                EpicLaunch.parameters(
                    appName = game.id, namespace = game.namespace ?: "", account = c.epic.account(),
                    exchangeCode = code, language = java.util.Locale.getDefault().language,
                    manifestLaunchCommand = game.storeLaunchArgs,
                )
            }
            else -> EpicLaunch.splitArgs(game.storeLaunchArgs)
        }
        // --- zapisy w chmurze: przed grą pobieramy nowsze ---
        val prefixDir = File(builder.prefixFor(game))
        val syncSaves = config.autoSyncSaves && c.cloudSaves.supported(game)
        if (syncSaves) {
            onStatus("Synchronizacja zapisów…")
            runCatching { c.cloudSaves.sync(game, prefixDir, SyncDirection.AUTO, allowUpload = false) }
                .onSuccess { if (it.downloaded > 0) onStatus(it.message) }
                .onFailure { onStatus("Zapisy w chmurze: ${it.message}") }
        }

        val cmd = builder.build(game, config, backend, storeArgs, runner, toolOverrides)
        prepare(cmd)
        onStatus("Uruchamianie…")
        val log = File(logDir, "$logName.log")
        log.writeText(GameLogs.header(game.title, cmd, listOf(
            "Wine: ${runner?.let { "${it.label} ${it.version}" } ?: "imagefs"}", "GPU: $vendor", "Dźwięk: ${if (pulse != null) "PulseAudio" else "brak"}",
        )))
        val process = start(cmd, log, append = true)
        c.running.register(RunningGame(game.key, game.title, AndroidGameProcess(process), cmd,
            if (game.platform == Platform.WINDOWS) runner?.wineBinary ?: "${c.paths.wineDir}/bin/wine" else null, System.currentTimeMillis()))
        c.scope.launch {
            process.waitFor()
            c.running.finished(game.key)
            if (c.running.list().isEmpty()) c.audio.stop()
        }

        // --- czas gry i "ostatnio grane" ---
        val started = System.currentTimeMillis() / 1000
        c.storage.updateLibraryPrefs { pl.heroicbass.launcher.core.library.Collections.recordSession(it, game.key, started, started) }
        c.scope.launch {
            process.waitFor()
            c.storage.updateLibraryPrefs { p ->
                // sesję zapisaliśmy przy starcie z czasem 0 – teraz dopisujemy faktyczny czas
                val st = p.playtime[game.key] ?: pl.heroicbass.launcher.core.library.PlayStats()
                val now = System.currentTimeMillis() / 1000
                p.copy(playtime = p.playtime + (game.key to st.copy(totalSeconds = st.totalSeconds + (now - started), lastPlayed = now)))
            }
            c.onSessionEnded?.invoke(game.key)
        }

        // --- po zamknięciu gry wysyłamy nowsze zapisy ---
        if (syncSaves) {
            c.scope.launch {
                process.waitFor()
                runCatching { c.cloudSaves.sync(game, prefixDir, SyncDirection.AUTO, allowDownload = false) }
                    .onSuccess { onStatus(it.message) }
                    .onFailure { onStatus("Zapisy w chmurze: ${it.message}") }
            }
        }
        return process
    }

    private fun gpuVendor(): GpuVendor =
        GpuVendor.fromPciId(runCatching { File("/sys/class/drm/renderD128/device/vendor").readText() }.getOrNull())

    private fun prepare(cmd: LaunchCommand) {
        File(cmd.env.getValue("TMPDIR")).mkdirs()
        cmd.env["WINEPREFIX"]?.let { File(it).mkdirs() }
    }

    private fun start(cmd: LaunchCommand, log: File, append: Boolean): Process =
        ProcessBuilder(cmd.argv)
            .directory(File(cmd.workingDir))
            .redirectErrorStream(true)
            .redirectOutput(if (append) ProcessBuilder.Redirect.appendTo(log) else ProcessBuilder.Redirect.to(log))
            .apply { environment().putAll(cmd.env) }
            .start()
}

class AndroidGameProcess(private val p: Process) : GameProcess {
    override val isAlive get() = p.isAlive
    override fun waitFor(millis: Long) = p.waitFor(millis, java.util.concurrent.TimeUnit.MILLISECONDS)
    override fun destroy() = p.destroy()
    override fun destroyForcibly() { p.destroyForcibly() }
}
