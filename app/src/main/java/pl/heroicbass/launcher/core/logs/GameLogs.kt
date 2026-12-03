package pl.heroicbass.launcher.core.logs

import pl.heroicbass.launcher.core.runtime.LaunchCommand
import java.io.File
import java.io.RandomAccessFile

data class LogEntry(val name: String, val path: String, val sizeBytes: Long, val modified: Long, val kind: LogKind)

enum class LogKind(val label: String) { GAME("Gra"), SETUP("Pierwsze uruchomienie"), AUDIO("Dźwięk"), APP("Aplikacja") }

/**
 * Logi gier i aplikacji: lista, ogon pliku do podglądu, kopia do udostępnienia
 * bez sekretów (kod wymiany Epic, tokeny) – log trafia potem np. na GitHub Issues.
 */
object GameLogs {
    private val SECRETS = listOf(
        Regex("(-AUTH_PASSWORD=)\\S+"),
        Regex("(?i)(\"?(?:access_token|refresh_token|exchange_code|authorization_code|password)\"?\\s*[:=]\\s*\"?)[^\"\\s&,}]+"),
        Regex("(?i)(Bearer\\s+)[A-Za-z0-9._~+/=-]+"),
        Regex("(?i)(eg1~)[A-Za-z0-9._~+/=-]+"),
    )

    fun redact(text: String): String = SECRETS.fold(text) { acc, r -> r.replace(acc) { it.groupValues[1] + "***" } }

    fun kindOf(name: String): LogKind = when {
        name.endsWith("-setup.log") -> LogKind.SETUP
        name.startsWith("pulse") -> LogKind.AUDIO
        name.startsWith("app") -> LogKind.APP
        else -> LogKind.GAME
    }

    fun list(dir: File): List<LogEntry> =
        (dir.listFiles { f -> f.isFile && f.name.endsWith(".log") } ?: emptyArray())
            .map { LogEntry(it.name, it.absolutePath, it.length(), it.lastModified(), kindOf(it.name)) }
            .sortedByDescending { it.modified }

    /** Ostatnie [maxBytes] bajtów (od początku pełnej linii), bez sekretów. */
    fun tail(file: File, maxBytes: Int = 256 * 1024): String {
        if (!file.isFile) return ""
        RandomAccessFile(file, "r").use { f ->
            val start = (f.length() - maxBytes).coerceAtLeast(0)
            val buf = ByteArray((f.length() - start).toInt())
            f.seek(start); f.readFully(buf)
            var text = buf.toString(Charsets.UTF_8)
            if (start > 0) text = text.substringAfter('\n', text)
            return redact(text)
        }
    }

    /** Kopia do udostępnienia (oryginał zostaje nietknięty). */
    fun exportRedacted(file: File, target: File): File {
        target.parentFile?.mkdirs()
        target.bufferedWriter().use { out -> file.useLines { lines -> lines.forEach { out.write(redact(it)); out.newLine() } } }
        return target
    }

    /** Nagłówek logu: polecenie i najważniejsze zmienne – też bez sekretów. */
    fun header(title: String, cmd: LaunchCommand, extra: List<String> = emptyList()): String = buildString {
        appendLine("=== Heroic dla Bass OS: $title ===")
        extra.forEach { appendLine(it) }
        appendLine("Katalog: ${cmd.workingDir}")
        appendLine("Polecenie: " + redact(cmd.argv.joinToString(" ") { if (it.contains(' ')) "\"$it\"" else it }))
        val shown = listOf("WINEPREFIX", "WINEDLLOVERRIDES", "VK_DRIVER_FILES", "PULSE_SERVER", "DXVK_HUD", "LD_LIBRARY_PATH")
        shown.forEach { k -> cmd.env[k]?.let { appendLine("$k=$it") } }
        appendLine("===")
    }

    /** Usuwa najstarsze logi ponad limit (domyślnie 50 plików). */
    fun prune(dir: File, keep: Int = 50): Int {
        val old = list(dir).drop(keep)
        old.forEach { File(it.path).delete() }
        return old.size
    }
}
