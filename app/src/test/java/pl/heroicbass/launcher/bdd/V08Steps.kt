package pl.heroicbass.launcher.bdd

import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import pl.heroicbass.launcher.core.logs.GameLogs
import pl.heroicbass.launcher.core.logs.LogEntry
import pl.heroicbass.launcher.core.logs.LogKind
import pl.heroicbass.launcher.core.model.AuthTokens
import pl.heroicbass.launcher.core.model.Store
import pl.heroicbass.launcher.core.runtime.ElfInterpreter
import pl.heroicbass.launcher.core.runtime.GameProcess
import pl.heroicbass.launcher.core.runtime.GpuVendor
import pl.heroicbass.launcher.core.runtime.ImageFsEnv
import pl.heroicbass.launcher.core.runtime.LaunchCommand
import pl.heroicbass.launcher.core.runtime.PulseAudioSetup
import pl.heroicbass.launcher.core.runtime.RunningGame
import pl.heroicbass.launcher.core.runtime.RunningGames
import pl.heroicbass.launcher.core.runtime.StopOutcome
import pl.heroicbass.launcher.core.security.AesGcmTokenCipher
import pl.heroicbass.launcher.data.storage.JsonStorage
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Minimalny ELF64 z PT_INTERP i notatkami ułożonymi jak w programach z GCC. */
object ElfFixture {
    const val PT_LOAD = 1
    data class Built(val bytes: ByteArray, val noteIndexes: List<Int>, val codeOffset: Int)

    /** [notes] – notatki za .interp (układ GCC), [before] – przed nim (układ Debiana trixie). */
    fun program(interp: String, notes: List<Int>, before: List<Int> = emptyList()): Built {
        val phnum = 2 + notes.size + before.size
        val interpBytes = interp.toByteArray() + 0
        val segs = mutableListOf<IntArray>() // typ, offset, rozmiar
        var pos = (64 + 56 * phnum + 7) / 8 * 8
        before.forEachIndexed { i, size ->
            pos = if (i == 0) (pos + 7) / 8 * 8 else (pos + 3) / 4 * 4
            segs += intArrayOf(ElfInterpreter.PT_NOTE, pos, size)
            pos += size
        }
        val interpOff = pos
        segs += intArrayOf(ElfInterpreter.PT_INTERP, interpOff, interpBytes.size)
        pos = interpOff + interpBytes.size
        notes.forEachIndexed { i, size ->
            pos = if (i == 0) (pos + 7) / 8 * 8 else (pos + 3) / 4 * 4
            segs += intArrayOf(ElfInterpreter.PT_NOTE, pos, size)
            pos += size
        }
        val codeOff = (pos + 15) / 16 * 16
        val total = codeOff + 256
        segs.add(0, intArrayOf(PT_LOAD, 0, total))
        val b = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        b.put(byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 2, 1, 1))
        b.putShort(16, 2); b.putShort(18, 62); b.putInt(20, 1)
        b.putLong(32, 64); b.putShort(52, 64); b.putShort(54, 56); b.putShort(56, phnum.toShort())
        segs.forEachIndexed { i, s ->
            val base = 64 + i * 56
            b.putInt(base, s[0]); b.putInt(base + 4, 4); b.putLong(base + 8, s[1].toLong())
            b.putLong(base + 16, s[1].toLong()); b.putLong(base + 24, s[1].toLong())
            b.putLong(base + 32, s[2].toLong()); b.putLong(base + 40, s[2].toLong()); b.putLong(base + 48, if (s[0] == PT_LOAD) 4096 else 8)
        }
        b.position(interpOff); b.put(interpBytes)
        segs.filter { it[0] == ElfInterpreter.PT_NOTE }.forEach { s -> for (k in 0 until s[2]) b.put(s[1] + k, 0x4e) }
        for (k in 0 until 256) b.put(codeOff + k, (k xor 0xAB).toByte())
        return Built(b.array(), segs.indices.filter { segs[it][0] == ElfInterpreter.PT_NOTE }, codeOff)
    }

    fun phTypes(bytes: ByteArray): List<Pair<Int, Long>> {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val n = b.getShort(56).toInt()
        return (0 until n).map { b.getInt(64 + it * 56) to b.getLong(64 + it * 56 + 8) }
    }
}

