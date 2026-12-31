package nl.vanvrouwerff.iptv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ChannelDao {

    @Query("SELECT * FROM channels ORDER BY sortIndex ASC")
    fun observeChannels(): Flow<List<ChannelEntity>>

    // "+type" keeps SQLite off the type index: that made it sort tens of thousands of whole rows
    // in memory, and again for every 2 MB it read. Walking the sortIndex index needs no sort.
    @Query("SELECT * FROM channels WHERE +type = :type ORDER BY sortIndex ASC LIMIT :limit")
    fun observeChannelsByType(type: String, limit: Int): Flow<List<ChannelEntity>>

    @Query(
        "SELECT * FROM channels WHERE type = :type AND groupTitle IN (:groups) " +
            "ORDER BY sortIndex ASC LIMIT :limit",
    )
    fun observeChannelsInGroups(type: String, groups: List<String>, limit: Int): Flow<List<ChannelEntity>>

    @Query("SELECT COUNT(*) FROM channels")
    fun observeChannelCount(): Flow<Int>

    @Query(
        "SELECT * FROM channels WHERE type = :type AND name LIKE '%' || :query || '%' " +
            "ESCAPE '\\' COLLATE NOCASE ORDER BY sortIndex ASC LIMIT :limit",
    )
    fun searchChannels(type: String, query: String, limit: Int): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels ORDER BY sortIndex ASC")
    suspend fun allChannels(): List<ChannelEntity>

    /** Lightweight projection for the in-memory, accent-insensitive search index. */
    @Query("SELECT id, name, type, groupTitle FROM channels ORDER BY sortIndex ASC")
    suspend fun searchIndexRows(): List<SearchIndexRow>

    @Query("SELECT * FROM channels WHERE id IN (:ids)")
    suspend fun getChannelsByIds(ids: List<String>): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE +type = :type AND streamUrl IS NOT NULL ORDER BY sortIndex ASC")
    suspend fun playableByType(type: String): List<ChannelEntity>

    @Query(
        "SELECT * FROM channels WHERE type = :type AND groupTitle = :groupTitle " +
            "AND streamUrl IS NOT NULL ORDER BY sortIndex ASC",
    )
    suspend fun playableByGroup(type: String, groupTitle: String): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE groupTitle IS NULL AND type = :type AND streamUrl IS NOT NULL ORDER BY sortIndex ASC")
    suspend fun playableUncategorized(type: String): List<ChannelEntity>

    @Query(
        "SELECT rowid AS rowId, id, name, groupTitle FROM channels " +
            "WHERE rowid > :after AND +type = :type ORDER BY rowid LIMIT :limit",
    )
    suspend fun titlePage(type: String, after: Long, limit: Int): List<TitleRow>

    @Query("SELECT * FROM categories ORDER BY sortIndex ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    /** Every group title present for a type, in catalogue order. NULL = uncategorised. */
    @Query(
        "SELECT groupTitle FROM channels WHERE type = :type " +
            "GROUP BY groupTitle ORDER BY MIN(sortIndex) ASC",
    )
    fun observeGroupTitlesByType(type: String): Flow<List<String?>>

    @Query("SELECT * FROM channels WHERE type = :type AND groupTitle = :groupTitle ORDER BY sortIndex ASC")
    fun observeByTypeAndGroup(type: String, groupTitle: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE type = :type AND groupTitle IS NULL ORDER BY sortIndex ASC")
    fun observeByTypeUncategorized(type: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM categories WHERE type = :type ORDER BY sortIndex ASC")
    fun observeCategoriesByType(type: String): Flow<List<CategoryEntity>>

    @Query("DELETE FROM categories WHERE type NOT IN (:keepTypes)")
    suspend fun clearCategories(keepTypes: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<ChannelEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<CategoryEntity>)

    @Query("SELECT DISTINCT type FROM channels")
    suspend fun storedTypes(): List<String>

    /**
     * Channels added in the past [windowMs] milliseconds, sorted newest-first, capped to
     * [limit] rows. Drives the "Nieuw in je catalogus" rail on the home screen.
     */
    @Query(
        "SELECT * FROM channels WHERE addedAt > :cutoff AND type = :type " +
            "AND (streamUrl IS NOT NULL OR type = 'SERIES') " +
            "ORDER BY addedAt DESC LIMIT :limit",
    )
    fun observeRecentlyAdded(type: String, cutoff: Long, limit: Int = 30): Flow<List<ChannelEntity>>

    @Query(
        "SELECT * FROM channels WHERE addedAt > :cutoff AND type = :type AND groupTitle IN (:groups) " +
            "AND (streamUrl IS NOT NULL OR type = 'SERIES') " +
            "ORDER BY addedAt DESC LIMIT :limit",
    )
    fun observeRecentlyAddedInGroups(
        type: String,
        groups: List<String>,
        cutoff: Long,
        limit: Int,
    ): Flow<List<ChannelEntity>>

    /** Catalogue rows in no particular order, a page at a time: all of it at once is too much to hold. */
    @Query("SELECT rowid AS rowId, * FROM channels WHERE rowid > :after ORDER BY rowid LIMIT :limit")
    suspend fun channelPage(after: Long, limit: Int): List<StoredChannelRow>

    @Query("DELETE FROM channels WHERE id IN (:ids)")
    suspend fun deleteChannels(ids: List<String>)

    @Query("SELECT * FROM categories")
    suspend fun allCategories(): List<CategoryEntity>

    /**
     * Brings the catalogue up to date, writing only what differs. Rows of [keepTypes] are left
     * alone (nothing usable came in for them). With [newSource] nothing counts as "new": it is a
     * different catalogue, not an update.
     */
    @Transaction
    suspend fun replaceAll(
        channels: List<ChannelEntity>,
        categories: List<CategoryEntity>,
        keepTypes: List<String> = emptyList(),
        newSource: Boolean = false,
    ): CatalogueDiff {
        val builder = CatalogueDiff.Builder(channels, keepTypes, newSource)
        var after = Long.MIN_VALUE
        while (true) {
            val page = channelPage(after, PAGE)
            if (page.isEmpty()) break
            page.forEach { builder.stored(it.channel) }
            after = page.last().rowId
        }
        val diff = builder.build(now = System.currentTimeMillis())
        diff.remove.chunked(PAGE).forEach { deleteChannels(it) }
        // Chunked: one giant list makes Room bind everything up front, which is measurable
        // memory pressure on the Formuler. Still one transaction, so observers fire once.
        diff.write.chunked(1000).forEach { insertChannels(it) }

        if (allCategories().filterTo(HashSet()) { it.type !in keepTypes } != categories.toHashSet()) {
            clearCategories(keepTypes)
            insertCategories(categories)
        }
        return diff
    }

    @Query("SELECT id, streamUrl AS url FROM channels WHERE streamUrl LIKE 'http%' AND id > :after ORDER BY id LIMIT :limit")
    suspend fun wholeAddresses(after: String, limit: Int): List<StoredAddress>

    @Query("UPDATE channels SET streamUrl = :url WHERE id = :id")
    suspend fun setAddress(id: String, url: String)

    @Query("SELECT DISTINCT episodeId AS id, streamUrl AS url FROM watched_episodes WHERE streamUrl LIKE 'http%'")
    suspend fun wholeEpisodeAddresses(): List<StoredAddress>

    @Query("UPDATE watched_episodes SET streamUrl = :hidden WHERE episodeId = :id AND streamUrl = :whole")
    suspend fun setEpisodeAddress(id: String, whole: String, hidden: String)

    /** Puts every stored address through [hide]; returns how many that changed. */
    @Transaction
    suspend fun hideLogins(hide: (String) -> String): Int {
        var changed = 0
        var after = ""
        while (true) {
            val page = wholeAddresses(after, PAGE)
            if (page.isEmpty()) break
            page.forEach { row ->
                val hidden = hide(row.url)
                if (hidden != row.url) { setAddress(row.id, hidden); changed++ }
            }
            after = page.last().id
        }
        wholeEpisodeAddresses().forEach { row ->
            val hidden = hide(row.url)
            if (hidden != row.url) { setEpisodeAddress(row.id, row.url, hidden); changed++ }
        }
        return changed
    }

    /** Favourite ids in the user's chosen order. */
    @Query("SELECT channelId FROM favorites WHERE profileId = :profileId ORDER BY position ASC, addedAt ASC")
    fun observeFavoriteIds(profileId: String): Flow<List<String>>

    @Query("SELECT * FROM favorites WHERE profileId = :profileId ORDER BY position ASC, addedAt ASC")
    suspend fun favoritesOrdered(profileId: String): List<FavoriteEntity>

    @Query("UPDATE favorites SET position = :position WHERE profileId = :profileId AND channelId = :id")
    suspend fun setFavoritePosition(profileId: String, id: String, position: Long)

    /** Swap a favourite with its neighbour (delta -1 = up, +1 = down). */
    @androidx.room.Transaction
    suspend fun moveFavorite(profileId: String, id: String, delta: Int) {
        val list = favoritesOrdered(profileId)
        val from = list.indexOfFirst { it.channelId == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return
        // Re-number densely first so equal/legacy positions can't make a swap a no-op.
        val reordered = list.toMutableList().apply { add(to, removeAt(from)) }
        reordered.forEachIndexed { i, fav -> setFavoritePosition(profileId, fav.channelId, i.toLong()) }
    }

    @Query(
        "INSERT OR IGNORE INTO favorites (profileId, channelId, addedAt, position) " +
            "VALUES (:profileId, :id, :now, :now)",
    )
    suspend fun addFavorite(
        profileId: String,
        id: String,
        now: Long = System.currentTimeMillis(),
    )

    @Query("DELETE FROM favorites WHERE profileId = :profileId AND channelId = :id")
    suspend fun removeFavorite(profileId: String, id: String)

    @Query("SELECT * FROM channels WHERE id = :id LIMIT 1")
    suspend fun getChannelById(id: String): ChannelEntity?

    /**
     * Up to `limit` other channels sharing the same groupTitle + type as `excludeId`.
     * Powers the "Meer in X" rail on detail screens.
     */
    @Query(
        "SELECT * FROM channels " +
            "WHERE type = :type AND groupTitle = :groupTitle AND id != :excludeId " +
            "ORDER BY sortIndex ASC LIMIT :limit",
    )
    suspend fun getRelatedByGroup(
        type: String,
        groupTitle: String,
        excludeId: String,
        limit: Int = 20,
    ): List<ChannelEntity>

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND channelId = :id LIMIT 1")
    fun observeProgress(profileId: String, id: String): Flow<WatchProgressEntity?>

    /**
     * Progress rows for a specific set of channel / episode IDs. Used by the series detail
     * screen to compute per-season "X of Y bekeken" badges without polling every episode
     * row individually.
     */
    /**
     * Progress rows for a specific set of channel / episode IDs. Callers must keep `ids`
     * below SQLite's 999-variable limit (Android 10) — chunk larger sets.
     */
    @Query(
        "SELECT * FROM watch_progress WHERE profileId = :profileId AND channelId IN (:ids)",
    )
    fun observeProgressForIds(
        profileId: String,
        ids: List<String>,
    ): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND channelId = :id LIMIT 1")
    suspend fun getProgress(profileId: String, id: String): WatchProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProgress(progress: WatchProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveAllProgress(progress: List<WatchProgressEntity>)

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND channelId IN (:ids)")
    suspend fun progressForIds(profileId: String, ids: List<String>): List<WatchProgressEntity>

    @Query("DELETE FROM watch_progress WHERE profileId = :profileId AND channelId IN (:ids)")
    suspend fun clearProgressFor(profileId: String, ids: List<String>)

    @Query("DELETE FROM watch_progress WHERE profileId = :profileId AND channelId = :id")
    suspend fun clearProgress(profileId: String, id: String)

    // "Continue watching" — channels the user started but hasn't (nearly) finished, most
    // recently updated first. Series episodes have their progress stored under
    // `xt-episode:…` IDs, which aren't in the channels table, so this query naturally only
    // returns movies. Episode-level continue-watching needs a separate cache — future step.
    @Query(
        "SELECT c.*, w.updatedAt AS progressUpdatedAt, " +
            "w.positionMs AS positionMs, w.durationMs AS durationMs " +
            "FROM channels c " +
            "INNER JOIN watch_progress w ON c.id = w.channelId " +
            "WHERE c.type = :type " +
            "  AND w.profileId = :profileId " +
            "  AND w.positionMs > 0 " +
            "  AND w.durationMs > 0 " +
            "  AND w.positionMs < w.durationMs - :finishThresholdMs " +
            "ORDER BY w.updatedAt DESC " +
            "LIMIT :limit",
    )
    fun observeContinueWatching(
        profileId: String,
        type: String,
        finishThresholdMs: Long,
        limit: Int,
    ): Flow<List<ContinueWatchingMovieRow>>

    /** Titles seen to the end, for the check mark on their poster. */
    @Query(
        "SELECT channelId FROM watch_progress WHERE profileId = :profileId " +
            "AND durationMs > 0 AND positionMs >= durationMs - :finishThresholdMs",
    )
    fun observeWatchedIds(profileId: String, finishThresholdMs: Long): Flow<List<String>>

    /** Adds an episode to "Verder kijken", unless the viewer already started or finished it. */
    @Transaction
    suspend fun offerEpisode(episode: WatchedEpisodeEntity, progress: WatchProgressEntity) {
        if (getProgress(progress.profileId, progress.channelId) != null) return
        rememberEpisode(episode)
        saveProgress(progress)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun rememberEpisode(episode: WatchedEpisodeEntity)

    /**
     * Episodes the user has started watching, joined with their current progress. Same
     * "started but not finished" filter as the movie version. Ordered by most-recently
     * updated progress, not by first-watched time.
     */
    @Query(
        "SELECT e.*, w.updatedAt AS progressUpdatedAt, " +
            "w.positionMs AS positionMs, w.durationMs AS durationMs " +
            "FROM watched_episodes e " +
            "INNER JOIN watch_progress w ON e.episodeId = w.channelId AND e.profileId = w.profileId " +
            "WHERE e.profileId = :profileId " +
            "  AND w.positionMs > 0 " +
            "  AND w.durationMs > 0 " +
            "  AND w.positionMs < w.durationMs - :finishThresholdMs " +
            "ORDER BY w.updatedAt DESC " +
            "LIMIT :limit",
    )
    fun observeContinueWatchingEpisodes(
        profileId: String,
        finishThresholdMs: Long,
        limit: Int,
    ): Flow<List<ContinueWatchingEpisodeRow>>

    @Query(
        "SELECT w.updatedAt FROM watch_progress w " +
            "WHERE w.profileId = :profileId AND w.channelId = :channelId LIMIT 1",
    )
    suspend fun getProgressUpdatedAt(profileId: String, channelId: String): Long?

    // Choices made in the player.

    @Query("SELECT * FROM playback_choices WHERE profileId = :profileId")
    suspend fun playbackChoices(profileId: String): List<PlaybackChoiceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePlaybackChoice(choice: PlaybackChoiceEntity)

    // Replayed programmes keep their position for as long as the archive has them.

    @Query("SELECT DISTINCT channelId FROM watch_progress WHERE channelId LIKE :prefix || '%'")
    suspend fun progressIdsStartingWith(prefix: String): List<String>

    @Query("DELETE FROM watch_progress WHERE channelId IN (:ids)")
    suspend fun deleteProgressOf(ids: List<String>)

    /** Titles somebody stopped halfway before [before]. What was seen to the end keeps its mark. */
    @Query("DELETE FROM watch_progress WHERE updatedAt < :before AND positionMs < durationMs * 0.95")
    suspend fun deleteAbandonedProgress(before: Long)

    /** Details of episodes for "Verder kijken" that no position refers to any more. */
    @Query(
        "DELETE FROM watched_episodes WHERE firstWatchedAt < :before AND NOT EXISTS (" +
            "SELECT 1 FROM watch_progress w WHERE w.profileId = watched_episodes.profileId " +
            "AND w.channelId = watched_episodes.episodeId)",
    )
    suspend fun deleteOrphanedEpisodes(before: Long)

    // Reminders.

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE profileId = :profileId AND channelId = :channelId AND startMs = :startMs")
    suspend fun deleteReminder(profileId: String, channelId: String, startMs: Long)

    @Query("SELECT * FROM reminders WHERE profileId = :profileId ORDER BY startMs")
    fun observeReminders(profileId: String): Flow<List<ReminderEntity>>

    @Query(
        "SELECT * FROM reminders WHERE profileId = :profileId " +
            "AND startMs <= :dueBy AND startMs >= :notBefore ORDER BY startMs",
    )
    suspend fun dueReminders(profileId: String, dueBy: Long, notBefore: Long): List<ReminderEntity>

    @Query("DELETE FROM reminders WHERE startMs < :before")
    suspend fun deleteRemindersBefore(before: Long)

    // EPG / programmes.

    @Query("SELECT DISTINCT epgChannelId FROM channels WHERE type = 'TV' AND epgChannelId IS NOT NULL")
    suspend fun liveEpgKeys(): List<String>

    @Transaction
    suspend fun replaceProgrammes(programmes: List<ProgrammeEntity>) {
        clearProgrammes()
        programmes.chunked(1000).forEach { chunk -> insertProgrammes(chunk) }
    }

    /** Adds to the existing guide; used when a feed broke off halfway. */
    @Transaction
    suspend fun mergeProgrammes(programmes: List<ProgrammeEntity>, dropBefore: Long) {
        deleteProgrammesBefore(dropBefore)
        programmes.chunked(1000).forEach { chunk -> insertProgrammes(chunk) }
    }

    @Query("DELETE FROM programmes WHERE stopMs < :before")
    suspend fun deleteProgrammesBefore(before: Long)

    @Query("DELETE FROM programmes")
    suspend fun clearProgrammes()

    @Query("DELETE FROM series_info_cache")
    suspend fun clearSeriesInfoCache()

    @Query("SELECT * FROM watched_episodes WHERE profileId = :profileId AND episodeId = :episodeId LIMIT 1")
    suspend fun getWatchedEpisode(profileId: String, episodeId: String): WatchedEpisodeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProgrammes(programmes: List<ProgrammeEntity>)

    /** Programmes currently airing at `now`, one per channel. */
    @Query(
        "SELECT channelKey, title, startMs, stopMs FROM programmes " +
            "WHERE startMs <= :now AND stopMs > :now",
    )
    fun observeNowPlaying(now: Long): Flow<List<NowPlayingRow>>

    @Query(
        "SELECT * FROM programmes WHERE stopMs > :now AND startMs < :until " +
            "AND instr(lower(title), lower(:text)) > 0 ORDER BY startMs LIMIT :limit",
    )
    suspend fun searchProgrammes(text: String, now: Long, until: Long, limit: Int): List<ProgrammeEntity>

    /** One-shot "what's airing now on this specific channel" lookup — for the zap banner. */
    @Query(
        "SELECT * FROM programmes " +
            "WHERE channelKey = :key AND startMs <= :now AND stopMs > :now " +
            "LIMIT 1",
    )
    suspend fun getNowPlayingFor(key: String, now: Long): ProgrammeEntity?

    /** Next programme strictly after `now` on a given channel — used for "Straks"-label. */
    @Query(
        "SELECT * FROM programmes " +
            "WHERE channelKey = :key AND startMs > :now " +
            "ORDER BY startMs ASC LIMIT 1",
    )
    suspend fun getNextProgrammeFor(key: String, now: Long): ProgrammeEntity?

    @Query(
        "SELECT * FROM programmes " +
            "WHERE channelKey IN (:keys) AND startMs <= :now AND stopMs > :now",
    )
    suspend fun nowPlayingForKeys(keys: List<String>, now: Long): List<ProgrammeEntity>

    @Query(
        "SELECT * FROM programmes " +
            "WHERE channelKey IN (:keys) AND stopMs > :from AND startMs < :to " +
            "ORDER BY channelKey, startMs ASC",
    )
    suspend fun programmesForKeys(keys: List<String>, from: Long, to: Long): List<ProgrammeEntity>

    // Series info cache.

    @Query("SELECT * FROM series_info_cache WHERE seriesId = :seriesId LIMIT 1")
    suspend fun getSeriesInfoCache(seriesId: String): SeriesInfoCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSeriesInfoCache(entry: SeriesInfoCacheEntity)

    // TMDB popular cache (one row per list key).

    @Query("SELECT * FROM tmdb_popular_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun getTmdbPopularCache(key: String): TmdbPopularCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putTmdbPopularCache(entry: TmdbPopularCacheEntity)
}

/** Rows per page or per list of ids; SQLite on Android 10 takes at most 999 parameters. */
private const val PAGE = 900

data class StoredAddress(val id: String, val url: String)

data class StoredChannelRow(
    val rowId: Long,
    @androidx.room.Embedded val channel: ChannelEntity,
)

/** Title on air per EPG channel; a projection so thousands of channels stay cheap. */
data class NowPlayingRow(
    val channelKey: String,
    val title: String,
    val startMs: Long,
    val stopMs: Long,
)

data class TitleRow(
    val rowId: Long,
    val id: String,
    val name: String,
    val groupTitle: String?,
)

data class SearchIndexRow(
    val id: String,
    val name: String,
    val type: String,
    val groupTitle: String?,
)
