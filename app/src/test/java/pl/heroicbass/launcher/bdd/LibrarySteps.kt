package pl.heroicbass.launcher.bdd

import io.cucumber.datatable.DataTable
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import pl.heroicbass.launcher.core.auth.AuthCodeParser
import pl.heroicbass.launcher.core.library.Library
import pl.heroicbass.launcher.core.library.LibraryFilter
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.Store

class LibrarySteps {
    private val fromStores = mutableMapOf<Store, MutableList<Game>>()
    private val installed = mutableMapOf<String, Game>()
    private var merged: List<Game> = emptyList()
    private var filter = LibraryFilter()
    private val visible get() = Library.filter(merged, filter)

    @Given("sklepy zwracają gry:")
    fun sklepyZwracaja(table: DataTable) {
        table.asMaps().forEach { r ->
            val store = Store.fromLabel(r.getValue("sklep"))
            fromStores.getOrPut(store) { mutableListOf() } += Game(r.getValue("id"), store, r.getValue("tytuł"))
        }
    }

    @Given("gra {string} jest zainstalowana w {string}")
    fun zainstalowana(key: String, path: String) {
        val (store, id) = key.split(':')
        installed[key] = Game(id, Store.valueOf(store), "?", installed = true, installPath = path)
    }

    @When("scalam biblioteki")
    fun scalam() { merged = Library.merge(fromStores.values.toList(), installed) }

    @When("filtruję po sklepie {string}")
    fun filtruje(store: String) { filter = filter.copy(store = Store.fromLabel(store)) }

    @When("szukam {string}")
    fun szukam(q: String) { filter = filter.copy(query = q) }

    @When("pokazuję tylko zainstalowane")
    fun tylkoZainstalowane() { filter = filter.copy(onlyInstalled = true) }

    @Then("biblioteka zawiera gry w kolejności:")
    fun kolejnosc(expected: List<String>) = assertEquals(expected, merged.map { it.title })

    @Then("widzę {int} gry")
    fun widzeIle(n: Int) = assertEquals(n, visible.size)

    @Then("widzę tylko grę {string}")
    fun widzeTylko(title: String) = assertEquals(listOf(title), visible.map { it.title })

    @Then("gra {string} ma katalog {string}")
    fun maKatalog(title: String, path: String) = assertEquals(path, merged.first { it.title == title }.installPath)
}

class LoginSteps {
    private var code: String? = null

    @When("^wklejam dla Epic \"(.*)\"$")
    fun epic(text: String) { code = AuthCodeParser.parseEpic(text) }

    @When("^wklejam dla GOG \"(.*)\"$")
    fun gog(text: String) { code = AuthCodeParser.parseGog(text) }

    @Then("odczytany kod to {string}")
    fun kod(expected: String) = assertEquals(expected, code)

    @Then("kod nie zostaje odczytany")
    fun brak() = assertNull(code)
}
