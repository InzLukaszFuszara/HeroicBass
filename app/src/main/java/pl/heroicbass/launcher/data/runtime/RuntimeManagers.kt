package pl.heroicbass.launcher.data.runtime

import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.heroicbass.launcher.core.runtime.runners.InstalledRunner
import pl.heroicbass.launcher.core.runtime.runners.RunnerRelease
import pl.heroicbass.launcher.core.runtime.runners.RunnerReleases
import pl.heroicbass.launcher.core.runtime.runners.RunnerResolver
import pl.heroicbass.launcher.core.runtime.runners.RunnerSource
import pl.heroicbass.launcher.core.runtime.tools.PrefixTools
import pl.heroicbass.launcher.core.runtime.tools.ToolKind
import pl.heroicbass.launcher.core.runtime.tools.ToolReleases
import pl.heroicbass.launcher.core.runtime.tools.VulkanVersion
import pl.heroicbass.launcher.core.util.TarExtractor
import pl.heroicbass.launcher.data.storage.JsonStorage
import java.io.File
import java.io.IOException
import java.security.MessageDigest

private fun OkHttpClient.text(url: String): String {
    val req = Request.Builder().url(url).header("Accept", "application/vnd.github+json").build()
    newCall(req).execute().use { r ->
        if (r.code == 403) throw IOException("GitHub ograniczył liczbę zapytań – spróbuj za godzinę")
        if (!r.isSuccessful) throw IOException("HTTP ${r.code} dla $url")
        return r.body!!.string()
    }
}

