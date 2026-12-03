package pl.heroicbass.launcher.bdd

import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import pl.heroicbass.launcher.core.download.epic.EpicChunkInfo
import pl.heroicbass.launcher.core.download.epic.EpicChunkSource
import pl.heroicbass.launcher.core.download.epic.EpicFileAssembler
import pl.heroicbass.launcher.core.download.epic.EpicGuid
import pl.heroicbass.launcher.core.download.epic.EpicLaunch
import pl.heroicbass.launcher.core.download.epic.EpicManifest
import java.io.File
import java.nio.file.Files

class EpicManifestSteps {
    private lateinit var built: EpicFixtures.Built
    private var secrets: Map<String, String> = emptyMap()
    private var manifest: EpicManifest? = null
    private var error: Exception? = null
    private val dir: File = Files.createTempDirectory("epic").toFile()
    private val cdn = mutableMapOf<String, ByteArray>()
    private val fetched = mutableMapOf<String, Int>()
    private var result: EpicFileAssembler.Result? = null
    private var selected: List<String> = emptyList()

    private fun m() = manifest ?: EpicManifest.parse(built.manifest, secrets).also { manifest = it }

    @Given("Epic udostępnia grę z manifestem w wersji {int}")
    fun gra(version: Int) {
        built = EpicFixtures.build(version)
        secrets = if (version >= 24) EpicFixtures.SECRETS else emptyMap()
        cdn.putAll(built.cdn)
    }

    @Given("API nie zwróciło kluczy")
    fun bezKluczy() { secrets = emptyMap() }

    @Given("CDN zwraca uszkodzone dane pierwszego chunka")
    fun uszkodzonyChunk() {
        val path = m().chunks[0].path(m().chunkVersion)
        cdn[path] = EpicFixtures.chunkFile(m().chunks[0].guid, m().chunks[0].hash, ByteArray(EpicFixtures.MiB) { 7 }, false)
    }

    @Given("gra została już raz zainstalowana")
    fun zainstalowana() { assembler().assemble(dir); fetched.clear() }

    @Given("plik {string} na dysku jest uszkodzony")
    fun uszkodzonyPlik(name: String) { File(dir, name).writeText("zepsute") }

    private fun assembler() = EpicFileAssembler(m(), EpicChunkSource { _, path ->
        fetched.merge(path, 1, Int::plus)
        cdn[path] ?: error("Brak na CDN: $path")
    }, secrets)

    @When("odczytuję manifest")
    fun odczyt() { try { m() } catch (e: Exception) { error = e } }

    @When("instaluję grę z CDN")
    fun instaluje() { try { result = assembler().assemble(dir) } catch (e: Exception) { error = e } }

    @When("wybieram pliki z tagiem {string}")
    fun tag(t: String) { selected = m().filesForTags(setOf(t)).map { it.filename } }

    // ---- okno instalacji, weryfikacja, aktualizacja, import ----
    private var report: pl.heroicbass.launcher.core.install.VerifyReport? = null
    private var importResult: pl.heroicbass.launcher.core.install.ImportResult? = null
    private var info: pl.heroicbass.launcher.core.install.InstallInfo? = null
    private var newBuilt: EpicFixtures.Built? = null
    private var oldIndex: pl.heroicbass.launcher.core.install.FileIndex? = null

    @Given("plik {string} usunięto z dysku")
    fun usunieto(name: String) { File(dir, name).delete() }

    @When("weryfikuję pliki gry")
    fun weryfikuje() { report = pl.heroicbass.launcher.core.install.Verifier.verify(dir, pl.heroicbass.launcher.core.install.FileIndex.fromEpic(m())) }

    @Then("wszystkie {int} pliki są poprawne")
    fun poprawne(n: Int) { assertTrue(report.toString(), report!!.ok); assertEquals(n, report!!.checked) }

