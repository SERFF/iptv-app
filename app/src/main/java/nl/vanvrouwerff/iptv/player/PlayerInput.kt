package nl.vanvrouwerff.iptv.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Adds up the steps while a seek key is held, so the stream jumps once instead of at every repeat. */
internal class SeekGesture {

    /** Where the player will go once the key is released; null when nobody is seeking. */
    var targetMs by mutableStateOf<Long?>(null)
        private set

    fun add(deltaMs: Long, positionMs: Long, durationMs: Long) {
        val end = durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
        targetMs = ((targetMs ?: positionMs) + deltaMs).coerceIn(0L, end)
    }

    /** Ends the gesture and returns where to jump to, once. */
    fun release(): Long? = targetMs.also { targetMs = null }
}

/** The place in the list [delta] further; live TV goes round, a season stops at its ends. */
internal fun stepIndex(from: Int, delta: Int, size: Int, wraps: Boolean): Int? = when {
    size == 0 -> null
    wraps -> Math.floorMod(from + delta, size)
    else -> (from + delta).takeIf { it in 0 until size }
}

/** Index of channel number [number] (counted from 1), or null when there is no such channel. */
internal fun indexOfNumber(number: Int, size: Int): Int? = (number - 1).takeIf { it in 0 until size }
