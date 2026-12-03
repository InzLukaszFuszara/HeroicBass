package pl.heroicbass.launcher.bdd

import io.cucumber.datatable.DataTable
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import pl.heroicbass.launcher.core.download.DownloadQueue
import pl.heroicbass.launcher.core.download.DownloadState
import pl.heroicbass.launcher.core.download.DownloadTask
import pl.heroicbass.launcher.core.download.gog.ChunkAssembler
import pl.heroicbass.launcher.core.download.gog.ChunkSource
import pl.heroicbass.launcher.core.download.gog.ChunkVerificationException
import pl.heroicbass.launcher.core.download.gog.GogBuildManifest
import pl.heroicbass.launcher.core.download.gog.GogChunk
import pl.heroicbass.launcher.core.download.gog.GogDepotItem
import pl.heroicbass.launcher.core.download.gog.GogDepotRef
import pl.heroicbass.launcher.core.download.gog.GogGameInfo
import pl.heroicbass.launcher.core.download.gog.GogManifests
import pl.heroicbass.launcher.core.model.Store
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.Deflater

class QueueSteps {
    private val queue = DownloadQueue()
    private var lastAccepted = true

    private fun key(title: String) = "GOG:$title"

    @When("dodaję do kolejki {string} o rozmiarze {int} bajtów")
    fun dodaje(title: String, size: Int) {
        lastAccepted = queue.enqueue(DownloadTask(key(title), Store.GOG, title, size.toLong()))
    }

    @Given("w kolejce są {string} i {string}")
    fun wKolejce(a: String, b: String) { dodaje(a, 1000); dodaje(b, 2000) }

    @When("pobrano {int} bajtów gry {string}")
    fun pobrano(bytes: Int, title: String) = queue.reportProgress(key(title), bytes.toLong())

    @When("pobieranie {string} się kończy")
    fun konczy(title: String) = queue.complete(key(title))

    @When("pobieranie {string} kończy się błędem {string}")
    fun blad(title: String, msg: String) = queue.fail(key(title), msg)

    @When("wstrzymuję {string}")
    fun wstrzymuje(title: String) = queue.pause(key(title))

    @When("wznawiam {string}")
    fun wznawiam(title: String) = queue.resume(key(title))

    @Then("aktywne jest pobieranie {string}")
    fun aktywne(title: String) = assertEquals(title, queue.active?.title)

    @Then("{string} ma stan {string}")
    fun stan(title: String, state: String) = assertEquals(DownloadState.valueOf(state), queue.get(key(title))?.state)

    @Then("postęp gry {string} wynosi {int}%")
    fun postep(title: String, pct: Int) = assertEquals(pct, queue.get(key(title))?.progressPercent)

    @Then("kolejka ma {int} pozycje")
    fun ile(n: Int) = assertEquals(n, queue.all.size)

    @Then("ostatnie dodanie zostało odrzucone")
    fun odrzucone() = assertFalse(lastAccepted)
}

class GogSteps {
    private val dir: File = Files.createTempDirectory("gra").toFile()
    private val cdn = mutableMapOf<String, ByteArray>()
    private lateinit var item: GogDepotItem
    private var result: ChunkAssembler.Result? = null
    private var error: Exception? = null
    private var manifest = GogBuildManifest()
    private var selected = emptyList<GogDepotRef>()
    private var exe: String? = null

    private fun zlib(data: ByteArray): ByteArray {
        val d = Deflater(); d.setInput(data); d.finish()
        val out = ByteArrayOutputStream(); val buf = ByteArray(1024)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        return out.toByteArray()
    }

    private fun chunk(text: String): GogChunk {
        val raw = text.toByteArray(); val packed = zlib(raw)
        val c = GogChunk(ChunkAssembler.md5(raw), raw.size.toLong(), ChunkAssembler.md5(packed), packed.size.toLong())
        cdn[c.compressedMd5] = packed
        return c
    }

    @Given("plik {string} składa się z fragmentów {string} i {string}")
    fun plik(path: String, a: String, b: String) {
        item = GogDepotItem("DepotFile", path, listOf(chunk(a), chunk(b)))
    }

    @Given("plik został już raz złożony")
    fun zlozony() { ChunkAssembler { cdn.getValue(it) }.assemble(dir, item) }

    @Given("CDN zwraca uszkodzony drugi fragment")
    fun uszkodzony() { cdn[item.chunks[1].compressedMd5] = zlib("zepsute".toByteArray()) }

    @When("składam plik w katalogu gry")
    fun skladam() {
        try { result = ChunkAssembler(ChunkSource { cdn.getValue(it) }).assemble(dir, item) }
        catch (e: Exception) { error = e }
    }

    private var gogReport: pl.heroicbass.launcher.core.install.VerifyReport? = null

    @When("weryfikuję pliki GOG")
    fun weryfikujGog() {
        gogReport = pl.heroicbass.launcher.core.install.Verifier.verify(dir, pl.heroicbass.launcher.core.install.FileIndex.fromGog("b1", listOf(item)))
    }

    @Then("pliki GOG są poprawne")
    fun gogOk() = assertTrue(gogReport.toString(), gogReport!!.ok)

    @When("plik {string} zostaje nadpisany innym tekstem tej samej długości")
    fun nadpisany(p: String) { val f = File(dir, p); f.writeText("X".repeat(f.length().toInt())) }

    @Then("uszkodzony plik GOG to {string}")
    fun gogZly(p: String) = assertEquals(listOf(p), gogReport!!.corrupted)

    @Then("plik {string} zawiera {string}")
    fun zawiera(path: String, text: String) = assertEquals(text, File(dir, path).readText())

    @Then("zapisano {int} bajtów")
    fun zapisano(n: Int) = assertEquals(n.toLong(), result!!.writtenBytes)

    @Then("pominięto {int} bajtów")
    fun pominieto(n: Int) = assertEquals(n.toLong(), result!!.skippedBytes)

    @Then("składanie kończy się błędem weryfikacji")
    fun bladWeryfikacji() = assertTrue("oczekiwano błędu weryfikacji, było: $error", error is ChunkVerificationException)

    @Then("składanie kończy się błędem niebezpiecznej ścieżki")
    fun bladSciezki() {
        val e = error
        assertTrue("oczekiwano błędu ścieżki, było: $e", e is IllegalArgumentException && e.message!!.contains("Niebezpieczna"))
    }

    @Given("build ma depoty:")
    fun depoty(table: DataTable) {
        manifest = GogBuildManifest(depots = table.asMaps().map {
            GogDepotRef(manifest = it.getValue("manifest"), languages = it.getValue("języki").split(','))
        })
    }

    @When("wybieram depoty dla języka {string}")
    fun wybieram(lang: String) { selected = GogManifests.selectDepots(manifest, lang) }

    @Then("wybrane depoty to {string}")
    fun wybrane(csv: String) = assertEquals(csv, selected.joinToString(",") { it.manifest })

    @When("czytam plik goggame.info z zadaniami {string} oraz głównym {string}")
    fun info(other: String, primary: String) {
        val json = """{"gameId":"1207","name":"W3","playTasks":[
            {"isPrimary":false,"type":"FileTask","path":"${other.replace("\\", "\\\\")}"},
            {"isPrimary":true,"type":"FileTask","path":"${primary.replace("\\", "\\\\")}"},
            {"type":"URLTask","link":"https://gog.com"}]}"""
        exe = GogGameInfo.primaryExecutable(json)
    }

    @Then("plikiem gry jest {string}")
    fun plikGry(path: String) = assertEquals(path, exe)
}
