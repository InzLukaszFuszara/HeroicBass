package pl.heroicbass.launcher.core.saves

import pl.heroicbass.launcher.core.download.epic.EpicChunk
import pl.heroicbass.launcher.core.download.epic.EpicChunkPart
import pl.heroicbass.launcher.core.download.epic.EpicManifest
import pl.heroicbass.launcher.core.download.epic.EpicManifestWriter
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Paths
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.CRC32
import java.util.zip.Deflater

/*
 * Zapisy gier w chmurze:
 *  - Epic – jak Legendary (core.upload_save / download_saves, utils/savegame_helper.py):
 *    katalog zapisów pakowany w manifest + chunki, nazwa manifestu = czas UTC.
 *  - GOG – jak gogdl (saves.py): pliki pojedynczo (gzip) w cloudstorage.gog.com,
 *    decyzja na podstawie czasu ostatniej synchronizacji.
 *  - Ścieżki zapisów w prefiksie Wine – jak katalog cloud_saves w Heroicu.
 */

enum class SaveStatus { NO_SAVE, LOCAL_NEWER, REMOTE_NEWER, SAME_AGE }

// ------------------------------------------------------------------ ścieżki zapisów w prefiksie

/** Katalogi Windows w prefiksie Wine (drive_c/users/<użytkownik>/…). */
class PrefixFolders(prefix: File) {
    val userDir: File? = File(prefix, "drive_c/users").listFiles { f -> f.isDirectory && !f.name.equals("public", true) }
        ?.sortedBy { if (it.name == "xuser" || it.name == "steamuser") 0 else 1 }?.firstOrNull()

    private fun u(rel: String) = userDir?.let { File(it, rel) }
    val documents get() = u("Documents")
    val savedGames get() = u("Saved Games")
    val localAppData get() = u("AppData/Local")
    val localLow get() = u("AppData/LocalLow")
    val roaming get() = u("AppData/Roaming")
}

object SavePaths {

    /** Normalizuje ścieżkę i usuwa "..", ale nie pozwala wyjść ponad korzeń. */
    fun normalize(path: String): String = Paths.get(path.replace('\\', '/')).normalize().toString().replace('\\', '/')

    /**
     * CloudSaveFolder z katalogu Epic, np. "{AppData}/../LocalLow/Firma/Gra" albo
     * "{InstallDir}/Saved/SaveGames". Zmienne jak w Legendary get_save_path. null = nie da się.
     */
    fun epic(template: String, installDir: String, epicId: String, prefix: PrefixFolders?): String? {
        val vars = buildMap<String, String?> {
            put("{installdir}", installDir)
            put("{epicid}", epicId)
            put("{appdata}", prefix?.localAppData?.path)
            put("{userdir}", prefix?.documents?.path)
            put("{userprofile}", prefix?.userDir?.path)
            put("{usersavedgames}", prefix?.savedGames?.path)
        }
        val parts = template.replace('\\', '/').split('/').map { p ->
            if (p.startsWith("{") && p.endsWith("}")) vars[p.lowercase()] ?: return null else p
        }
        val joined = parts.joinToString("/")
        if (Regex("\\{[A-Za-z0-9_]+}").containsMatchIn(joined) || !joined.startsWith("/")) return null
        return normalize(joined)
    }

    /** Etykiety GOG Galaxy z remote-config, np. "<?DOCUMENTS?>/My Games/Gra". */
    fun gog(location: String, installDir: String, prefix: PrefixFolders?): String? {
        val labels = mapOf(
            "INSTALL" to installDir,
            "DOCUMENTS" to prefix?.documents?.path,
            "SAVED_GAMES" to prefix?.savedGames?.path,
            "APPLICATION_DATA_LOCAL" to prefix?.localAppData?.path,
            "APPLICATION_DATA_LOCAL_LOW" to prefix?.localLow?.path,
            "APPLICATION_DATA_ROAMING" to prefix?.roaming?.path,
            "USER_HOME" to prefix?.userDir?.path,
        )
        var result = location
        Regex("<\\?([A-Z_]+)\\?>").findAll(location).forEach { m ->
            val v = labels[m.groupValues[1]] ?: return null
            result = result.replace(m.value, v)
        }
        if (result.contains("<?") || !result.replace('\\', '/').startsWith("/")) return null
        return normalize(result)
    }
}

// ------------------------------------------------------------------ Epic

object SaveFilters {
    /** _filename_matches z Legendary: katalog "x/", sufiks albo wzorzec fnmatch ("*", "?"). */
    fun matches(filename: String, patterns: List<String>): Boolean = patterns.any { p ->
        (p.endsWith("/") && filename.startsWith(p)) || filename.endsWith(p) || fnmatch(filename, p)
    }

    private fun fnmatch(name: String, pattern: String): Boolean {
        val re = StringBuilder()
        pattern.forEach { c -> when (c) { '*' -> re.append(".*"); '?' -> re.append('.'); else -> re.append(Regex.escape(c.toString())) } }
        return Regex(re.toString()).matches(name)
    }

