package pl.heroicbass.launcher.data.saves

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.Store
import pl.heroicbass.launcher.core.saves.EpicSaves
import pl.heroicbass.launcher.core.saves.GogSaves
import pl.heroicbass.launcher.core.saves.GogSyncAction
import pl.heroicbass.launcher.core.saves.PrefixFolders
import pl.heroicbass.launcher.core.saves.SavePaths
import pl.heroicbass.launcher.core.saves.SaveStatus
import pl.heroicbass.launcher.core.saves.SyncFile
import pl.heroicbass.launcher.core.saves.SyncPreference
import pl.heroicbass.launcher.data.storage.JsonStorage
import pl.heroicbass.launcher.data.stores.EpicClient
import pl.heroicbass.launcher.data.stores.GogClient
import java.io.File
import java.io.IOException
import java.net.URLEncoder

/** Lokalizacja zapisów gry: nazwa (GOG: katalog w chmurze) i ścieżka na dysku. */
data class SaveLocation(val name: String, val path: String)

enum class SyncDirection { AUTO, UPLOAD, DOWNLOAD }

data class SyncResult(val uploaded: Int, val downloaded: Int, val message: String)

/** Zapisy gier w chmurze Epic i GOG – odpowiednik "Sync saves" w Heroicu. */
class CloudSaveService(
    private val http: OkHttpClient,
    private val storage: JsonStorage,
    private val epic: EpicClient,
    private val gog: GogClient,
) {
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val datastorage = "https://datastorage-public-service-liveegs.live.use1a.on.epicgames.com/api/v1/access/egstore/savesync"
    private val galaxyUa = "GOGGalaxyCommunicationService/2.0.13.27 (Windows_32bit) dont_sync_marker/true installation_source/gog"

    fun supported(game: Game): Boolean = when (game.store) {
        Store.EPIC -> !game.cloudSaveFolder.isNullOrBlank()
        Store.GOG -> !game.gogClientId.isNullOrBlank() && !game.gogClientSecret.isNullOrBlank()
        else -> false
    }

    // ------------------------------------------------------------ lokalizacje

    fun locations(game: Game, prefix: File): List<SaveLocation> {
        val install = game.installPath ?: return emptyList()
        val folders = PrefixFolders(prefix).takeIf { it.userDir != null }
        return when (game.store) {
            Store.EPIC -> {
                val accountId = epic.account().accountId
                listOfNotNull(game.cloudSaveFolder?.let { SavePaths.epic(it, install, accountId, folders) }?.let { SaveLocation("epic", it) })
            }
            Store.GOG -> gogLocations(game).mapNotNull { (name, loc) -> SavePaths.gog(loc, install, folders)?.let { SaveLocation(name, it) } }
            else -> emptyList()
        }
    }

    /** remote-config GOG: content.Windows.cloudStorage.locations; domyślnie "saves" w <?INSTALL?>/saves. */
    private fun gogLocations(game: Game): List<Pair<String, String>> {
        val cid = game.gogClientId ?: return emptyList()
        val o = runCatching {
            json.parseToJsonElement(text(Request.Builder()
                .url("https://remote-config.gog.com/components/galaxy_client/clients/$cid?component_version=2.0.45").build())).jsonObject
        }.getOrNull() ?: return emptyList()
        val cs = ((o["content"] as? JsonObject)?.get("Windows") as? JsonObject)?.get("cloudStorage") as? JsonObject ?: return emptyList()
        if (cs["enabled"]?.jsonPrimitive?.contentOrNull == "false") return emptyList()
        val locs = (cs["locations"] as? JsonArray)?.map { it.jsonObject }.orEmpty()
            .mapNotNull { l -> l["name"]?.jsonPrimitive?.content?.let { n -> n to (l["location"]?.jsonPrimitive?.content ?: return@mapNotNull null) } }
        return locs.ifEmpty { listOf("saves" to "<?INSTALL?>/saves") }
    }

    private fun text(req: Request): String = http.newCall(req).execute().use { r ->
        if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
        r.body!!.string()
    }

    // ------------------------------------------------------------ synchronizacja

    fun status(game: Game, prefix: File): SaveStatus = when (game.store) {
        Store.EPIC -> {
            val loc = locations(game, prefix).firstOrNull() ?: return SaveStatus.NO_SAVE
            EpicSaves.status(EpicSaves.latestLocal(File(loc.path)), EpicSaves.latestRemote(epicFiles(game.id).keys))
        }
        Store.GOG -> {
            val plan = gogPlans(game, prefix, SyncPreference.AUTO).plans.map { it.second.action }
            when {
                plan.isEmpty() -> SaveStatus.NO_SAVE
                GogSyncAction.DOWNLOAD in plan -> SaveStatus.REMOTE_NEWER
                GogSyncAction.UPLOAD in plan || GogSyncAction.CONFLICT in plan -> SaveStatus.LOCAL_NEWER
                else -> SaveStatus.SAME_AGE
            }
        }
        else -> SaveStatus.NO_SAVE
    }

    /**
     * [direction]: AUTO – przed grą pobiera nowsze z chmury, po grze wysyła nowsze lokalne;
     * UPLOAD / DOWNLOAD – wymuszenie (jak forceupload / forcedownload w gogdl).
     */
    fun sync(game: Game, prefix: File, direction: SyncDirection, allowUpload: Boolean = true, allowDownload: Boolean = true): SyncResult =
        when (game.store) {
            Store.EPIC -> syncEpic(game, prefix, direction, allowUpload, allowDownload)
            Store.GOG -> syncGog(game, prefix, direction, allowUpload, allowDownload)
            else -> SyncResult(0, 0, "Sklep nie obsługuje zapisów w chmurze")
        }

    // ------------------------------------------------------------ Epic

    private data class EpicFile(val readLink: String?)

    private fun epicFiles(appName: String): Map<String, EpicFile> {
        val account = epic.account().accountId
        val req = Request.Builder().url("$datastorage/$account/$appName/").header("Authorization", "Bearer ${epic.validToken()}").build()
        val o = json.parseToJsonElement(text(req)).jsonObject
        return (o["files"] as? JsonObject)?.mapValues { (_, v) -> EpicFile((v as? JsonObject)?.get("readLink")?.jsonPrimitive?.contentOrNull) } ?: emptyMap()
    }

    private fun syncEpic(game: Game, prefix: File, direction: SyncDirection, allowUp: Boolean, allowDown: Boolean): SyncResult {
        val loc = locations(game, prefix).firstOrNull() ?: return SyncResult(0, 0, "Nie udało się ustalić katalogu zapisów")
        val dir = File(loc.path)
        val files = epicFiles(game.id)
        val latest = EpicSaves.latestRemote(files.keys)
        val st = EpicSaves.status(EpicSaves.latestLocal(dir), latest)
        val up = direction == SyncDirection.UPLOAD || (direction == SyncDirection.AUTO && allowUp && st == SaveStatus.LOCAL_NEWER)
        val down = direction == SyncDirection.DOWNLOAD || (direction == SyncDirection.AUTO && allowDown && st == SaveStatus.REMOTE_NEWER)
        if (down) {
            latest ?: return SyncResult(0, 0, "Brak zapisów w chmurze")
            val prefixPath = latest.split('/').take(3).joinToString("/")
            val manifest = download(files.getValue(latest).readLink!!)
            val written = EpicSaves.unpack(manifest, { path -> files["$prefixPath/$path"]?.readLink?.let(::download) }, dir,
                game.cloudInclude, game.cloudExclude)
            return SyncResult(0, written.size, "Pobrano zapis z chmury (${written.size} plików)")
        }
        if (up) {
            val packed = EpicSaves.pack(dir, game.id, epic.account().accountId, game.cloudSaveFolder ?: "", game.cloudInclude, game.cloudExclude)
            if (packed.isEmpty()) return SyncResult(0, 0, "Brak plików zapisu do wysłania")
            val account = epic.account().accountId
            val body = buildJsonObject { put("files", buildJsonArray { packed.keys.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }) }
            val req = Request.Builder().url("$datastorage/$account/${game.id}/").header("Authorization", "Bearer ${epic.validToken()}")
                .post(body.toString().toRequestBody("application/json".toMediaType())).build()
            val links = (json.parseToJsonElement(text(req)).jsonObject["files"] as JsonObject)
            links.forEach { (name, info) ->
                val data = packed[name] ?: return@forEach
                val write = info.jsonObject["writeLink"]!!.jsonPrimitive.content
                http.newCall(Request.Builder().url(write).put(data.toRequestBody(null)).build()).execute().use {
                    if (!it.isSuccessful) throw IOException("Wysyłanie $name: HTTP ${it.code}")
                }
            }
            return SyncResult(packed.size, 0, "Wysłano zapis do chmury")
        }
        return SyncResult(0, 0, if (st == SaveStatus.SAME_AGE) "Zapisy są zsynchronizowane" else "Nic do zrobienia")
    }

    private fun download(url: String): ByteArray = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
        if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
        r.body!!.bytes()
    }

    // ------------------------------------------------------------ GOG

    private fun lastSyncKey(game: Game, loc: String) = "saveSync:${game.key}:$loc"

    private data class GogAuth(val base: String, val token: String)
    private data class GogPlans(val auth: GogAuth, val plans: List<Pair<SaveLocation, pl.heroicbass.launcher.core.saves.GogSyncPlan>>)

    private fun gogPlans(game: Game, prefix: File, pref: SyncPreference): GogPlans {
        val token = gog.gameToken(game.gogClientId!!, game.gogClientSecret!!)
        val auth = GogAuth("https://cloudstorage.gog.com/v1/${token.accountId}/${game.gogClientId}", token.accessToken)
        val req = Request.Builder().url(auth.base).header("Authorization", "Bearer ${auth.token}")
            .header("Accept", "application/json").header("User-Agent", galaxyUa).build()
        val body = http.newCall(req).execute().use { r ->
            when {
                r.code == 404 -> "[]"
                !r.isSuccessful -> throw IOException("Chmura GOG: HTTP ${r.code}")
                else -> r.body!!.string()
            }
        }
        val cloudAll = (json.parseToJsonElement(body) as JsonArray).map { it.jsonObject }
        val plans = locations(game, prefix).map { loc ->
            val cloud = cloudAll.filter { it["name"]!!.jsonPrimitive.content.startsWith(loc.name + "/") }.map {
                SyncFile(
                    it["name"]!!.jsonPrimitive.content.removePrefix(loc.name + "/"),
                    it["hash"]?.jsonPrimitive?.contentOrNull,
                    GogSaves.parseIso(it["last_modified"]?.jsonPrimitive?.contentOrNull),
                )
            }
            val last = storage.setting(lastSyncKey(game, loc.name))?.toLongOrNull() ?: 0L
            loc to GogSaves.plan(GogSaves.localFiles(File(loc.path)), cloud, last, pref)
        }
        return GogPlans(auth, plans)
    }

    private fun syncGog(game: Game, prefix: File, direction: SyncDirection, allowUp: Boolean, allowDown: Boolean): SyncResult {
        val pref = when (direction) { SyncDirection.UPLOAD -> SyncPreference.FORCE_UPLOAD; SyncDirection.DOWNLOAD -> SyncPreference.FORCE_DOWNLOAD; else -> SyncPreference.AUTO }
        val all = gogPlans(game, prefix, pref)
        val auth = all.auth
        val plans = all.plans
        if (plans.isEmpty()) return SyncResult(0, 0, "Gra nie ma lokalizacji zapisów w chmurze GOG")
        var up = 0; var down = 0; var conflict = false
        for ((loc, plan) in plans) {
            val dir = File(loc.path)
            fun url(path: String) = "${auth.base}/${loc.name}/" + path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
            fun req(path: String) = Request.Builder().url(url(path)).header("Authorization", "Bearer ${auth.token}").header("User-Agent", galaxyUa)
            when (plan.action) {
                GogSyncAction.UPLOAD -> if (allowUp || direction == SyncDirection.UPLOAD) {
                    plan.upload.forEach { f ->
                        val file = File(dir, f.path)
                        val gz = GogSaves.gzip(file.readBytes())
                        val r = req(f.path).put(gz.toRequestBody("application/octet-stream".toMediaType()))
                            .header("X-Object-Meta-LocalLastModified", GogSaves.isoTime(file.lastModified() / 1000))
                            .header("Etag", GogSaves.md5(gz)).header("Content-Encoding", "gzip").build()
                        http.newCall(r).execute().use { if (!it.isSuccessful) throw IOException("Wysyłanie ${f.path}: HTTP ${it.code}") }
                        up++
                    }
                    plan.deleteRemote.forEach { f -> http.newCall(req(f.path).delete().build()).execute().close() }
                }
                GogSyncAction.DOWNLOAD -> if (allowDown || direction == SyncDirection.DOWNLOAD) {
                    val root = dir.canonicalFile
                    plan.download.forEach { f ->
                        val out = File(root, f.path).canonicalFile
                        require(out.path.startsWith(root.path + File.separator)) { "Niebezpieczna ścieżka: ${f.path}" }
                        http.newCall(req(f.path).get().build()).execute().use { r ->
                            if (!r.isSuccessful) throw IOException("Pobieranie ${f.path}: HTTP ${r.code}")
                            out.parentFile?.mkdirs()
                            out.writeBytes(r.body!!.bytes())
                            GogSaves.parseIso(r.header("X-Object-Meta-LocalLastModified"))?.let { out.setLastModified(it * 1000) }
                        }
                        down++
                    }
                    plan.deleteLocal.forEach { File(dir, it.path).delete() }
                }
                GogSyncAction.CONFLICT -> conflict = true
                GogSyncAction.NONE -> {}
            }
            if (plan.action != GogSyncAction.CONFLICT) storage.saveSetting(lastSyncKey(game, loc.name), (System.currentTimeMillis() / 1000).toString())
        }
        return SyncResult(up, down, when {
            conflict -> "Konflikt: zmiany są i lokalnie, i w chmurze – wybierz „Wyślij” albo „Pobierz”"
            up + down == 0 -> "Zapisy są zsynchronizowane"
            else -> "Wysłano $up, pobrano $down plików"
        })
    }
}