class ElfSteps {
    private val dir = Files.createTempDirectory("elf").toFile()
    private val file = File(dir, "wine")
    private lateinit var built: ElfFixture.Built
    private lateinit var original: ByteArray
    private var result: ElfInterpreter.Result? = null
    private var report: ElfInterpreter.TreeReport? = null

    @Given("program ELF z interpreterem {string} i notatkami o rozmiarach {string}")
    fun program(interp: String, sizes: String) {
        built = ElfFixture.program(interp, sizes.split(',').filter(String::isNotBlank).map(String::toInt))
        file.writeBytes(built.bytes); original = built.bytes.copyOf()
    }

    @Given("program ELF z notatkami {string} przed interpreterem {string}")
    fun programDebian(sizes: String, interp: String) {
        built = ElfFixture.program(interp, emptyList(), sizes.split(',').map(String::toInt))
        file.writeBytes(built.bytes); original = built.bytes.copyOf()
    }

    @Then("segment PT_INTERP zaczyna się tam, gdzie pierwsza notatka")
    fun poczatek() {
        val phs = ElfFixture.phTypes(file.readBytes())
        val interp = phs.first { it.first == ElfInterpreter.PT_INTERP }
        assertEquals(ElfFixture.phTypes(original)[built.noteIndexes.first()].second, interp.second)
        val b = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val idx = phs.indexOf(interp)
        assertEquals("p_vaddr = p_offset", interp.second, b.getLong(64 + idx * 56 + 16))
    }

    @When("zmieniam interpreter na {string}")
    fun zmieniam(i: String) { result = ElfInterpreter.rewrite(file, i) }

    @Then("wynik zmiany interpretera to {string}")
    fun wynik(r: String) = assertEquals(ElfInterpreter.Result.valueOf(r), result)

    @Then("program ma interpreter {string}")
    fun ma(i: String) = assertEquals(i, ElfInterpreter.read(file))

    @Then("liczba i położenie segmentów programu się nie zmieniły")
    fun segmenty() {
        val now = ElfFixture.phTypes(file.readBytes()); val before = ElfFixture.phTypes(original)
        assertEquals(before.size, now.size)
        assertEquals(before.map { it.second }, now.map { it.second })
        assertEquals(original.size, file.length().toInt())
    }

    @Then("zużyte notatki mają typ PT_NULL")
    fun notatki() {
        val now = ElfFixture.phTypes(file.readBytes())
        built.noteIndexes.forEach { assertEquals(ElfInterpreter.PT_NULL, now[it].first) }
    }

    @Then("kod programu za notatkami jest nietknięty")
    fun kod() = assertArrayEquals(original.copyOfRange(built.codeOffset, original.size), file.readBytes().copyOfRange(built.codeOffset, original.size))

    @Then("plik programu jest nietknięty")
    fun nietkniety() = assertArrayEquals(original, file.readBytes())

    @Given("katalog Wine z programem {string}, programem {string}, biblioteką {string} i skryptem {string}")
    fun katalog(p1: String, p2: String, lib: String, script: String) {
        listOf(p1, p2).forEach { File(dir, it).apply { parentFile.mkdirs() }.writeBytes(ElfFixture.program("/lib64/ld-linux-x86-64.so.2", listOf(32, 36, 32)).bytes) }
        // biblioteka współdzielona: ELF bez PT_INTERP
        val so = ElfFixture.program("/x", emptyList()).bytes
        ByteBuffer.wrap(so).order(ByteOrder.LITTLE_ENDIAN).putInt(64 + 56, 0x6474e551)
        File(dir, lib).apply { parentFile.mkdirs() }.writeBytes(so)
        File(dir, script).apply { parentFile.mkdirs() }.writeText("#!/bin/sh\necho winetricks\n")
    }

