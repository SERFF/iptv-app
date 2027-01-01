package nl.vanvrouwerff.iptv.player

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodecList
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory

private const val TAG = "PlayerActivity"

/** Media3 waits for 2.5 and 5 seconds; less makes zapping feel like television. */
private const val BUFFER_FOR_PLAYBACK_MS = 1_000
private const val BUFFER_AFTER_REBUFFER_MS = 2_000

/** Loading without a single new byte for this long counts as failed. Media3 itself waits ten minutes. */
internal const val STUCK_LOADING_MS = 20_000

/** A player set up for IPTV streams. [extractors] holds the flags for broadcast streams, [source] gets the bytes. */
@OptIn(UnstableApi::class)
internal fun buildPlayer(
    context: Context,
    extractors: DefaultExtractorsFactory,
    source: DataSource.Factory,
    sound: AudioProcessor,
): ExoPlayer {
    // Route audio through the media stream, enable decoder fallback (many IPTV
    // streams carry AC-3/E-AC-3 audio that the primary MediaCodec on the Formuler
    // refuses — the fallback decoder then picks it up instead of silently dropping
    // the audio track). `handleAudioFocus = true` makes ExoPlayer request focus so
    // the Formuler's AudioManager actually unmutes our output stream.
    val audioAttributes = AudioAttributes.Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .setUsage(C.USAGE_MEDIA)
        .build()
    val renderersFactory = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioOutputPlaybackParams: Boolean,
        ): AudioSink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioProcessors(arrayOf(sound))
            .build()
    }
        .setEnableDecoderFallback(true)
    // Both `setExceedAudioConstraintsIfNecessary` and
    // `setExceedRendererCapabilitiesIfNecessary` live on DefaultTrackSelector.Parameters,
    // not on the plain TrackSelectionParameters builder returned by buildUpon(). The TS
    // flags + `.setEnableDecoderFallback(true)` above already handle the main IPTV
    // failure mode (Formuler decoder reporting "unsupported" for AC-3/DTS), so we leave
    // the selector at defaults rather than switching to DefaultTrackSelector.
    return ExoPlayer.Builder(context, renderersFactory)
        .setMediaSourceFactory(DefaultMediaSourceFactory(source, extractors))
        .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
        // A provider can keep the connection open and send nothing; that is no error by itself.
        .setStuckBufferingDetectionTimeoutMs(STUCK_LOADING_MS)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
                    DefaultLoadControl.DEFAULT_MAX_BUFFER_MS,
                    BUFFER_FOR_PLAYBACK_MS,
                    BUFFER_AFTER_REBUFFER_MS,
                )
                .build(),
        )
        .build()
}

/**
 * Dump what the current audio output can accept (PCM? AC-3 passthrough? E-AC-3? DTS?)
 * plus every audio decoder MediaCodec exposes, so we can tell the difference between
 * "codec decoder is missing" and "HDMI passthrough is disabled" when a track reports
 * `supported=false`.
 */
@OptIn(UnstableApi::class)
internal fun logAudioCapabilities(context: Context) {
    runCatching {
        val caps = AudioCapabilities.getCapabilities(context)
        val encodings = listOf(
            AudioFormat.ENCODING_PCM_16BIT to "PCM_16",
            AudioFormat.ENCODING_AC3 to "AC3",
            AudioFormat.ENCODING_E_AC3 to "E_AC3",
            AudioFormat.ENCODING_E_AC3_JOC to "E_AC3_JOC",
            AudioFormat.ENCODING_DTS to "DTS",
            AudioFormat.ENCODING_DTS_HD to "DTS_HD",
            AudioFormat.ENCODING_DOLBY_TRUEHD to "TRUEHD",
        )
        val supported = encodings.filter { (enc, _) -> caps.supportsEncoding(enc) }
            .joinToString(", ") { it.second }
        Log.i(
            TAG,
            "AudioCapabilities: maxChannelCount=${caps.maxChannelCount} encodings=[$supported]",
        )
    }.onFailure { Log.w(TAG, "AudioCapabilities query failed", it) }

    runCatching {
        val mcl = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val audioDecoders = mcl.codecInfos
            .asSequence()
            .filter { !it.isEncoder }
            .flatMap { info ->
                info.supportedTypes.asSequence().filter { it.startsWith("audio/") }
                    .map { "${info.name}→$it" }
            }
            .toList()
        Log.i(TAG, "audio decoders (${audioDecoders.size}):")
        audioDecoders.forEach { Log.i(TAG, "  $it") }
    }.onFailure { Log.w(TAG, "MediaCodecList query failed", it) }
}

/**
 * Diagnostic: dump the audio track summary so we can see in logcat which codec / channel-count was
 * picked (or skipped). Filter by tag `PlayerActivity` — e.g. `adb logcat | grep PlayerActivity`.
 */
@OptIn(UnstableApi::class)
internal fun logAudioTracks(tracks: Tracks) {
    val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    if (audio.isEmpty()) {
        Log.w(TAG, "onTracksChanged: stream has NO audio tracks")
        return
    }
    audio.forEachIndexed { gi, g ->
        (0 until g.length).forEach { ti ->
            val f = g.getTrackFormat(ti)
            val selected = g.isTrackSelected(ti)
            val supported = g.isTrackSupported(ti)
            Log.i(
                TAG,
                "audio g=$gi t=$ti sampleMime=${f.sampleMimeType} " +
                    "containerMime=${f.containerMimeType} codec=${f.codecs} " +
                    "ch=${f.channelCount} sr=${f.sampleRate} " +
                    "lang=${f.language} selected=$selected supported=$supported",
            )
        }
    }
}
