package pl.heroicbass.launcher.bdd

import io.cucumber.datatable.DataTable
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import pl.heroicbass.launcher.core.download.gog.GogBuildManifest
import pl.heroicbass.launcher.core.download.gog.GogDepotRef
import pl.heroicbass.launcher.core.download.gog.GogManifests
import pl.heroicbass.launcher.core.download.gog.GogRedist
import pl.heroicbass.launcher.core.download.gog.GogRedistDepot
import pl.heroicbass.launcher.core.download.gog.GogRedistExecutable
import pl.heroicbass.launcher.core.download.gog.GogRedistRepository
import pl.heroicbass.launcher.core.download.gog.RedistCommand
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.GameConfig
import pl.heroicbass.launcher.core.model.Prerequisite
import pl.heroicbass.launcher.core.model.Store
import pl.heroicbass.launcher.core.runtime.GameSetup
import pl.heroicbass.launcher.core.runtime.LaunchCommand
import pl.heroicbass.launcher.core.runtime.LaunchCommandBuilder
import pl.heroicbass.launcher.core.runtime.RuntimePaths
import pl.heroicbass.launcher.core.runtime.SetupStep
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

/** Przykładowe repozytorium – to samo w obu funkcjach. */
internal val SAMPLE_REDIST = GogRedistRepository(
    listOf(
        GogRedistDepot("MSVC2017_x64", "m1", "Visual C++ 2017 (x64)", GogRedistExecutable("__redist\\MSVC2017_x64\\VC_redist.x64.exe", "/install /quiet")),
        GogRedistDepot("DirectX", "m2", "DirectX Jun 2010", GogRedistExecutable("__redist\\DirectX\\DXSETUP.exe", "/silent")),
    )
)

class RedistSteps {
    private var repo = GogRedistRepository()
    private var split: GogRedist.Split? = null
    private var commands: List<RedistCommand> = emptyList()
    private var build = GogBuildManifest()

    @Given("repozytorium redist GOG zawiera:")
    fun repozytorium(t: DataTable) {
        repo = GogRedistRepository(t.asMaps().map {
            GogRedistDepot(it.getValue("id"), "man-" + it.getValue("id"), it.getValue("nazwa"),
                GogRedistExecutable(it.getValue("plik"), it["parametry"].orEmpty()))
        })
    }

    @When("gra potrzebuje {string}")
    fun potrzebuje(ids: String) { split = GogRedist.split(repo, ids.split(',')) }

    @When("przygotowuję instalację {string} z katalogu {string}")
    fun instalacja(ids: String, dir: String) { commands = GogRedist.installCommands(repo, ids.split(','), dir) }

    @When("odczytuję repozytorium spakowane zlib")
    fun zlib() {
        val json = GogManifests.json.encodeToString(GogRedistRepository.serializer(), repo).toByteArray()
        val d = Deflater(); d.setInput(json); d.finish()
        val out = ByteArrayOutputStream(); val buf = ByteArray(4096)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        repo = GogRedist.parseRepository(out.toByteArray())
    }

    @When("build ma zależności {string} oraz depot redist {string}")
    fun buildZal(ids: String, redist: String) {
        build = GogBuildManifest(
            depots = listOf(GogDepotRef(redist = redist, languages = listOf("*")), GogDepotRef("abc123", languages = listOf("*"))),
            dependencies = ids.split(','),
        )
    }

    @Then("wspólne pakiety to {string}")
    fun wspolne(csv: String) = assertEquals(csv, split!!.shared.joinToString(",") { it.dependencyId })

    @Then("do katalogu gry trafia {string}")
    fun doGry(csv: String) = assertEquals(csv, split!!.inGameDir.joinToString(",") { it.dependencyId })

    @Then("nieznane pakiety to {string}")
    fun nieznane(csv: String) = assertEquals(csv, split!!.unknown.joinToString(","))

    @Then("polecenie {int} to {string}")
    fun polecenie(i: Int, cmd: String) = assertEquals(cmd, commands[i - 1].argv.joinToString(" "))

    @Then("nie ma poleceń instalacji")
    fun brak() = assertTrue(commands.isEmpty())

    @Then("repozytorium ma {int} pakietów")
    fun ile(n: Int) = assertEquals(n, repo.depots.size)

    @Then("zależności gry to {string}")
    fun zaleznosci(csv: String) = assertEquals(csv, GogRedist.dependenciesOf(build).joinToString(","))

    @Then("depot redist nie jest pobierany jako część gry")
    fun bezRedist() = assertEquals(listOf("abc123"), GogManifests.selectDepots(build, "pl").map { it.manifest })
}

class SetupSteps {
    private lateinit var game: Game
    private var steps: List<SetupStep> = emptyList()
    private var cmd: LaunchCommand? = null

    @Given("zainstalowana gra GOG wymaga {string}")
    fun gog(ids: String) {
        game = Game("1207", Store.GOG, "W3", installed = true, installPath = "/gry/W3", executable = "w3.exe", dependencies = ids.split(','))
    }

    @Given("pierwsze uruchomienie już się odbyło")
    fun zrobione() { game = game.copy(setupDone = true) }

    @Given("zainstalowana gra Epic w {string} ma wymagania {string} z parametrami {string}")
    fun epic(dir: String, path: String, args: String) {
        game = Game("Fiddlehead", Store.EPIC, "F", installed = true, installPath = dir, executable = "F.exe",
            prerequisite = Prerequisite("UE4 Prerequisites", path, args))
    }

    @When("przygotowuję pierwsze uruchomienie")
    fun przygotowuje() {
        val cmds = GogRedist.installCommands(SAMPLE_REDIST, game.dependencies, "/redist")
        steps = GameSetup.steps(game, cmds, "/redist")
    }

    @When("buduję polecenie dla kroku {int} z imagefs {string}")
    fun polecenie(i: Int, img: String) {
        przygotowuje()
        val s = steps[i - 1]
        cmd = LaunchCommandBuilder(RuntimePaths(imageFs = img, prefixesDir = "/data/prefixes")).buildInPrefix(game, GameConfig(), s.argv, s.workDir)
    }

    @Then("kroków instalacji jest {int}")
    fun ile(n: Int) = assertEquals(n, steps.size)

    @Then("krok {int} to {string}")
    fun krok(i: Int, label: String) = assertEquals(label, steps[i - 1].label)

    @Then("krok {int} uruchamia {string} w {string}")
    fun uruchamia(i: Int, argv: String, dir: String) {
        assertEquals(argv, steps[i - 1].argv.joinToString(" ")); assertEquals(dir, steps[i - 1].workDir)
    }

    @Then("program kroku to {string}")
    fun program(p: String) = assertEquals(p, cmd!!.argv.first())

    @Then("prefiks kroku kończy się na {string}")
    fun prefiks(p: String) = assertTrue(cmd!!.env["WINEPREFIX"].orEmpty().endsWith(p))
}
