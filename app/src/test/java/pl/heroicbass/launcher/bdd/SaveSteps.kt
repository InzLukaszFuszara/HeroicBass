package pl.heroicbass.launcher.bdd

import io.cucumber.datatable.DataTable
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import pl.heroicbass.launcher.core.download.epic.EpicManifestWriter
import pl.heroicbass.launcher.core.saves.EpicSaves
import pl.heroicbass.launcher.core.saves.GogSaves
import pl.heroicbass.launcher.core.saves.GogSyncPlan
import pl.heroicbass.launcher.core.saves.PrefixFolders
import pl.heroicbass.launcher.core.saves.SavePaths
import pl.heroicbass.launcher.core.saves.SaveStatus
import pl.heroicbass.launcher.core.saves.SyncFile
import pl.heroicbass.launcher.core.saves.SyncPreference
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.zip.GZIPInputStream

class EpicSaveSteps {
    private val work: File = Files.createTempDirectory("saves").toFile()
    private val src = File(work, "src")
    private val target = File(work, "cel")
    private var packed: Map<String, ByteArray> = emptyMap()
    private var prefix: PrefixFolders? = null
    private val prefixDir = File(work, "pfx")

    @Then("rolling hash danych {string} to {string}")
    fun hash(data: String, expected: String) {
        val bytes = if (data.startsWith("wzór")) ByteArray(100000) { (it % 251).toByte() } else data.toByteArray()
        assertEquals(expected, "%016X".format(EpicManifestWriter.rollingHash(bytes)))
    }

    @Given("katalog zapisów zawiera pliki:")
    fun pliki(t: DataTable) = t.asMaps().forEach { r ->
        val n = r.getValue("rozmiar").toInt()
        File(src, r.getValue("plik")).apply { parentFile.mkdirs(); writeBytes(ByteArray(n) { i -> ((i * 31 + n) % 253).toByte() }) }
    }

    @When("pakuję zapis gry {string} konta {string} o czasie {string}")
    fun pakuje(app: String, acc: String, time: String) {
        packed = EpicSaves.pack(src, app, acc, "{AppData}/Gra", null, null, Instant.parse(time))
    }

    @Then("w paczce jest manifest {string} i {int} chunki {string}")
    fun paczka(manifest: String, n: Int, dir: String) {
        assertTrue(packed.keys.toString(), manifest in packed)
        assertEquals(n, packed.keys.count { it.startsWith("$dir/") && it.endsWith(".chunk") })
    }

    private fun unpackTo(dir: File, exclude: List<String>? = null) {
        val manifest = packed.entries.first { it.key.startsWith("manifests/") }.value
        EpicSaves.unpack(manifest, { packed[it] }, dir, null, exclude)
    }

    @When("odtwarzam paczkę w nowym katalogu")
    fun odtwarzam() = unpackTo(target)

    @Then("odtworzone pliki są identyczne z oryginałem")
    fun identyczne() {
        val a = src.walkTopDown().filter { it.isFile }.map { it.relativeTo(src).path }.sorted().toList()
        val b = target.walkTopDown().filter { it.isFile }.map { it.relativeTo(target).path }.sorted().toList()
        assertEquals(a, b)
        a.forEach { assertArrayEquals(it, File(src, it).readBytes(), File(target, it).readBytes()) }
    }

    private fun packedFiles(include: List<String>?, exclude: List<String>?): String {
        val m = EpicSaves.pack(src, "a", "b", "x", include, exclude).entries.first { it.key.startsWith("manifests/") }.value
        return pl.heroicbass.launcher.core.download.epic.EpicManifest.parse(m).files.joinToString(",") { it.filename }
    }

    @Then("z wykluczeniem {string} spakowane są {string}")
    fun wykluczenie(ex: String, csv: String) = assertEquals(csv, packedFiles(null, listOf(ex)))

    @Then("z włączeniem {string} i wykluczeniem {string} spakowane są {string}")
    fun wlaczenie(inc: String, ex: String, csv: String) = assertEquals(csv, packedFiles(listOf(inc), listOf(ex)))

    @When("w katalogu docelowym są pliki {string}")
    fun docelowe(csv: String) = csv.split(',').forEach { File(target, it).apply { parentFile.mkdirs(); writeText("stary") } }

    @When("odtwarzam paczkę w katalogu docelowym z wykluczeniem {string}")
    fun odtwarzamZ(ex: String) = unpackTo(target, listOf(ex))

    @Then("w katalogu docelowym są {string}")
    fun sa(csv: String) = assertEquals(csv, target.walkTopDown().filter { it.isFile }.map { it.relativeTo(target).path }.sorted().joinToString(","))

