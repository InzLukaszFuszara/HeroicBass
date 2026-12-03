package pl.heroicbass.launcher.bdd

import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import pl.heroicbass.launcher.core.runtime.runners.InstalledRunner
import pl.heroicbass.launcher.core.runtime.runners.RunnerRelease
import pl.heroicbass.launcher.core.runtime.runners.RunnerReleases
import pl.heroicbass.launcher.core.runtime.runners.RunnerResolver
import pl.heroicbass.launcher.core.runtime.runners.RunnerSource
import pl.heroicbass.launcher.core.runtime.tools.PrefixTools
import pl.heroicbass.launcher.core.runtime.tools.ToolKind
import pl.heroicbass.launcher.core.runtime.tools.ToolReleases
import pl.heroicbass.launcher.core.runtime.tools.VulkanVersion
import pl.heroicbass.launcher.core.util.TarExtractor
import java.io.File
import java.nio.file.Files

class RunnerSteps {
    private lateinit var source: RunnerSource
    private lateinit var json: String
    private var releases: List<RunnerRelease> = emptyList()
    private val dir: File = Files.createTempDirectory("runner").toFile()
    private var installed: List<InstalledRunner> = emptyList()

    @Given("GitHub zwraca dla {string} wydania:")
    fun github(src: String, body: String) { source = RunnerSource.valueOf(src); json = body }

    @When("odczytuję listę wersji")
    fun odczyt() { releases = RunnerReleases.parse(source, json) }

    @Then("dostępne wersje to {string}")
    fun wersje(csv: String) = assertEquals(csv, releases.joinToString(",") { it.version })

    @Then("wersja {string} pobiera się z {string} z sumą {string}")
    fun zSuma(v: String, url: String, sum: String) {
        val r = releases.first { it.version == v }
        assertEquals(url, r.downloadUrl); assertEquals(sum, r.checksumUrl)
    }

    @Then("wersja {string} nie ma sumy kontrolnej")
    fun bezSumy(v: String) = assertNull(releases.first { it.version == v }.checksumUrl)

    @Then("suma z tekstu {string} to 128 znaków {string}")
    fun suma(text: String, ch: String) =
        assertEquals(ch.repeat(128), RunnerReleases.parseChecksum(text.replace("{128 x a}", "a".repeat(128))))

    @Then("tekst {string} nie zawiera sumy")
    fun bez(text: String) = assertNull(RunnerReleases.parseChecksum(text))

    @Given("po rozpakowaniu istnieją pliki {string}")
    fun pliki(csv: String) = csv.split(',').forEach { File(dir, it).apply { parentFile.mkdirs(); writeText("x") } }

    @Then("Wine to {string}")
    fun wine(expected: String) {
        val found = RunnerReleases.locateWine(dir)?.relativeTo(dir)?.path ?: "brak"
        assertEquals(expected, found)
    }

    @Then("katalog narzędzia to {string}")
    fun katalog(expected: String) {
        val root = PrefixTools.findToolRoot(dir)!!
        assertEquals(expected, if (root == dir) "." else root.relativeTo(dir).path)
        dir.listFiles()?.forEach { it.deleteRecursively() } // następny krok w tym samym scenariuszu
    }

    @Given("zainstalowane są wersje Wine {string}")
    fun zainstalowane(csv: String) {
        installed = csv.split(',').map { InstalledRunner(it, it, it, "/runners/$it", "/runners/$it/bin/wine") }
    }

    @Then("dla gry z ustawieniem {string} i domyślną {string} wybrana jest {string}")
    fun wybor(game: String, def: String, expected: String) {
        val r = RunnerResolver.resolve(game.ifBlank { null }, def.ifBlank { null }, installed, "/img/opt/wine/bin/wine")
        assertEquals(expected, r.id)
    }
}

class ToolSteps {
    private val prefix: File = Files.createTempDirectory("prefix").toFile()
    private val tools: File = Files.createTempDirectory("tools").toFile()
    private lateinit var kind: ToolKind
    private lateinit var version: String
    private var result: PrefixTools.InstallResult? = null
    private var error: Exception? = null
    private fun vulkan(s: String) = if (s == "nieznany") null else VulkanVersion.parse(s)

    @Then("dla Vulkana {string} narzędzie {string} pobierane jest z {string}")
    fun url(v: String, tool: String, url: String) = assertEquals(url, ToolReleases.url(ToolKind.valueOf(tool), vulkan(v)))

    @Then("wartość Androida {int} oznacza Vulkan {string}")
    fun android(v: Int, s: String) = assertEquals(s, VulkanVersion.fromAndroid(v).toString())

    @Then("Vulkan {string} nie wystarcza dla DXVK")
    fun niewystarcza(v: String) = assertFalse(ToolReleases.supported(vulkan(v)))

    @Given("prefiks gry jest 64-bitowy")
    fun p64() { File(prefix, "drive_c/windows/system32").mkdirs(); File(prefix, "drive_c/windows/syswow64").mkdirs() }

    @Given("prefiks gry jest 32-bitowy")
    fun p32() { File(prefix, "drive_c/windows/system32").mkdirs() }

    @Given("prefiks gry nie istnieje")
    fun brak() {}

    @Given("pobrano {string} w wersji {string} z plikami x64 {string} i x32 {string}")
    fun pobrano(tool: String, ver: String, x64: String, x32: String) {
        kind = ToolKind.valueOf(tool); version = ver
        val d = File(tools, ver)
        x64.split(',').forEach { File(d, "x64/$it").apply { parentFile.mkdirs(); writeText("64:$it") } }
        x32.split(',').forEach { File(d, "${kind.x32Dir}/$it").apply { parentFile.mkdirs(); writeText("32:$it") } }
    }

