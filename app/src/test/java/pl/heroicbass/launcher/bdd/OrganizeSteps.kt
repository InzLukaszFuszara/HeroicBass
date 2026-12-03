package pl.heroicbass.launcher.bdd

import io.cucumber.datatable.DataTable
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import pl.heroicbass.launcher.core.console.ComboDetector
import pl.heroicbass.launcher.core.console.ConsoleAction
import pl.heroicbass.launcher.core.console.ConsoleNav
import pl.heroicbass.launcher.core.console.ConsoleState
import pl.heroicbass.launcher.core.console.ControllerLayout
import pl.heroicbass.launcher.core.console.Controllers
import pl.heroicbass.launcher.core.console.PadButton
import pl.heroicbass.launcher.core.console.ShelfRow
import pl.heroicbass.launcher.core.console.StickRepeater
import pl.heroicbass.launcher.core.library.CategoryException
import pl.heroicbass.launcher.core.library.Collections
import pl.heroicbass.launcher.core.library.LibraryPrefs
import pl.heroicbass.launcher.core.library.Shelf
import pl.heroicbass.launcher.core.library.SortOrder
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.Store

class OrganizeSteps {
    private var games = emptyList<Game>()
    private var prefs = LibraryPrefs()
    private var error: String? = null

    private fun titles(list: List<Game>) = list.joinToString(",") { it.title }

    @Given("w bibliotece są gry:")
    fun gry(t: DataTable) {
        games = t.asMaps().map {
            val (store, id) = it.getValue("klucz").split(':')
            Game(id, Store.valueOf(store), it.getValue("tytuł"), installed = it.getValue("zainstalowana") == "tak")
        }
    }

    @When("oznaczam {string} jako ulubioną")
    fun ulubiona(k: String) { prefs = Collections.toggleFavourite(prefs, k) }

    @When("ukrywam {string}")
    fun ukryj(k: String) { prefs = Collections.toggleHidden(prefs, k) }

    @When("dodaję kategorię {string}")
    fun kategoria(n: String) { prefs = Collections.addCategory(prefs, n) }

    @When("próbuję dodać kategorię {string}")
    fun probuje(n: String) { try { prefs = Collections.addCategory(prefs, n) } catch (e: CategoryException) { error = e.message } }

    @When("dodaję {string} do kategorii {string}")
    fun doKategorii(k: String, c: String) { prefs = Collections.setInCategory(prefs, c, k, true) }

    @When("zmieniam nazwę kategorii {string} na {string}")
    fun zmien(o: String, n: String) { prefs = Collections.renameCategory(prefs, o, n) }

    @When("usuwam kategorię {string}")
    fun usun(n: String) { prefs = Collections.deleteCategory(prefs, n) }

    @When("porządkuję ustawienia dla gier {string}")
    fun prune(csv: String) { prefs = Collections.prune(prefs, csv.split(',').toSet()) }

    @Given("limit ostatnio granych to {int}")
    fun limit(n: Int) { prefs = prefs.copy(maxRecent = n) }

    @When("gram w {string} od {long} do {long}")
    fun gram(k: String, a: Long, b: Long) { prefs = Collections.recordSession(prefs, k, a, b) }

    @Then("biblioteka posortowana {string} to {string}")
    fun posortowana(o: String, csv: String) = assertEquals(csv, titles(Collections.sort(prefs, games, SortOrder.valueOf(o))))

    private fun shelfOf(name: String) = when (name) {
        "Ulubione" -> Shelf.Favourites; "Bez kategorii" -> Shelf.Uncategorized; "Wszystkie" -> Shelf.All; else -> Shelf.Category(name)
    }

    @Then("półka {string} zawiera {string}")
    fun polka(name: String, csv: String) =
        assertEquals(csv, titles(Collections.sort(prefs, Collections.shelf(prefs, games, shelfOf(name)), SortOrder.TITLE)))

    @Then("widoczne gry to {string}")
    fun widoczne(csv: String) = assertEquals(csv, titles(Collections.sort(prefs, Collections.visible(prefs, games, false), SortOrder.TITLE)))

    @Then("po włączeniu ukrytych widoczne są {int} gry")
    fun ukryte(n: Int) = assertEquals(n, Collections.visible(prefs, games, true).size)

    @Then("gra {string} należy do kategorii {string}")
    fun nalezy(k: String, c: String) = assertEquals(listOf(c), Collections.categoriesOf(prefs, k))

    @Then("kategorie to {string}")
    fun kategorie(csv: String) = assertEquals(csv, prefs.categories.keys.joinToString(","))

