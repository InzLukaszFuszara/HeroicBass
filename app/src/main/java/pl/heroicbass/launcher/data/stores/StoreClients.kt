package pl.heroicbass.launcher.data.stores

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.heroicbass.launcher.core.auth.AuthCodeParser
import pl.heroicbass.launcher.core.model.AuthTokens
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.Platform
import pl.heroicbass.launcher.core.model.Store
import pl.heroicbass.launcher.data.storage.JsonStorage
import java.io.IOException

interface StoreClient {
    val store: Store
    val loginUrl: String?
    fun isLoggedIn(): Boolean
    fun displayName(): String?
    /** [pasted] – to, co użytkownik wkleił po zalogowaniu w przeglądarce. */
    fun login(pasted: String)
    fun logout()
    fun library(): List<Game>
}

internal val storeJson = Json { ignoreUnknownKeys = true }

internal fun OkHttpClient.getJson(url: String, bearer: String? = null): kotlinx.serialization.json.JsonElement {
    val req = Request.Builder().url(url).apply { bearer?.let { header("Authorization", "Bearer $it") } }.build()
    newCall(req).execute().use { r ->
        if (!r.isSuccessful) throw IOException("HTTP ${r.code} dla $url")
        return storeJson.parseToJsonElement(r.body!!.string())
    }
}

private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull

/**
 * Epic Games – te same endpointy i publiczny identyfikator klienta, co Legendary
 * (backend Heroica). Pobieranie gier z Epic (binarny manifest + chunki) – TODO.
 */
class EpicClient(private val http: OkHttpClient, private val storage: JsonStorage) : StoreClient {
    override val store = Store.EPIC
    override val loginUrl = AuthCodeParser.EPIC_LOGIN_URL

    private val oauth = "https://account-public-service-prod03.ol.epicgames.com/account/api/oauth/token"
    private val basic = Credentials.basic("34a02cf8f4414e29b15921876da36f9a", "daafbccc737745039dffe53d94fc76cf")

    override fun isLoggedIn() = storage.tokens(store) != null
    override fun displayName() = storage.tokens(store)?.displayName

    override fun login(pasted: String) {
        val code = AuthCodeParser.parseEpic(pasted) ?: throw IllegalArgumentException("Nie znaleziono kodu autoryzacji Epic")
        storage.saveTokens(store, token(FormBody.Builder().add("grant_type", "authorization_code").add("code", code).add("token_type", "eg1").build()))
    }

    override fun logout() = storage.saveTokens(store, null)

    private fun token(body: FormBody): AuthTokens {
        val req = Request.Builder().url(oauth).header("Authorization", basic).post(body).build()
        http.newCall(req).execute().use { r ->
            val o = storeJson.parseToJsonElement(r.body!!.string()).jsonObject
            if (!r.isSuccessful) throw IOException(o.str("errorMessage") ?: "Logowanie Epic nie powiodło się (${r.code})")
            return AuthTokens(
                accessToken = o.str("access_token")!!,
                refreshToken = o.str("refresh_token"),
                expiresAt = System.currentTimeMillis() + (o["expires_in"]?.jsonPrimitive?.longOrNull ?: 0) * 1000,
                accountId = o.str("account_id"),
                displayName = o.str("displayName"),
            )
        }
    }

    /** Konto do parametrów uruchomienia gry. */
    fun account(): pl.heroicbass.launcher.core.download.epic.EpicLaunch.Account {
        val t = storage.tokens(store) ?: throw IllegalStateException("Nie zalogowano do Epic")
        return pl.heroicbass.launcher.core.download.epic.EpicLaunch.Account(t.accountId ?: "", t.displayName ?: "")
    }

    /** Aktualne wersje gier ("Live") – jedno zapytanie dla całej biblioteki, jak get_assets w Legendary. */
    fun latestVersions(): Map<String, String> =
        http.getJson("https://launcher-public-service-prod06.ol.epicgames.com/launcher/api/public/assets/Windows?label=Live", validToken())
            .jsonArray.mapNotNull { a ->
                val o = a.jsonObject
                val app = o.str("appName") ?: return@mapNotNull null
                val v = o.str("buildVersion") ?: return@mapNotNull null
                app to v
            }.toMap()

    /** Jednorazowy kod wymiany przekazywany grze jako -AUTH_PASSWORD (jak get_game_token w Legendary). */
    fun exchangeCode(): String =
        http.getJson("https://account-public-service-prod03.ol.epicgames.com/account/api/oauth/exchange", validToken())
            .jsonObject.str("code") ?: throw IOException("Epic nie zwrócił kodu wymiany")

