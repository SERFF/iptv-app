package nl.vanvrouwerff.iptv.player

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

private const val MAX_CHANNELS = 8

/** The mixer refuses a channel count it has no table for, so every possible one passes through. */
private const val MAX_UNTOUCHED = 24
private const val STEREO = 2
private const val HALF_POWER = 0.707f

/** With this much loaded, still waiting is not the provider's fault. */
private const val ENOUGH_LOADED_MS = 3_000L

/**
 * Some boxes can't open a sound output for 7.1, and a player without sound output never starts.
 * Surround sound is left alone until that happens; from then on it is mixed down to stereo.
 * Sound the television decodes itself (Dolby, DTS) does not pass through here.
 */
@OptIn(UnstableApi::class)
internal class StereoFallback : StereoDecision() {
    private val mixer = ChannelMixingAudioProcessor().apply {
        for (n in 1..MAX_UNTOUCHED) putChannelMixingMatrix(ChannelMixingMatrix.createForConstantGain(n, n))
    }
    val processor: AudioProcessor = CountingProcessor(mixer, ::onDecoded)

    override fun mixToStereo(channels: Int) {
        mixer.putChannelMixingMatrix(ChannelMixingMatrix(channels, STEREO, stereoMix(channels)))
    }
}

/** Decides when to mix; apart from the mixer itself. */
internal abstract class StereoDecision {
    /** From now on sound with this many channels goes to stereo. */
    protected abstract fun mixToStereo(channels: Int)

    /** What really came out of the decoder. The file itself can be wrong, or not say. */
    @Volatile
    var decodedChannels = 0
        private set

    /** Sound with this many channels, or more, goes to stereo. */
    private var mixedFrom = Int.MAX_VALUE

    /** Set when mixing began in this session and not yet proven to help. */
    private var unproven = false

    /** Outputs overlap for a moment when one replaces the other, hence a count. */
    private var outputs = 0
    val hasOutput: Boolean get() = outputs > 0

    fun onDecoded(channels: Int) {
        decodedChannels = channels
    }

    fun onOutputOpened() {
        outputs++
    }

    fun onOutputClosed() {
        outputs = (outputs - 1).coerceAtLeast(0)
    }

    /** A new player starts without outputs. */
    fun onNewPlayer() {
        outputs = 0
        decodedChannels = 0
    }

    /** True when starting again in stereo is worth a try: not tried yet, and there is something to mix. */
    fun tryStereo(channels: Int = decodedChannels): Boolean {
        if (hasOutput || channels !in STEREO + 1..MAX_CHANNELS || channels >= mixedFrom) return false
        mixFrom(channels)
        unproven = true
        return true
    }

    /**
     * The channel count this television refused while stereo did open, so that the next title can
     * start in stereo at once. Only the first time; null while there is nothing to remember.
     */
    fun provenRefusal(): Int? {
        if (!unproven || !hasOutput || decodedChannels < mixedFrom) return null
        unproven = false
        return mixedFrom
    }

    /** Start in stereo at once from this many channels; refused here before. */
    fun startFrom(channels: Int) {
        if (channels in STEREO + 1..MAX_CHANNELS && channels < mixedFrom) mixFrom(channels)
    }

    private fun mixFrom(channels: Int) {
        mixedFrom = channels
        for (n in channels..MAX_CHANNELS) mixToStereo(n)
    }
}

/** Passes everything on to [mixer] and tells how many channels come in. */
@OptIn(UnstableApi::class)
private class CountingProcessor(private val mixer: AudioProcessor, private val onChannels: (Int) -> Unit) : AudioProcessor {
    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        onChannels(inputAudioFormat.channelCount)
        return mixer.configure(inputAudioFormat)
    }

    override fun getDurationAfterProcessorApplied(durationUs: Long) = mixer.getDurationAfterProcessorApplied(durationUs)
    override fun isActive() = mixer.isActive
    override fun queueInput(inputBuffer: ByteBuffer) = mixer.queueInput(inputBuffer)
    override fun queueEndOfStream() = mixer.queueEndOfStream()
    override fun getOutput(): ByteBuffer = mixer.output
    override fun isEnded() = mixer.isEnded
    override fun flush(streamMetadata: AudioProcessor.StreamMetadata) = mixer.flush(streamMetadata)
    override fun reset() = mixer.reset()
}

/** Loading stands still although there is plenty to play: no sound output opened. */
internal fun waitsForSound(hasAudio: Boolean, hasOutput: Boolean, loadedMs: Long): Boolean =
    hasAudio && !hasOutput && loadedMs >= ENOUGH_LOADED_MS

internal fun isSoundOutputError(@PlaybackException.ErrorCode code: Int): Boolean =
    code == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED

/**
 * Left and right share per input channel, in the order Android decodes them. The bass channel is
 * left out, as is usual. Everything is 3 dB softer, so loud scenes don't distort.
 */
internal fun stereoMix(channels: Int): FloatArray {
    val left = floatArrayOf(1f, 0f)
    val right = floatArrayOf(0f, 1f)
    val center = floatArrayOf(HALF_POWER, HALF_POWER)
    val bass = floatArrayOf(0f, 0f)
    val sideLeft = floatArrayOf(HALF_POWER, 0f)
    val sideRight = floatArrayOf(0f, HALF_POWER)
    val backCenter = floatArrayOf(HALF_POWER / 2, HALF_POWER / 2)
    val order = when (channels) {
        3 -> listOf(left, right, center)
        4 -> listOf(left, right, sideLeft, sideRight)
        5 -> listOf(left, right, center, sideLeft, sideRight)
        6 -> listOf(left, right, center, bass, sideLeft, sideRight)
        7 -> listOf(left, right, center, bass, sideLeft, sideRight, backCenter)
        8 -> listOf(left, right, center, bass, sideLeft, sideRight, sideLeft, sideRight)
        else -> throw IllegalArgumentException("no stereo mix for $channels channels")
    }
    return order.flatMap { it.toList() }.map { it * HALF_POWER }.toFloatArray()
}
