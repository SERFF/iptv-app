package nl.vanvrouwerff.iptv.player

import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioCapabilities

/**
 * Remembers that this television refused sound with [channels] channels while stereo did open, so
 * the next title doesn't have to fail first. It only counts for the same [output], and not
 * forever: another receiver or an update may well accept it.
 */
internal data class SoundRefusal(val channels: Int, val output: String, val atMs: Long) {
    fun holds(currentOutput: String, nowMs: Long): Boolean =
        output == currentOutput && nowMs - atMs in 0 until KEPT_MS

    fun encode() = "$channels|$atMs|$output"

    companion object {
        private const val KEPT_MS = 14L * 24 * 60 * 60 * 1000

        fun decode(text: String?): SoundRefusal? {
            val parts = text?.split('|', limit = 3)?.takeIf { it.size == 3 } ?: return null
            return SoundRefusal(parts[0].toIntOrNull() ?: return null, parts[2], parts[1].toLongOrNull() ?: return null)
        }
    }
}

/** What sound goes out through: the system version and what the connected television says it can do. */
@OptIn(UnstableApi::class)
internal fun soundOutputId(context: Context): String? =
    runCatching { "${Build.FINGERPRINT}|${AudioCapabilities.getCapabilities(context)}" }.getOrNull()
