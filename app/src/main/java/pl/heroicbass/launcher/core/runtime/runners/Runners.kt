package pl.heroicbass.launcher.core.runtime.runners

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File

/*
 * Menedżer wersji Wine – odpowiednik "Wine Manager" z Heroica
 * (backend/wine/manager/downloader). Źródła to wydania na GitHubie.
 * Na Bass OS liczą się tylko buildy x86_64 dla Linuksa (bez macOS/CrossOver/GPTK).
 */

enum class RunnerSource(val label: String, val apiUrl: String, val note: String) {
    GE_PROTON(
        "GE-Proton", "https://api.github.com/repos/GloriousEggroll/proton-ge-custom/releases",
        "Proton z poprawkami do gier (używamy jego Wine bez skryptu proton)",
    ),
    PROTON_CACHYOS(
        "Proton-CachyOS", "https://api.github.com/repos/CachyOS/proton-cachyos/releases",
        "Proton zoptymalizowany pod nowe procesory",
    ),
    WINE_KRON4EK_WOW64(
        "Wine (Kron4ek, WoW64)", "https://api.github.com/repos/Kron4ek/Wine-Builds/releases",
        "Zalecane na Bass OS: tryb WoW64 nie wymaga 32-bitowych bibliotek",
    ),
    WINE_KRON4EK_STAGING_WOW64(
        "Wine Staging (Kron4ek, WoW64)", "https://api.github.com/repos/Kron4ek/Wine-Builds/releases",
        "Wine Staging w trybie WoW64",
    ),
    WINE_LUTRIS(
        "Wine-Lutris", "https://api.github.com/repos/lutris/wine/releases",
        "Wine używane przez Lutrisa",
    ),
}

@Serializable
data class RunnerRelease(
    val source: RunnerSource,
    val version: String,
    val downloadUrl: String,
    val size: Long = 0,
    /** Plik .sha512sum, jeśli wydanie go ma (GE-Proton). */
    val checksumUrl: String? = null,
    val publishedAt: String = "",
) {
    val id: String get() = "${source.name.lowercase()}-$version"
}

@Serializable
data class InstalledRunner(
    val id: String,
    val label: String,
    val version: String,
    /** Katalog główny po rozpakowaniu. */
    val root: String,
    /** Pełna ścieżka do bin/wine (dla Protona: files/bin/wine). */
    val wineBinary: String,
    val sizeOnDisk: Long = 0,
) {
    val binDir: String get() = wineBinary.substringBeforeLast('/')
    val runnerHome: String get() = binDir.substringBeforeLast('/')

    /** Biblioteki dostarczone z buildem (Proton ma je w files/lib i files/lib64). */
    val libDirs: List<String>
        get() = listOf("lib", "lib64", "lib/x86_64-linux-gnu", "lib/wine/x86_64-unix").map { "$runnerHome/$it" }
}

object RunnerReleases {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Czy plik pasuje do Bass OS (x86_64, Linux). Logika jak isCompatibleDownload w Heroicu,
     * z tym że na Bass OS architektura to zawsze x86_64.
     */
    fun isCompatible(source: RunnerSource, assetName: String): Boolean {
        val n = assetName.lowercase()
        if (!n.endsWith(".tar.gz") && !n.endsWith(".tar.xz")) return false
        if (Regex("-(aarch64|arm64)\\.tar\\.(gz|xz)$").containsMatchIn(n)) return false
        return when (source) {
            RunnerSource.PROTON_CACHYOS -> n.endsWith("-x86_64.tar.xz")
            RunnerSource.WINE_KRON4EK_WOW64 -> n.endsWith("-amd64-wow64.tar.xz") && "staging" !in n
            RunnerSource.WINE_KRON4EK_STAGING_WOW64 -> n.endsWith("-staging-amd64-wow64.tar.xz")
            RunnerSource.WINE_LUTRIS -> "x86_64" in n || "amd64" in n
            RunnerSource.GE_PROTON -> true
        }
    }

    /** Parsuje odpowiedź GitHub /releases na listę wersji do pobrania (najnowsze pierwsze). */
    fun parse(source: RunnerSource, githubJson: String, limit: Int = 30): List<RunnerRelease> {
        val arr = json.parseToJsonElement(githubJson) as? JsonArray ?: return emptyList()
        return arr.asSequence().mapNotNull { rel ->
            val o = rel.jsonObject
            if (o["draft"]?.jsonPrimitive?.contentOrNull == "true") return@mapNotNull null
            val assets = o["assets"]?.jsonArray?.map { it.jsonObject } ?: return@mapNotNull null
            val tar = assets.firstOrNull { isCompatible(source, it["name"]!!.jsonPrimitive.content) } ?: return@mapNotNull null
            val tarName = tar["name"]!!.jsonPrimitive.content
            val sumName = tarName.replace(Regex("\\.tar\\.(gz|xz)$"), ".sha512sum")
            val sum = assets.firstOrNull { it["name"]!!.jsonPrimitive.content == sumName }
            RunnerRelease(
                source = source,
                version = versionFrom(tarName, o["tag_name"]?.jsonPrimitive?.contentOrNull ?: ""),
                downloadUrl = tar["browser_download_url"]!!.jsonPrimitive.content,
                size = tar["size"]?.jsonPrimitive?.longOrNull ?: 0,
                checksumUrl = sum?.get("browser_download_url")?.jsonPrimitive?.content,
                publishedAt = o["published_at"]?.jsonPrimitive?.contentOrNull ?: "",
            )
        }.take(limit).toList()
    }

    /** Nazwa wersji z nazwy archiwum, np. "wine-11.20-amd64-wow64.tar.xz" -> "wine-11.20-amd64-wow64". */
    fun versionFrom(assetName: String, tag: String): String =
        assetName.replace(Regex("\\.tar\\.(gz|xz)$"), "").ifBlank { tag }

    /** Plik .sha512sum: "<hash>  <nazwa>" – zwraca sam hash. */
    fun parseChecksum(text: String): String? =
        text.trim().split(Regex("\\s+")).firstOrNull()?.lowercase()?.takeIf { Regex("^[0-9a-f]{128}$").matches(it) }

    /**
     * Szuka bin/wine w rozpakowanym katalogu. Proton: files/bin/wine (pierwszeństwo),
     * zwykłe Wine: bin/wine. Starsze buildy mają tylko bin/wine64.
     */
    fun locateWine(root: File): File? {
        val candidates = listOf("files/bin/wine", "bin/wine", "files/bin/wine64", "bin/wine64")
        fun search(dir: File, depth: Int): File? {
            candidates.map { File(dir, it) }.firstOrNull { it.isFile }?.let { return it }
            if (depth == 0) return null
            return dir.listFiles { f -> f.isDirectory }?.sortedBy { it.name }?.firstNotNullOfOrNull { search(it, depth - 1) }
        }
        return search(root, 2)
    }
}

/** Który Wine dostaje gra: ustawienie gry -> domyślny -> wbudowany w imagefs. */
object RunnerResolver {
    const val BUILTIN_ID = "imagefs"

    fun resolve(gameRunnerId: String?, defaultRunnerId: String?, installed: List<InstalledRunner>, builtinWine: String): InstalledRunner {
        val byId = installed.associateBy { it.id }
        gameRunnerId?.let { id -> if (id != BUILTIN_ID) byId[id]?.let { return it } }
        if (gameRunnerId != BUILTIN_ID) defaultRunnerId?.let { id -> byId[id]?.let { return it } }
        return InstalledRunner(BUILTIN_ID, "Wbudowane (imagefs)", "", builtinWine.substringBeforeLast("/bin/"), builtinWine)
    }
}