    fun included(rel: String, include: List<String>?, exclude: List<String>?): Boolean =
        (include.isNullOrEmpty() || matches(rel, include)) && (exclude.isNullOrEmpty() || !matches(rel, exclude))

    fun list(dir: File, include: List<String>?, exclude: List<String>?): List<String> =
        if (!dir.isDirectory) emptyList()
        else dir.walkTopDown().filter { it.isFile }.map { it.relativeTo(dir).path.replace('\\', '/') }
            .filter { included(it, include, exclude) }.sortedBy { it.lowercase() }.toList()
}

object EpicSaves {
    private val NAME = DateTimeFormatter.ofPattern("yyyy.MM.dd-HH.mm.ss").withZone(ZoneOffset.UTC)

    fun manifestName(time: Instant) = NAME.format(time) + ".manifest"
    fun manifestTime(name: String): Instant? =
        runCatching { Instant.from(NAME.parse(name.substringAfterLast('/').removeSuffix(".manifest"))) }.getOrNull()

    /** check_savegame_state z Legendary – różnica do 60 s to ten sam zapis. */
    fun status(localLatest: Instant?, remoteManifest: String?): SaveStatus {
        val remote = remoteManifest?.let(::manifestTime)
        return when {
            localLatest == null && remote == null -> SaveStatus.NO_SAVE
            remote == null -> SaveStatus.LOCAL_NEWER
            localLatest == null -> SaveStatus.REMOTE_NEWER
            kotlin.math.abs(localLatest.epochSecond - remote.epochSecond) < 60 -> SaveStatus.SAME_AGE
            localLatest.isAfter(remote) -> SaveStatus.LOCAL_NEWER
            else -> SaveStatus.REMOTE_NEWER
        }
    }

    fun latestLocal(dir: File): Instant? =
        dir.takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile }?.maxOfOrNull { it.lastModified() }
            ?.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it) }

    /** Najnowszy manifest z listy plików w chmurze. */
    fun latestRemote(fileNames: Collection<String>): String? =
        fileNames.filter { it.endsWith(".manifest") && "/manifests/" in it }.maxByOrNull { manifestTime(it) ?: Instant.EPOCH }

    /**
     * package_savegame: pliki dzielone na chunki po 1 MiB (pliki mogą dzielić chunk).
     * Zwraca mapę "ścieżka w chmurze" -> zawartość: "manifests/<czas>.manifest" i "ChunksV4/…".
     */
    fun pack(
        dir: File, appName: String, epicId: String, cloudFolder: String,
        include: List<String>?, exclude: List<String>?, time: Instant = Instant.now(),
    ): Map<String, ByteArray> {
        val files = SaveFilters.list(dir, include, exclude)
        if (files.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, ByteArray>()
        val chunks = mutableListOf<pl.heroicbass.launcher.core.download.epic.EpicChunkInfo>()
        val specs = mutableListOf<EpicManifestWriter.FileSpec>()
        var guid = EpicManifestWriter.randomGuid()
        val buf = ByteArrayOutputStream()

        fun finalize() {
            if (buf.size() == 0) return
            val w = EpicManifestWriter.writeChunk(buf.toByteArray(), guid)
            chunks += w.info; out[w.info.path(18)] = w.file
            buf.reset(); guid = EpicManifestWriter.randomGuid()
        }

        for (rel in files) {
            val data = File(dir, rel).readBytes()
            val parts = mutableListOf<EpicChunkPart>()
            var pos = 0
            while (pos < data.size) {
                val n = minOf(data.size - pos, EpicManifestWriter.CHUNK_SIZE - buf.size())
                parts += EpicChunkPart(guid, buf.size(), n, pos.toLong())
                buf.write(data, pos, n); pos += n
                if (buf.size() >= EpicManifestWriter.CHUNK_SIZE) finalize()
            }
            specs += EpicManifestWriter.FileSpec(rel, MessageDigest.getInstance("SHA-1").digest(data), parts)
        }
        finalize()
        val name = manifestName(time)
        out["manifests/$name"] = EpicManifestWriter.writeManifest(
            appName + epicId, name.removeSuffix(".manifest"), chunks, specs, mapOf("CloudSaveFolder" to cloudFolder),
        )
        return out
    }

    /**
     * download_saves: odtwarza pliki z manifestu. [chunk] dostaje ścieżkę chunka
     * (np. "ChunksV4/12/…chunk") i zwraca jego plik. Przy [clean] usuwa najpierw
     * pasujące do filtrów pliki lokalne (jak clean_dir w Legendary).
     */
    fun unpack(
        manifestBytes: ByteArray, chunk: (String) -> ByteArray?, target: File,
        include: List<String>? = null, exclude: List<String>? = null, clean: Boolean = true,
    ): List<String> {
        val m = EpicManifest.parse(manifestBytes)
        val data = HashMap<pl.heroicbass.launcher.core.download.epic.EpicGuid, ByteArray>()
        m.chunks.forEach { c -> chunk(c.path(m.chunkVersion))?.let { data[c.guid] = EpicChunk.decode(it) } }
        if (data.isEmpty() && m.chunks.isNotEmpty()) throw IllegalStateException("Zapis w chmurze nie ma żadnych chunków")
        if (clean) SaveFilters.list(target, include, exclude).forEach { File(target, it).delete() }
        val root = target.canonicalFile
        return m.files.map { f ->
            val out = File(root, f.filename.replace('\\', '/')).canonicalFile
            require(out.path.startsWith(root.path + File.separator)) { "Niebezpieczna ścieżka w zapisie: ${f.filename}" }
            out.parentFile?.mkdirs()
            out.outputStream().use { o -> f.parts.forEach { p -> o.write(data[p.guid] ?: throw IllegalStateException("Brak chunka ${p.guid}"), p.offset, p.size) } }
            f.filename
        }
    }
}

