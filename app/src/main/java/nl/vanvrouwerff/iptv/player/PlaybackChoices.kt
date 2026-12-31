package nl.vanvrouwerff.iptv.player

import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.catchup.Catchup
import nl.vanvrouwerff.iptv.data.db.PlaybackChoiceEntity

/** One selectable audio or subtitle track, as far as needed to find it again another time. */
data class TrackOption(val language: String?, val label: String?)

/**
 * A track the viewer picked. Streams number their tracks anew every time, so a track is found
 * back by language and name; its place in the list only decides when those say nothing.
 */
data class TrackChoice(val index: Int, val language: String?, val label: String?) {

    /** Place of this choice among [options], or null when the stream has nothing like it. */
    fun find(options: List<TrackOption>): Int? {
        if (language == null && label == null) {
            return index.takeIf { options.getOrNull(it) == TrackOption(null, null) }
        }
        val exact = options.indices.filter { options[it] == TrackOption(language, label) }
        if (exact.isNotEmpty()) return if (index in exact) index else exact.first()
        if (language == null) return null
        return options.indexOfFirst { it.language == language }.takeIf { it >= 0 }
    }

    fun store(): String = listOf(index.toString(), language.orEmpty(), label.orEmpty()).joinToString("|")

    companion object {
        fun of(options: List<TrackOption>, index: Int): TrackChoice? =
            options.getOrNull(index)?.let { TrackChoice(index, it.language, it.label) }

        fun parse(stored: String?): TrackChoice? {
            val parts = stored?.split("|", limit = 3)?.takeIf { it.size == 3 } ?: return null
            val index = parts[0].toIntOrNull() ?: return null
            return TrackChoice(index, parts[1].ifEmpty { null }, parts[2].ifEmpty { null })
        }
    }
}

/** What the viewer set for one channel, film or series; null = follow the general settings. */
data class PlaybackChoice(
    val aspect: AspectMode? = null,
    val audio: TrackChoice? = null,
    val subtitle: TrackChoice? = null,
    val subtitlesOff: Boolean = false,
) {
    fun toEntity(profileId: String, itemKey: String, now: Long) = PlaybackChoiceEntity(
        profileId = profileId,
        itemKey = itemKey,
        aspect = aspect?.name,
        audio = audio?.store(),
        subtitle = if (subtitlesOff) OFF else subtitle?.store(),
        updatedAt = now,
    )

    companion object {
        private const val OFF = "off"

        fun of(row: PlaybackChoiceEntity) = PlaybackChoice(
            aspect = AspectMode.entries.firstOrNull { it.name == row.aspect },
            audio = TrackChoice.parse(row.audio),
            subtitle = TrackChoice.parse(row.subtitle),
            subtitlesOff = row.subtitle == OFF,
        )

        /**
         * What a choice made while watching [channel] belongs to: the whole series for an
         * episode, the channel itself for a programme that is replayed. Null = not remembered.
         */
        fun keyOf(channel: Channel, seriesChannelId: String?): String? = when {
            Catchup.isCatchupId(channel.id) -> Catchup.parseId(channel.id)?.channelId
            channel.type == ContentType.SERIES -> seriesChannelId
            else -> channel.id
        }
    }
}
