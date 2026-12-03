package pl.heroicbass.launcher.bdd

import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import pl.heroicbass.launcher.core.runtime.EnvVars
import pl.heroicbass.launcher.core.runtime.LaunchCommand
import pl.heroicbass.launcher.core.runtime.Winetricks

class EnvSteps {
    private var env: Map<String, String> = emptyMap()

    @When("wpisuję zmienne:")
    fun wpisuje(text: String) { env = EnvVars.parse(text) }

    @Then("odczytane zmienne to {string}")
    fun odczytane(s: String) = assertEquals(s, env.entries.joinToString(";") { "${it.key}=${it.value}" })

    @Then("problemy to {string}")
    fun problemy(s: String) = assertEquals(s, EnvVars.validate(env).joinToString(";") { "${it.name}: ${it.message}" })
}

class WinetricksSteps {
    private var cmd: LaunchCommand? = null
    private var error: Exception? = null

    @When("buduję polecenie winetricks {string} dla Wine {string} i prefiksu {string}")
    fun buduje(verbs: String, wine: String, prefix: String) {
        try { cmd = Winetricks.command("/img/usr/bin/bash", "/tools/winetricks", verbs.split(' '), wine, prefix, "/img", "/cache") }
        catch (e: Exception) { error = e }
    }

    @Then("argumenty winetricks to {string}")
    fun argumenty(s: String) = assertEquals(s, cmd!!.argv.joinToString(" "))

    @Then("zmienna winetricks {string} to {string}")
    fun zmienna(k: String, v: String) = assertEquals(v, cmd!!.env[k])

    @Then("winetricks odrzuca komponent {string}")
    fun odrzuca(v: String) = assertTrue("błąd: $error", error is IllegalArgumentException && error!!.message!!.contains(v))

    @Then("z wyjścia winetricks {string} odczytane komponenty to {string}")
    fun lista(out: String, csv: String) = assertEquals(csv, Winetricks.parseInstalled(out.replace("\\n", "\n")).joinToString(","))
}