    @Given("katalog Wine zawiera {string} z interpreterem bez miejsca na nową ścieżkę")
    fun bezMiejsca(path: String) {
        File(dir, path).apply { parentFile.mkdirs() }.writeBytes(ElfFixture.program("/lib64/ld-linux-x86-64.so.2", emptyList()).bytes)
    }

    @Then("plik {string} zgłosił brak miejsca")
    fun zglosil(p: String) = assertTrue(report!!.noRoom.toString(), p in report!!.noRoom)

    @When("dostosowuję katalog Wine do loadera {string}")
    fun dostosowuje(l: String) { report = ElfInterpreter.patchTree(dir, l) }

    @Then("interpreter zmieniono w {string}")
    fun zmieniono(list: String) = assertEquals(list.split(',').sorted(), report!!.patched.sorted())

    @Then("żaden plik nie zgłosił braku miejsca")
    fun brakMiejsca() = assertTrue(report!!.noRoom.isEmpty())
}

class ImageFsEnvSteps {
    private var icds = listOf<String>()
    private var vendor = GpuVendor.UNKNOWN
    private var usrLib = listOf<String>()
    private var modules: String? = null
    private var pulseCmd = listOf<String>()

    @Given("sterowniki Vulkana w imagefs {string}")
    fun sterowniki(list: String) { icds = list.split(',').map { "/img/usr/share/vulkan/icd.d/$it" } }

    @When("karta graficzna ma identyfikator PCI {string}")
    fun pci(id: String) { vendor = GpuVendor.fromPciId(id) }

    @Then("producent karty to {string}")
    fun producent(v: String) = assertEquals(GpuVendor.valueOf(v), vendor)

    @Then("wybrane sterowniki Vulkana to {string}")
    fun wybrane(list: String) = assertEquals(list, ImageFsEnv.selectIcds(icds, vendor).joinToString(",") { it.substringAfterLast('/') })

    @Given("katalog usr\\/lib w imagefs zawiera {string}")
    fun usrlib(list: String) { usrLib = list.split(',') }

    @When("buduję polecenie serwera PulseAudio dla {string}")
    fun pulse(img: String) {
        modules = PulseAudioSetup.modulesDir(img, usrLib)
        modules?.let { pulseCmd = PulseAudioSetup.command(img, it) }
    }

    @Then("katalog modułów PulseAudio to {string}")
    fun moduly(m: String) = assertEquals(m, modules)

    @Then("nie ma katalogu modułów PulseAudio")
    fun brakModulow() = assertNull(modules)

    @Then("polecenie PulseAudio zaczyna się od {string}")
    fun zaczyna(p: String) = assertEquals(p, pulseCmd.first())

    @Then("polecenie PulseAudio zawiera {string}")
    fun zawiera(a: String) = assertTrue(pulseCmd.toString(), a in pulseCmd)
}

class StopSteps {
    private class FakeProcess : GameProcess {
        var diesOn = "wineserver"
        var alive = true
        var wineserverRan = false
        override val isAlive get() = alive
        override fun waitFor(millis: Long): Boolean {
            if (diesOn == "wineserver" && wineserverRan) alive = false
            return !alive
        }
        override fun destroy() { if (diesOn == "sigterm" || diesOn == "wineserver") alive = false }
        override fun destroyForcibly() { alive = false }
    }

    private val executed = mutableListOf<LaunchCommand>()
    private val process = FakeProcess()
    private val games = RunningGames(exec = { executed += it; process.wineserverRan = true }, graceMillis = 1)
    private var outcome: StopOutcome? = null
    private var lastList: List<RunningGame> = emptyList()

    init { games.addListener { lastList = it } }

    @Given("działającą grę Windows {string} w prefiksie {string} z Wine {string}")
    fun windows(key: String, prefix: String, wine: String) {
        games.register(RunningGame(key, key, process, LaunchCommand(listOf(wine, "game.exe"),
            mapOf("WINEPREFIX" to prefix, "LD_LIBRARY_PATH" to "/img/lib", "DXVK_HUD" to "fps"), "/gry"), wine, 0))
    }