/** Pobieranie pliku z postępem; zwraca SHA-512 (do porównania z .sha512sum). */
private fun OkHttpClient.download(url: String, dest: File, onProgress: (Long, Long) -> Unit, isCancelled: () -> Boolean): String {
    dest.parentFile?.mkdirs()
    val md = MessageDigest.getInstance("SHA-512")
    newCall(Request.Builder().url(url).build()).execute().use { r ->
        if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
        val total = r.body!!.contentLength()
        var done = 0L
        r.body!!.byteStream().use { input ->
            dest.outputStream().use { out ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    if (isCancelled()) throw InterruptedException("Anulowano")
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); md.update(buf, 0, n); done += n
                    onProgress(done, total)
                }
            }
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

/** Menedżer Wine: lista wydań, instalacja, usuwanie, wersja domyślna. */
class RunnerManager(
    private val http: OkHttpClient,
    private val storage: JsonStorage,
    private val runnersDir: File,
    private val cacheDir: File,
    private val builtinWine: String,
    /** Loader z imagefs – wpisywany do programów pobranej wersji Wine (Android nie ma /lib64). */
    private val loader: String? = null,
) {
    fun available(source: RunnerSource): List<RunnerRelease> = RunnerReleases.parse(source, http.text("${source.apiUrl}?per_page=40"))

    fun installed(): List<InstalledRunner> = storage.runners()

    var defaultRunnerId: String?
        get() = storage.setting("defaultRunner")
        set(v) = storage.saveSetting("defaultRunner", v)

    fun resolve(gameRunnerId: String?): InstalledRunner =
        RunnerResolver.resolve(gameRunnerId, defaultRunnerId, installed(), builtinWine)

    fun install(release: RunnerRelease, onStatus: (String, Float) -> Unit, isCancelled: () -> Boolean = { false }): InstalledRunner {
        val archive = File(cacheDir, release.downloadUrl.substringAfterLast('/'))
        val sha = http.download(release.downloadUrl, archive, { d, t ->
            onStatus("Pobieranie ${release.version}", if (t > 0) d.toFloat() / t else 0f)
        }, isCancelled)
        release.checksumUrl?.let { url ->
            onStatus("Sprawdzanie sumy SHA-512", 1f)
            val expected = RunnerReleases.parseChecksum(http.text(url))
            if (expected != null && expected != sha) { archive.delete(); throw IOException("Suma SHA-512 się nie zgadza – plik uszkodzony") }
        }
        val target = File(runnersDir, release.id)
        target.deleteRecursively()
        onStatus("Rozpakowywanie…", 1f)
        try {
            TarExtractor.extract(archive, target)
        } finally { archive.delete() }
        val root = TarExtractor.singleTopDir(target) ?: target
        val wine = RunnerReleases.locateWine(root) ?: run {
            target.deleteRecursively(); throw IOException("W archiwum nie ma bin/wine")
        }
        loader?.let { l ->
            onStatus("Dostosowanie do Androida…", 1f)
            val report = pl.heroicbass.launcher.core.runtime.ElfInterpreter.patchTree(root, l)
            if (report.noRoom.isNotEmpty()) {
                target.deleteRecursively()
                throw IOException("Nie można dostosować ${report.noRoom.first()} (brak miejsca na ścieżkę loadera)")
            }
        }
        val r = InstalledRunner(release.id, release.source.label, release.version, root.absolutePath, wine.absolutePath, TarExtractor.sizeOf(root))
        storage.saveRunner(r)
        if (defaultRunnerId == null) defaultRunnerId = r.id
        return r
    }

    /** Dla wersji zainstalowanych przed 0.8 – poprawia interpreter przy uruchomieniu. */
    fun ensurePatched(runner: InstalledRunner) {
        val l = loader ?: return
        val wine = File(runner.wineBinary)
        val current = runCatching { pl.heroicbass.launcher.core.runtime.ElfInterpreter.read(wine) }.getOrNull()
        if (current != null && current != l) pl.heroicbass.launcher.core.runtime.ElfInterpreter.patchTree(File(runner.root), l)
    }

    fun remove(id: String) {
        installed().firstOrNull { it.id == id }?.let { File(runnersDir, it.id).deleteRecursively() }
        storage.removeRunner(id)
        if (defaultRunnerId == id) defaultRunnerId = null
    }

    /** Ręcznie podane archiwum (np. Wine zbudowane pod imagefs). */
    fun installFromUrl(url: String, label: String, onStatus: (String, Float) -> Unit): InstalledRunner =
        install(RunnerRelease(RunnerSource.WINE_KRON4EK_WOW64, label.ifBlank { url.substringAfterLast('/').substringBefore(".tar") }, url), onStatus)
}

/** DXVK / VKD3D-Proton / DXVK-NVAPI: pobieranie raz globalnie i kopiowanie do prefiksów gier. */
class ToolManager(
    private val http: OkHttpClient,
    private val storage: JsonStorage,
    private val toolsDir: File,
    private val cacheDir: File,
) {
    /** Ręczne ustawienie wersji Vulkana (np. "1.3"), inaczej podpowiedź z Androida. */
    var vulkanOverride: String?
        get() = storage.setting("vulkanVersion")
        set(v) = storage.saveSetting("vulkanVersion", v?.takeIf { it.isNotBlank() })

    fun vulkan(androidHint: VulkanVersion?): VulkanVersion? = vulkanOverride?.let(VulkanVersion::parse) ?: androidHint

    fun installedVersion(kind: ToolKind): String? =
        File(toolsDir, "${kind.dirName}/latest_${kind.dirName}").takeIf { it.isFile }?.readLines()?.firstOrNull()

    fun versionDir(kind: ToolKind, version: String) = File(toolsDir, "${kind.dirName}/$version")

    /** Pobiera wydanie właściwe dla Vulkana, jeśli jeszcze go nie ma. Zwraca wersję. */
    fun ensure(kind: ToolKind, vulkan: VulkanVersion?, onStatus: (String) -> Unit = {}): String {
        val rel = storeJson.parseToJsonElement(http.text(ToolReleases.url(kind, vulkan))).jsonObject
        val asset = rel["assets"]!!.jsonArray.map { it.jsonObject }.firstOrNull {
            val n = it["name"]!!.jsonPrimitive.content
            n.endsWith(".tar.gz") || n.endsWith(".tar.xz")
        } ?: throw IOException("Wydanie ${kind.label} nie ma archiwum tar")
        val name = asset["name"]!!.jsonPrimitive.content
        val version = name.replace(Regex("\\.tar\\.(gz|xz)$"), "")
        val dir = versionDir(kind, version)
        if (installedVersion(kind) == version && dir.isDirectory) return version
        onStatus("Pobieranie $version")
        val archive = File(cacheDir, name)
        http.download(asset["browser_download_url"]!!.jsonPrimitive.contentOrNull!!, archive, { _, _ -> }, { false })
        dir.deleteRecursively()
        val tmp = File(dir.path + ".tmp").apply { deleteRecursively() }
        try { TarExtractor.extract(archive, tmp) } finally { archive.delete() }
        // DXVK i VKD3D mają katalog główny, DXVK-NVAPI – x64/x32 od razu w korzeniu.
        val root = PrefixTools.findToolRoot(tmp) ?: run { tmp.deleteRecursively(); throw IOException("Archiwum ${kind.label} nie zawiera katalogu x64") }
        if (!root.renameTo(dir)) throw IOException("Nie można zapisać ${dir.path}")
        tmp.deleteRecursively()
        File(toolsDir, "${kind.dirName}/latest_${kind.dirName}").writeText(version + "\n")
        return version
    }

    /**
     * Doprowadza prefiks do stanu z ustawień gry: włączone narzędzia skopiowane
     * (w aktualnej wersji), wyłączone usunięte. Zwraca WINEDLLOVERRIDES.
     */
    fun applyToPrefix(prefix: File, wanted: Map<ToolKind, Boolean>, vulkan: VulkanVersion?, onStatus: (String) -> Unit = {}): String {
        val overrides = mutableMapOf<ToolKind, List<String>>()
        for ((kind, on) in wanted) {
            if (on) {
                if (!ToolReleases.supported(vulkan)) continue
                val version = runCatching { ensure(kind, vulkan, onStatus) }.getOrElse { installedVersion(kind) ?: throw it }
                val dir = versionDir(kind, version)
                if (PrefixTools.needsInstall(prefix, kind, version)) {
                    onStatus("Instalacja ${kind.label} w prefiksie")
                    overrides[kind] = PrefixTools.install(prefix, kind, dir, version).overrides
                } else {
                    overrides[kind] = PrefixTools.overridesFor(
                        listOf("x64", kind.x32Dir).flatMap { File(dir, it).listFiles()?.toList() ?: emptyList() }
                            .filter { it.name.endsWith(".dll", true) }
                    )
                }
            } else {
                PrefixTools.currentVersion(prefix, kind)?.let { v -> PrefixTools.remove(prefix, kind, versionDir(kind, v)) }
            }
        }
        return PrefixTools.overridesEnv(overrides)
    }

    private val storeJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
}

/** Pomocnicze: czy podany katalog to Wine wbudowane w imagefs. */
fun InstalledRunner.isBuiltin() = id == RunnerResolver.BUILTIN_ID
