package io.github.greencz.pipflick.offline

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** How far a download is, 0 to 1, by its id. Only while the app runs. */
class DownloadProgress {
    private val parts = MutableStateFlow<Map<Long, Float>>(emptyMap())
    val all: StateFlow<Map<Long, Float>> get() = parts

    fun report(id: Long, done: Long, total: Long) {
        if (total <= 0) return
        val part = (done.toFloat() / total).coerceIn(0f, 1f)
        val before = parts.value[id]
        if (before == null || part < before || part - before >= STEP) parts.update { it + (id to part) }
    }

    fun end(id: Long) = parts.update { it - id }

    private companion object {
        const val STEP = 0.005f
    }
}
