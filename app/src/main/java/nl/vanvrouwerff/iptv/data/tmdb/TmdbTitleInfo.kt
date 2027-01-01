package nl.vanvrouwerff.iptv.data.tmdb

import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.DisplayNames

/** What a banner shows about a film or series, next to its title. */
data class TitleInfo(
    /** Landscape picture; null when TMDB has none. */
    val backdropUrl: String? = null,
    val overview: String? = null,
    val year: String? = null,
    /** Out of ten; 0 = unknown. */
    val rating: Float = 0f,
    val runtimeMinutes: Int? = null,
    val seasons: Int? = null,
    val trailerYoutubeKey: String? = null,
)

/** [TitleInfo] for any film, series or episode in the catalogue. */
class TmdbTitleInfo(private val movies: TmdbMovieDetailsRepository) {

    private class Entry(val info: TitleInfo?, val fetchedAt: Long)

    private val series: MutableMap<String, Entry> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Entry>(MAX_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > MAX_ENTRIES
        },
    )

    /** Null when TMDB isn't configured, can't be reached or doesn't know the title. */
    suspend fun of(channel: Channel): TitleInfo? = when {
        !TmdbClient.isConfigured -> null
        channel.type == ContentType.MOVIE -> movie(channel)
        channel.type == ContentType.SERIES -> series(
            // An episode in "Verder kijken" carries the name of its series as the group.
            if (channel.id.startsWith(EPISODE_PREFIX)) channel.groupTitle ?: channel.name else channel.name,
        )
        else -> null
    }

    private suspend fun movie(channel: Channel): TitleInfo? {
        val bundle = movies.lookupMovie(
            channelId = channel.id,
            title = TmdbCatalogueMatcher.normalize(channel.name).ifBlank { channel.name },
            releaseYear = DisplayNames.splitYear(channel.name).second?.toIntOrNull(),
        ) ?: return null
        return bundle.info
    }

    suspend fun series(name: String): TitleInfo? {
        if (!TmdbClient.isConfigured) return null
        val cached = series[name]
        val now = System.currentTimeMillis()
        if (cached != null && now - cached.fetchedAt < if (cached.info != null) HIT_TTL_MS else MISS_TTL_MS) return cached.info
        val info = try {
            withContext(Dispatchers.IO) { fetchSeries(name) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        series[name] = Entry(info, now)
        return info
    }

    private suspend fun fetchSeries(name: String): TitleInfo? {
        val (title, year) = DisplayNames.splitYear(name)
        val hit = pickSeries(name, TmdbClient.api.searchTv(query = title, year = year?.toIntOrNull()).results)
            ?: year?.let { pickSeries(name, TmdbClient.api.searchTv(query = title).results) }
            ?: return null
        val details = TmdbClient.api.getTvDetails(hit.id)
        return TitleInfo(
            backdropUrl = details.backdropPath?.let { TmdbMovieDetailsRepository.BACKDROP_BASE + it },
            overview = overviewOf(details.translations, details.overview),
            year = details.firstAirDate.year(),
            rating = details.voteAverage.toFloat(),
            seasons = details.numberOfSeasons,
        )
    }

    companion object {
        private const val EPISODE_PREFIX = "xt-episode:"
        private const val MAX_ENTRIES = 80
        private const val HIT_TTL_MS = 24L * 3_600_000L
        private const val MISS_TTL_MS = 3_600_000L

        /** Only the very same title counts: a poster beats the landscape of another series. */
        internal fun pickSeries(name: String, results: List<TmdbTvItem>): TmdbTvItem? {
            val title = TmdbCatalogueMatcher.normalize(name)
            val plain = DisplayNames.splitYear(name).first.trim()
            return results.firstOrNull { item ->
                listOfNotNull(item.name, item.originalName).any {
                    it.equals(plain, ignoreCase = true) || (title.isNotBlank() && TmdbCatalogueMatcher.normalize(it) == title)
                }
            }
        }
    }
}

internal fun String?.year(): String? = this?.take(4)?.takeIf { y -> y.length == 4 && y.all { it.isDigit() } }

/** The Dutch text, else the English one. Some contributors leave Markdown asterisks around titles. */
internal fun overviewOf(translations: TmdbTranslations?, english: String?): String? =
    (translations?.translations?.firstOrNull { it.language == "nl" }?.data?.overview?.takeIf { it.isNotBlank() } ?: english)
        ?.replace("*", "")?.trim()?.takeIf { it.isNotEmpty() }
