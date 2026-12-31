package nl.vanvrouwerff.iptv.player

import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.data.Channel

/**
 * Picture shape, audio track, subtitles and speed: the general settings, plus what the viewer
 * chose for the item that is playing, which is remembered.
 */
@OptIn(UnstableApi::class)
class TrackSettings(
    private val player: () -> ExoPlayer?,
    private val playing: () -> Channel?,
    /** Series the playing episode belongs to; choices count for all its episodes. */
    private val seriesId: () -> String?,
) {
    /** General player settings, and what was set for single channels, films and series. */
    private var defaults: Defaults? = null
    private val choices = mutableMapOf<String, PlaybackChoice>()

    var aspect by mutableStateOf(AspectMode.FIT)
        private set
    var tracks by mutableStateOf(TracksSnapshot())
        private set
    var speed by mutableStateOf(1f)
        private set

    private class Defaults(
        val aspect: String,
        val audioLanguage: String,
        val subtitleLanguage: String,
        val tunneling: Boolean,
    )

    suspend fun load() {
        val app = IptvApp.get()
        val settings = app.settings
        defaults = Defaults(
            aspect = settings.playerAspect.first(),
            audioLanguage = settings.preferredAudioLanguage.first(),
            subtitleLanguage = settings.preferredSubtitleLanguage.first(),
            tunneling = settings.hardwareAvSync.first(),
        )
        val rows = app.database.channelDao().playbackChoices(app.activeProfileId.value)
        choices.clear()
        rows.forEach { choices[it.itemKey] = PlaybackChoice.of(it) }
    }

    /** What was set for [channel], and for the rest the defaults from Instellingen. */
    fun applyTo(p: ExoPlayer, channel: Channel) {
        val defaults = defaults ?: return
        val choice = choiceFor(channel)
        aspect = choice.aspect
            ?: runCatching { AspectMode.valueOf(defaults.aspect) }.getOrDefault(AspectMode.FIT)
        val subtitles = defaults.subtitleLanguage
        val subtitlesOff = choice.subtitlesOff || (choice.subtitle == null && subtitles == "off")
        val builder = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setPreferredAudioLanguage(choice.audio?.language ?: defaults.audioLanguage.ifBlank { null })
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subtitlesOff)
            .setPreferredTextLanguage(choice.subtitle?.language ?: subtitles.takeIf { it.isNotBlank() && it != "off" })
        (builder as? DefaultTrackSelector.Parameters.Builder)
            ?.setTunnelingEnabled(defaults.tunneling && p.playbackParameters.speed == 1f)
        p.trackSelectionParameters = builder.build()
    }

    /**
     * Language alone, set before the stream starts, can't tell two tracks of the same language
     * apart. Once the tracks are known this picks the exact one.
     */
    fun onTracksChanged(new: Tracks) {
        tracks = TracksSnapshot.from(new)
        val choice = playing()?.let(::choiceFor) ?: return
        choice.audio?.let { restoreTrack(tracks.audioGroups, it) }
        choice.subtitle?.let { restoreTrack(tracks.subtitleGroups, it) }
    }

    fun selectAspect(mode: AspectMode) {
        aspect = mode
        remember { it.copy(aspect = mode) }
    }

    fun selectAudio(trackIndex: Int, groupIndex: Int) {
        val group = tracks.audioGroups.getOrNull(groupIndex) ?: return
        selectTrack(group, trackIndex)
        val picked = TrackChoice.of(tracks.audioGroups.options(), tracks.audioGroups.flatIndex(groupIndex, trackIndex))
        remember { it.copy(audio = picked) }
    }

    fun selectSubtitle(trackIndex: Int?, groupIndex: Int?) {
        if (trackIndex == null || groupIndex == null) {
            // "Uit" — wipe any override on subtitles.
            val p = player() ?: return
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            remember { it.copy(subtitle = null, subtitlesOff = true) }
            return
        }
        val groups = tracks.subtitleGroups
        selectTrack(groups.getOrNull(groupIndex) ?: return, trackIndex)
        val picked = TrackChoice.of(groups.options(), groups.flatIndex(groupIndex, trackIndex))
        remember { it.copy(subtitle = picked, subtitlesOff = false) }
    }

    fun changeSpeed(value: Float) {
        speed = value
        val p = player() ?: return
        p.setPlaybackSpeed(value)
        // Tunneled audio plays at the decoder's own pace and ignores the speed.
        val builder = p.trackSelectionParameters.buildUpon()
        (builder as? DefaultTrackSelector.Parameters.Builder)
            ?.setTunnelingEnabled(defaults?.tunneling == true && value == 1f)
        p.trackSelectionParameters = builder.build()
    }

    private fun selectTrack(group: TrackGroupSummary, trackIndex: Int) {
        val p = player() ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(group.mediaGroup.type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaGroup, trackIndex))
            .build()
    }

    private fun choiceFor(channel: Channel): PlaybackChoice =
        PlaybackChoice.keyOf(channel, seriesId())?.let(choices::get) ?: PlaybackChoice()

    private fun remember(change: (PlaybackChoice) -> PlaybackChoice) {
        val key = playing()?.let { PlaybackChoice.keyOf(it, seriesId()) } ?: return
        val choice = change(choices[key] ?: PlaybackChoice())
        choices[key] = choice
        val app = IptvApp.get()
        val row = choice.toEntity(app.activeProfileId.value, key, System.currentTimeMillis())
        app.appScope.launch { app.database.channelDao().savePlaybackChoice(row) }
    }

    private fun restoreTrack(groups: List<TrackGroupSummary>, choice: TrackChoice) {
        val (group, track) = choice.find(groups.options())?.let(groups::at) ?: return
        val override = player()?.trackSelectionParameters?.overrides?.get(group.mediaGroup)
        // Asked for already: a track this device can't play never becomes the selected one.
        if (group.selectedIndex == track || override?.trackIndices == listOf(track)) return
        selectTrack(group, track)
    }
}
