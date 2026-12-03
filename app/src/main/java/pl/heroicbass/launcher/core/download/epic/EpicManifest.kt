package pl.heroicbass.launcher.core.download.epic

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/*
 * Binarny manifest Epic Games (format odczytywany przez Legendary – backend Heroica).
 * Przeniesione z legendary/models/manifest.py i chunk.py:
 *   nagłówek (magic 0x44BEC00C) -> [zlib] -> Meta, ChunkDataList, FileManifestList,
 *   CustomFields, [EncryptedData dla feature level >= 24].
 * Od wersji 22 dochodzi szyfrowanie AES-GCM; klucze ("secrets") zwraca API manifestów.
 */

class EpicManifestException(message: String) : Exception(message)

/** GUID Epic: cztery liczby 32-bitowe zapisane little-endian. */
data class EpicGuid(val a: Int, val b: Int, val c: Int, val d: Int) {
    val hex: String get() = "%08X%08X%08X%08X".format(a, b, c, d)
    val isZero: Boolean get() = a == 0 && b == 0 && c == 0 && d == 0
    fun leBytes(): ByteArray = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putInt(a).putInt(b).putInt(c).putInt(d).array()
    override fun toString() = "%08x-%08x-%08x-%08x".format(a, b, c, d)
}

data class EpicManifestMeta(
    val featureLevel: Int,
    val appName: String,
    val buildVersion: String,
    val launchExe: String,
    val launchCommand: String,
    val prereqIds: List<String>,
    val prereqName: String,
    val prereqPath: String,
    val prereqArgs: String,
)

data class EpicChunkInfo(
    val guid: EpicGuid,
    /** 64-bitowy "rolling hash" – używany w nazwie pliku chunka. */
    val hash: Long,
    val sha1: ByteArray,
    val groupNum: Int,
    /** Rozmiar po rozpakowaniu (zwykle 1 MiB). */
    val windowSize: Int,
    /** Rozmiar do pobrania. */
    val fileSize: Long,
    val secretGuid: EpicGuid? = null,
) {
    fun path(manifestVersion: Int): String {
        val dir = chunkDir(manifestVersion)
        if (manifestVersion >= 22) {
            val b64 = Base64.getUrlEncoder().withoutPadding()
            val secret = if (secretGuid == null || secretGuid.isZero) "plain" else b64.encodeToString(secretGuid.leBytes())
            val hashB64 = b64.encodeToString(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(hash).array())
            return "$dir/$secret/%02d/${hashB64}_${b64.encodeToString(guid.leBytes())}.chunk".format(groupNum)
        }
        return "$dir/%02d/%016X_%s.chunk".format(groupNum, hash, guid.hex)
    }

    override fun equals(other: Any?) = other is EpicChunkInfo && other.guid == guid
    override fun hashCode() = guid.hashCode()

    companion object {
        fun chunkDir(version: Int) = when {
            version >= 22 -> "ChunksV5"
            version >= 15 -> "ChunksV4"
            version >= 6 -> "ChunksV3"
            version >= 3 -> "ChunksV2"
            else -> "Chunks"
        }

        /** Numer grupy liczony jak w Legendary: crc32 z GUID-a modulo 100. */
        fun groupFor(guid: EpicGuid): Int {
            val crc = CRC32(); crc.update(guid.leBytes())
            return (crc.value % 100).toInt()
        }
    }
}

data class EpicChunkPart(val guid: EpicGuid, val offset: Int, val size: Int, val fileOffset: Long)

data class EpicFileEntry(
    val filename: String,
    val symlinkTarget: String,
    val sha1: ByteArray,
    val flags: Int,
    val installTags: List<String>,
    val parts: List<EpicChunkPart>,
) {
    val size: Long get() = parts.sumOf { it.size.toLong() }
    val isExecutable: Boolean get() = flags and 0x4 != 0
}

