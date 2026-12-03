package pl.heroicbass.launcher.data.stores

import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.heroicbass.launcher.core.download.gog.ChunkAssembler
import pl.heroicbass.launcher.core.download.gog.GogBuildList
import pl.heroicbass.launcher.core.download.gog.GogDepotItem
import pl.heroicbass.launcher.core.download.gog.GogManifests
import pl.heroicbass.launcher.core.download.gog.GogBuild
import pl.heroicbass.launcher.core.download.gog.GogBuildManifest
import pl.heroicbass.launcher.core.install.InstallInfo
import pl.heroicbass.launcher.core.install.InstallInfos
import pl.heroicbass.launcher.core.download.gog.GogRedist
import pl.heroicbass.launcher.core.download.gog.GogRedistDepot
import pl.heroicbass.launcher.core.download.gog.GogRedistRepoPointer
import pl.heroicbass.launcher.core.download.gog.GogRedistRepository
import java.io.File
import java.io.IOException

/** Plan instalacji: lista plików i łączny rozmiar, liczony przed startem pobierania. */
data class GogInstallPlan(
    val productId: String,
    val installDirectory: String,
    val files: List<GogDepotItem>,
    val dependencies: List<String> = emptyList(),
    val buildId: String = "",
    val clientId: String? = null,
    val clientSecret: String? = null,
) {
    val totalBytes: Long get() = files.sumOf { f -> f.chunks.sumOf { it.size } }
}

class GogDownloader(private val http: OkHttpClient, private val gog: GogClient) {
    private val cdn = "https://gog-cdn-fastly.gog.com/content-system/v2/meta"
    private val redistMetaCdn = "https://gog-cdn-fastly.gog.com/content-system/v2/dependencies/meta"

