package nl.vanvrouwerff.iptv.data.tmdb

import android.util.Log
import java.util.Collections
import java.util.LinkedHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.ContentFilter
import nl.vanvrouwerff.iptv.data.db.ChannelDao
import nl.vanvrouwerff.iptv.data.db.toDomain

/**
 * Fetches TMDB's full detail bundle for a single movie — trailer key, cast, similar titles —
 * in one [TmdbApi.getMovieDetails] round-trip after an initial search by title/year.
 *
 * Caches results in-memory with a 24h TTL. Persisting across restarts would mean adding a
 * Room entity + migration, and the detail screen is low-traffic enough that re-fetching
 * on a fresh app start isn't meaningfully slower than opening a cached row.
 */
class TmdbMovieDetailsRepository {

    /**
     * LRU map keyed by the Xtream channel id (stable across sessions for a given source).
     * Bounded so a user who browses hundreds of titles in one session doesn't leak heap.
     */
    private val cache: MutableMap<String, CacheEntry> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CacheEntry>(MAX_CACHE_ENTRIES, 0.75f, /*accessOrder*/ true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
                size > MAX_CACHE_ENTRIES
        },
    )

    /**
     * Look up detailed metadata for a movie with the given Xtream channel id, title, and
     * (optional) release year. Returns null when TMDB isn't configured, the search
     * surfaces no hits, or the network is unreachable — the caller is expected to treat
     * null as "just use the Xtream data we already have".
     */
    suspend fun lookupMovie(
        channelId: String,
        title: String,
        releaseYear: Int?,
    ): MovieDetailsBundle? {
        if (!TmdbClient.isConfigured) {
            Log.w(TAG, "TMDB not configured (BuildConfig.TMDB_BEARER_TOKEN is blank)")
            return null
        }
        val now = System.currentTimeMillis()
        // The year is part of the key: a year-less lookup (hero preload) can hit a remake,
        // and must not be served to the detail screen that does know the year.
        val key = "$channelId|${releaseYear ?: ""}"
        val cached = cache[key]
        if (cached != null) {
            val ttl = if (cached.bundle != null) CACHE_TTL_MS else MISS_TTL_MS
            if (now - cached.fetchedAt < ttl) return cached.bundle
        }

        val bundle = runCatching {
            withContext(Dispatchers.IO) { fetchFresh(title, releaseYear) }
        }.getOrElse {
            Log.w(TAG, "TMDB movie lookup threw for \"$title\"", it)
            return null
        }

        cache[key] = CacheEntry(bundle, now)
        return bundle
    }

    private suspend fun fetchFresh(title: String, releaseYear: Int?): MovieDetailsBundle? {
        val query = title.trim()
        val normalised = TmdbCatalogueMatcher.normalize(query)
        val queries = listOf(query, normalised).filter { it.isNotBlank() }.distinct()
        // Providers are often a year off, so the last resort is a search without it; then only
        // an exact title counts, or a remake or namesake would slip in.
        val hit = queries.firstNotNullOfOrNull { q ->
            TmdbClient.api.searchMovie(query = q, year = releaseYear).results.firstOrNull()
        } ?: releaseYear?.let {
            TmdbClient.api.searchMovie(query = query, year = null).results.firstOrNull { item ->
                listOfNotNull(item.title, item.originalTitle)
                    .any { TmdbCatalogueMatcher.normalize(it) == normalised }
            }
        } ?: return null
        val details = TmdbClient.api.getMovieDetails(hit.id)

        return MovieDetailsBundle(
            tmdbId = hit.id,
            info = TitleInfo(
                backdropUrl = details.backdropPath?.let { BACKDROP_BASE + it },
                overview = overviewOf(details.translations, details.overview),
                year = details.releaseDate.year(),
                rating = details.voteAverage.toFloat(),
                runtimeMinutes = details.runtime?.takeIf { it > 0 },
                trailerYoutubeKey = pickTrailerKey(details.videos?.results.orEmpty()),
            ),
            cast = details.credits?.cast.orEmpty().asSequence()
                .sortedBy { it.order }
                .take(MAX_CAST)
                .map { m ->
                    CastEntry(
                        id = m.id,
                        name = m.name,
                        character = m.character?.takeIf { it.isNotBlank() },
                        profilePath = m.profilePath,
                    )
                }
                .toList(),
            similar = details.similar?.results.orEmpty(),
        )
    }

    /**
     * Pick the "best" YouTube trailer key out of TMDB's videos list. Preference is:
     * official Trailer > Trailer > official Teaser > Teaser. Falls back to any YouTube
     * item if none match.
     */
    private fun pickTrailerKey(videos: List<TmdbVideoItem>): String? {
        if (videos.isEmpty()) return null
        val youtube = videos.filter { it.site.equals("YouTube", ignoreCase = true) }
        val priority: (TmdbVideoItem) -> Int = { v ->
            val t = v.type.lowercase()
            when {
                t == "trailer" && v.official -> 0
                t == "trailer" -> 1
                t == "teaser" && v.official -> 2
                t == "teaser" -> 3
                else -> 4
            }
        }
        return youtube.minByOrNull(priority)?.key ?: videos.firstOrNull { it.site.equals("YouTube", true) }?.key
    }

    /**
     * The films of a TMDB "similar" list that the viewer can actually play, in TMDB order. Reads
     * the catalogue in pages: all of it at once (170k+ films) doesn't fit in memory on a TV box.
     */
    suspend fun matchSimilar(
        similar: List<TmdbMovieItem>,
        excludeChannelId: String,
        dao: ChannelDao,
        languages: List<String>,
        filter: ContentFilter,
    ): List<Channel> = withContext(Dispatchers.Default) {
        val wanted = similar.map { item ->
            listOfNotNull(item.title, item.originalTitle).map(TmdbCatalogueMatcher::normalize).filter { it.isNotEmpty() }
        }
        val keys = wanted.flatten().toHashSet()
        if (keys.isEmpty()) return@withContext emptyList()

        val best = HashMap<String, Pair<Int, String>>()
        var after = 0L
        while (true) {
            ensureActive()
            val page = dao.titlePage("MOVIE", after, PAGE_SIZE)
            page.forEach { row ->
                val key = TmdbCatalogueMatcher.normalize(row.name)
                if (key !in keys || row.id == excludeChannelId) return@forEach
                if (!filter.allows(ContentType.MOVIE, row.groupTitle)) return@forEach
                val rank = TmdbCatalogueMatcher.languageRank(row.groupTitle, languages)
                if (rank < (best[key]?.first ?: Int.MAX_VALUE)) best[key] = rank to row.id
            }
            if (page.size < PAGE_SIZE) break
            after = page.last().rowId
        }
        val ids = wanted.mapNotNull { names -> names.firstNotNullOfOrNull { best[it]?.second } }.distinct()
        val byId = dao.getChannelsByIds(ids).associateBy { it.id }
        ids.mapNotNull { byId[it]?.toDomain() }
    }

    data class MovieDetailsBundle(
        val tmdbId: Long,
        val info: TitleInfo,
        val cast: List<CastEntry>,
        val similar: List<TmdbMovieItem>,
    ) {
        /** Landscape still (w1280) — the hero and detail backdrop; null when TMDB has none. */
        val backdropUrl: String? get() = info.backdropUrl
        /** 11-char YouTube video id, to be wrapped in a YouTube URL at render time. */
        val trailerYoutubeKey: String? get() = info.trailerYoutubeKey
    }

    data class CastEntry(
        val id: Long,
        val name: String,
        val character: String?,
        val profilePath: String?,
    )

    private data class CacheEntry(val bundle: MovieDetailsBundle?, val fetchedAt: Long)

    companion object {
        private const val TAG = "TmdbMovieDetails"
        private const val CACHE_TTL_MS: Long = 24L * 3_600_000L
        private const val MISS_TTL_MS: Long = 3_600_000L
        private const val PAGE_SIZE = 5_000
        private const val MAX_CACHE_ENTRIES: Int = 80
        /** Netflix tops out around 8–10 faces in the cast strip; anything more is noise. */
        private const val MAX_CAST: Int = 10
        internal const val BACKDROP_BASE = "https://image.tmdb.org/t/p/w1280"
    }
}
