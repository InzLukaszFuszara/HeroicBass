package pl.heroicbass.launcher.bdd

import io.cucumber.datatable.DataTable
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import pl.heroicbass.launcher.core.download.gog.GogBuildManifest
import pl.heroicbass.launcher.core.download.gog.GogDepotRef
import pl.heroicbass.launcher.core.download.gog.GogManifests
import pl.heroicbass.launcher.core.download.gog.GogProduct
import pl.heroicbass.launcher.core.install.FileIndex
import pl.heroicbass.launcher.core.install.ImportResult
import pl.heroicbass.launcher.core.install.Importer
import pl.heroicbass.launcher.core.install.IndexedFile
import pl.heroicbass.launcher.core.install.InstallInfo
import pl.heroicbass.launcher.core.install.InstallInfos
import pl.heroicbass.launcher.core.install.InstallOptions
import pl.heroicbass.launcher.core.install.Updates
import java.io.File
import java.nio.file.Files

class InstallInfoSteps {
    private var manifest = GogBuildManifest()
    private var owned = emptySet<String>()
    private lateinit var info: InstallInfo
    private lateinit var options: InstallOptions

    @Given("build GOG gry {string} zawiera produkty {string} i depoty:")
    fun build(base: String, products: String, t: DataTable) {
        manifest = GogBuildManifest(
            baseProductId = base, installDirectory = "The Witcher 3",
            products = products.split(',').map { val (id, name) = it.split(':', limit = 2); GogProduct(id, name) },
            depots = t.asMaps().mapIndexed { i, r ->
                GogDepotRef("m$i", productId = r.getValue("produkt"), languages = listOf(r.getValue("języki")),
                    size = r.getValue("rozmiar").toLong(), compressedSize = r.getValue("spakowany").toLong())
            },
        )
    }

    @Given("gracz posiada {string}")
    fun posiada(ids: String) { owned = ids.split(',').toSet() }

    @When("otwieram okno instalacji z preferowanym językiem {string}")
    fun otwieram(lang: String) {
        info = InstallInfos.gog(manifest, owned, lang, "build-1")
        options = InstallOptions(info.defaultLanguage, baseDir = "/gry")
    }

    @When("wybieram język {string} i DLC {string}")
    fun wybieram(lang: String, dlc: String) {
        options = options.copy(language = lang, dlcIds = dlc.split(',').filter { it.isNotBlank() }.toSet())
    }

    @Then("dostępne języki to {string}")
    fun jezyki(csv: String) = assertEquals(csv, info.languages.joinToString(","))

    @Then("wybrany język to {string}")
    fun jezyk(l: String) = assertEquals(l, info.defaultLanguage)

    @Then("DLC {string} jest posiadane i zajmuje {int} bajtów")
    fun dlcOwned(name: String, size: Int) {
        val d = info.dlcs.first { it.name == name }
        assertTrue(d.owned); assertEquals(size.toLong(), d.diskSize)
    }

    @Then("DLC {string} nie jest posiadane")
    fun dlcNot(name: String) = assertFalse(info.dlcs.first { it.name == name }.owned)

    @Then("do pobrania jest {int} bajtów, a na dysku {int} bajtów")
    fun rozmiary(dl: Int, disk: Int) = assertEquals(dl.toLong() to disk.toLong(), info.sizes(options))

    @Then("przy {int} wolnych bajtach brakuje {int} bajtów")
    fun brakuje(free: Int, missing: Int) = assertEquals(missing.toLong(), info.missingSpace(options, free.toLong()))

    @Then("przy {int} wolnych bajtach miejsca wystarcza")
    fun wystarcza(free: Int) = assertEquals(0L, info.missingSpace(options, free.toLong()))

    @Then("dla języka {string} i produktów {string} wybrane są depoty {string}")
    fun depoty(lang: String, products: String, expected: String) {
        val list = GogManifests.selectDepots(manifest, lang, products.split(',').toSet())
        assertEquals(expected, list.joinToString(",") { "${it.productId}/${it.languages.first()}" })
    }
}

class UpdateSteps {
    private var old = FileIndex("1", emptyList())
    private var new = FileIndex("2", emptyList())
    private val dir: File = Files.createTempDirectory("gra").toFile()
    private var removed: List<String> = emptyList()

    private fun index(v: String, csv: String) = FileIndex(v, csv.split(',').map {
        val (p, h) = it.split(':'); IndexedFile(p, 10, sha1 = h)
    })

    @Then("dla wersji zainstalowanej {string} i w sklepie {string} aktualizacja jest {string}")
    fun dostepna(inst: String, store: String, wynik: String) =
        assertEquals(wynik == "dostępna", Updates.available(inst, store.ifBlank { null }))

    @Given("stara wersja ma pliki {string}")
    fun stara(csv: String) { old = index("1", csv) }

    @Given("nowa wersja ma pliki {string}")
    fun nowa(csv: String) { new = index("2", csv) }

    @Then("do usunięcia są {string}")
    fun usuniecie(csv: String) = assertEquals(csv, Updates.staleFiles(old, new).joinToString(","))

    @Then("do pobrania są {string}")
    fun pobranie(csv: String) = assertEquals(csv, Updates.changedFiles(old, new).joinToString(","))

    @Given("w katalogu gry są pliki {string}")
    fun pliki(csv: String) { File(dir, "gra").mkdirs(); csv.split(',').forEach { File(dir, "gra/$it").writeText("x") }; File(dir, "poza.txt").writeText("!") }

    @When("usuwam stare pliki {string}")
    fun usuwam(csv: String) { removed = Updates.removeStale(File(dir, "gra"), csv.split(',')) }

    @Then("usunięto {string}")
    fun usunieto(csv: String) { assertEquals(csv, removed.joinToString(",")); assertTrue(File(dir, "poza.txt").exists()) }
}

class ImportSteps {
    private val dir: File = Files.createTempDirectory("import").toFile()
    private var result: ImportResult? = null

    @Given("katalog zawiera {string} z plikiem gry {string}")
    fun info(name: String, exe: String) {
        val id = name.removePrefix("goggame-").removeSuffix(".info")
        File(dir, name).writeText("""{"gameId":"$id","name":"x","playTasks":[{"isPrimary":true,"type":"FileTask","path":"${exe.replace("\\", "\\\\")}"}]}""")
    }

    @Given("katalog zawiera plik {string}")
    fun plik(p: String) { File(dir, p).apply { parentFile.mkdirs(); writeText("MZ") } }

    @When("importuję grę GOG {string}")
    fun importuj(id: String) { result = Importer.gog(dir, id) }

    @Then("import się udaje z plikiem gry {string}")
    fun ok(exe: String) { val r = result as ImportResult.Ok; assertEquals(exe, r.executable); assertEquals(dir.absolutePath, r.installPath) }

    @Then("weryfikacja nie jest wymagana")
    fun bezWeryfikacji() = assertFalse((result as ImportResult.Ok).needsVerify)

    @Then("import kończy się błędem {string}")
    fun blad(t: String) = assertTrue("wynik: $result", (result as? ImportResult.Error)?.reason.orEmpty().contains(t))
}