    fun validToken(): String {
        val t = storage.tokens(store) ?: throw IllegalStateException("Nie zalogowano do Epic")
        if (t.expiresAt > System.currentTimeMillis() + 60_000) return t.accessToken
        val fresh = token(FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", t.refreshToken ?: "").add("token_type", "eg1").build())
        storage.saveTokens(store, fresh)
        return fresh.accessToken
    }

    override fun library(): List<Game> {
        val token = validToken()
        val records = mutableListOf<JsonObject>()
        var cursor: String? = null
        do {
            val url = "https://library-service.live.use1a.on.epicgames.com/library/api/public/items?includeMetadata=true" +
                (cursor?.let { "&cursor=$it" } ?: "")
            val page = http.getJson(url, token).jsonObject
            page["records"]?.jsonArray?.forEach { records += it.jsonObject }
            cursor = page["responseMetadata"]?.jsonObject?.str("nextCursor")
        } while (cursor != null)

        return records
            .filter { it.str("namespace") != "ue" && it.str("sandboxType") != "PRIVATE" }
            .mapNotNull { rec ->
                val ns = rec.str("namespace") ?: return@mapNotNull null
                val catalogId = rec.str("catalogItemId") ?: return@mapNotNull null
                val appName = rec.str("appName") ?: catalogId
                val item = runCatching {
                    http.getJson(
                        "https://catalog-public-service-prod06.ol.epicgames.com/catalog/api/shared/namespace/$ns/bulk/items" +
                            "?id=$catalogId&includeDLCDetails=true&includeMainGameDetails=true&country=PL&locale=pl",
                        token,
                    ).jsonObject[catalogId]?.jsonObject
                }.getOrNull()
                if (item?.get("mainGameItem") != null) return@mapNotNull null // DLC
                val cover = (item?.get("keyImages") as? JsonArray)?.map { it.jsonObject }
                    ?.let { imgs -> imgs.firstOrNull { it.str("type") == "DieselGameBoxTall" } ?: imgs.firstOrNull() }
                    ?.str("url")
                val attrs = item?.get("customAttributes") as? JsonObject
                fun attr(name: String) = (attrs?.get(name) as? JsonObject)?.str("value")
                Game(
                    id = appName, store = store, namespace = ns, catalogItemId = catalogId,
                    cloudSaveFolder = attr("CloudSaveFolder"),
                    cloudInclude = attr("CloudIncludeList")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() },
                    cloudExclude = attr("CloudExcludeList")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() },
                    title = item?.str("title") ?: appName,
                    developer = item?.str("developer") ?: "",
                    coverUrl = cover,
                )
            }
    }
}

/** GOG – logowanie i biblioteka; pobieranie: GogDownloader (content-system v2). */
class GogClient(private val http: OkHttpClient, private val storage: JsonStorage) : StoreClient {
    override val store = Store.GOG
    override val loginUrl = AuthCodeParser.GOG_LOGIN_URL
    private val secret = "9d85c43b1482497dbbce61f6e4aa173a433796eeae2ca8c5f6129f2dc4de46d9"

    override fun isLoggedIn() = storage.tokens(store) != null
    override fun displayName() = storage.tokens(store)?.displayName

    override fun login(pasted: String) {
        val code = AuthCodeParser.parseGog(pasted) ?: throw IllegalArgumentException("Nie znaleziono kodu GOG w wklejonym adresie")
        storage.saveTokens(store, token("grant_type=authorization_code&code=$code&redirect_uri=${java.net.URLEncoder.encode(AuthCodeParser.GOG_REDIRECT_URI, "UTF-8")}"))
    }

    override fun logout() = storage.saveTokens(store, null)

    private fun token(params: String): AuthTokens {
        val o = http.getJson("https://auth.gog.com/token?client_id=${AuthCodeParser.GOG_CLIENT_ID}&client_secret=$secret&$params").jsonObject
        return AuthTokens(
            accessToken = o.str("access_token") ?: throw IOException("Logowanie GOG nie powiodło się"),
            refreshToken = o.str("refresh_token"),
            expiresAt = System.currentTimeMillis() + (o["expires_in"]?.jsonPrimitive?.longOrNull ?: 0) * 1000,
            accountId = o.str("user_id"),
        )
    }

    /** Token dla klienta konkretnej gry (chmura zapisów) – refresh tokenem konta, bez nowej sesji. */
    fun gameToken(clientId: String, clientSecret: String): AuthTokens {
        validToken()
        val refresh = storage.tokens(store)?.refreshToken ?: throw IllegalStateException("Brak tokenu GOG")
        val o = http.getJson("https://auth.gog.com/token?client_id=$clientId&client_secret=$clientSecret" +
            "&grant_type=refresh_token&refresh_token=$refresh&without_new_session=1").jsonObject
        return AuthTokens(o.str("access_token") ?: throw IOException("GOG odmówił tokenu gry"), accountId = o.str("user_id"))
    }

    fun validToken(): String {
        val t = storage.tokens(store) ?: throw IllegalStateException("Nie zalogowano do GOG")
        if (t.expiresAt > System.currentTimeMillis() + 60_000) return t.accessToken
        val fresh = token("grant_type=refresh_token&refresh_token=${t.refreshToken}")
        storage.saveTokens(store, fresh)
        return fresh.accessToken
    }

    /** Identyfikatory posiadanych produktów (gry i DLC) – do wyboru DLC w oknie instalacji. */
    fun ownedIds(): Set<String> =
        http.getJson("https://embed.gog.com/user/data/games", validToken()).jsonObject["owned"]?.jsonArray
            ?.map { it.jsonPrimitive.content }?.toSet() ?: emptySet()

    override fun library(): List<Game> {
        val token = validToken()
        val games = mutableListOf<Game>()
        var page = 1
        var total: Int
        do {
            val o = http.getJson("https://embed.gog.com/account/getFilteredProducts?mediaType=1&page=$page", token).jsonObject
            total = o["totalPages"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 1
            o["products"]?.jsonArray?.forEach { p ->
                val po = p.jsonObject
                val image = po.str("image")?.let { "https:$it.jpg" }
                games += Game(
                    id = po.str("id")!!, store = store,
                    title = po.str("title") ?: "?",
                    coverUrl = image,
                    platform = Platform.WINDOWS,
                )
            }
            page++
        } while (page <= total)
        return games
    }
}

/** Amazon Games (Nile) – logowanie przez rejestrację urządzenia z PKCE. Do zrobienia. */
class AmazonClient : StoreClient {
    override val store = Store.AMAZON
    override val loginUrl: String? = null
    override fun isLoggedIn() = false
    override fun displayName(): String? = null
    override fun login(pasted: String) = throw UnsupportedOperationException("Amazon Games nie jest jeszcze obsługiwany")
    override fun logout() {}
    override fun library(): List<Game> = emptyList()
}