    @When("instaluję {string} w prefiksie")
    fun instaluje(tool: String) {
        try { result = PrefixTools.install(prefix, ToolKind.valueOf(tool), File(tools, version), version) } catch (e: Exception) { error = e }
    }

    @When("usuwam {string} z prefiksu")
    fun usuwam(tool: String) { PrefixTools.remove(prefix, ToolKind.valueOf(tool), File(tools, version)) }

    private fun dllsInPrefix() = listOf("system32", "syswow64").flatMap { d ->
        File(prefix, "drive_c/windows/$d").listFiles()?.map { "$d/${it.name}" } ?: emptyList()
    }.sorted()

    @Then("w prefiksie są pliki {string}")
    fun sa(csv: String) = assertEquals(csv.split(',').sorted(), dllsInPrefix())

    @Then("prefiks ma {string} w wersji {string}")
    fun wersja(tool: String, v: String) = assertEquals(v, PrefixTools.currentVersion(prefix, ToolKind.valueOf(tool)))

    @Then("nadpisania DLL to {string}")
    fun nadpisania(csv: String) = assertEquals(csv, result!!.overrides.joinToString(","))

    @Then("wersja {string} nie wymaga instalacji")
    fun nieWymaga(v: String) = assertFalse(PrefixTools.needsInstall(prefix, kind, v))

    @Then("wersja {string} wymaga instalacji")
    fun wymaga(v: String) = assertTrue(PrefixTools.needsInstall(prefix, kind, v))

    @Then("w prefiksie nie ma plików narzędzia")
    fun puste() = assertTrue(dllsInPrefix().toString(), dllsInPrefix().isEmpty())

    @Then("prefiks nie ma zapisanej wersji {string}")
    fun bezWersji(tool: String) = assertNull(PrefixTools.currentVersion(prefix, ToolKind.valueOf(tool)))

    @Then("instalacja narzędzia kończy się błędem {string}")
    fun blad(t: String) = assertTrue("błąd: $error", error?.message.orEmpty().contains(t))

    @Then("nadpisania dla DXVK {string}, VKD3D {string} i NVAPI {string} to {string}")
    fun env(dxvk: String, vkd3d: String, nvapi: String, expected: String) = assertEquals(
        expected,
        PrefixTools.overridesEnv(mapOf(ToolKind.DXVK to dxvk.split(','), ToolKind.VKD3D to vkd3d.split(','), ToolKind.DXVK_NVAPI to nvapi.split(','))),
    )
}

class TarSteps {
    private val work: File = Files.createTempDirectory("tar").toFile()
    private val out = File(work, "out")
    private var format = "tar.gz"
    private val entries = mutableListOf<TarArchiveEntry>()
    private val contents = mutableMapOf<String, ByteArray>()
    private var error: Exception? = null

    private fun file(name: String, data: String, exec: Boolean) {
        val e = TarArchiveEntry(name); e.size = data.length.toLong(); e.mode = if (exec) "100755".toInt(8) else "100644".toInt(8)
        entries += e; contents[name] = data.toByteArray()
    }
    private fun link(name: String, target: String) {
        val e = TarArchiveEntry(name, TarArchiveEntry.LF_SYMLINK); e.linkName = target; entries += e
    }

    @Given("archiwum {string} zawiera wykonywalny {string}, plik {string} i dowiązanie {string} do {string}")
    fun archiwum(fmt: String, exe: String, plain: String, l: String, target: String) {
        format = fmt; file(exe, "#!wine", true); file(plain, "lib", false); link(l, target)
    }

    @Given("archiwum {string} zawiera plik {string}")
    fun jedenPlik(fmt: String, name: String) { format = fmt; file(name, "zly", true) }

    @Given("archiwum ma też dowiązanie {string} do {string}")
    fun dowiazanie(name: String, target: String) = link(name, target)

    private fun build(): File {
        val f = File(work, "a.$format")
        val raw = f.outputStream()
        val comp = if (format == "tar.xz") XZOutputStream(raw, LZMA2Options()) else GzipCompressorOutputStream(raw)
        TarArchiveOutputStream(comp).use { tar ->
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            entries.forEach { e ->
                tar.putArchiveEntry(e)
                contents[e.name]?.let { tar.write(it) }
                tar.closeArchiveEntry()
            }
        }
        return f
    }

    @When("rozpakowuję archiwum")
    fun rozpakuj() { try { TarExtractor.extract(build(), out) } catch (e: Exception) { error = e } }

    @When("rozpakowuję archiwum pomijając {int} poziom")
    fun rozpakujStrip(n: Int) { TarExtractor.extract(build(), out, stripComponents = n) }

    @Then("plik {string} jest wykonywalny")
    fun wykonywalny(p: String) = assertTrue(File(out, p).canExecute())

    @Then("{string} jest dowiązaniem do {string}")
    fun dowiazanieDo(p: String, t: String) {
        val path = File(out, p).toPath()
        assertTrue(Files.isSymbolicLink(path)); assertEquals(t, Files.readSymbolicLink(path).toString())
    }

    @Then("plik {string} ma zawartość {string}")
    fun zawartosc(p: String, c: String) = assertEquals(c, File(out, p).readText())

    @Then("rozpakowanie kończy się błędem bezpieczeństwa")
    fun bezpieczenstwo() {
        assertTrue("błąd: $error", error is SecurityException)
        assertFalse(File(work, "zly.sh").exists())
    }

    @Then("nie powstało dowiązanie {string}")
    fun niePowstalo(p: String) = assertFalse(Files.exists(File(out, p).toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
}
