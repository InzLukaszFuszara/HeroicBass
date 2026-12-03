package pl.heroicbass.launcher.bdd

import pl.heroicbass.launcher.core.download.epic.EpicChunkInfo
import pl.heroicbass.launcher.core.download.epic.EpicGuid
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Deflater
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Generator danych testowych: manifesty i chunki Epic zapisane dokładnie tak,
 * jak robi to Legendary (Manifest.write / Chunk.write w legendary/models (manifest.py, chunk.py)),
 * plus wariant zaszyfrowany v24 w układzie czytanym przez Manifest.decrypt.
 */
object EpicFixtures {
    const val MiB = 1024 * 1024
    val SECRET_GUID = EpicGuid(0xAABBCCDD.toInt(), 0x01020304, 0x05060708, 0x090A0B0C)
    val KEY_HEX = (0 until 32).joinToString("") { "%02x".format(it) }
    val SECRETS = mapOf(SECRET_GUID.hex to KEY_HEX)

    class Out {
        private val o = ByteArrayOutputStream()
        fun u8(v: Int) = o.write(v)
        fun int(v: Int) = o.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        fun long(v: Long) = o.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array())
        fun bytes(b: ByteArray) = o.write(b)
        fun guid(g: EpicGuid) = bytes(g.leBytes())
        fun fstring(s: String) {
            when {
                s.isEmpty() -> int(0)
                s.all { it.code < 128 } -> { int(s.length + 1); bytes(s.toByteArray(Charsets.US_ASCII)); u8(0) }
                else -> { int(-(s.length + 1)); bytes(s.toByteArray(Charsets.UTF_16LE)); u8(0); u8(0) }
            }
        }
        /** Sekcja z rozmiarem na początku (tak zapisuje Legendary). */
        fun sized(block: Out.() -> Unit) { val inner = Out().apply(block).toBytes(); int(inner.size + 4); bytes(inner) }
        fun toBytes(): ByteArray = o.toByteArray()
    }

    data class Part(val chunk: Int, val offset: Int, val size: Int)
    data class FileSpec(val name: String, val parts: List<Part>, val flags: Int = 0, val tags: List<String> = emptyList())

    class Built(
        val manifest: ByteArray,
        /** ścieżka CDN -> plik .chunk */
        val cdn: Map<String, ByteArray>,
        /** nazwa pliku -> oczekiwana zawartość */
        val contents: Map<String, ByteArray>,
        val chunkGuids: List<EpicGuid>,
    )

    val FILES = listOf(
        FileSpec("Binaries/Win64/Gra.exe", listOf(Part(0, 0, 300_000), Part(1, 100, 200_000)), flags = 0x4),
        FileSpec("Content/Paks/Żółw-pl.pak", listOf(Part(1, 500_000, 400_000), Part(2, 0, 123_456)), tags = listOf("pl")),
        FileSpec("Content/Paks/en.pak", listOf(Part(2, 200_000, 5_000)), tags = listOf("en")),
        FileSpec("readme.txt", listOf(Part(0, 400_000, 77))),
    )

    private fun sha1(b: ByteArray) = MessageDigest.getInstance("SHA-1").digest(b)
    private fun zlib(b: ByteArray): ByteArray {
        val d = Deflater(); d.setInput(b); d.finish()
        val o = ByteArrayOutputStream(); val buf = ByteArray(65536)
        while (!d.finished()) o.write(buf, 0, d.deflate(buf))
        return o.toByteArray()
    }
    fun aesGcm(plain: ByteArray, nonce: ByteArray): Pair<ByteArray, ByteArray> {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(KEY_HEX.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), "AES"), GCMParameterSpec(128, nonce))
        val out = c.doFinal(plain)
        return out.copyOfRange(0, out.size - 16) to out.copyOfRange(out.size - 16, out.size)
    }

    fun chunkData(i: Int): ByteArray {
        val text = "chunk-$i:".repeat(MiB / 8).toByteArray()
        return text.copyOf(MiB) // wypełnienie zerami do 1 MiB, jak Chunk.data w Legendary
    }

    /** Chunk w formacie v3 (zlib) albo v4 zaszyfrowany (zlib -> AES-GCM, nonce = sha1[:12]). */
    fun chunkFile(guid: EpicGuid, hash: Long, data: ByteArray, encrypted: Boolean): ByteArray {
        val sha = sha1(data)
        var payload = zlib(data)
        var tag = ByteArray(16)
        if (encrypted) { val (ct, t) = aesGcm(payload, sha.copyOf(12)); payload = ct; tag = t }
        return Out().apply {
            int(0xB1FE3AA2.toInt()); int(if (encrypted) 4 else 3); int(if (encrypted) 98 else 66); int(payload.size)
            guid(guid); long(hash); u8(if (encrypted) 0x3 else 0x1)
            bytes(sha); u8(3); int(MiB)
            if (encrypted) { guid(SECRET_GUID); bytes(tag) }
            bytes(payload)
        }.toBytes()
    }

    /**
     * [version]: 18, 21, 22 (jawny) lub 24 (zaszyfrowany manifest + pierwszy chunk).
     * dataVersion/fmlVersion dobierane jak w Manifest.write.
     */
    fun build(version: Int, files: List<FileSpec> = FILES, buildVersion: String = "1.2.3-CL-555", seed: Int = 0): Built {
        val FILES = files
        val encrypted = version >= 24
        val dataVersion = if (version >= 21) 2 else 0
        val fmlVersion = if (version >= 20) 2 else 0
        val guids = (0..2).map { EpicGuid(0x11111111 * (it + 1) + version, 0x22222222 + it, 0x33333333 + version, 0x44444444 + it) }
        val hashes = (0..2).map { 0x0123456789ABCDEFL + it * 7919L + version }
        val datas = (0..2).map { chunkData(it + seed) }
        val secretFor = { i: Int -> if (encrypted && i == 0) SECRET_GUID else null }
        val infos = (0..2).map { EpicChunkInfo(guids[it], hashes[it], sha1(datas[it]), EpicChunkInfo.groupFor(guids[it]), MiB, 0, secretFor(it)) }

        val contents = FILES.associate { f ->
            f.name to f.parts.fold(ByteArray(0)) { acc, p -> acc + datas[p.chunk].copyOfRange(p.offset, p.offset + p.size) }
        }
        val cdn = (0..2).associate { i ->
            val raw = chunkFile(guids[i], hashes[i], datas[i], encrypted && i == 0)
            infos[i].copy(fileSize = raw.size.toLong()).path(version) to raw
        }

        val launchExe = "Binaries/Win64/Gra.exe"
        val launchCmd = "-nosplash \"-foo=bar baz\""
        val prereqName = "UE4 Prerequisites"
        val prereqPath = "Engine/Extras/Redist/en-us/UE4PrereqSetup_x64.exe"
        val prereqArgs = "/quiet /norestart"
        val hide = { s: String -> if (encrypted) "" else s }

        val body = Out().apply {
            sized { // Meta
                u8(dataVersion); int(version); u8(0); int(0)
                fstring("Fiddlehead"); fstring(buildVersion)
                fstring(hide(launchExe)); fstring(hide(launchCmd))
                if (encrypted) int(0) else { int(1); fstring("abc") }
                fstring(hide(prereqName)); fstring(hide(prereqPath)); fstring(hide(prereqArgs))
                if (dataVersion >= 1) fstring("buildid")
                if (dataVersion >= 2) { fstring(""); fstring("") }
            }
            sized { // CDL
                u8(0); int(3)
                infos.forEach { guid(it.guid) }
                infos.forEach { long(it.hash) }
                infos.forEach { bytes(it.sha1) }
                infos.forEach { u8(it.groupNum) }
                infos.forEach { int(it.windowSize) }
                infos.forEachIndexed { i, _ -> long(cdn.values.elementAt(i).size.toLong()) }
                if (version >= 22) {
                    infos.forEach { guid(it.secretGuid ?: EpicGuid(0, 0, 0, 0)) }
                    infos.forEach { _ -> int(0) }
                    infos.forEach { _ -> bytes(ByteArray(16)) }
                }
            }
            sized { // FML
                u8(fmlVersion); int(FILES.size)
                FILES.forEach { fstring(hide(it.name)) }
                FILES.forEach { fstring("") }
                FILES.forEach { bytes(sha1(contents.getValue(it.name))) }
                FILES.forEach { u8(it.flags) }
                FILES.forEach { f -> int(f.tags.size); f.tags.forEach { fstring(it) } }
                FILES.forEach { f ->
                    int(f.parts.size)
                    f.parts.forEach { p -> int(28); guid(guids[p.chunk]); int(p.offset); int(p.size) }
                }
                if (fmlVersion >= 1) {
                    FILES.forEach { int(1); bytes(MessageDigest.getInstance("MD5").digest(contents.getValue(it.name))) }
                    FILES.forEach { fstring("application/octet-stream") }
                }
                if (fmlVersion >= 2) FILES.forEach { bytes(MessageDigest.getInstance("SHA-256").digest(contents.getValue(it.name))) }
            }
            sized { u8(0); int(1); fstring("BaseUrl"); fstring("https://example.invalid") }
        }

        var headerTag = ByteArray(16)
        val bodyBytes = if (!encrypted) body.toBytes() else {
            val pt = Out().apply {
                fstring(launchExe); fstring(launchCmd); int(1); fstring("abc")
                fstring(prereqName); fstring(prereqPath); fstring(prereqArgs); fstring(""); fstring("")
                FILES.forEach { fstring(it.name); fstring("") }
            }.toBytes()
            val ptc = zlib(pt)
            val iv = ByteArray(12) { (it * 7 + 1).toByte() }
            val (ct, t) = aesGcm(ptc, iv)
            headerTag = t
            val eh = Out().apply { int(1); u8(1); int(pt.size); int(ptc.size); int(iv.size); bytes(iv) }.toBytes()
            val cdata = Out().apply { int(eh.size + 4); bytes(eh); int(ct.size); bytes(ct) }.toBytes()
            Out().apply { bytes(body.toBytes()); sized { u8(1); int(cdata.size); bytes(cdata) } }.toBytes()
        }

        val compressed = zlib(bodyBytes)
        val manifest = Out().apply {
            int(0x44BEC00C); int(if (version >= 22) 73 else 41); int(bodyBytes.size); int(compressed.size)
            bytes(sha1(bodyBytes)); u8(if (encrypted) 0x3 else 0x1); int(version)
            if (version >= 22) { guid(if (encrypted) SECRET_GUID else EpicGuid(0, 0, 0, 0)); bytes(headerTag) }
            bytes(compressed)
        }.toBytes()
        return Built(manifest, cdn, contents, guids)
    }
}
