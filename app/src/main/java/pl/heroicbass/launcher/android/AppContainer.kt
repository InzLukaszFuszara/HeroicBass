package pl.heroicbass.launcher.android

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import pl.heroicbass.launcher.core.download.DownloadQueue
import pl.heroicbass.launcher.core.download.DownloadState
import pl.heroicbass.launcher.core.download.DownloadTask
import pl.heroicbass.launcher.core.download.gog.GogGameInfo
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.Store
import pl.heroicbass.launcher.core.runtime.RuntimePaths
import pl.heroicbass.launcher.data.storage.JsonStorage
import pl.heroicbass.launcher.data.runtime.RunnerManager
import pl.heroicbass.launcher.data.runtime.ToolManager
import pl.heroicbass.launcher.data.stores.AmazonClient
import pl.heroicbass.launcher.data.stores.EpicClient
import pl.heroicbass.launcher.data.stores.GogClient
import pl.heroicbass.launcher.data.stores.GogDownloader
import pl.heroicbass.launcher.data.stores.EpicDownloader
import pl.heroicbass.launcher.core.model.Prerequisite
import pl.heroicbass.launcher.core.install.FileIndex
import pl.heroicbass.launcher.core.install.ImportResult
import pl.heroicbass.launcher.core.install.Importer
import pl.heroicbass.launcher.core.install.InstallInfo
import pl.heroicbass.launcher.core.install.InstallInfos
import pl.heroicbass.launcher.core.install.InstallKind
import pl.heroicbass.launcher.core.install.InstallOptions
import pl.heroicbass.launcher.core.install.Updates
import pl.heroicbass.launcher.core.install.Verifier
import pl.heroicbass.launcher.core.install.VerifyReport
import pl.heroicbass.launcher.data.stores.StoreClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Ręczne wstrzykiwanie zależności – jeden obiekt na proces. */
class AppContainer(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    val storage = JsonStorage(
        File(context.filesDir, "data"),
        runCatching { pl.heroicbass.launcher.core.security.AesGcmTokenCipher({ KeystoreTokenKey.get() }).also { it.encrypt("test") } }
            .getOrElse { pl.heroicbass.launcher.core.security.PlainTokenCipher },
    )
    val logDir: File get() = File(context.filesDir, "logs").apply { mkdirs() }
    val audio by lazy { AudioBridge(paths.imageFs, logDir) }
    val running = pl.heroicbass.launcher.core.runtime.RunningGames(exec = { cmd ->
        ProcessBuilder(cmd.argv).directory(File(cmd.workingDir)).redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(File(logDir, "app-stop.log")))
            .apply { environment().putAll(cmd.env) }.start().waitFor(10, TimeUnit.SECONDS)
    })

    val epic = EpicClient(http, storage)
    val gog = GogClient(http, storage)
    val amazon = AmazonClient()
    val clients: List<StoreClient> = listOf(epic, gog, amazon)
    fun client(store: Store) = clients.first { it.store == store }

    val gogDownloader = GogDownloader(http, gog)
    val cloudSaves = pl.heroicbass.launcher.data.saves.CloudSaveService(http, storage, epic, gog)
    val wineTools by lazy { WineToolsService(this) }
    val epicDownloader = EpicDownloader(http, epic)
    /** Wspólny katalog pakietów redystrybuowalnych GOG. */
    val redistDir: File get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "gog-redist")

    private fun safeDirName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), "").trim().ifBlank { "gra" }

    val paths = RuntimePaths(
        imageFs = File(context.filesDir, "imagefs").absolutePath,
        prefixesDir = File(context.filesDir, "prefixes").absolutePath,
    )
    val runners = RunnerManager(http, storage, File(context.filesDir, "runners"), context.cacheDir, "${paths.wineDir}/bin/wine",
        loader = "${paths.imageFs}/lib64/ld-linux-x86-64.so.2")
    val tools = ToolManager(http, storage, File(context.filesDir, "tools"), context.cacheDir)

    val gamesDir: File get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "games")

    val queue = DownloadQueue()
    private val _downloads = MutableStateFlow<List<DownloadTask>>(emptyList())
    val downloads: StateFlow<List<DownloadTask>> = _downloads
    private data class InstallJob(val game: Game, val options: InstallOptions, val kind: InstallKind)
    private val pending = HashMap<String, InstallJob>()
    private var worker: Job? = null

    init {
        queue.addListener { list ->
            _downloads.value = list
            val active = list.firstOrNull { it.state == DownloadState.DOWNLOADING }
            if (active != null && worker?.isActive != true) runActive(active)
        }
    }

    fun defaultOptions(game: Game) = InstallOptions(
        language = game.installLanguage ?: java.util.Locale.getDefault().toLanguageTag(),
        dlcIds = game.dlcIds.toSet(),
        baseDir = game.installPath?.let { File(it).parent } ?: gamesDir.absolutePath,
        epicTags = game.epicTags?.toSet(),
    )

    /** Instalacja, aktualizacja albo naprawa – wszystkie idą przez tę samą kolejkę. */
    fun install(game: Game, options: InstallOptions = defaultOptions(game), kind: InstallKind = InstallKind.INSTALL, totalBytesHint: Long = game.sizeBytes) {
        pending[game.key] = InstallJob(game, options, kind)
        context.startForegroundService(Intent(context, DownloadService::class.java))
        val prefix = when (kind) { InstallKind.UPDATE -> "Aktualizacja: "; InstallKind.REPAIR -> "Naprawa: "; else -> "" }
        queue.enqueue(DownloadTask(game.key, game.store, prefix + game.title, totalBytesHint))
    }

    /** Dla aktualizacji i naprawy – katalog istniejącej instalacji. */
    private fun targetDir(job: InstallJob, folder: String): File =
        job.game.installPath?.takeIf { job.kind != InstallKind.INSTALL }?.let(::File)
            ?: File(job.options.baseDir, safeDirName(folder))

    private fun runActive(task: DownloadTask) {
        val job = pending[task.gameKey] ?: return queue.fail(task.gameKey, "Brak danych gry")
        val game = job.game
        val cancelled = { queue.get(game.key)?.state != DownloadState.DOWNLOADING }
        worker = scope.launch {
            try {
                val oldIndex = storage.fileIndex(game.key)
                when (game.store) {
                    Store.GOG -> {
                        val plan = gogDownloader.plan(game.id, job.options.language, job.options.dlcIds)
                        queue.setTotal(game.key, plan.totalBytes)
                        val dir = gogDownloader.install(plan, targetDir(job, plan.installDirectory),
                            onProgress = { queue.reportProgress(game.key, it) }, isCancelled = cancelled)
                        gogDownloader.installRedist(plan.dependencies, dir, redistDir, isCancelled = cancelled)
                        val index = FileIndex.fromGog(plan.buildId, plan.files)
                        oldIndex?.let { Updates.removeStale(dir, Updates.staleFiles(it, index)) }
                        storage.saveFileIndex(game.key, index)
                        val exe = dir.listFiles { f -> f.name.startsWith("goggame-") && f.name.endsWith(".info") }
                            ?.firstOrNull { it.name == "goggame-${game.id}.info" }?.readText()?.let(GogGameInfo::primaryExecutable)
                            ?: game.executable
                        storage.markInstalled(game.copy(installPath = dir.absolutePath, executable = exe,
                            dependencies = plan.dependencies, version = plan.buildId,
                            // nowe redist po aktualizacji też trzeba zainstalować w prefiksie
                            setupDone = game.setupDone && plan.dependencies.toSet() == game.dependencies.toSet(),
                            installLanguage = job.options.language, dlcIds = job.options.dlcIds.toList(),
                            gogClientId = plan.clientId, gogClientSecret = plan.clientSecret))
                    }
                    Store.EPIC -> {
                        val plan = epicDownloader.plan(game)
                        val tags = job.options.epicTags
                        queue.setTotal(game.key, plan.manifest.filesForTags(tags).sumOf { it.size })
                        val dir = targetDir(job, game.title.ifBlank { game.id })
                        epicDownloader.install(plan, dir, onProgress = { queue.reportProgress(game.key, it) }, isCancelled = cancelled, tags = tags)
                        val index = FileIndex.fromEpic(plan.manifest, tags)
                        oldIndex?.let { Updates.removeStale(dir, Updates.staleFiles(it, index)) }
                        storage.saveFileIndex(game.key, index)
                        val m = plan.manifest.meta
                        storage.markInstalled(game.copy(
                            installPath = dir.absolutePath,
                            executable = m.launchExe.replace('\\', '/'),
                            storeLaunchArgs = m.launchCommand,
                            version = m.buildVersion,
                            prerequisite = m.prereqPath.takeIf { it.isNotBlank() }?.let { Prerequisite(m.prereqName, it, m.prereqArgs) },
                            setupDone = game.setupDone && job.kind != InstallKind.INSTALL,
                            epicTags = tags?.toList(),
                        ))
                    }
                    else -> throw IllegalStateException("Pobieranie z ${game.store.label} jeszcze nie jest zaimplementowane")
                }
                queue.complete(game.key)
                pending.remove(game.key)
                onInstalled?.invoke(game.key)
            } catch (e: InterruptedException) {
                // wstrzymano lub anulowano – stan ustawiła już kolejka
            } catch (e: Exception) {
                queue.fail(game.key, e.message ?: e.javaClass.simpleName)
            } finally {
                worker = null
                queue.active?.let { runActive(it) }
            }
        }
    }

    /** Wywoływane po zamknięciu gry (odświeżenie czasu gry). */
    var onSessionEnded: ((String) -> Unit)? = null

    /** Wywoływane po każdej udanej instalacji/aktualizacji (odświeżenie widoku). */
    var onInstalled: ((String) -> Unit)? = null

    // ------------------------------------------------------------ aktualizacje, weryfikacja, import

    /** Klucze zainstalowanych gier, dla których sklep ma nowszą wersję. */
    fun checkUpdates(): Set<String> {
        val installed = storage.installed().values
        val result = mutableSetOf<String>()
        if (epic.isLoggedIn() && installed.any { it.store == Store.EPIC }) {
            val latest = runCatching { epic.latestVersions() }.getOrDefault(emptyMap())
            installed.filter { it.store == Store.EPIC && Updates.available(it.version, latest[it.id]) }.forEach { result += it.key }
        }
        if (gog.isLoggedIn()) {
            installed.filter { it.store == Store.GOG }.forEach { g ->
                val latest = runCatching { gogDownloader.latestBuild(g.id).first.build_id }.getOrNull()
                if (Updates.available(g.version, latest)) result += g.key
            }
        }
        return result
    }

    /** Indeks z dysku, a gdy go nie ma (np. starsza wersja aplikacji) – zbudowany z manifestu. */
    private fun indexFor(game: Game): FileIndex = storage.fileIndex(game.key) ?: when (game.store) {
        Store.GOG -> gogDownloader.plan(game.id, game.installLanguage ?: "pl-PL", game.dlcIds.toSet()).let { FileIndex.fromGog(it.buildId, it.files) }
        Store.EPIC -> FileIndex.fromEpic(epicDownloader.plan(game).manifest, game.epicTags?.toSet())
        else -> throw IllegalStateException("Weryfikacja niedostępna dla ${game.store.label}")
    }.also { storage.saveFileIndex(game.key, it) }

    fun verify(game: Game, onProgress: (Int, Int) -> Unit): VerifyReport {
        val dir = File(game.installPath ?: throw IllegalStateException("Gra nie jest zainstalowana"))
        return Verifier.verify(dir, indexFor(game), onProgress)
    }

    fun installInfo(game: Game): InstallInfo = when (game.store) {
        Store.GOG -> gogDownloader.installInfo(game.id, java.util.Locale.getDefault().toLanguageTag())
        Store.EPIC -> InstallInfos.epic(epicDownloader.plan(game).manifest)
        else -> throw IllegalStateException("Instalacja z ${game.store.label} nie jest jeszcze obsługiwana")
    }

    /** Import gry z istniejącego katalogu (Heroic: "Import Game"). */
    fun import(game: Game, path: String): ImportResult {
        val dir = File(path)
        return when (game.store) {
            Store.GOG -> {
                val r = Importer.gog(dir, game.id)
                if (r is ImportResult.Ok) {
                    val plan = runCatching { gogDownloader.plan(game.id) }.getOrNull()
                    plan?.let { storage.saveFileIndex(game.key, FileIndex.fromGog(it.buildId, it.files)) }
                    storage.markInstalled(game.copy(installPath = r.installPath, executable = r.executable,
                        dependencies = plan?.dependencies ?: emptyList(), version = plan?.buildId ?: "", setupDone = false,
                        gogClientId = plan?.clientId, gogClientSecret = plan?.clientSecret))
                }
                r
            }
            Store.EPIC -> {
                val plan = epicDownloader.plan(game)
                val r = Importer.epic(dir, plan.manifest)
                if (r is ImportResult.Ok) {
                    val m = plan.manifest.meta
                    storage.saveFileIndex(game.key, FileIndex.fromEpic(plan.manifest))
                    storage.markInstalled(game.copy(installPath = r.installPath, executable = r.executable,
                        storeLaunchArgs = m.launchCommand, version = m.buildVersion, setupDone = false,
                        prerequisite = m.prereqPath.takeIf { it.isNotBlank() }?.let { Prerequisite(m.prereqName, it, m.prereqArgs) }))
                }
                r
            }
            else -> ImportResult.Error("Import z ${game.store.label} nie jest obsługiwany")
        }
    }

    fun uninstall(game: Game) {
        game.installPath?.let { File(it).deleteRecursively() }
        storage.markUninstalled(game.key)
        storage.saveFileIndex(game.key, null)
    }

    fun freeSpace(path: String): Long {
        var f: File? = File(path)
        while (f != null && !f.exists()) f = f.parentFile
        return runCatching { android.os.StatFs((f ?: context.filesDir).path).availableBytes }.getOrDefault(Long.MAX_VALUE)
    }
}
