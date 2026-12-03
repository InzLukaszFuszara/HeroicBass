package pl.heroicbass.launcher.core.download.epic

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** Plik .chunk z CDN Epic (magic 0xB1FE3AA2): nagłówek + dane (zlib i/lub AES-GCM). */
object EpicChunk {
    const val MAGIC = 0xB1FE3AA2L

    fun decode(raw: ByteArray, secrets: Map<String, String> = emptyMap()): ByteArray {
        val r = Le(raw)
        if (r.u32() != MAGIC) throw EpicManifestException("Zły nagłówek chunka")
        val headerVersion = r.int()
        val headerSize = r.int()
        val compressedSize = r.int()
        r.guid()
        r.long()
        val storedAs = r.u8()
        var sha = ByteArray(0)
        if (headerVersion >= 2) { sha = r.bytes(20); r.u8() }
        if (headerVersion >= 3) r.int()
        var secretGuid: EpicGuid? = null
        var tag = ByteArray(0)
        if (headerVersion >= 4) { secretGuid = r.guid(); tag = r.bytes(16) }
        r.pos = headerSize
        var data = r.bytes(compressedSize.coerceAtMost(raw.size - headerSize))
        if (storedAs and 0x2 != 0) {
            val key = secrets[secretGuid!!.hex] ?: throw EpicManifestException("Brak klucza do chunka ${secretGuid.hex}")
            data = EpicManifest.aesGcm(key, sha.copyOf(12), data, tag)
        }
        if (storedAs and 0x1 != 0) data = EpicManifest.inflate(data)
        return data
    }
}

/** Źródło surowych plików .chunk (CDN w aplikacji, mapa w testach). */
fun interface EpicChunkSource {
    fun fetch(chunk: EpicChunkInfo, path: String): ByteArray
}

class EpicVerificationException(message: String) : Exception(message)

/**
 * Składa pliki gry z części chunków. Jeden chunk (1 MiB) bywa współdzielony przez
 * wiele plików, więc rozpakowane chunki trzymamy w małym cache LRU, a pliki
 * przetwarzamy w kolejności pierwszego chunka – jak DLManager w Legendary.
 * Plik z poprawną sumą SHA-1 jest pomijany (wznawianie przerwanej instalacji).
 */
class EpicFileAssembler(
    private val manifest: EpicManifest,
    private val source: EpicChunkSource,
    private val secrets: Map<String, String> = emptyMap(),
    private val cacheChunks: Int = 64,
) {
    data class Result(val writtenFiles: Int, val skippedFiles: Int, val downloadedChunks: Int)

    private var downloads = 0
    private val cache = object : LinkedHashMap<EpicGuid, ByteArray>(cacheChunks, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<EpicGuid, ByteArray>) = size > cacheChunks
    }

    private fun chunkData(guid: EpicGuid): ByteArray = cache.getOrPut(guid) {
        val info = manifest.chunk(guid)
        downloads++
        val data = EpicChunk.decode(source.fetch(info, info.path(manifest.chunkVersion)), secrets)
        if (info.sha1.any { it != 0.toByte() } && data.size >= info.windowSize &&
            !sha1(data.copyOf(info.windowSize)).contentEquals(info.sha1)
        ) throw EpicVerificationException("Zła suma chunka $guid")
        data
    }

    /** Kolejność plików, w której kolejne pliki zwykle używają chunków z cache. */
    fun ordered(files: List<EpicFileEntry>): List<EpicFileEntry> {
        val firstUse = HashMap<EpicGuid, Int>()
        manifest.chunks.forEachIndexed { i, c -> firstUse[c.guid] = i }
        return files.sortedBy { f -> f.parts.firstOrNull()?.let { firstUse[it.guid] } ?: -1 }
    }

    fun assemble(
        installDir: File,
        files: List<EpicFileEntry> = manifest.files,
        onBytes: (Long) -> Unit = {},
        isCancelled: () -> Boolean = { false },
    ): Result {
        var written = 0
        var skipped = 0
        val root = installDir.canonicalFile
        for (f in ordered(files)) {
            if (isCancelled()) throw InterruptedException("Anulowano")
            val rel = f.filename.replace('\\', '/').trimStart('/')
            val target = File(root, rel).canonicalFile
            if (!target.path.startsWith(root.path + File.separator)) throw IllegalArgumentException("Niebezpieczna ścieżka w manifeście: ${f.filename}")
            target.parentFile?.mkdirs()

            if (f.symlinkTarget.isNotEmpty()) { // dowiązania występują tylko w buildach macOS – pomijamy
                skipped++; continue
            }
            if (target.exists() && target.length() == f.size && sha1(target.readBytes()).contentEquals(f.sha1)) {
                onBytes(f.size); skipped++; continue
            }
            val tmp = File(target.path + ".part")
            RandomAccessFile(tmp, "rw").use { raf ->
                raf.setLength(0)
                for (p in f.parts) {
                    if (isCancelled()) throw InterruptedException("Anulowano")
                    val data = chunkData(p.guid)
                    raf.write(data, p.offset, p.size)
                    onBytes(p.size.toLong())
                }
            }
            if (!sha1(tmp.readBytes()).contentEquals(f.sha1)) {
                tmp.delete()
                throw EpicVerificationException("Zła suma pliku ${f.filename}")
            }
            target.delete()
            if (!tmp.renameTo(target)) throw EpicVerificationException("Nie można zapisać ${f.filename}")
            if (f.isExecutable) target.setExecutable(true, false)
            written++
        }
        return Result(written, skipped, downloads)
    }

    companion object {
        fun sha1(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-1").digest(b)
    }
}