    @Given("działającą grę linuksową {string}")
    fun linux(key: String) {
        games.register(RunningGame(key, key, process, LaunchCommand(listOf("/gry/start.sh"), emptyMap(), "/gry"), null, 0))
    }

    @Given("gra kończy się po {string}")
    fun konczy(s: String) { process.diesOn = s }

    @When("zatrzymuję grę {string}")
    fun zatrzymuje(key: String) { outcome = games.stop(key) }

    @Then("wynik zatrzymania to {string}")
    fun wynik(s: String) = assertEquals(StopOutcome.valueOf(s), outcome)

    @Then("uruchomiono {string} z WINEPREFIX {string}")
    fun uruchomiono(argv: String, prefix: String) {
        assertEquals(argv, executed.single().argv.joinToString(" "))
        assertEquals(prefix, executed.single().env["WINEPREFIX"])
        assertFalse("zmienne gry nie trafiają do wineserver", executed.single().env.containsKey("DXVK_HUD"))
    }

    @Then("lista działających gier jest pusta")
    fun pusta() { assertTrue(games.list().isEmpty()); assertTrue(lastList.isEmpty()) }

    @Then("nie uruchomiono wineserver")
    fun nieUruchomiono() = assertTrue(executed.isEmpty())
}

class LogSteps {
    private val dir = Files.createTempDirectory("logs").toFile()
    private var text = ""
    private var entries = listOf<LogEntry>()

    @When("^usuwam sekrety z \"(.*)\"$")
    fun usuwam(line: String) { text = GameLogs.redact(line) }

    @Then("^log wygląda tak \"(.*)\"$")
    fun wyglada(s: String) = assertEquals(s, text)

    @Given("log {string} z {int} liniami")
    fun log(name: String, n: Int) { File(dir, name).writeText((1..n).joinToString("\n", postfix = "\n") { "linia $it" }) }

    @When("czytam koniec logu {string} do {int} bajtów")
    fun koniec(name: String, max: Int) { text = GameLogs.tail(File(dir, name), max) }

    @Then("podgląd zaczyna się od pełnej linii")
    fun pelna() = assertTrue(text.lines().first().matches(Regex("linia \\d+")))

    @Then("podgląd kończy się linią {string}")
    fun konczy(l: String) = assertEquals(l, text.trimEnd().lines().last())

    @Given("logi {string}")
    fun logi(list: String) {
        list.split(',').forEachIndexed { i, n -> File(dir, n).apply { writeText("x"); setLastModified(1_000_000L + i * 1000) } }
    }

    @When("wyświetlam listę logów")
    fun lista() { entries = GameLogs.list(dir) }

    @Then("log {string} ma rodzaj {string}")
    fun rodzaj(n: String, k: String) = assertEquals(LogKind.valueOf(k), entries.first { it.name == n }.kind)

    @When("porządkuję logi zostawiając {int}")
    fun porzadkuje(n: Int) { GameLogs.prune(dir, n) }

    @Then("zostały {int} logi")
    fun zostaly(n: Int) = assertEquals(n, GameLogs.list(dir).size)

    @When("tworzę nagłówek logu dla polecenia {string}")
    fun naglowek(cmd: String) { text = GameLogs.header("Gra", LaunchCommand(cmd.split(' '), mapOf("WINEPREFIX" to "/pfx"), "/gry")) }

    @Then("nagłówek zawiera {string}")
    fun zawiera(s: String) = assertTrue(text, text.contains(s))

    @Then("nagłówek nie zawiera {string}")
    fun niezawiera(s: String) = assertFalse(text.contains(s))
}

class TokenSteps {
    private val dir = Files.createTempDirectory("tokens").toFile()
    private var key: SecretKey = newKey()
    private val cipher = AesGcmTokenCipher({ key })
    private var storage: JsonStorage? = null
    private val a = mutableListOf<String>()

    private fun newKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Given("magazyn z szyfrowaniem tokenów")
    fun magazyn() { storage = JsonStorage(dir, cipher) }

