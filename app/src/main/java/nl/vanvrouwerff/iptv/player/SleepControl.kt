package nl.vanvrouwerff.iptv.player

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The running sleep timer: fades out the sound and then calls [onDone]. */
class SleepControl(
    private val scope: CoroutineScope,
    private val setVolume: (Float) -> Unit,
    private val onDone: () -> Unit,
) {
    private var endsAt = 0L
    private var job: Job? = null

    var remainingMs by mutableStateOf(0L)
        private set
    var choice by mutableStateOf(0)
        private set

    /** The last minute, in which the viewer is told and any OK keeps the player on. */
    val isAboutToEnd: Boolean get() = remainingMs in 1..SleepTimer.NOTICE_MS

    fun set(minutes: Int) {
        job?.cancel()
        setVolume(1f)
        choice = minutes
        remainingMs = minutes.coerceAtLeast(0) * 60_000L
        if (minutes <= 0) return
        endsAt = SystemClock.elapsedRealtime() + remainingMs
        job = scope.launch {
            while (true) {
                delay(500)
                val left = endsAt - SystemClock.elapsedRealtime()
                remainingMs = left.coerceAtLeast(0L)
                if (left <= 0) {
                    onDone()
                    return@launch
                }
                setVolume(SleepTimer.volume(left))
            }
        }
    }
}
