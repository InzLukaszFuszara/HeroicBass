package pl.heroicbass.launcher.core.util

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.tukaani.xz.XZInputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Paths

/**
 * Rozpakowuje .tar.gz / .tar.xz (Wine, Proton, DXVK, imagefs):
 * zachowuje prawa wykonywania i dowiązania symboliczne, blokuje ścieżki
 * wychodzące poza katalog docelowy (także przez dowiązania bezwzględne).
 */
object TarExtractor {

    data class Stats(val files: Int, val dirs: Int, val symlinks: Int, val bytes: Long)

    fun open(archive: File): InputStream {
        val raw = archive.inputStream().buffered(1 shl 16)
        val n = archive.name.lowercase()
        return when {
            n.endsWith(".tar.xz") || n.endsWith(".txz") -> XZInputStream(raw)
            n.endsWith(".tar.gz") || n.endsWith(".tgz") -> GzipCompressorInputStream(raw)
            n.endsWith(".tar") -> raw
            else -> { raw.close(); throw IllegalArgumentException("Nieobsługiwany format archiwum: ${archive.name}") }
        }
    }

    fun extract(archive: File, target: File, stripComponents: Int = 0, onEntry: (String) -> Unit = {}): Stats =
        open(archive).use { extract(it, target, stripComponents, onEntry) }

    fun extract(input: InputStream, target: File, stripComponents: Int = 0, onEntry: (String) -> Unit = {}): Stats {
        target.mkdirs()
        val root = target.canonicalFile
        var files = 0; var dirs = 0; var links = 0; var bytes = 0L
        TarArchiveInputStream(input).use { tar ->
            while (true) {
                val e = tar.nextEntry ?: break
                val parts = e.name.split('/').filter { it.isNotEmpty() && it != "." }
                if (parts.size <= stripComponents) continue
                val rel = parts.drop(stripComponents).joinToString("/")
                val out = File(root, rel)
                if (!out.canonicalPath.startsWith(root.path + File.separator) && out.canonicalPath != root.path) {
                    throw SecurityException("Niebezpieczna ścieżka w archiwum: ${e.name}")
                }
                onEntry(rel)
                when {
                    e.isDirectory -> { out.mkdirs(); dirs++ }
                    e.isSymbolicLink -> {
                        val link = e.linkName
                        val resolved = if (link.startsWith("/")) null else File(out.parentFile, link).canonicalPath
                        // dowiązania bezwzględne i wychodzące poza katalog są pomijane
                        if (resolved != null && resolved.startsWith(root.path)) {
                            out.parentFile?.mkdirs()
                            out.delete()
                            Files.createSymbolicLink(out.toPath(), Paths.get(link))
                            links++
                        }
                    }
                    e.isLink -> { // twarde dowiązanie: kopiujemy plik
                        val src = File(root, e.linkName.split('/').filter { it.isNotEmpty() }.drop(stripComponents).joinToString("/"))
                        if (src.canonicalPath.startsWith(root.path) && src.isFile) { out.parentFile?.mkdirs(); src.copyTo(out, true); files++ }
                    }
                    e.isFile -> {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { bytes += tar.copyTo(it) }
                        if (e.mode and "111".toInt(8) != 0) out.setExecutable(true, false)
                        files++
                    }
                }
            }
        }
        return Stats(files, dirs, links, bytes)
    }

    /** Jeśli archiwum ma jeden katalog główny (np. "GE-Proton10-25/"), zwraca go. */
    fun singleTopDir(dir: File): File? = dir.listFiles()?.singleOrNull()?.takeIf { it.isDirectory }

    fun sizeOf(dir: File): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