    @Then("dla zapisu lokalnego z {string} i manifestu {string} stan to {string}")
    fun stan(local: String, manifest: String, st: String) =
        assertEquals(SaveStatus.valueOf(st), EpicSaves.status(local.ifBlank { null }?.let(Instant::parse), manifest.ifBlank { null }))

    @Then("z plików {string} najnowszy to {string}")
    fun najnowszy(csv: String, expected: String) = assertEquals(expected, EpicSaves.latestRemote(csv.split(',')))

    @Given("prefiks Wine ma użytkownika {string}")
    fun uzytkownik(u: String) {
        File(prefixDir, "drive_c/users/Public").mkdirs()
        File(prefixDir, "drive_c/users/$u").mkdirs()
        prefix = PrefixFolders(prefixDir)
    }

    private fun show(p: String?) = p?.replace(prefixDir.canonicalFile.path, "PREFIX")?.replace(prefixDir.path, "PREFIX") ?: "brak"

    @Then("folder {string} gry w {string} konta {string} to {string}")
    fun folder(tpl: String, install: String, acc: String, expected: String) =
        assertEquals(expected, show(SavePaths.epic(tpl, install, acc, prefix)))

    @Then("bez prefiksu folder {string} gry w {string} konta {string} to {string}")
    fun bezPrefiksu(tpl: String, install: String, acc: String, expected: String) =
        assertEquals(expected, show(SavePaths.epic(tpl, install, acc, null)))

    @Then("lokalizacja GOG {string} gry w {string} to {string}")
    fun gog(loc: String, install: String, expected: String) = assertEquals(expected, show(SavePaths.gog(loc, install, prefix)))
}

class GogSaveSteps {
    private var local = emptyList<SyncFile>()
    private var cloud = emptyList<SyncFile>()
    private var plan: GogSyncPlan? = null

    private fun files(csv: String) = csv.split(',').filter { it.isNotBlank() }.map {
        val path = it.substringBefore('@')
        val rest = it.substringAfter('@')
        val time = rest.substringBefore('#').toLong()
        SyncFile(path, if (rest.contains("#usuniety")) GogSaves.DELETED_MD5 else "md5-$path", time)
    }

    @Then("gzip danych {string} ma nagłówek {string} i rozpakowuje się do oryginału")
    fun gzip(data: String, header: String) {
        val gz = GogSaves.gzip(data.toByteArray())
        assertEquals(header, gz.copyOf(10).joinToString("") { "%02x".format(it) })
        assertEquals(data, GZIPInputStream(gz.inputStream()).readBytes().decodeToString())
    }

    @Then("MD5 tego gzipa to {string}")
    fun md5(expected: String) = assertEquals(expected, GogSaves.md5(GogSaves.gzip("save-data".toByteArray())))

    @Given("lokalnie są pliki {string}")
    fun lokalne(csv: String) { local = files(csv) }

    @Given("lokalnie nie ma plików")
    fun brakLokalnych() { local = emptyList() }

    @Given("w chmurze są pliki {string}")
    fun chmura(csv: String) { cloud = files(csv) }

    @Given("w chmurze nie ma plików")
    fun brakChmury() { cloud = emptyList() }

    @When("planuję synchronizację po ostatniej o {int}")
    fun planuje(last: Int) { plan = GogSaves.plan(local, cloud, last.toLong()) }

    @When("planuję wymuszone wysłanie po ostatniej o {int}")
    fun wymuszone(last: Int) { plan = GogSaves.plan(local, cloud, last.toLong(), SyncPreference.FORCE_UPLOAD) }

    @Then("akcja to {string}, wysyłane {string}, pobierane {string}")
    fun akcja(a: String, up: String, down: String) {
        assertEquals(a, plan!!.action.name)
        assertEquals(up, plan!!.upload.joinToString(",") { it.path })
        assertEquals(down, plan!!.download.joinToString(",") { it.path })
    }

    @Then("w chmurze usuwane są {string}")
    fun usuwaneChmura(csv: String) = assertEquals(csv, plan!!.deleteRemote.joinToString(",") { it.path })

    @Then("lokalnie usuwane są {string}")
    fun usuwaneLokalnie(csv: String) = assertEquals(csv, plan!!.deleteLocal.joinToString(",") { it.path })

    @Then("czas {long} zapisany jako ISO to {string} i odczytany z powrotem daje {long}")
    fun iso(t: Long, s: String, back: Long) {
        assertEquals(s, GogSaves.isoTime(t)); assertEquals(back, GogSaves.parseIso(s))
    }
}
