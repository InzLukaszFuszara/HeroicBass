package pl.heroicbass.launcher.core.auth

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLDecoder

/**
 * Logowanie bez WebView: użytkownik otwiera stronę logowania w przeglądarce,
 * a potem wkleja to, co dostał (JSON z Epic, adres URL z GOG albo sam kod).
 */
object AuthCodeParser {

    const val EPIC_LOGIN_URL =
        "https://www.epicgames.com/id/login?redirectUrl=" +
            "https%3A%2F%2Fwww.epicgames.com%2Fid%2Fapi%2Fredirect%3FclientId%3D34a02cf8f4414e29b15921876da36f9a%26responseType%3Dcode"

    const val GOG_REDIRECT_URI = "https://embed.gog.com/on_login_success?origin=client"
    const val GOG_CLIENT_ID = "46899977096215655"
    const val GOG_LOGIN_URL =
        "https://auth.gog.com/auth?client_id=$GOG_CLIENT_ID" +
            "&redirect_uri=https%3A%2F%2Fembed.gog.com%2Fon_login_success%3Forigin%3Dclient" +
            "&response_type=code&layout=client2"

    private val json = Json { ignoreUnknownKeys = true }
    private val hex32 = Regex("^[0-9a-fA-F]{32}$")

    /** Zwraca kod autoryzacyjny Epic albo null, jeśli wklejony tekst go nie zawiera. */
    fun parseEpic(input: String): String? {
        val t = input.trim()
        if (t.isEmpty()) return null
        if (t.startsWith("{")) {
            val obj = runCatching { json.parseToJsonElement(t) as JsonObject }.getOrNull() ?: return null
            obj["authorizationCode"]?.jsonPrimitive?.content
                ?.takeIf { it.isNotBlank() && it != "null" }
                ?.let { return it }
            obj["redirectUrl"]?.jsonPrimitive?.content?.let { return queryParam(it, "code") }
            return null
        }
        if (t.startsWith("http")) return queryParam(t, "code")
        return t.takeIf { hex32.matches(it) }
    }

    /** Zwraca kod GOG z adresu on_login_success?...&code=XYZ albo z samego kodu. */
    fun parseGog(input: String): String? {
        val t = input.trim()
        if (t.isEmpty()) return null
        if (t.startsWith("http")) return queryParam(t, "code")
        return t.takeIf { it.length >= 20 && it.none(Char::isWhitespace) && !it.contains('/') }
    }

    private fun queryParam(url: String, name: String): String? {
        val query = url.substringAfter('?', "").substringBefore('#')
        return query.split('&')
            .map { it.split('=', limit = 2) }
            .firstOrNull { it.size == 2 && it[0] == name }
            ?.get(1)
            ?.let { URLDecoder.decode(it, "UTF-8") }
            ?.takeIf { it.isNotBlank() }
    }
}
