package pl.heroicbass.launcher.data.stores

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.heroicbass.launcher.core.download.epic.EpicChunkSource
import pl.heroicbass.launcher.core.download.epic.EpicFileAssembler
import pl.heroicbass.launcher.core.download.epic.EpicManifest
import pl.heroicbass.launcher.core.model.Game
import java.io.File
import java.io.IOException
import java.security.MessageDigest

data class EpicInstallPlan(
    val manifest: EpicManifest,
    val baseUrls: List<String>,
    val secrets: Map<String, String>,
) {
    val installSize: Long get() = manifest.installSize
    val downloadSize: Long get() = manifest.downloadSize()
}

/** Pobieranie gier Epic – odpowiednik get_cdn_manifest + DLManager z Legendary. */
class EpicDownloader(private val http: OkHttpClient, private val epic: EpicClient) {

    private val launcherHost = "https://launcher-public-service-prod06.ol.epicgames.com"

    private fun bytes(url: String, token: String? = null): ByteArray {
        val req = Request.Builder().url(url).apply { token?.let { header("Authorization", "Bearer $it") } }.build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return r.body!!.bytes()
        }
    }

    fun plan(game: Game, platform: String = "Windows"): EpicInstallPlan {
        val ns = game.namespace ?: throw IllegalStateException("Brak namespace – odśwież bibliotekę")
        val cat = game.catalogItemId ?: throw IllegalStateException("Brak catalogItemId – odśwież bibliotekę")
        val token = epic.validToken()
        val resp = http.getJson(
            "$launcherHost/launcher/api/public/assets/v2/platform/$platform/namespace/$ns/catalogItem/$cat/app/${game.id}/label/Live",
            token,
        ).jsonObject
        val el = resp["elements"]!!.jsonArray.single().jsonObject
        val expectedHash = el["hash"]!!.jsonPrimitive.content
        val secrets = (el["secrets"] as? JsonObject)?.mapKeys { it.key.uppercase() }
            ?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()

        val baseUrls = mutableListOf<String>()
        val manifestUrls = el["manifests"]!!.jsonArray.map { m ->
            val mo = m.jsonObject
            val uri = mo["uri"]!!.jsonPrimitive.content
            uri.substringBeforeLast('/').let { if (it !in baseUrls) baseUrls += it }
            val params = mo["queryParams"]?.jsonArray?.joinToString("&") { p ->
                "${p.jsonObject["name"]!!.jsonPrimitive.content}=${p.jsonObject["value"]!!.jsonPrimitive.contentOrNull}"
            }
            if (params.isNullOrEmpty()) uri else "$uri?$params"
        }

        var last: Exception? = null
        for (url in manifestUrls) {
            val data = try { bytes(url) } catch (e: Exception) { last = e; continue }
            val sha = MessageDigest.getInstance("SHA-1").digest(data).joinToString("") { "%02x".format(it) }
            if (!sha.equals(expectedHash, true)) { last = IOException("Suma manifestu się nie zgadza"); continue }
            return EpicInstallPlan(EpicManifest.parse(data, secrets), baseUrls, secrets)
        }
        throw IOException("Nie udało się pobrać manifestu: ${last?.message}")
    }

    fun install(
        plan: EpicInstallPlan, targetDir: File, onProgress: (Long) -> Unit, isCancelled: () -> Boolean,
        tags: Set<String>? = null,
    ): File {
        val source = EpicChunkSource { _, path ->
            var err: Exception? = null
            for (base in plan.baseUrls) {
                try { return@EpicChunkSource bytes("$base/$path") } catch (e: Exception) { err = e }
            }
            throw IOException("Nie udało się pobrać chunka $path: ${err?.message}")
        }
        var done = 0L
        EpicFileAssembler(plan.manifest, source, plan.secrets)
            .assemble(targetDir, plan.manifest.filesForTags(tags), onBytes = { done += it; onProgress(done) }, isCancelled = isCancelled)
        return targetDir
    }
}
