package pl.heroicbass.launcher.core.download.gog

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

/*
 * Format "content-system v2" GOG (ten sam, z którego korzysta gogdl w Heroicu):
 *   builds?generation=2  ->  manifest buildu (JSON spakowany zlib)
 *   -> depoty (po językach) -> manifest depotu (JSON zlib) -> pliki -> fragmenty (chunks)
 * Każdy fragment jest osobno spakowany zlib i adresowany przez compressedMd5.
 */

@Serializable
data class GogBuildList(val items: List<GogBuild> = emptyList())

@Serializable
data class GogBuild(
    val build_id: String,
    /** null = gałąź publiczna; inne to bety. */
    val branch: String? = null,
    val link: String,
    val version_name: String = "",
    val generation: Int = 2,
)

@Serializable
data class GogBuildManifest(
    val baseProductId: String = "",
    val installDirectory: String = "",
    val depots: List<GogDepotRef> = emptyList(),
    /** Identyfikatory pakietów redystrybuowalnych (np. "MSVC2017_x64", "DirectX"). */
    val dependencies: List<String> = emptyList(),
    /** Gra i jej DLC zawarte w buildzie. */
    val products: List<GogProduct> = emptyList(),
    /** Klient gry w GOG Galaxy – potrzebny do chmury zapisów. */
    val clientId: String? = null,
    val clientSecret: String? = null,
)

@Serializable
data class GogProduct(val productId: String, val name: String = "")

@Serializable
data class GogDepotRef(
    val manifest: String = "",
    /** Starsze buildy wskazują redist jako osobny "depot" bez manifestu. */
    val redist: String? = null,
    val productId: String = "",
    val languages: List<String> = emptyList(),
    val size: Long = 0,
    val compressedSize: Long = 0,
)

@Serializable
data class GogDepotManifest(val depot: GogDepot)

@Serializable
data class GogDepot(val items: List<GogDepotItem> = emptyList())

@Serializable
data class GogDepotItem(
    val type: String,
    val path: String,
    val chunks: List<GogChunk> = emptyList(),
    val md5: String? = null,
    /** Uzupełniane przez nas: produkt (gra lub DLC), do którego należy depot. */
    val productId: String = "",
)

@Serializable
data class GogChunk(
    val md5: String,
    val size: Long,
    val compressedMd5: String,
    val compressedSize: Long,
)

object GogManifests {
    val json = Json { ignoreUnknownKeys = true }

    /** Ścieżka w CDN: "a1b2c3..." -> "a1/b2/a1b2c3...". */
    fun galaxyPath(hash: String): String =
        if (hash.contains('/')) hash else "${hash.substring(0, 2)}/${hash.substring(2, 4)}/$hash"

    fun inflate(data: ByteArray): ByteArray {
        val inf = Inflater()
        inf.setInput(data)
        val out = ByteArrayOutputStream(data.size * 3)
        val buf = ByteArray(64 * 1024)
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) {
                error("Uszkodzone dane zlib")
            }
            out.write(buf, 0, n)
        }
        inf.end()
        return out.toByteArray()
    }

    /** Manifesty bywają spakowane zlib albo zwykłym JSON-em. */
    fun decodeMaybeZlib(data: ByteArray): String =
        if (data.isNotEmpty() && data[0] == 0x78.toByte()) String(inflate(data)) else String(data)

    fun parseBuildManifest(data: ByteArray): GogBuildManifest =
        json.decodeFromString(decodeMaybeZlib(data))

    fun parseDepot(data: ByteArray): GogDepotManifest =
        json.decodeFromString(decodeMaybeZlib(data))

    /**
     * Wybiera depoty dla języka: te oznaczone "*" (wspólne) oraz pasujące do języka,
     * np. "pl" pasuje do "pl-PL". Gdy brak depotu w danym języku, bierze angielski.
     */
    /**
     * [productIds] – gra i wybrane DLC (jak parse_depots w gogdl); null = sama gra
     * (baseProductId) albo wszystko, gdy manifest nie podaje produktu.
     */
    fun selectDepots(manifest: GogBuildManifest, language: String, productIds: Set<String>? = null): List<GogDepotRef> {
        fun matches(l: String, lang: String) = l.equals(lang, true) || l.substringBefore('-').equals(lang.substringBefore('-'), true)
        val allowed = productIds ?: manifest.baseProductId.takeIf { it.isNotBlank() }?.let { setOf(it) }
        val real = manifest.depots.filter { it.manifest.isNotBlank() && (allowed == null || it.productId.isBlank() || it.productId in allowed) }
        val common = real.filter { "*" in it.languages }
        val localized = real.filter { d -> "*" !in d.languages && d.languages.any { matches(it, language) } }
        val fallback = if (localized.isEmpty()) {
            real.filter { d -> "*" !in d.languages && d.languages.any { matches(it, "en") } }
        } else localized
        return common + fallback
    }

    /** Języki dostępne w buildzie (bez "*"), np. ["de-DE", "en-US", "pl-PL"]. */
    fun languages(manifest: GogBuildManifest): List<String> =
        manifest.depots.filter { it.manifest.isNotBlank() }.flatMap { it.languages }.filter { it != "*" }.distinct().sorted()

    /** Ścieżki w GOG mają ukośniki Windows; zamieniamy je i blokujemy wyjście poza katalog gry. */
    fun safeRelativePath(gogPath: String): String {
        val p = gogPath.replace('\\', '/').trimStart('/')
        require(p.split('/').none { it == ".." }) { "Niebezpieczna ścieżka w manifeście: $gogPath" }
        return p
    }
}

/** Plik goggame-<id>.info w katalogu gry wskazuje główny plik .exe (playTasks z isPrimary). */
object GogGameInfo {
    @Serializable
    data class PlayTask(val isPrimary: Boolean = false, val type: String = "", val path: String? = null, val arguments: String? = null)

    @Serializable
    data class Info(val gameId: String = "", val name: String = "", val playTasks: List<PlayTask> = emptyList())

    fun primaryExecutable(infoJson: String): String? {
        val info = GogManifests.json.decodeFromString(Info.serializer(), infoJson)
        val tasks = info.playTasks.filter { it.type == "FileTask" && !it.path.isNullOrBlank() }
        return (tasks.firstOrNull { it.isPrimary } ?: tasks.firstOrNull())?.path?.replace('\\', '/')
    }
}
