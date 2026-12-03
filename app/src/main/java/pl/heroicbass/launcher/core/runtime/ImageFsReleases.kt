package pl.heroicbass.launcher.core.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Wydania imagefs budowane w GitHub Actions (tag imagefs-vX.Y.Z). */
object ImageFsReleases {
    const val REPO = "InzLukaszFuszara/HeroicBass"
    const val API_URL = "https://api.github.com/repos/$REPO/releases?per_page=50"

    data class Release(val version: String, val archiveUrl: String, val sha256Url: String?)

    private val json = Json { ignoreUnknownKeys = true }

    /** Najnowsze (wg numeru wersji) wydanie imagefs z listy wydań GitHub. */
    fun latest(releasesJson: String): Release? =
        json.parseToJsonElement(releasesJson).jsonArray.map { it.jsonObject }
            .filter { it["draft"]?.jsonPrimitive?.contentOrNull != "true" }
            .mapNotNull { r ->
                val tag = r["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                if (!tag.startsWith("imagefs-v")) return@mapNotNull null
                val assets = r["assets"]?.jsonArray?.map { it.jsonObject }.orEmpty()
                    .associate { it["name"]!!.jsonPrimitive.content to it["browser_download_url"]!!.jsonPrimitive.content }
                val archive = assets.entries.firstOrNull { it.key.endsWith("-x86_64.tar.xz") } ?: return@mapNotNull null
                Release(tag.removePrefix("imagefs-v"), archive.value, assets[archive.key + ".sha256"])
            }
            .maxWithOrNull(compareBy<Release, List<Int>>(Comparator { a, b ->
                a.zip(b).map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: a.size.compareTo(b.size)
            }) { r -> r.version.split('.', '-').map { it.toIntOrNull() ?: 0 } })

    /** Plik .sha256 z sha256sum: "<suma>  <nazwa>". */
    fun parseSha256(text: String): String? = text.trim().split(Regex("\\s+")).firstOrNull()?.takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) }
}