data class EpicManifest(
    val version: Int,
    val meta: EpicManifestMeta,
    val chunks: List<EpicChunkInfo>,
    val files: List<EpicFileEntry>,
    val customFields: Map<String, String>,
) {
    private val byGuid by lazy { chunks.associateBy { it.guid } }
    fun chunk(guid: EpicGuid): EpicChunkInfo = byGuid[guid] ?: throw EpicManifestException("Brak chunka $guid w manifeście")

    /** Wersja używana do ścieżek chunków (CDL czytany jest wg feature level). */
    val chunkVersion: Int get() = meta.featureLevel

    val installSize: Long get() = files.sumOf { it.size }

    /** Ile trzeba pobrać: suma rozmiarów chunków używanych przez wybrane pliki. */
    fun downloadSize(selected: List<EpicFileEntry> = files): Long {
        val used = selected.flatMap { f -> f.parts.map { it.guid } }.toSet()
        return chunks.filter { it.guid in used }.sumOf { it.fileSize }
    }

    /** Filtrowanie po tagach instalacji (selektywne pobieranie, np. języki). Pliki bez tagów są zawsze. */
    fun filesForTags(tags: Set<String>?): List<EpicFileEntry> =
        if (tags == null) files else files.filter { it.installTags.isEmpty() || it.installTags.any { t -> t in tags } }

    companion object {
        const val MAGIC = 0x44BEC00C

        /** [secrets]: mapa GUID (32 znaki HEX) -> klucz AES (HEX), z odpowiedzi API manifestów. */
        fun parse(data: ByteArray, secrets: Map<String, String> = emptyMap()): EpicManifest {
            if (data.isNotEmpty() && data[0] == '{'.code.toByte()) {
                throw EpicManifestException("Manifest w starym formacie JSON nie jest jeszcze obsługiwany")
            }
            val h = Le(data)
            if (h.u32() != MAGIC.toLong() and 0xFFFFFFFFL) throw EpicManifestException("To nie jest manifest Epic (zły magic)")
            val headerSize = h.int()
            h.int() // rozmiar po rozpakowaniu
            h.int() // rozmiar spakowany
            val sha = h.bytes(20)
            val storedAs = h.u8()
            val version = h.int()
            var secretGuid: EpicGuid? = null
            var tag = ByteArray(0)
            if (version >= 22) {
                secretGuid = h.guid()
                tag = h.bytes(16)
            }
            h.pos = headerSize
            var body = h.rest()
            if (storedAs and 0x1 != 0) {
                body = inflate(body)
                if (!sha1(body).contentEquals(sha)) throw EpicManifestException("Suma SHA-1 manifestu się nie zgadza")
            }

            val r = Le(body)
            // --- Meta ---
            val metaStart = r.pos
            val metaSize = r.int()
            val dataVersion = r.u8()
            val featureLevel = r.int()
            r.u8() // is_file_data
            r.int() // app_id
            val appName = r.fstring()
            val buildVersion = r.fstring()
            var launchExe = r.fstring()
            var launchCommand = r.fstring()
            var prereqIds = List(r.int()) { r.fstring() }
            var prereqName = r.fstring()
            var prereqPath = r.fstring()
            var prereqArgs = r.fstring()
            if (dataVersion >= 1) r.fstring() // build id
            if (dataVersion >= 2) { r.fstring(); r.fstring() } // uninstall action
            r.pos = metaStart + metaSize

            // --- Chunk Data List (kolumnowo, jak u Epic) ---
            val cdlStart = r.pos
            val cdlSize = r.int(); r.u8()
            val count = r.int()
            val guids = List(count) { r.guid() }
            val hashes = List(count) { r.long() }
            val shas = List(count) { r.bytes(20) }
            val groups = List(count) { r.u8() }
            val windows = List(count) { r.int() }
            val sizes = List(count) { r.long() }
            var secrets2: List<EpicGuid>? = null
            if (featureLevel >= 22) {
                secrets2 = List(count) { r.guid() }
                repeat(count) { r.int() }        // window_size_compressed
                repeat(count) { r.bytes(16) }    // encryption_tag
            }
            r.pos = cdlStart + cdlSize
            val chunks = List(count) { i -> EpicChunkInfo(guids[i], hashes[i], shas[i], groups[i], windows[i], sizes[i], secrets2?.get(i)) }

            // --- File Manifest List ---
            val fmlStart = r.pos
            val fmlSize = r.int()
            val fmlVersion = r.u8()
            val fc = r.int()
            val names = MutableList(fc) { r.fstring() }
            val links = MutableList(fc) { r.fstring() }
            val fhashes = List(fc) { r.bytes(20) }
            val flags = List(fc) { r.u8() }
            val tags = List(fc) { List(r.int()) { r.fstring() } }
            val parts = List(fc) {
                val n = r.int()
                var off = 0L
                List(n) {
                    val start = r.pos
                    val sz = r.int()
                    val p = EpicChunkPart(r.guid(), r.int(), r.int(), off)
                    off += p.size
                    r.pos = start + sz
                    p
                }
            }
            if (fmlVersion >= 1) {
                repeat(fc) { if (r.int() != 0) r.bytes(16) } // md5
                repeat(fc) { r.fstring() }                     // mime
            }
            if (fmlVersion >= 2) repeat(fc) { r.bytes(32) }    // sha256
            r.pos = fmlStart + fmlSize

            // --- Custom Fields ---
            val cfStart = r.pos
            val cfSize = r.int(); r.u8()
            val cfc = r.int()
            val keys = List(cfc) { r.fstring() }
            val values = List(cfc) { r.fstring() }
            r.pos = cfStart + cfSize

            // --- Encrypted Data (manifest v22+ zaszyfrowany) ---
            if (storedAs and 0x2 != 0) {
                if (featureLevel < 24) throw EpicManifestException("Zaszyfrowany manifest bez sekcji danych")
                val key = secrets[secretGuid!!.hex] ?: throw EpicManifestException("Brak klucza do odszyfrowania manifestu ${secretGuid.hex}")
                r.int(); r.u8() // size, version
                val cipherSize = r.int()
                val ed = Le(r.bytes(cipherSize))
                val ehStart = ed.pos
                val ehSize = ed.int(); ed.int()
                val ehStored = ed.u8()
                ed.int(); ed.int()
                val iv = ed.bytes(ed.int())
                ed.pos = ehStart + ehSize
                val ciphertext = ed.bytes(ed.int())
                var plain = aesGcm(key, iv, ciphertext, tag)
                if (ehStored and 0x1 != 0) plain = inflate(plain)
                val p = Le(plain)
                launchExe = p.fstring(); launchCommand = p.fstring()
                prereqIds = List(p.int()) { p.fstring() }
                prereqName = p.fstring(); prereqPath = p.fstring(); prereqArgs = p.fstring()
                p.fstring(); p.fstring() // uninstall
                for (i in 0 until fc) { names[i] = p.fstring(); links[i] = p.fstring() }
            }

            val files = List(fc) { i -> EpicFileEntry(names[i], links[i], fhashes[i], flags[i], tags[i], parts[i]) }
            return EpicManifest(
                version = version,
                meta = EpicManifestMeta(featureLevel, appName, buildVersion, launchExe, launchCommand, prereqIds, prereqName, prereqPath, prereqArgs),
                chunks = chunks, files = files, customFields = keys.zip(values).toMap(),
            )
        }

        internal fun inflate(data: ByteArray): ByteArray {
            val inf = Inflater(); inf.setInput(data)
            val out = ByteArrayOutputStream(data.size * 4)
            val buf = ByteArray(64 * 1024)
            while (!inf.finished()) {
                val n = inf.inflate(buf)
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) throw EpicManifestException("Uszkodzone dane zlib")
                out.write(buf, 0, n)
            }
            inf.end()
            return out.toByteArray()
        }

        internal fun aesGcm(keyHex: String, nonce: ByteArray, ciphertext: ByteArray, tag: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(hex(keyHex), "AES"), GCMParameterSpec(128, nonce))
            return try { c.doFinal(ciphertext + tag) } catch (e: Exception) {
                throw EpicManifestException("Odszyfrowanie nie powiodło się (zły klucz lub uszkodzone dane)")
            }
        }

        internal fun sha1(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-1").digest(b)
        internal fun hex(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}

/** Czytnik little-endian z polami w formacie Unreal (FString). */
internal class Le(private val b: ByteArray) {
    var pos = 0
    private fun buf(n: Int): ByteBuffer {
        if (pos + n > b.size) throw EpicManifestException("Manifest jest ucięty (pozycja $pos, potrzeba $n bajtów)")
        return ByteBuffer.wrap(b, pos, n).order(ByteOrder.LITTLE_ENDIAN).also { pos += n }
    }
    fun u8(): Int { if (pos >= b.size) throw EpicManifestException("Manifest jest ucięty"); return b[pos++].toInt() and 0xFF }
    fun int(): Int = buf(4).int
    fun u32(): Long = int().toLong() and 0xFFFFFFFFL
    fun long(): Long = buf(8).long
    fun guid() = EpicGuid(int(), int(), int(), int())
    fun bytes(n: Int): ByteArray { if (n < 0 || pos + n > b.size) throw EpicManifestException("Manifest jest ucięty"); return b.copyOfRange(pos, pos + n).also { pos += n } }
    fun rest(): ByteArray = b.copyOfRange(pos, b.size).also { pos = b.size }

    /** Długość ujemna = UTF-16 (liczba znaków), dodatnia = ASCII z zerem na końcu. */
    fun fstring(): String {
        val len = int()
        return when {
            len < 0 -> String(bytes(-len * 2), Charsets.UTF_16LE).dropLast(1)
            len > 0 -> String(bytes(len), Charsets.ISO_8859_1).dropLast(1)
            else -> ""
        }
    }
}
