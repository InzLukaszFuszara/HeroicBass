package pl.heroicbass.launcher.bdd

import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.GameConfig
import pl.heroicbass.launcher.core.model.Store
import pl.heroicbass.launcher.core.runtime.Check
import pl.heroicbass.launcher.core.runtime.CheckStatus
import pl.heroicbass.launcher.core.runtime.LaunchCommand
import pl.heroicbass.launcher.core.runtime.LaunchCommandBuilder
import pl.heroicbass.launcher.core.runtime.RuntimePaths
import pl.heroicbass.launcher.core.runtime.SystemDiagnostics
import pl.heroicbass.launcher.core.runtime.SystemProbe

class LaunchSteps {
    private lateinit var paths: RuntimePaths
    private lateinit var game: Game
    private var config = GameConfig()
    private var runner: pl.heroicbass.launcher.core.runtime.runners.InstalledRunner? = null
    private var toolOverrides: String? = null
    private var cmd: LaunchCommand? = null
    private var error: Exception? = null
    private var runtimeEnv: Map<String, String> = emptyMap()

    @Given("środowisko imagefs dla karty AMD z dźwiękiem")
    fun srodowiskoAmd() {
        val icd = listOf("radeon_icd.x86_64.json", "lvp_icd.x86_64.json").map { "${paths.imageFs}/usr/share/vulkan/icd.d/$it" }
        runtimeEnv = pl.heroicbass.launcher.core.runtime.ImageFsEnv.base(paths.imageFs, icd, pl.heroicbass.launcher.core.runtime.GpuVendor.AMD,
            pl.heroicbass.launcher.core.runtime.PulseAudioSetup.serverAddress(paths.imageFs))
    }

    @Given("imagefs jest w {string}")
    fun imagefs(p: String) { paths = RuntimePaths(imageFs = p, prefixesDir = p.substringBeforeLast('/') + "/prefixes") }

    @Given("zainstalowana gra GOG {string} {string} w {string} z plikiem {string}")
    fun gra(id: String, title: String, dir: String, exe: String) {
        game = Game(id, Store.GOG, title, installed = true, installPath = dir, executable = exe)
    }

    @Given("zainstalowana gra Epic {string} w {string} z plikiem {string}")
    fun graEpic(id: String, dir: String, exe: String) {
        game = Game(id, Store.EPIC, id, installed = true, installPath = dir, executable = exe)
    }

    @When("buduję polecenie uruchomienia z parametrami sklepu {string}")
    fun budujeZeSklepem(args: String) {
        try { cmd = LaunchCommandBuilder(paths).build(game, config, storeArgs = args.split(' ')) } catch (e: Exception) { error = e }
    }

    @Given("gra używa Wine {string} z katalogu {string}")
    fun runner(v: String, wine: String) {
        runner = pl.heroicbass.launcher.core.runtime.runners.InstalledRunner("ge", "GE-Proton", v, wine.substringBefore("/files"), wine)
    }

    @Given("w prefiksie są narzędzia z nadpisaniami {string}")
    fun narzedzia(o: String) { toolOverrides = o }

    @Given("włączam DXVK-NVAPI")
    fun nvapi() { config = config.copy(dxvkNvapi = true) }

    @Given("gra ma zmienne {string} i {string}")
    fun zmienne(a: String, b: String) {
        config = config.copy(extraEnv = linkedMapOf(a.substringBefore('=') to a.substringAfter('='), b.substringBefore('=') to b.substringAfter('=')))
    }

    @Given("gra ma nakładki {string} i {string}")
    fun nakladki(a: String, b: String) {
        fun w(s: String) = pl.heroicbass.launcher.core.runtime.Wrapper(s.substringBefore(' '), s.substringAfter(' ', ""))
        config = config.copy(wrappers = listOf(w(a), w(b)))
    }

    @When("buduję polecenie narzędzia {string}")
    fun narzedzie(tool: String) {
        cmd = LaunchCommandBuilder(paths).buildInPrefix(game, config, listOf(tool), "/tmp")
    }

    @Then("argumenty polecenia to {string}")
    fun argumentyPolecenia(s: String) = assertEquals(s, cmd!!.argv.joinToString(" "))

    @Given("wyłączam DXVK")
    fun bezDxvk() { config = config.copy(dxvk = false) }

    @Given("włączam licznik FPS")
    fun fps() { config = config.copy(showFpsHud = true) }

