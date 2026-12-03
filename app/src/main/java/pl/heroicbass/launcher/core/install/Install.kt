package pl.heroicbass.launcher.core.install

import kotlinx.serialization.Serializable
import pl.heroicbass.launcher.core.download.epic.EpicManifest
import pl.heroicbass.launcher.core.download.gog.GogBuildManifest
import pl.heroicbass.launcher.core.download.gog.GogDepotItem
import pl.heroicbass.launcher.core.download.gog.GogManifests
import pl.heroicbass.launcher.core.download.gog.GogGameInfo
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/*
 * Okno instalacji, aktualizacje, weryfikacja i import – odpowiedniki
 * InstallModal/DownloadDialog, "Verify and repair", "Force update" i ImportDialog z Heroica.
 */

// ------------------------------------------------------------------ opcje instalacji

@Serializable
data class InstallOptions(
    /** Kod języka, np. "pl-PL"; dla Epic ignorowany (język wybiera gra). */
    val language: String = "pl-PL",
    /** GOG: wybrane DLC (productId). */
    val dlcIds: Set<String> = emptySet(),
    /** Katalog bazowy, w którym powstanie katalog gry. */
    val baseDir: String,
    /** Epic: wybrane opcjonalne komponenty (tagi instalacji); null = wszystko. */
    val epicTags: Set<String>? = null,
)

enum class InstallKind { INSTALL, UPDATE, REPAIR }

data class DlcInfo(val id: String, val name: String, val downloadSize: Long, val diskSize: Long, val owned: Boolean)

/** Co pokazujemy w oknie instalacji. */
data class InstallInfo(
    val folderName: String,
    val languages: List<String>,
    val defaultLanguage: String,
    val dlcs: List<DlcInfo>,
    /** Epic: opcjonalne komponenty (tagi), które można pominąć. */
    val optionalTags: List<String>,
    val version: String,
    private val sizer: (InstallOptions) -> Pair<Long, Long>,
) {
    /** (do pobrania, na dysku) dla wybranych opcji. */
    fun sizes(o: InstallOptions): Pair<Long, Long> = sizer(o)

    /** Ile miejsca brakuje (0 = wystarczy). */
    fun missingSpace(o: InstallOptions, freeBytes: Long): Long = (sizes(o).second - freeBytes).coerceAtLeast(0)
}

object InstallInfos {

    /** Najlepszy język: preferowany, potem angielski, potem pierwszy dostępny. */
    fun pickLanguage(available: List<String>, preferred: String): String {
        fun base(l: String) = l.substringBefore('-').lowercase()
        return available.firstOrNull { it.equals(preferred, true) }
            ?: available.firstOrNull { base(it) == base(preferred) }
            ?: available.firstOrNull { base(it) == "en" }
            ?: available.firstOrNull() ?: preferred
    }

    fun gog(manifest: GogBuildManifest, ownedIds: Set<String>, preferredLanguage: String, version: String): InstallInfo {
        val base = manifest.baseProductId
        val langs = GogManifests.languages(manifest)
        val dlcProducts = manifest.products.filter { it.productId != base }
        fun sizesFor(products: Set<String>, lang: String): Pair<Long, Long> {
            val depots = GogManifests.selectDepots(manifest, lang, products)
            return depots.sumOf { it.compressedSize.takeIf { c -> c > 0 } ?: it.size } to depots.sumOf { it.size }
        }
        val defLang = pickLanguage(langs, preferredLanguage)
        return InstallInfo(
            folderName = manifest.installDirectory.ifBlank { base },
            languages = langs,
            defaultLanguage = defLang,
            dlcs = dlcProducts.map { p ->
                // rozmiar samego DLC: depoty tylko z jego productId
                val depots = manifest.depots.filter { it.productId == p.productId && it.manifest.isNotBlank() }
                    .filter { d -> "*" in d.languages || d.languages.any { it.substringBefore('-').equals(defLang.substringBefore('-'), true) } }
                DlcInfo(p.productId, p.name, depots.sumOf { it.compressedSize.takeIf { c -> c > 0 } ?: it.size }, depots.sumOf { it.size }, p.productId in ownedIds)
            },
            optionalTags = emptyList(),
            version = version,
        ) { o -> sizesFor(setOf(base) + o.dlcIds.intersect(ownedIds), o.language) }
    }

