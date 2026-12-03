package pl.heroicbass.launcher.core.download.epic

/**
 * Parametry, których gry Epic oczekują od launchera (tak jak EGL / Legendary
 * get_launch_parameters): kod wymiany zamiast hasła, nazwa aplikacji, konto, język.
 */
object EpicLaunch {
    data class Account(val accountId: String, val displayName: String)

    fun parameters(
        appName: String,
        namespace: String,
        account: Account,
        exchangeCode: String?,
        language: String = "pl",
        manifestLaunchCommand: String = "",
        deploymentId: String? = null,
        ownershipTokenPath: String? = null,
    ): List<String> = buildList {
        addAll(splitArgs(manifestLaunchCommand))
        add("-AUTH_LOGIN=unused")
        // Bez sieci (tryb offline) Legendary przekazuje pusty kod – wiele gier wtedy działa.
        add("-AUTH_PASSWORD=${exchangeCode ?: ""}")
        add("-AUTH_TYPE=exchangecode")
        add("-epicapp=$appName")
        add("-epicenv=Prod")
        ownershipTokenPath?.let { add("-epicovt=$it") }
        add("-EpicPortal")
        add("-epicusername=${account.displayName}")
        add("-epicuserid=${account.accountId}")
        add("-epiclocale=$language")
        add("-epicsandboxid=$namespace")
        deploymentId?.let { add("-epicdeploymentid=$it") }
    }

    /** Proste dzielenie jak shlex(posix=False): spacje rozdzielają, cudzysłowy grupują. */
    fun splitArgs(s: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quoted = false
        var has = false
        for (ch in s) {
            when {
                ch == '"' -> { quoted = !quoted; has = true }
                ch.isWhitespace() && !quoted -> { if (has) { out += cur.toString(); cur.clear(); has = false } }
                else -> { cur.append(ch); has = true }
            }
        }
        if (has) out += cur.toString()
        return out
    }
}
