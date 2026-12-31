package nl.vanvrouwerff.iptv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.db.ProgrammeEntity

enum class AspectMode { FIT, FILL, ZOOM }

data class BannerInfo(
    val channel: Channel,
    val now: ProgrammeEntity?,
    val next: ProgrammeEntity?,
    val channelNumber: Int?,
)

/**
 * Live state for the "Volgende aflevering"-overlay. Populated during the last
 * [NEXT_EPISODE_WINDOW_MS] of a series episode when the queue has another episode
 * waiting; the overlay counts down and the player auto-advances on zero.
 */
data class NextEpisodeInfo(
    val nextName: String,
    val secondsRemaining: Int,
)

data class ErrorState(
    val channelName: String,
    val message: String,
    /** Technical code for support, shown small. */
    val detail: String?,
    val canSkip: Boolean,
    /** The same channel in another quality, to try instead. */
    val alternative: Channel? = null,
)

data class StatsSnapshot(
    val resolution: String,
    val bitrate: String,
    val codec: String,
    val bufferMs: Long,
    val droppedFrames: Int,
)

/**
 * Flattened view of the current Tracks object so the Compose layer doesn't have to reach
 * into Media3 types. Only audio + subtitle rows are listed — the video renderer picks
 * adaptively and we don't want to expose that knob.
 */
@OptIn(UnstableApi::class)
data class TracksSnapshot(
    val audioGroups: List<TrackGroupSummary> = emptyList(),
    val subtitleGroups: List<TrackGroupSummary> = emptyList(),
    val subtitlesEnabled: Boolean = false,
) {
    companion object {
        fun from(tracks: Tracks): TracksSnapshot {
            val audio = mutableListOf<TrackGroupSummary>()
            val subs = mutableListOf<TrackGroupSummary>()
            var subsEnabled = false
            tracks.groups.forEach { group ->
                val formats = (0 until group.length).map { i -> group.getTrackFormat(i) }
                val summary = TrackGroupSummary(
                    mediaGroup = group.mediaTrackGroup,
                    formats = formats,
                    selectedIndex = (0 until group.length).firstOrNull { group.isTrackSelected(it) },
                )
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> audio.add(summary)
                    C.TRACK_TYPE_TEXT -> {
                        subs.add(summary)
                        if (summary.selectedIndex != null) subsEnabled = true
                    }
                    else -> Unit
                }
            }
            return TracksSnapshot(
                audioGroups = audio,
                subtitleGroups = subs,
                subtitlesEnabled = subsEnabled,
            )
        }
    }
}

@OptIn(UnstableApi::class)
data class TrackGroupSummary(
    val mediaGroup: TrackGroup,
    val formats: List<Format>,
    val selectedIndex: Int?,
)

/** All tracks of these groups in one list, the way [TrackChoice] counts them. */
internal fun List<TrackGroupSummary>.options(): List<TrackOption> =
    flatMap { group -> group.formats.map { TrackOption(it.language, it.label) } }

internal fun List<TrackGroupSummary>.flatIndex(groupIndex: Int, trackIndex: Int): Int =
    take(groupIndex).sumOf { it.formats.size } + trackIndex

internal fun List<TrackGroupSummary>.at(flatIndex: Int): Pair<TrackGroupSummary, Int>? {
    var left = flatIndex
    forEach { group ->
        if (left < group.formats.size) return group to left
        left -= group.formats.size
    }
    return null
}