    fun epic(manifest: EpicManifest): InstallInfo {
        val tags = manifest.files.flatMap { it.installTags }.distinct().sorted()
        return InstallInfo(
            folderName = manifest.meta.appName,
            languages = emptyList(), defaultLanguage = "", dlcs = emptyList(),
            optionalTags = tags,
            version = manifest.meta.buildVersion,
        ) { o ->
            val files = manifest.filesForTags(o.epicTags)
            manifest.downloadSize(files) to files.sumOf { it.size }
        }
    }
}

// ------------------------------------------------------------------ indeks plików

/** Zapis tego, co zostało zainstalowane – podstawa weryfikacji, aktualizacji i usuwania. */
@Serializable
data class IndexedFile(
    val path: String,
    val size: Long,
    /** Epic: SHA-1 całego pliku (hex). */
    val sha1: String? = null,
    /** GOG: MD5 całego pliku, jeśli manifest go podaje. */
    val md5: String? = null,
    /** GOG: MD5 kolejnych fragmentów (rozmiar, md5) – gdy brak MD5 pliku. */
    val chunks: List<ChunkSum> = emptyList(),
)

@Serializable
data class ChunkSum(val size: Long, val md5: String)

@Serializable
data class FileIndex(val version: String, val files: List<IndexedFile>) {
    companion object {
        private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

        fun fromEpic(m: EpicManifest, tags: Set<String>? = null) = FileIndex(
            m.meta.buildVersion,
            m.filesForTags(tags).filter { it.symlinkTarget.isEmpty() }.map {
                IndexedFile(it.filename.replace('\\', '/').trimStart('/'), it.size, sha1 = hex(it.sha1))
            },
        )

        fun fromGog(version: String, items: List<GogDepotItem>) = FileIndex(
            version,
            items.filter { it.type == "DepotFile" }.map { i ->
                IndexedFile(
                    GogManifests.safeRelativePath(i.path), i.chunks.sumOf { it.size },
                    md5 = i.md5, chunks = if (i.md5 == null) i.chunks.map { ChunkSum(it.size, it.md5) } else emptyList(),
                )
            },
        )
    }
}

// ------------------------------------------------------------------ weryfikacja

data class VerifyReport(val checked: Int, val missing: List<String>, val corrupted: List<String>) {
    val ok: Boolean get() = missing.isEmpty() && corrupted.isEmpty()
    val problems: Int get() = missing.size + corrupted.size
}

/** "Verify" z Heroica: sumy kontrolne plików na dysku względem indeksu. */
object Verifier {
    fun verify(dir: File, index: FileIndex, onProgress: (Int, Int) -> Unit = { _, _ -> }, isCancelled: () -> Boolean = { false }): VerifyReport {
        val missing = mutableListOf<String>()
        val bad = mutableListOf<String>()
        index.files.forEachIndexed { i, f ->
            if (isCancelled()) throw InterruptedException("Anulowano")
            val file = File(dir, f.path)
            when {
                !file.isFile -> missing += f.path
                file.length() != f.size -> bad += f.path
                !matches(file, f) -> bad += f.path
            }
            onProgress(i + 1, index.files.size)
        }
        return VerifyReport(index.files.size, missing, bad)
    }

    private fun digest(alg: String, file: File): String {
        val md = MessageDigest.getInstance(alg)
        file.inputStream().buffered(1 shl 16).use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun matches(file: File, f: IndexedFile): Boolean = when {
        f.sha1 != null -> digest("SHA-1", file).equals(f.sha1, true)
        f.md5 != null -> digest("MD5", file).equals(f.md5, true)
        f.chunks.isNotEmpty() -> RandomAccessFile(file, "r").use { raf ->
            f.chunks.all { c ->
                val buf = ByteArray(c.size.toInt()); raf.readFully(buf)
                MessageDigest.getInstance("MD5").digest(buf).joinToString("") { "%02x".format(it) }.equals(c.md5, true)
            }
        }
        else -> true // brak sum w manifeście – wystarcza zgodny rozmiar
    }
}

// ------------------------------------------------------------------ aktualizacje

object Updates {
    /** Czy jest nowsza wersja (sklep zwraca wersję "Live"; inna niż zainstalowana = aktualizacja). */
    fun available(installedVersion: String, latestVersion: String?): Boolean =
        !latestVersion.isNullOrBlank() && installedVersion.isNotBlank() && installedVersion != latestVersion

