package nl.vanvrouwerff.iptv.data

enum class ContentType { TV, MOVIE, SERIES }

data class Channel(
    val id: String,
    val name: String,
    val logoUrl: String?,
    val groupTitle: String?,
    val streamUrl: String?,
    val epgChannelId: String?,
    val type: ContentType,
    /** Days of catch-up archive the provider keeps for this live channel; 0 = none. */
    val archiveDays: Int = 0,
    /** Out of ten; 0 = unknown. */
    val rating: Float = 0f,
    /** Epoch millis the provider added or last changed this title, else when we first saw it; 0 = unknown. */
    val newSince: Long = 0L,
    /** Address of the archive of a playlist channel, see [nl.vanvrouwerff.iptv.data.catchup.CatchupTemplate]. */
    val catchupUrl: String? = null,
)
