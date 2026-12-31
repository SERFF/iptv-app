package nl.vanvrouwerff.iptv.data.tmdb

import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType

/** Posters from TMDB for films the provider lists without one. */
class TmdbPosters {

    private val cache = LruCache<String, String>(500)
    private val requests = Semaphore(4)

    /** Poster URL, or null when TMDB isn't configured or doesn't know this exact film. */
    suspend fun posterFor(channel: Channel): String? {
        if (!TmdbClient.isConfigured || channel.type != ContentType.MOVIE) return null
        cache.get(channel.id)?.let { return it.ifEmpty { null } }
        val title = TmdbCatalogueMatcher.normalize(channel.name)
        if (title.isBlank()) return null
        // Cards that only scroll past are gone again before this runs out.
        delay(SETTLE_MS)
        val found = try {
            withContext(Dispatchers.IO) {
                requests.withPermit { pick(channel.name, TmdbClient.api.searchMovie(query = title).results) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        cache.put(channel.id, found.orEmpty())
        return found
    }

    companion object {
        private const val SETTLE_MS = 300L
        private const val POSTER_BASE = "https://image.tmdb.org/t/p/w342"
        private val yearAtEnd = Regex("""\b((?:19|20)\d{2})\)?\s*$""")

        /** Only the same title counts, and the same year when the name has one: no poster beats a wrong one. */
        internal fun pick(name: String, results: List<TmdbMovieItem>): String? {
            val title = TmdbCatalogueMatcher.normalize(name)
            val year = yearAtEnd.find(name)?.groupValues?.get(1)?.toInt()
            return results.asSequence()
                .filter { it.posterPath != null }
                .filter { item -> listOfNotNull(item.title, item.originalTitle).any { TmdbCatalogueMatcher.normalize(it) == title } }
                .map { it to (it.releaseDate?.take(4)?.toIntOrNull()?.let { y -> year?.let { w -> kotlin.math.abs(y - w) } } ?: 0) }
                .filter { (_, off) -> off <= 1 }
                .minByOrNull { (_, off) -> off }
                ?.let { (item, _) -> POSTER_BASE + item.posterPath }
        }
    }
}