    /**
     * Pliki do usunięcia po aktualizacji – były w starej wersji, nie ma ich w nowej
     * (Legendary: ManifestComparison.removed). Porównanie bez wielkości liter jak w gogdl.
     */
    fun staleFiles(old: FileIndex, new: FileIndex): List<String> {
        val keep = new.files.map { it.path.lowercase() }.toSet()
        return old.files.map { it.path }.filter { it.lowercase() !in keep }.sorted()
    }

    /** Pliki do pobrania: nowe albo zmienione (inna suma lub rozmiar). */
    fun changedFiles(old: FileIndex?, new: FileIndex): List<String> {
        if (old == null) return new.files.map { it.path }
        val before = old.files.associateBy { it.path.lowercase() }
        return new.files.filter { n ->
            val o = before[n.path.lowercase()]
            o == null || o.size != n.size || o.sha1 != n.sha1 || o.md5 != n.md5 || o.chunks != n.chunks
        }.map { it.path }
    }

    /** Usuwa stare pliki, nie wychodząc poza katalog gry; zwraca usunięte. */
    fun removeStale(dir: File, paths: List<String>): List<String> {
        val root = dir.canonicalFile
        return paths.filter { p ->
            val f = File(root, p).canonicalFile
            f.path.startsWith(root.path + File.separator) && f.isFile && f.delete()
        }
    }
}

// ------------------------------------------------------------------ import

sealed class ImportResult {
    data class Ok(val installPath: String, val executable: String?, val needsVerify: Boolean) : ImportResult()
    data class Error(val reason: String) : ImportResult()
}

/** "Import Game" z Heroica: wskazanie katalogu z już zainstalowaną grą. */
object Importer {

    /** GOG: katalog musi mieć goggame-<id>.info z tym samym gameId. */
    fun gog(dir: File, expectedGameId: String): ImportResult {
        if (!dir.isDirectory) return ImportResult.Error("Katalog nie istnieje: ${dir.path}")
        val infos = dir.listFiles { f -> f.name.startsWith("goggame-") && f.name.endsWith(".info") }?.toList().orEmpty()
        if (infos.isEmpty()) return ImportResult.Error("To nie jest katalog gry GOG (brak goggame-*.info)")
        val match = infos.firstOrNull { it.name == "goggame-$expectedGameId.info" }
            ?: return ImportResult.Error("Katalog zawiera inną grę GOG (${infos.joinToString { it.name.removePrefix("goggame-").removeSuffix(".info") }})")
        val exe = GogGameInfo.primaryExecutable(match.readText())
        if (exe != null && !File(dir, exe).isFile) return ImportResult.Error("Brak pliku gry $exe")
        return ImportResult.Ok(dir.absolutePath, exe, needsVerify = false)
    }

    /** Epic: sprawdzamy plik startowy z manifestu; wersji nie znamy, więc zalecana weryfikacja. */
    fun epic(dir: File, manifest: EpicManifest): ImportResult {
        if (!dir.isDirectory) return ImportResult.Error("Katalog nie istnieje: ${dir.path}")
        val exe = manifest.meta.launchExe.replace('\\', '/').trimStart('/')
        if (exe.isNotBlank() && !File(dir, exe).isFile) return ImportResult.Error("Brak pliku gry $exe – to nie jest katalog tej gry")
        val present = manifest.files.count { File(dir, it.filename.replace('\\', '/')).isFile }
        if (present * 2 < manifest.files.size) return ImportResult.Error("Brakuje ponad połowy plików gry ($present z ${manifest.files.size})")
        return ImportResult.Ok(dir.absolutePath, exe.ifBlank { null }, needsVerify = true)
    }
}
