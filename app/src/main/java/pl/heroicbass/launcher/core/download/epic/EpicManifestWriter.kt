package pl.heroicbass.launcher.core.download.epic

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.Deflater

/**
 * Zapis manifestu i chunków Epic – potrzebny do wysyłania zapisów gier do chmury
 * (Legendary: Manifest.write, Chunk.write, utils/rolling_hash.py).
 * Zapisujemy wersję 18 bez szyfrowania – tak jak Legendary dla zapisów gier.
 */
object EpicManifestWriter {
    const val CHUNK_SIZE = 1024 * 1024

    /** "Rolling hash" Epic – odmiana CRC-64-ECMA (wielomian 0xC96C5795D7870F42). */
    private val table = LongArray(256) { n ->
        var i = n.toLong()
        repeat(8) { i = if (i and 1L != 0L) (i ushr 1) xor -0x3693a86a2878f0beL else i ushr 1 }
        i
    }

    fun rollingHash(data: ByteArray): Long {
        var h = 0L
        for (b in data) h = ((h shl 1) or (h ushr 63)) xor table[b.toInt() and 0xFF]
        return h
    }

    internal class Out {
        private val o = ByteArrayOutputStream()
        fun u8(v: Int) = o.write(v)
        fun int(v: Int) = o.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        fun long(v: Long) = o.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array())
        fun bytes(b: ByteArray) = o.write(b)
        fun guid(g: EpicGuid) = bytes(g.leBytes())
        fun fstring(s: String) = when {
            s.isEmpty() -> int(0)
            s.all { it.code < 128 } -> { int(s.length + 1); bytes(s.toByteArray(Charsets.US_ASCII)); u8(0) }
            else -> { int(-(s.length + 1)); bytes(s.toByteArray(Charsets.UTF_16LE)); u8(0); u8(0) }
        }
        fun sized(block: Out.() -> Unit) { val inner = Out().apply(block).toBytes(); int(inner.size + 4); bytes(inner) }
        fun toBytes(): ByteArray = o.toByteArray()
    }

    private fun zlib(b: ByteArray): ByteArray {
        val d = Deflater(); d.setInput(b); d.finish()
        val o = ByteArrayOutputStream(); val buf = ByteArray(65536)
        while (!d.finished()) o.write(buf, 0, d.deflate(buf))
        d.end()
        return o.toByteArray()
    }

    private fun sha1(b: ByteArray) = MessageDigest.getInstance("SHA-1").digest(b)

    /** Losowy GUID jak w Legendary: struct.unpack('>IIII', uuid4().bytes). */
    fun randomGuid(): EpicGuid {
        val u = UUID.randomUUID()
        val hi = u.mostSignificantBits; val lo = u.leastSignificantBits
        return EpicGuid((hi ushr 32).toInt(), hi.toInt(), (lo ushr 32).toInt(), lo.toInt())
    }

    data class WrittenChunk(val info: EpicChunkInfo, val file: ByteArray)

    /** Chunk v3: dane dopełnione zerami do 1 MiB, spakowane zlib. */
    fun writeChunk(data: ByteArray, guid: EpicGuid = randomGuid()): WrittenChunk {
        require(data.size <= CHUNK_SIZE) { "Chunk większy niż 1 MiB" }
        val padded = data.copyOf(CHUNK_SIZE)
        val hash = rollingHash(padded)
        val sha = sha1(padded)
        val payload = zlib(padded)
        val file = Out().apply {
            int(0xB1FE3AA2.toInt()); int(3); int(66); int(payload.size)
            guid(guid); long(hash); u8(0x1)
            bytes(sha); u8(0x3); int(CHUNK_SIZE)
            bytes(payload)
        }.toBytes()
        val info = EpicChunkInfo(guid, hash, sha, EpicChunkInfo.groupFor(guid), CHUNK_SIZE, file.size.toLong())
        return WrittenChunk(info, file)
    }

    data class FileSpec(val filename: String, val sha1: ByteArray, val parts: List<EpicChunkPart>)

    /** Manifest v18 (data version 0, FML version 0), spakowany zlib. */
    fun writeManifest(
        appName: String, buildVersion: String, chunks: List<EpicChunkInfo>, files: List<FileSpec>,
        customFields: Map<String, String> = emptyMap(),
    ): ByteArray {
        val version = 18
        val body = Out().apply {
            sized {
                u8(0); int(version); u8(0); int(0)
                fstring(appName); fstring(buildVersion); fstring(""); fstring("")
                int(0); fstring(""); fstring(""); fstring("")
            }
            sized {
                u8(0); int(chunks.size)
                chunks.forEach { guid(it.guid) }
                chunks.forEach { long(it.hash) }
                chunks.forEach { bytes(it.sha1) }
                chunks.forEach { u8(it.groupNum) }
                chunks.forEach { int(it.windowSize) }
                chunks.forEach { long(it.fileSize) }
            }
            sized {
                u8(0); int(files.size)
                files.forEach { fstring(it.filename) }
                files.forEach { fstring("") }
                files.forEach { bytes(it.sha1) }
                files.forEach { u8(0) }
                files.forEach { int(0) }
                files.forEach { f -> int(f.parts.size); f.parts.forEach { p -> int(28); guid(p.guid); int(p.offset); int(p.size) } }
            }
            sized {
                u8(0); int(customFields.size)
                customFields.keys.forEach { fstring(it) }
                customFields.values.forEach { fstring(it) }
            }
        }.toBytes()
        val compressed = zlib(body)
        return Out().apply {
            int(EpicManifest.MAGIC); int(41); int(body.size); int(compressed.size)
            bytes(sha1(body)); u8(0x1); int(version)
            bytes(compressed)
        }.toBytes()
    }
}