    @Given("szyfr tokenów")
    fun szyfr() = Unit

    @Given("jawny plik tokenów z wersji 0.7 z tokenem GOG {string}")
    fun jawny(t: String) { JsonStorage(dir).saveTokens(Store.GOG, AuthTokens(t)) }

    @When("zapisuję token Epic {string}")
    fun zapisuje(t: String) = storage!!.saveTokens(Store.EPIC, AuthTokens(t, refreshToken = "r-$t"))

    @When("odczytuję token GOG")
    fun odczytuje() { storage!!.tokens(Store.GOG) }

    @Then("plik tokenów zaczyna się od {string}")
    fun zaczyna(p: String) = assertTrue(storage!!.rawTokensFile()!!.startsWith(p))

    @Then("plik tokenów nie zawiera {string}")
    fun niezawiera(s: String) = assertFalse(storage!!.rawTokensFile()!!.contains(s))

    @Then("odczytany token Epic to {string}")
    fun epic(t: String) = assertEquals(t, storage!!.tokens(Store.EPIC)?.accessToken)

    @Then("odczytany token GOG to {string}")
    fun gog(t: String) = assertEquals(t, storage!!.tokens(Store.GOG)?.accessToken)

    @When("klucz szyfrowania zostaje wymieniony")
    fun wymiana() { key = newKey() }

    @Then("nie ma tokenu Epic")
    fun brak() = assertNull(storage!!.tokens(Store.EPIC))

    @When("szyfruję dwa razy tekst {string}")
    fun dwaRazy(t: String) { a += cipher.encrypt(t); a += cipher.encrypt(t) }

    @Then("szyfrogramy się różnią")
    fun roznia() = assertNotEquals(a[0], a[1])

    @Then("oba odszyfrowują się do {string}")
    fun oba(t: String) = a.forEach { assertEquals(t, cipher.decrypt(it)) }
}

class ImageFsReleaseSteps {
    private var json = "[]"
    private var rel: pl.heroicbass.launcher.core.runtime.ImageFsReleases.Release? = null

    @Given("wydania na GitHubie {string}")
    fun wydania(tags: String) {
        json = tags.split(',').joinToString(",", "[", "]") { t ->
            val v = t.removePrefix("imagefs-v").removePrefix("v")
            val base = "https://github.com/x/releases/download/$t"
            val assets = if (t.startsWith("imagefs-v"))
                """{"name":"imagefs-$v-x86_64.tar.xz","browser_download_url":"$base/imagefs-$v-x86_64.tar.xz"},{"name":"imagefs-$v-x86_64.tar.xz.sha256","browser_download_url":"$base/imagefs-$v-x86_64.tar.xz.sha256"}"""
            else """{"name":"HeroicBass-$v.apk","browser_download_url":"$base/HeroicBass-$v.apk"}"""
            """{"tag_name":"$t","draft":false,"assets":[$assets]}"""
        }
    }

    @When("wybieram najnowsze imagefs")
    fun wybieram() { rel = pl.heroicbass.launcher.core.runtime.ImageFsReleases.latest(json) }

    @Then("wybrana wersja imagefs to {string}")
    fun wersja(v: String) = assertEquals(v, rel!!.version)

    @Then("archiwum imagefs to {string}")
    fun archiwum(n: String) = assertEquals(n, rel!!.archiveUrl.substringAfterLast('/'))

    @Then("suma imagefs jest w {string}")
    fun suma(n: String) = assertEquals(n, rel!!.sha256Url!!.substringAfterLast('/'))

    @Then("nie ma wydania imagefs")
    fun brak() = assertNull(rel)

    @Then("suma z {string} to {string}")
    fun sumaZ(t: String, s: String) = assertEquals(s, pl.heroicbass.launcher.core.runtime.ImageFsReleases.parseSha256(t))

    @Then("suma z {string} jest nieprawidłowa")
    fun zla(t: String) = assertNull(pl.heroicbass.launcher.core.runtime.ImageFsReleases.parseSha256(t))
}
