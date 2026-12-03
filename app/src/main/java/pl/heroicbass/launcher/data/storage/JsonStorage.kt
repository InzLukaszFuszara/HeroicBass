package pl.heroicbass.launcher.data.storage

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import pl.heroicbass.launcher.core.model.AuthTokens
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.GameConfig
import pl.heroicbass.launcher.core.model.Store
import pl.heroicbass.launcher.core.install.FileIndex
import pl.heroicbass.launcher.core.library.LibraryPrefs
import pl.heroicbass.launcher.core.runtime.runners.InstalledRunner
import pl.heroicbass.launcher.core.security.PlainTokenCipher
import pl.heroicbass.launcher.core.security.TokenCipher
import java.io.File

/** Proste trwałe dane w plikach JSON w katalogu prywatnym aplikacji. */
class JsonStorage(
    private val dir: File,
    /** Szyfr pliku tokenów (w aplikacji: klucz z Android Keystore). */
    private val tokenCipher: TokenCipher = PlainTokenCipher,
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    init { dir.mkdirs() }

    private fun file(name: String) = File(dir, name)

    private fun <T> readMap(name: String, valueSer: kotlinx.serialization.KSerializer<T>): Map<String, T> =
        runCatching { json.decodeFromString(MapSerializer(String.serializer(), valueSer), file(name).readText()) }
            .getOrDefault(emptyMap())

    private fun <T> writeMap(name: String, valueSer: kotlinx.serialization.KSerializer<T>, map: Map<String, T>) {
        val tmp = file("$name.tmp")
        tmp.writeText(json.encodeToString(MapSerializer(String.serializer(), valueSer), map))
        tmp.renameTo(file(name))
    }

    // --- tokeny (zaszyfrowane; stary jawny plik z 0.7 jest przepisywany przy pierwszym odczycie) ---
    private val tokenSer = MapSerializer(String.serializer(), AuthTokens.serializer())

    private fun readTokens(): Map<String, AuthTokens> {
        val f = file("tokens.json")
        if (!f.isFile) return emptyMap()
        val stored = f.readText()
        return runCatching {
            val map = json.decodeFromString(tokenSer, if (tokenCipher.isEncrypted(stored)) tokenCipher.decrypt(stored) else stored)
            if (!tokenCipher.isEncrypted(stored)) writeTokens(map) // migracja
            map
        }.getOrDefault(emptyMap()) // nieczytelny (np. klucz usunięty) = trzeba zalogować się ponownie
    }

    private fun writeTokens(map: Map<String, AuthTokens>) {
        val tmp = file("tokens.json.tmp")
        tmp.writeText(tokenCipher.encrypt(json.encodeToString(tokenSer, map)))
        tmp.renameTo(file("tokens.json"))
    }

    @Synchronized fun tokens(store: Store): AuthTokens? = readTokens()[store.name]
    @Synchronized fun saveTokens(store: Store, t: AuthTokens?) {
        val m = readTokens().toMutableMap()
        if (t == null) m.remove(store.name) else m[store.name] = t
        writeTokens(m)
    }

    /** Surowa zawartość pliku tokenów – do testów szyfrowania. */
    @Synchronized fun rawTokensFile(): String? = file("tokens.json").takeIf { it.isFile }?.readText()

    // --- biblioteka (pamięć podręczna) ---
    @Synchronized fun cachedLibrary(): Map<String, Game> = readMap("library.json", Game.serializer())
    @Synchronized fun saveLibrary(games: List<Game>) = writeMap("library.json", Game.serializer(), games.associateBy { it.key })

    // --- zainstalowane gry ---
    @Synchronized fun installed(): Map<String, Game> = readMap("installed.json", Game.serializer())
    @Synchronized fun markInstalled(game: Game) {
        val m = installed().toMutableMap(); m[game.key] = game.copy(installed = true)
        writeMap("installed.json", Game.serializer(), m)
    }
    @Synchronized fun markUninstalled(key: String) {
        val m = installed().toMutableMap(); m.remove(key)
        writeMap("installed.json", Game.serializer(), m)
    }

    // --- ustawienia aplikacji (klucz -> tekst) ---
    @Synchronized fun setting(key: String): String? = readMap("settings.json", String.serializer())[key]
    @Synchronized fun saveSetting(key: String, value: String?) {
        val m = readMap("settings.json", String.serializer()).toMutableMap()
        if (value == null) m.remove(key) else m[key] = value
        writeMap("settings.json", String.serializer(), m)
    }

    // --- zainstalowane wersje Wine ---
    @Synchronized fun runners(): List<InstalledRunner> = readMap("runners.json", InstalledRunner.serializer()).values.sortedBy { it.label + it.version }
    @Synchronized fun saveRunner(r: InstalledRunner) {
        val m = readMap("runners.json", InstalledRunner.serializer()).toMutableMap(); m[r.id] = r
        writeMap("runners.json", InstalledRunner.serializer(), m)
    }
    @Synchronized fun removeRunner(id: String) {
        val m = readMap("runners.json", InstalledRunner.serializer()).toMutableMap(); m.remove(id)
        writeMap("runners.json", InstalledRunner.serializer(), m)
    }

    // --- indeks zainstalowanych plików (weryfikacja, aktualizacje) ---
    private val compact = Json { ignoreUnknownKeys = true }
    private fun indexFile(key: String) = File(File(dir, "index").apply { mkdirs() }, key.replace(':', '_') + ".json")
    @Synchronized fun fileIndex(key: String): FileIndex? =
        runCatching { compact.decodeFromString(FileIndex.serializer(), indexFile(key).readText()) }.getOrNull()
    @Synchronized fun saveFileIndex(key: String, index: FileIndex?) {
        if (index == null) { indexFile(key).delete(); return }
        indexFile(key).writeText(compact.encodeToString(FileIndex.serializer(), index))
    }

    // --- ulubione, ukryte, kategorie, ostatnio grane, czas gry ---
    @Synchronized fun libraryPrefs(): LibraryPrefs =
        runCatching { json.decodeFromString(LibraryPrefs.serializer(), file("library-prefs.json").readText()) }.getOrDefault(LibraryPrefs())
    @Synchronized fun saveLibraryPrefs(p: LibraryPrefs) {
        val tmp = file("library-prefs.json.tmp"); tmp.writeText(json.encodeToString(LibraryPrefs.serializer(), p)); tmp.renameTo(file("library-prefs.json"))
    }
    @Synchronized fun updateLibraryPrefs(f: (LibraryPrefs) -> LibraryPrefs): LibraryPrefs = f(libraryPrefs()).also(::saveLibraryPrefs)

    // --- ustawienia gier ---
    @Synchronized fun config(key: String): GameConfig = readMap("configs.json", GameConfig.serializer())[key] ?: GameConfig()
    @Synchronized fun saveConfig(key: String, c: GameConfig) {
        val m = readMap("configs.json", GameConfig.serializer()).toMutableMap(); m[key] = c
        writeMap("configs.json", GameConfig.serializer(), m)
    }
}