    @Given("ustawiam wirtualny pulpit {string} i parametry {string}")
    fun pulpit(res: String, args: String) {
        config = config.copy(virtualDesktop = res.ifBlank { null }, launchArgs = args.split(' ').filter(String::isNotBlank))
    }

    @Given("gra nie jest zainstalowana")
    fun niezainstalowana() { game = game.copy(installed = false) }

    @When("buduję polecenie uruchomienia")
    fun buduje() {
        try { cmd = LaunchCommandBuilder(paths, runtimeEnv).build(game, config, runner = runner, toolOverrides = toolOverrides) } catch (e: Exception) { error = e }
    }

    @Then("program to {string}")
    fun program(p: String) = assertEquals(p, cmd!!.argv.first())

    @Then("ostatni argument to {string}")
    fun ostatni(a: String) = assertEquals(a, cmd!!.argv.last())

    @Then("argumenty to {string}")
    fun argumenty(a: String) = assertEquals(a, cmd!!.argv.drop(1).joinToString(" "))

    @Then("zmienna {string} zawiera {string}")
    fun zawiera(k: String, v: String) = assertTrue(cmd!!.env[k].orEmpty().contains(v))

    @Then("zmienna {string} nie zawiera {string}")
    fun niezawiera(k: String, v: String) = assertFalse(cmd!!.env[k].orEmpty().contains(v))

    @Then("zmienna {string} kończy się na {string}")
    fun konczy(k: String, v: String) = assertTrue(cmd!!.env[k].orEmpty().endsWith(v))

    @Then("zmienna {string} ma wartość {string}")
    fun wartosc(k: String, v: String) = assertEquals(v, cmd!!.env[k])

    @Then("katalog roboczy to {string}")
    fun katalog(d: String) = assertEquals(d, cmd!!.workingDir)

    @Then("pojawia się błąd {string}")
    fun blad(fragment: String) = assertTrue("błąd: ${error?.message}", error?.message.orEmpty().contains(fragment))
}

class DiagnosticsSteps {
    private class FakeProbe : SystemProbe {
        override var supportedAbis = listOf("x86_64")
        override val sdkInt = 35
        override var targetSdk = 28
        override var isSystemApp = false
        override val osName = "Bass OS (test)"
        var gpu = false
        var imageFs = false
        var loader = false
        var pulse = false
        val packages = mutableSetOf<String>()
        override fun canAccess(path: String) = gpu && path == SystemDiagnostics.GPU_RENDER_NODE
        override fun isPackageInstalled(pkg: String) = pkg in packages
        override fun imageFsInstalled() = imageFs
        override fun exists(path: String) = loader && path == SystemDiagnostics.SYSTEM_LOADER
        override fun pulseAudioInstalled() = pulse
    }

    private val probe = FakeProbe()
    private var checks: List<Check> = emptyList()
    private fun check(id: String) = checks.first { it.id == id }

    @Given("system z procesorem {string} i targetSdk {int}")
    fun system(abi: String, target: Int) { probe.supportedAbis = listOf(abi); probe.targetSdk = target }

    @Given("dostępem do GPU")
    fun gpu() { probe.gpu = true }

    @Given("zainstalowanym imagefs i Termux:X11")
    fun imagefs() { probe.imageFs = true; probe.pulse = true; probe.packages += SystemDiagnostics.TERMUX_X11_PACKAGE }

    @Given("imagefs bez PulseAudio")
    fun imagefsBezPulse() { probe.imageFs = true; probe.pulse = false }

    @Given("dowiązaniem \\/lib64 w obrazie Bass OS")
    fun lib64() { probe.loader = true }

    @Given("aplikacja jest wbudowana w obraz systemu")
    fun systemowa() { probe.isSystemApp = true }

    @When("uruchamiam diagnostykę")
    fun uruchamiam() { checks = SystemDiagnostics.run(probe) }

    @Then("wszystkie sprawdzenia są OK")
    fun wszystkieOk() = assertTrue(checks.toString(), checks.all { it.status == CheckStatus.OK })

    @Then("sprawdzenie {string} ma status {string}")
    fun status(id: String, s: String) = assertEquals(CheckStatus.valueOf(s), check(id).status)

    @Then("komunikat {string} wspomina {string}")
    fun komunikat(id: String, text: String) = assertTrue(check(id).message.contains(text))

    @Then("można grać")
    fun moznaGrac() = assertTrue(SystemDiagnostics.canPlay(checks))

    @Then("nie można grać")
    fun nieMozna() = assertFalse(SystemDiagnostics.canPlay(checks))
}
