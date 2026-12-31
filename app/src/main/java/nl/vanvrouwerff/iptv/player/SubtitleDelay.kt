package nl.vanvrouwerff.iptv.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.text.Cue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Holds back subtitles for a time the viewer chooses. */
class SubtitleDelay(
    private val scope: CoroutineScope,
    /** Null while there is no player. */
    private val positionMs: () -> Long?,
    private val currentCues: () -> List<Cue>,
) {
    // Buffered subtitle cues so we can render them with a user-controlled delay. Each entry
    // remembers WHEN the cue was received so changing the delay slider takes effect without
    // flushing the queue — the release check is `receivedAtMs + delay <= currentPos`.
    private data class DelayedCue(val receivedAtMs: Long, val cues: List<Cue>)
    private val queue = ArrayDeque<DelayedCue>()
    private var job: Job? = null

    var delayMs by mutableStateOf(0L)
        private set
    var displayed by mutableStateOf<List<Cue>>(emptyList())
        private set

    fun onCues(cues: List<Cue>) {
        if (delayMs <= 0L) {
            displayed = cues
            return
        }
        val pos = positionMs() ?: return
        synchronized(queue) { queue.addLast(DelayedCue(pos, cues)) }
        if (job?.isActive != true) start()
    }

    fun set(ms: Long) {
        val clamped = ms.coerceIn(0L, MAX_DELAY_MS)
        delayMs = clamped
        if (clamped > 0L && job?.isActive != true) start()
        if (clamped == 0L) {
            synchronized(queue) { queue.clear() }
            displayed = currentCues()
        }
    }

    /** Queued cues belong to the old stream's timeline and would mis-fire on a new one. */
    fun clear() {
        synchronized(queue) { queue.clear() }
        displayed = emptyList()
    }

    fun stop() {
        job?.cancel()
        job = null
        clear()
    }

    private fun start() {
        job?.cancel()
        job = scope.launch {
            while (isActive && delayMs > 0L) {
                delay(50L)
                val pos = positionMs() ?: continue
                var latest: List<Cue>? = null
                synchronized(queue) {
                    while (queue.isNotEmpty() && queue.first().receivedAtMs + delayMs <= pos) {
                        latest = queue.removeFirst().cues
                    }
                }
                latest?.let { displayed = it }
            }
        }
    }

    private companion object {
        const val MAX_DELAY_MS = 10_000L
    }
}