    @Then("brakuje {string}, a uszkodzony jest {string}")
    fun problemy(missing: String, bad: String) { assertEquals(listOf(missing), report!!.missing); assertEquals(listOf(bad), report!!.corrupted) }

    @When("otwieram okno instalacji gry Epic")
    fun oknoEpic() { info = pl.heroicbass.launcher.core.install.InstallInfos.epic(m()) }

    @Then("komponenty do wyboru to {string}")
    fun komponenty(csv: String) = assertEquals(csv, info!!.optionalTags.joinToString(","))

    @Then("bez komponentu {string} na dysku jest o {int} bajtów mniej")
    fun bezKomponentu(tag: String, diff: Int) {
        val opts = pl.heroicbass.launcher.core.install.InstallOptions(baseDir = "/gry")
        val all = info!!.sizes(opts).second
        val less = info!!.sizes(opts.copy(epicTags = info!!.optionalTags.toSet() - tag)).second
        assertEquals(diff.toLong(), all - less)
    }

    @Given("zainstalowana jest gra Epic w wersji {string}")
    fun zainstalowanaWersja(v: String) {
        built = EpicFixtures.build(21, buildVersion = v); cdn.putAll(built.cdn)
        assembler().assemble(dir)
        oldIndex = pl.heroicbass.launcher.core.install.FileIndex.fromEpic(m())
    }

    @When("Epic wydaje wersję {string}, w której {string} się zmienił, a {string} usunięto")
    fun nowaWersja(v: String, changed: String, removed: String) {
        val files = EpicFixtures.FILES.filter { it.name != removed }.map {
            if (it.name == changed) it.copy(parts = listOf(EpicFixtures.Part(0, 500_003, 77))) else it
        }
        newBuilt = EpicFixtures.build(21, files, buildVersion = v)
    }

    @When("aktualizuję grę")
    fun aktualizuje() {
        built = newBuilt!!; manifest = null; cdn.putAll(built.cdn); fetched.clear()
        result = assembler().assemble(dir)
        val newIndex = pl.heroicbass.launcher.core.install.FileIndex.fromEpic(m())
        pl.heroicbass.launcher.core.install.Updates.removeStale(dir, pl.heroicbass.launcher.core.install.Updates.staleFiles(oldIndex!!, newIndex))
    }

    @Then("pliki gry odpowiadają wersji {string}")
    fun odpowiadaja(v: String) {
        assertEquals(v, m().meta.buildVersion)
        built.contents.forEach { (name, bytes) -> assertArrayEquals(name, bytes, File(dir, name).readBytes()) }
    }

    @Then("plik {string} został usunięty")
    fun zostalUsuniety(name: String) = assertTrue(!File(dir, name).exists())

    @Then("zapisano tylko {int} plik")
    fun zapisanoTylko(n: Int) = assertEquals(n, result!!.writtenFiles)

    @When("importuję zainstalowaną grę Epic")
    fun importEpic() { importResult = pl.heroicbass.launcher.core.install.Importer.epic(dir, m()) }

    @Then("import Epic się udaje i wymaga weryfikacji")
    fun importOk() = assertTrue((importResult as pl.heroicbass.launcher.core.install.ImportResult.Ok).needsVerify)

    @Then("import Epic kończy się błędem {string}")
    fun importBlad(t: String) = assertTrue("wynik: $importResult",
        (importResult as? pl.heroicbass.launcher.core.install.ImportResult.Error)?.reason.orEmpty().contains(t))

    @Then("aplikacja w manifeście to {string} w wersji {string}")
    fun app(name: String, ver: String) { assertEquals(name, m().meta.appName); assertEquals(ver, m().meta.buildVersion) }

    @Then("plik startowy to {string}")
    fun exe(e: String) = assertEquals(e, m().meta.launchExe)

    @Then("parametry z manifestu to {string}")
    fun cmd(c: String) = assertEquals(c, m().meta.launchCommand)

