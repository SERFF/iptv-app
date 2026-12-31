package nl.vanvrouwerff.iptv.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "channels",
    indices = [Index("groupTitle"), Index("sortIndex"), Index("type"), Index("addedAt")],
)
data class ChannelEntity(
    @PrimaryKey val id: String,
    val name: String,
    val logoUrl: String?,
    val groupTitle: String?,
    val streamUrl: String?,
    val epgChannelId: String?,
    val sortIndex: Int,
    val type: String,
    /** Epoch millis when this row first appeared in the catalogue (preserved across refreshes). */
    val addedAt: Long = 0L,
    @androidx.room.ColumnInfo(defaultValue = "0") val archiveDays: Int = 0,
    /** Provider's rating out of ten; 0 = none. */
    @androidx.room.ColumnInfo(defaultValue = "0") val rating: Float = 0f,
    /** Epoch millis the provider says it added (series: last changed) this; 0 = not given. */
    @androidx.room.ColumnInfo(defaultValue = "0") val providerAddedAt: Long = 0L,
)

@Entity(
    tableName = "categories",
    primaryKeys = ["id", "type"],
)
data class CategoryEntity(
    val id: String,
    val name: String,
    val sortIndex: Int,
    val type: String,
)

@Entity(
    tableName = "profiles",
    indices = [Index("sortIndex")],
)
data class ProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** ARGB tint for the avatar circle. Stored as Int so Room can bind it directly. */
    val colorArgb: Int,
    val sortIndex: Int,
    val createdAt: Long,
    /** Optional avatar override: an emoji, or "art:<name>" for an illustrated figure; when null, render colour + initial instead. */
    val avatarEmoji: String? = null,
    /** Kids profile: adult categories are hidden and leaving it needs the parental PIN. */
    @androidx.room.ColumnInfo(defaultValue = "0") val isKids: Boolean = false,
    /** Categories ticked for a kids profile, see [nl.vanvrouwerff.iptv.data.ContentFilter]; empty = no choice made. */
    @androidx.room.ColumnInfo(defaultValue = "") val allowedCategories: String = "",
)

@Entity(
    tableName = "favorites",
    primaryKeys = ["profileId", "channelId"],
    indices = [Index("profileId")],
)
data class FavoriteEntity(
    val profileId: String,
    val channelId: String,
    val addedAt: Long,
    /** User-chosen order; new favourites append (position = time added). */
    @androidx.room.ColumnInfo(defaultValue = "0")
    val position: Long = addedAt,
)

/**
 * "Bewaar voor later" list, profile-scoped. Separate from [FavoriteEntity] so the user can
 * keep a curated favourites list AND a queue of things they intend to watch without the
 * two sets overlapping. Phase 7.
 */
@Entity(
    tableName = "watchlist",
    primaryKeys = ["profileId", "channelId"],
    indices = [Index("profileId")],
)
data class WatchlistEntity(
    val profileId: String,
    val channelId: String,
    val addedAt: Long,
)

@Entity(
    tableName = "watch_progress",
    primaryKeys = ["profileId", "channelId"],
    indices = [Index("profileId")],
)
data class WatchProgressEntity(
    val profileId: String,
    val channelId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
)

/** Aspect ratio, audio and subtitles the viewer set for one channel, film or series. */
@Entity(tableName = "playback_choices", primaryKeys = ["profileId", "itemKey"])
data class PlaybackChoiceEntity(
    val profileId: String,
    val itemKey: String,
    val aspect: String?,
    val audio: String?,
    val subtitle: String?,
    val updatedAt: Long,
)

/**
 * Lightweight metadata cache for a series episode the user has started watching. Series
 * episodes don't live in the main `channels` table (which holds only live/VOD/series-meta),
 * so this table lets us reconstruct episode info for the "Continue watching" rail without
 * having to refetch `get_series_info` every time.
 */
@Entity(
    tableName = "watched_episodes",
    primaryKeys = ["profileId", "episodeId"],
    indices = [Index("profileId")],
)
data class WatchedEpisodeEntity(
    val profileId: String,
    val episodeId: String,
    val seriesChannelId: String,
    val seriesName: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String,
    val streamUrl: String,
    val coverUrl: String?,
    val durationSecs: Long,
    val firstWatchedAt: Long,
)

/** Lightweight projection used by replaceAll() to preserve addedAt across refreshes. */
data class ChannelAddedAtRow(
    val id: String,
    val type: String,
    val addedAt: Long,
)

/** Join row for continue-watching, carrying the progress timestamp for cross-type sort. */
data class ContinueWatchingMovieRow(
    @androidx.room.Embedded val channel: ChannelEntity,
    val progressUpdatedAt: Long,
    val positionMs: Long,
    val durationMs: Long,
)

data class ContinueWatchingEpisodeRow(
    @androidx.room.Embedded val episode: WatchedEpisodeEntity,
    val progressUpdatedAt: Long,
    val positionMs: Long,
    val durationMs: Long,
)

/**
 * A single programme from XMLTV (EPG). `channelKey` matches the Xtream channel's
 * `epg_channel_id` (a.k.a. tvg-id). Composite PK keeps duplicates out if the provider
 * double-lists an airing.
 */
@Entity(
    tableName = "programmes",
    primaryKeys = ["channelKey", "startMs"],
    indices = [
        Index("channelKey"),
        Index(value = ["startMs", "stopMs"]),
    ],
)
data class ProgrammeEntity(
    val channelKey: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val description: String?,
)

/**
 * Cached `get_series_info` JSON per series. Opening the same series twice in quick
 * succession shouldn't hit the network again — the show's episode list rarely changes
 * within a 24-hour window.
 */
@Entity(tableName = "series_info_cache")
data class SeriesInfoCacheEntity(
    @PrimaryKey val seriesId: String,
    val payloadJson: String,
    val fetchedAt: Long,
)

/**
 * Cached TMDB response for a list key like "popular_tv". A single row per list is enough
 * for our use case — we only have one "Populair nu" rail to populate.
 */
@Entity(tableName = "tmdb_popular_cache")
data class TmdbPopularCacheEntity(
    @PrimaryKey val cacheKey: String,
    val payloadJson: String,
    val fetchedAt: Long,
)

/** A programme this profile wants to be reminded of, one minute before it starts. */
@Entity(
    tableName = "reminders",
    primaryKeys = ["profileId", "channelId", "startMs"],
)
data class ReminderEntity(
    val profileId: String,
    val channelId: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val channelName: String,
)