// ------------------------------------------------------------------ GOG

data class SyncFile(val path: String, val md5: String?, val updateEpochSec: Long?)

enum class GogSyncAction { DOWNLOAD, UPLOAD, CONFLICT, NONE }

data class GogSyncPlan(
    val action: GogSyncAction,
    val upload: List<SyncFile> = emptyList(),
    val download: List<SyncFile> = emptyList(),
    val deleteRemote: List<SyncFile> = emptyList(),
    val deleteLocal: List<SyncFile> = emptyList(),
)

enum class SyncPreference { AUTO, FORCE_UPLOAD, FORCE_DOWNLOAD }

object GogSaves {
    /** MD5 pliku "usuniętego" w chmurze GOG – takie wpisy się pomija. */
    const val DELETED_MD5 = "aadd86936a80ee8a369579c3926f1b3c"

    /** gzip jak gzip.compress(data, 6, mtime=0) w Pythonie (OS = 255). */
    fun gzip(data: ByteArray): ByteArray {
        val d = Deflater(6, true); d.setInput(data); d.finish()
        val body = ByteArrayOutputStream(); val buf = ByteArray(65536)
        while (!d.finished()) body.write(buf, 0, d.deflate(buf))
        d.end()
        val crc = CRC32().apply { update(data) }.value.toInt()
        return ByteArrayOutputStream().apply {
            write(byteArrayOf(0x1f, 0x8b.toByte(), 8, 0, 0, 0, 0, 0, 0, 0xff.toByte()))
            write(body.toByteArray())
            write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(crc).putInt(data.size).array())
        }.toByteArray()
    }

    fun md5(b: ByteArray): String = MessageDigest.getInstance("MD5").digest(b).joinToString("") { "%02x".format(it) }

    /** SyncClassifier.classify + sync() z gogdl. [lastSync] – czas ostatniej synchronizacji (s). */
    fun plan(local: List<SyncFile>, cloud: List<SyncFile>, lastSync: Long, pref: SyncPreference = SyncPreference.AUTO): GogSyncPlan {
        val live = cloud.filter { it.md5 != DELETED_MD5 }
        if (pref == SyncPreference.FORCE_UPLOAD) return GogSyncPlan(GogSyncAction.UPLOAD, upload = local)
        if (pref == SyncPreference.FORCE_DOWNLOAD) return GogSyncPlan(GogSyncAction.DOWNLOAD, download = live)
        if (local.isNotEmpty() && cloud.isEmpty()) return GogSyncPlan(GogSyncAction.UPLOAD, upload = local)
        if (local.isEmpty() && cloud.isNotEmpty()) return GogSyncPlan(GogSyncAction.DOWNLOAD, download = live)

        val localPaths = local.map { it.path }.toSet()
        val cloudPaths = cloud.map { it.path }.toSet()
        val updatedLocal = local.filter { (it.updateEpochSec ?: 0) > lastSync }
        val updatedCloud = live.filter { (it.updateEpochSec ?: 0) > lastSync }
        val notLocally = live.filter { it.path !in localPaths }
        val notRemotely = local.filter { it.path !in cloudPaths }
        return when {
            updatedLocal.isEmpty() && updatedCloud.isNotEmpty() -> GogSyncPlan(GogSyncAction.DOWNLOAD, download = updatedCloud, deleteLocal = notRemotely)
            updatedLocal.isNotEmpty() && updatedCloud.isEmpty() -> GogSyncPlan(GogSyncAction.UPLOAD, upload = updatedLocal, deleteRemote = notLocally)
            updatedLocal.isEmpty() -> GogSyncPlan(GogSyncAction.NONE)
            else -> GogSyncPlan(GogSyncAction.CONFLICT)
        }
    }

    fun localFiles(dir: File): List<SyncFile> =
        if (!dir.isDirectory) emptyList()
        else dir.walkTopDown().filter { it.isFile }.map {
            SyncFile(it.relativeTo(dir).path.replace('\\', '/'), md5(gzip(it.readBytes())), it.lastModified() / 1000)
        }.sortedBy { it.path }.toList()

    /** Nagłówek X-Object-Meta-LocalLastModified jak isoformat(timespec="seconds") w Pythonie: "…+00:00". */
    fun isoTime(epochSec: Long): String =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx").format(Instant.ofEpochSecond(epochSec).atOffset(ZoneOffset.UTC))
    fun parseIso(s: String?): Long? = s?.let { runCatching { java.time.OffsetDateTime.parse(it).toEpochSecond() }.getOrNull() }
}
