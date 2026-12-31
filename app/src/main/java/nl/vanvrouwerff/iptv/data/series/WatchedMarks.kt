package nl.vanvrouwerff.iptv.data.series

import nl.vanvrouwerff.iptv.data.db.ChannelDao
import nl.vanvrouwerff.iptv.data.db.WatchProgressEntity
import nl.vanvrouwerff.iptv.ui.seriesdetail.Episode

/** Marks episodes as seen or not seen by hand. */
class WatchedMarks(private val dao: ChannelDao, private val nextUp: NextUp) {

    suspend fun markWatched(profileId: String, episodes: List<Episode>) {
        val last = episodes.lastOrNull() ?: return
        val ids = episodes.map { it.id }
        val existing = ids.chunked(QUERY_CHUNK).flatMap { dao.progressForIds(profileId, it) }.associateBy { it.channelId }
        dao.saveAllProgress(watchedProgress(profileId, episodes, existing, System.currentTimeMillis()))
        // A series that was in "Verder kijken" stays there, with the episode after the marked ones.
        val known = ids.firstNotNullOfOrNull { dao.getWatchedEpisode(profileId, it) } ?: return
        if (dao.getWatchedEpisode(profileId, last.id) == null) {
            dao.rememberEpisode(
                known.copy(
                    episodeId = last.id,
                    seasonNumber = last.seasonNumber,
                    episodeNumber = last.episodeNumber,
                    episodeTitle = last.title,
                    streamUrl = last.streamUrl,
                    coverUrl = last.coverUrl ?: known.coverUrl,
                    durationSecs = last.durationSecs,
                ),
            )
        }
        nextUp.offerAfter(profileId, last.id)
    }

    suspend fun markUnwatched(profileId: String, episodes: List<Episode>) {
        episodes.map { it.id }.chunked(QUERY_CHUNK).forEach { dao.clearProgressFor(profileId, it) }
    }

    companion object {
        private const val QUERY_CHUNK = 500

        /**
         * Progress at the very end of each episode. The times go up one by one: the latest decides
         * what plays next, and that must follow the last episode of the list.
         */
        internal fun watchedProgress(
            profileId: String,
            episodes: List<Episode>,
            existing: Map<String, WatchProgressEntity>,
            now: Long,
        ): List<WatchProgressEntity> = episodes.mapIndexed { i, episode ->
            val duration = existing[episode.id]?.durationMs?.takeIf { it > 0 }
                ?: (episode.durationSecs * 1000).takeIf { it > 0 }
                ?: 1L
            WatchProgressEntity(profileId, episode.id, duration, duration, now - episodes.lastIndex + i)
        }
    }
}
