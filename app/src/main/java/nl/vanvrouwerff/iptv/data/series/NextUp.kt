package nl.vanvrouwerff.iptv.data.series

import kotlinx.coroutines.flow.first
import nl.vanvrouwerff.iptv.data.db.ChannelDao
import nl.vanvrouwerff.iptv.data.db.WatchProgressEntity
import nl.vanvrouwerff.iptv.data.db.WatchedEpisodeEntity
import nl.vanvrouwerff.iptv.data.settings.SettingsStore
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import nl.vanvrouwerff.iptv.ui.seriesdetail.Episode

/** Keeps a series in "Verder kijken" after an episode is finished, by putting the next one there. */
class NextUp(
    private val dao: ChannelDao,
    private val settings: SettingsStore,
    private val series: SeriesRepository,
) {
    suspend fun offerAfter(profileId: String, episodeId: String) {
        val watched = dao.getWatchedEpisode(profileId, episodeId) ?: return
        val source = settings.sourceConfig.first() as? SourceConfig.Xtream ?: return
        val info = series.load(watched.seriesChannelId.removePrefix("xt-series:"), source)
        val next = episodeAfter(info.seasons.flatMap { it.episodes }, episodeId) ?: return
        val now = System.currentTimeMillis()
        dao.offerEpisode(
            WatchedEpisodeEntity(
                profileId = profileId,
                episodeId = next.id,
                seriesChannelId = watched.seriesChannelId,
                seriesName = watched.seriesName,
                seasonNumber = next.seasonNumber,
                episodeNumber = next.episodeNumber,
                episodeTitle = next.title,
                streamUrl = next.streamUrl,
                coverUrl = next.coverUrl ?: watched.coverUrl,
                durationSecs = next.durationSecs,
                firstWatchedAt = now,
            ),
            WatchProgressEntity(
                profileId = profileId,
                channelId = next.id,
                positionMs = NOT_STARTED_MS,
                durationMs = (next.durationSecs * 1000).coerceAtLeast(MIN_DURATION_MS),
                updatedAt = now,
            ),
        )
    }

    companion object {
        /** "Verder kijken" only lists items with a position above zero. */
        private const val NOT_STARTED_MS = 1L
        private const val MIN_DURATION_MS = 60_000L

        internal fun episodeAfter(episodes: List<Episode>, id: String): Episode? {
            val index = episodes.indexOfFirst { it.id == id }
            return if (index < 0) null else episodes.getOrNull(index + 1)
        }
    }
}
