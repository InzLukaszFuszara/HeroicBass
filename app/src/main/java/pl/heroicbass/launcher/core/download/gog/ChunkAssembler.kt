package pl.heroicbass.launcher.core.download.gog

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** Źródło spakowanych fragmentów (CDN w aplikacji, mapa w testach). */
fun interface ChunkSource {
    fun fetch(compressedMd5: String): ByteArray
}

class ChunkVerificationException(message: String) : Exception(message)

/**
 * Składa pliki gry z fragmentów: pobiera, rozpakowuje zlib, sprawdza MD5
 * i dopisuje we właściwym miejscu pliku. Fragmenty już zapisane i poprawne
 * są pomijane, więc przerwane pobieranie da się wznowić.
 */
class ChunkAssembler(private val source: ChunkSource) {

    data class Result(val writtenBytes: Long, val skippedBytes: Long)

    fun assemble(
        installDir: File,
        item: GogDepotItem,
        onBytes: (Long) -> Unit = {},
        isCancelled: () -> Boolean = { false },
    ): Result {
        val rel = GogManifests.safeRelativePath(item.path)
        val target = File(installDir, rel)
        if (item.type == "DepotDirectory") {
            target.mkdirs()
            return Result(0, 0)
        }
        target.parentFile?.mkdirs()
        var written = 0L
        var skipped = 0L
        RandomAccessFile(target, "rw").use { raf ->
            var offset = 0L
            for (chunk in item.chunks) {
                if (isCancelled()) throw InterruptedException("Anulowano")
                if (alreadyValid(raf, offset, chunk)) {
                    skipped += chunk.size
                } else {
                    val packed = source.fetch(chunk.compressedMd5)
                    if (md5(packed) != chunk.compressedMd5) {
                        throw ChunkVerificationException("Zła suma spakowanego fragmentu ${chunk.compressedMd5}")
                    }
                    val data = GogManifests.inflate(packed)
                    if (data.size.toLong() != chunk.size || md5(data) != chunk.md5) {
                        throw ChunkVerificationException("Zła suma fragmentu ${chunk.md5} w ${item.path}")
                    }
                    raf.seek(offset)
                    raf.write(data)
                    written += data.size
                }
                onBytes(chunk.size)
                offset += chunk.size
            }
            raf.setLength(offset)
        }
        item.md5?.let { expected ->
            if (md5(target.readBytes()) != expected) throw ChunkVerificationException("Zła suma pliku ${item.path}")
        }
        return Result(written, skipped)
    }

    private fun alreadyValid(raf: RandomAccessFile, offset: Long, chunk: GogChunk): Boolean {
        if (raf.length() < offset + chunk.size) return false
        val buf = ByteArray(chunk.size.toInt())
        raf.seek(offset)
        raf.readFully(buf)
        return md5(buf) == chunk.md5
    }

    companion object {
        fun md5(data: ByteArray): String =
            MessageDigest.getInstance("MD5").digest(data).joinToString("") { "%02x".format(it) }
    }
}