    @Then("pojawia się błąd kategorii {string}")
    fun blad(t: String) = assertTrue("błąd: $error", error.orEmpty().contains(t))

    @Then("ostatnio grane to {string}")
    fun ostatnio(csv: String) = assertEquals(csv, titles(Collections.recentGames(prefs, games)))

    @Then("czas gry {string} to {string} w {int} sesjach")
    fun czas(k: String, t: String, n: Int) {
        val st = prefs.playtime.getValue(k)
        assertEquals(t, Collections.formatPlaytime(st.totalSeconds)); assertEquals(n, st.sessions)
    }

    @Then("{long} sekund to {string}")
    fun format(s: Long, t: String) = assertEquals(t, Collections.formatPlaytime(s))
}

class ConsoleSteps {
    private var state = ConsoleState(emptyList())
    private var action: ConsoleAction = ConsoleAction.None
    private var swap: Boolean? = null
    private val stick = StickRepeater()
    private val combo = ComboDetector()

    private fun rows(t: DataTable) = t.asMaps().map { ShelfRow(it.getValue("półka"), it.getValue("gry").split(',')) }

    @Given("półki konsoli to:")
    fun polki(t: DataTable) { state = ConsoleState(rows(t)) }

    @When("półki zmieniają się na:")
    fun zmiana(t: DataTable) { state = ConsoleNav.refresh(state, rows(t)) }

    @Given("zamiana przycisków jest wyłączona")
    fun bezZamiany() { swap = false }

    @When("naciskam {string}")
    fun naciskam(b: String) { press(b, ControllerLayout.XBOX) }

    @When("naciskam {string} na padzie {string}")
    fun naciskamNa(b: String, l: String) = press(b, ControllerLayout.valueOf(l))

    private fun press(b: String, l: ControllerLayout) {
        val (s, a) = ConsoleNav.press(state, PadButton.valueOf(b), Controllers.swapConfirm(l, swap))
        state = s; action = a
    }

    @Then("fokus jest na {string}")
    fun fokus(k: String) = assertEquals(k, state.focusedKey)

    @Then("akcja to uruchomienie {string}")
    fun uruchomienie(k: String) = assertEquals(ConsoleAction.Launch(k), action)

    @Then("akcja to przełączenie ulubionej {string}")
    fun ulubiona(k: String) = assertEquals(ConsoleAction.ToggleFavourite(k), action)

    @Then("akcja to wyjście z trybu konsoli")
    fun wyjscie() = assertEquals(ConsoleAction.Exit, action)

    @Then("akcja to powrót")
    fun powrot() = assertEquals(ConsoleAction.Back, action)

    @Then("otwarte są szczegóły {string}")
    fun szczegoly(k: String) { assertEquals(ConsoleAction.Details(k), action); assertTrue(state.detailsOpen) }

    @Then("szczegóły są zamknięte")
    fun zamkniete() = assertFalse(state.detailsOpen)

    @Then("pad producenta {int} o produkcie {int} i nazwie {string} to {string} z przyciskiem {string}")
    fun pad(v: Int, p: Int, name: String, layout: String, label: String) {
        val l = Controllers.detect(v, p, name)
        assertEquals(layout, l.name); assertEquals(label, Controllers.actionLabel(l))
    }

    // regex zamiast {float}: w scenariuszach po polsku Cucumber czyta przecinek jako separator dziesiętny
    @Then("^gałka \\(([-0-9.]+), ([-0-9.]+)\\) w chwili (\\d+) nie daje kierunku$")
    fun brak(x: String, y: String, t: String) = assertNull(stick.feed(x.toFloat(), y.toFloat(), t.toLong()))

    @Then("^gałka \\(([-0-9.]+), ([-0-9.]+)\\) w chwili (\\d+) daje \"(\\w+)\"$")
    fun daje(x: String, y: String, t: String, d: String) = assertEquals(d, stick.feed(x.toFloat(), y.toFloat(), t.toLong())?.name)

    @Then("wciśnięcie {string} nie uruchamia skrótu")
    fun nie(b: String) = assertFalse(combo.onDown(PadButton.valueOf(b)))

    @Then("wciśnięcie {string} uruchamia skrót")
    fun tak(b: String) = assertTrue(combo.onDown(PadButton.valueOf(b)))

    @Then("ponowne wciśnięcie {string} nie uruchamia skrótu")
    fun ponownie(b: String) = assertFalse(combo.onDown(PadButton.valueOf(b)))

    @Then("po puszczeniu {string} i wciśnięciu go znów skrót działa")
    fun znow(b: String) { combo.onUp(PadButton.valueOf(b)); assertTrue(combo.onDown(PadButton.valueOf(b))) }
}