    private fun bytes(url: String, token: String? = null): ByteArray {
        val req = Request.Builder().url(url).apply { token?.let { header("Authorization", "Bearer $it") } }.build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code} dla $url")
            return r.body!!.bytes()
        }
    }

    /** Najnowszy publiczny build v2 i jego manifest. */
    fun latestBuild(productId: String): Pair<GogBuild, GogBuildManifest> {
        val token = gog.validToken()
        val builds = GogManifests.json.decodeFromString(
            GogBuildList.serializer(),
            String(bytes("https://content-system.gog.com/products/$productId/os/windows/builds?generation=2", token)),
        )
        val build = builds.items.firstOrNull { it.generation == 2 && it.branch == null }
            ?: builds.items.firstOrNull { it.generation == 2 }
            ?: throw IOException("Brak buildu v2 dla gry $productId")
        return build to GogManifests.parseBuildManifest(bytes(build.link, token))
    }

    fun installInfo(productId: String, preferredLanguage: String): InstallInfo {
        val (build, manifest) = latestBuild(productId)
        return InstallInfos.gog(manifest, gog.ownedIds(), preferredLanguage, build.build_id)
    }

    fun plan(productId: String, language: String = "pl-PL", dlcIds: Set<String> = emptySet()): GogInstallPlan {
        val token = gog.validToken()
        val (build, manifest) = latestBuild(productId)
        val base = manifest.baseProductId.ifBlank { productId }
        val products = setOf(base) + dlcIds
        val files = GogManifests.selectDepots(manifest, language, products).flatMap { d ->
            val owner = d.productId.ifBlank { base }
            GogManifests.parseDepot(bytes("$cdn/${GogManifests.galaxyPath(d.manifest)}", token)).depot.items.map { it.copy(productId = owner) }
        }
        return GogInstallPlan(productId, manifest.installDirectory.ifBlank { productId }, files,
            GogRedist.dependenciesOf(manifest), build.build_id, manifest.clientId, manifest.clientSecret)
    }

    /**
     * Pobiera pliki planu do [target]. Fragmenty już obecne i poprawne są pomijane,
     * więc ta sama funkcja służy do instalacji, aktualizacji i naprawy.
     */
    fun install(
        plan: GogInstallPlan,
        target: File,
        onProgress: (Long) -> Unit,
        isCancelled: () -> Boolean,
    ): File {
        val token = gog.validToken()
        // Każdy produkt (gra, DLC) ma własny secure_link.
        val sources = HashMap<String, ChunkAssembler>()
        fun assemblerFor(product: String) = sources.getOrPut(product) {
            val link = "https://content-system.gog.com/products/$product/secure_link?generation=2&path=/&_version=2"
            ChunkAssembler { md5 -> bytes(secureUrl(link, token, GogManifests.galaxyPath(md5))) }
        }
        var done = 0L
        plan.files.forEach { item ->
            assemblerFor(item.productId.ifBlank { plan.productId })
                .assemble(target, item, onBytes = { done += it; onProgress(done) }, isCancelled = isCancelled)
        }
        return target
    }

    private val links = HashMap<String, Pair<String, Map<String, String>>>()

    /** secure_link / open_link zwracają szablon adresu CDN z parametrami (token, ścieżka). */
    private fun secureUrl(linkEndpoint: String, token: String, chunkPath: String): String {
        val (format, params) = synchronized(links) {
            links.getOrPut(linkEndpoint) {
                val o = storeJson.parseToJsonElement(String(bytes(linkEndpoint, token))).jsonObject
                val ep = o["urls"]!!.jsonArray.first().jsonObject
                ep["url_format"]!!.jsonPrimitive.content to
                    ep["parameters"]!!.jsonObject.mapValues { it.value.jsonPrimitive.contentOrNull ?: it.value.toString() }
            }
        }
        val withPath = params + ("path" to (params["path"].orEmpty().trimEnd('/') + "/" + chunkPath))
        return withPath.entries.fold(format) { acc, (k, v) -> acc.replace("{$k}", v) }
    }

    // ---------------- pakiety redystrybuowalne ----------------

    fun redistRepository(): GogRedistRepository {
        val pointer = GogManifests.json.decodeFromString(
            GogRedistRepoPointer.serializer(),
            String(bytes("https://content-system.gog.com/dependencies/repository?generation=2")),
        )
        return GogRedist.parseRepository(bytes(pointer.repository_manifest))
    }

    /**
     * Pobiera redist potrzebne grze: wspólne do [redistDir] (raz dla wszystkich gier),
     * a te przeznaczone do katalogu gry – do [gameDir]. Zwraca repozytorium,
     * z którego później powstają polecenia instalacji.
     */
    fun installRedist(
        dependencyIds: List<String>,
        gameDir: File,
        redistDir: File,
        isCancelled: () -> Boolean,
    ): GogRedistRepository {
        if (dependencyIds.isEmpty()) return GogRedistRepository()
        val token = gog.validToken()
        val repo = redistRepository()
        val split = GogRedist.split(repo, dependencyIds)
        val marker = File(redistDir, ".heroicbass-redist")
        val already = if (marker.exists()) marker.readLines().toSet() else emptySet()
        val link = "https://content-system.gog.com/open_link?generation=2&_version=2&path=/dependencies/store/"
        val assembler = ChunkAssembler { md5 -> bytes(secureUrl(link, token, GogManifests.galaxyPath(md5))) }

        fun depotFiles(d: GogRedistDepot) = GogManifests.parseDepot(
            bytes("$redistMetaCdn/${GogManifests.galaxyPath(d.manifest)}")
        ).depot.items

        split.shared.filter { it.dependencyId !in already }.forEach { d ->
            depotFiles(d).forEach { assembler.assemble(redistDir, it, isCancelled = isCancelled) }
            redistDir.mkdirs()
            marker.appendText(d.dependencyId + "\n")
        }
        split.inGameDir.forEach { d -> depotFiles(d).forEach { assembler.assemble(gameDir, it, isCancelled = isCancelled) } }
        return repo
    }
}
