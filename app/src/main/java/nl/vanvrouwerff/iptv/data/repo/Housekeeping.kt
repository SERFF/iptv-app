package nl.vanvrouwerff.iptv.data.repo

import nl.vanvrouwerff.iptv.data.catchup.Catchup
import nl.vanvrouwerff.iptv.data.db.ChannelDao

/** Removes what has become useless. Runs in the background, along with the guide refresh. */
class Housekeeping(private val dao: ChannelDao) {

    suspend fun run(now: Long = System.currentTimeMillis()) {
        dropExpiredReplays(now)
        dao.deleteAbandonedProgress(before = now - ABANDONED_AFTER_MS)
        dao.deleteOrphanedEpisodes(before = now - ABANDONED_AFTER_MS)
    }

    /** Positions in replayed programmes that the archive no longer has. */
    private suspend fun dropExpiredReplays(now: Long) {
        val ids = dao.progressIdsStartingWith(Catchup.ID_PREFIX)
        if (ids.isEmpty()) return
        val archiveDays = ids.mapNotNull { Catchup.parseId(it)?.channelId }.distinct().chunked(IDS_PER_QUERY)
            .flatMap { dao.getChannelsByIds(it) }
            .associate { it.id to it.archiveDays }
        Catchup.expired(ids, archiveDays, now).chunked(IDS_PER_QUERY).forEach { dao.deleteProgressOf(it) }
    }

    private companion object {
        const val ABANDONED_AFTER_MS = 365L * 24 * 3_600_000L
        const val IDS_PER_QUERY = 500
    }
}
