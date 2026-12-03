package pl.heroicbass.launcher.core.download

import pl.heroicbass.launcher.core.model.Store

enum class DownloadState { QUEUED, DOWNLOADING, PAUSED, DONE, FAILED, CANCELLED }

data class DownloadTask(
    val gameKey: String,
    val store: Store,
    val title: String,
    val totalBytes: Long,
    val downloadedBytes: Long = 0,
    val state: DownloadState = DownloadState.QUEUED,
    val error: String? = null,
) {
    val progressPercent: Int
        get() = if (totalBytes <= 0) 0 else ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
}

/**
 * Kolejka pobierania: zawsze co najwyżej jedno aktywne pobieranie, reszta czeka
 * w kolejności dodania (jak "Download Manager" w Heroicu).
 * Czysta maszyna stanów bez wątków – wykonawca (DownloadExecutor) tylko ją wywołuje.
 */
class DownloadQueue {
    private val tasks = mutableListOf<DownloadTask>()
    private val listeners = mutableListOf<(List<DownloadTask>) -> Unit>()

    val all: List<DownloadTask> get() = tasks.toList()
    val active: DownloadTask? get() = tasks.firstOrNull { it.state == DownloadState.DOWNLOADING }
    val waiting: List<DownloadTask> get() = tasks.filter { it.state == DownloadState.QUEUED }

    fun addListener(l: (List<DownloadTask>) -> Unit) { listeners += l }

    fun get(key: String): DownloadTask? = tasks.firstOrNull { it.gameKey == key }

    /** Dodaje grę; zwraca false, jeśli już jest w kolejce i nie zakończyła się. */
    @Synchronized
    fun enqueue(task: DownloadTask): Boolean {
        val existing = get(task.gameKey)
        if (existing != null && existing.state !in FINISHED) return false
        if (existing != null) tasks.remove(existing)
        tasks += task.copy(state = DownloadState.QUEUED, downloadedBytes = 0, error = null)
        startNextIfIdle()
        return true
    }

    @Synchronized
    fun reportProgress(key: String, downloadedBytes: Long) = update(key) {
        if (it.state != DownloadState.DOWNLOADING) it
        else it.copy(downloadedBytes = downloadedBytes.coerceAtMost(it.totalBytes.takeIf { t -> t > 0 } ?: downloadedBytes))
    }

    /** Ustawia dokładny rozmiar, gdy znany jest dopiero po pobraniu manifestu. */
    @Synchronized
    fun setTotal(key: String, totalBytes: Long) = update(key) { it.copy(totalBytes = totalBytes) }

    @Synchronized
    fun complete(key: String) {
        update(key) { it.copy(state = DownloadState.DONE, downloadedBytes = it.totalBytes) }
        startNextIfIdle()
    }

    @Synchronized
    fun fail(key: String, message: String) {
        update(key) { it.copy(state = DownloadState.FAILED, error = message) }
        startNextIfIdle()
    }

    /** Wstrzymuje grę; jeśli była aktywna, rusza następna z kolejki. */
    @Synchronized
    fun pause(key: String) {
        update(key) {
            if (it.state == DownloadState.DOWNLOADING || it.state == DownloadState.QUEUED) it.copy(state = DownloadState.PAUSED) else it
        }
        startNextIfIdle()
    }

    /** Wznowiona gra wraca na koniec kolejki, zachowując pobrane bajty. */
    @Synchronized
    fun resume(key: String) {
        val t = get(key) ?: return
        if (t.state != DownloadState.PAUSED) return
        tasks.remove(t)
        tasks += t.copy(state = DownloadState.QUEUED)
        startNextIfIdle()
    }

    @Synchronized
    fun cancel(key: String) {
        update(key) { if (it.state in FINISHED) it else it.copy(state = DownloadState.CANCELLED) }
        startNextIfIdle()
    }

    @Synchronized
    fun clearFinished() {
        tasks.removeAll { it.state in FINISHED }
        notifyListeners()
    }

    private fun startNextIfIdle() {
        if (active == null) {
            val next = tasks.indexOfFirst { it.state == DownloadState.QUEUED }
            if (next >= 0) tasks[next] = tasks[next].copy(state = DownloadState.DOWNLOADING)
        }
        notifyListeners()
    }

    private fun update(key: String, f: (DownloadTask) -> DownloadTask) {
        val i = tasks.indexOfFirst { it.gameKey == key }
        if (i >= 0) tasks[i] = f(tasks[i])
        notifyListeners()
    }

    private fun notifyListeners() {
        val snapshot = all
        listeners.forEach { it(snapshot) }
    }

    companion object {
        val FINISHED = setOf(DownloadState.DONE, DownloadState.FAILED, DownloadState.CANCELLED)
    }
}
