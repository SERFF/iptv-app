package nl.vanvrouwerff.iptv.player

import android.app.Activity
import android.os.SystemClock
import android.util.Log
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Finds out the frame rate of the stream and puts the display in the mode that suits it. */
@OptIn(UnstableApi::class)
class DisplayFrameRate(
    private val activity: Activity,
    private val scope: CoroutineScope,
    private val player: () -> ExoPlayer?,
) {
    var enabled = true
    private val probe = FrameRateProbe()
    private var job: Job? = null

    /** For a new stream. */
    fun reset() {
        probe.reset()
        job?.cancel()
    }

    /** Called on the playback thread for every frame. */
    fun onFrame(presentationTimeUs: Long) {
        probe.add(presentationTimeUs)?.let { fps ->
            activity.runOnUiThread {
                Log.i(TAG, "Measured frame rate: $fps fps")
                match(fps)
            }
        }
    }

    fun onFormat(frameRate: Float) {
        if (frameRate > 0f) match(frameRate) else probe.reset()
    }

    /** Fallback when neither the container nor the frame callbacks give a frame rate (tunneled TS). */
    fun measure() {
        if (!enabled || probe.hasReported()) return
        job?.cancel()
        val p = player() ?: return
        job = scope.launch {
            delay(SETTLE_MS)
            val c0 = p.videoDecoderCounters?.renderedOutputBufferCount ?: return@launch
            val t0 = SystemClock.elapsedRealtime()
            delay(WINDOW_MS)
            if (player() !== p || !p.isPlaying || probe.hasReported()) return@launch
            val c1 = p.videoDecoderCounters?.renderedOutputBufferCount ?: return@launch
            val seconds = (SystemClock.elapsedRealtime() - t0) / 1000f
            val measured = (c1 - c0) / seconds
            val fps = FrameRateProbe.snap(measured) ?: return@launch
            probe.markReported()
            Log.i(TAG, "Measured frame rate: $measured → $fps fps")
            match(fps)
        }
    }

    private fun match(fps: Float) {
        if (!enabled) return
        val window = activity.window
        val display = window.decorView.display ?: return
        fun toMode(m: Display.Mode) = FrameRateMatcher.Mode(m.modeId, m.physicalWidth, m.physicalHeight, m.refreshRate)
        val target = FrameRateMatcher.pick(
            fps = fps,
            current = toMode(display.mode),
            available = display.supportedModes.map(::toMode),
        ) ?: return
        if (window.attributes.preferredDisplayModeId == target.id) return
        Log.i(TAG, "Frame rate $fps fps: switching display to ${target.width}x${target.height}@${target.refreshRate}")
        window.attributes = window.attributes.also { it.preferredDisplayModeId = target.id }
    }

    /** Back to the mode the device itself chose. */
    fun restoreDisplay() {
        val window = activity.window
        if (window.attributes.preferredDisplayModeId != 0) {
            window.attributes = window.attributes.also { it.preferredDisplayModeId = 0 }
        }
    }

    private companion object {
        const val TAG = "PlayerActivity"
        const val SETTLE_MS = 2_500L
        const val WINDOW_MS = 2_000L
    }
}