    @Then("instalator wymagań to {string} z parametrami {string}")
    fun prereq(p: String, a: String) { assertEquals(p, m().meta.prereqPath); assertEquals(a, m().meta.prereqArgs) }

    @Then("manifest zawiera {int} pliki, w tym {string}")
    fun pliki(n: Int, name: String) { assertEquals(n, m().files.size); assertTrue(m().files.any { it.filename == name }) }

    @Then("plik {string} jest oznaczony jako wykonywalny")
    fun wykonywalny(name: String) = assertTrue(m().files.first { it.filename == name }.isExecutable)

    @Then("wszystkie pliki gry mają poprawną zawartość")
    fun zawartosc() {
        assertEquals("błąd: $error", null, error)
        built.contents.forEach { (name, bytes) -> assertArrayEquals(name, bytes, File(dir, name).readBytes()) }
    }

    @Then("każdy chunk pobrano tylko raz")
    fun razKazdy() { assertEquals(3, fetched.size); assertTrue(fetched.toString(), fetched.values.all { it == 1 }) }

    @Then("pominięto {int} pliki i nie pobrano żadnego chunka")
    fun pominieto(n: Int) { assertEquals(n, result!!.skippedFiles); assertEquals(0, fetched.size) }

    @Then("zapisano ponownie {int} plik")
    fun zapisano(n: Int) = assertEquals(n, result!!.writtenFiles)

    @Then("instalacja kończy się błędem {string}")
    fun bladInstalacji(t: String) = assertTrue("błąd: $error", error?.message.orEmpty().contains(t))

    @Then("odczyt kończy się błędem {string}")
    fun bladOdczytu(t: String) = assertTrue("błąd: $error", error?.message.orEmpty().contains(t))

    @Then("wybrane pliki to {string}")
    fun wybrane(csv: String) = assertEquals(csv.split(','), selected)

    @Then("^(zaszyfrowany )?chunk o GUID (\\d+)-(\\d+)-(\\d+)-(\\d+), hashu ([0-9A-F]+) i grupie (\\d+) ma w wersji (\\d+) ścieżkę \"(.*)\"$")
    fun sciezka(enc: String?, a: String, b: String, c: String, d: String, hash: String, group: String, ver: String, path: String) {
        val info = EpicChunkInfo(
            EpicGuid(a.toInt(), b.toInt(), c.toInt(), d.toInt()), hash.toLong(16), ByteArray(20), group.toInt(), 0, 0,
            if (enc != null) EpicFixtures.SECRET_GUID else null,
        )
        assertEquals(path, info.path(ver.toInt()))
    }

    @Then("^GUID (\\d+)-(\\d+)-(\\d+)-(\\d+) należy do grupy (\\d+)$")
    fun grupa(a: String, b: String, c: String, d: String, g: String) =
        assertEquals(g.toInt(), EpicChunkInfo.groupFor(EpicGuid(a.toInt(), b.toInt(), c.toInt(), d.toInt())))
}

class EpicLaunchSteps {
    private var params: List<String> = emptyList()

    @When("przygotowuję parametry Epic dla {string} w przestrzeni {string} dla konta {string} {string} z kodem {string} i parametrami {string}")
    fun online(app: String, ns: String, id: String, name: String, code: String, cmd: String) {
        params = EpicLaunch.parameters(app, ns, EpicLaunch.Account(id, name), code, "pl", cmd)
    }

    @When("przygotowuję parametry Epic dla {string} w przestrzeni {string} dla konta {string} {string} bez sieci")
    fun offline(app: String, ns: String, id: String, name: String) {
        params = EpicLaunch.parameters(app, ns, EpicLaunch.Account(id, name), null)
    }

    @Then("parametry Epic to:")
    fun to(expected: List<String>) = assertEquals(expected, params)

    @Then("parametry Epic zawierają {string}")
    fun zawieraja(p: String) = assertTrue(params.toString(), p in params)
}
