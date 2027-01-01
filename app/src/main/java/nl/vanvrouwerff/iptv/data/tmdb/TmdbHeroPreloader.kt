package nl.vanvrouwerff.iptv.data.tmdb

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType

/**
 * Warms the [TmdbTitleInfo] cache ahead of time for the visible hero items so
 * backdrop, text and trailer are available the moment the hero carousel needs it (no network stall
 * on rotation).
 *
 * Fire-and-forget: errors are swallowed — the hero falls back to its backdrop when
 * the trailer isn't ready in time.
 */
class TmdbHeroPreloader(
    private val titleInfo: TmdbTitleInfo,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun warm(heroes: List<Channel>) {
        heroes.asSequence()
            .filter { it.type != ContentType.TV }
            .take(MAX_PRELOAD)
            .filter { inFlight.add(it.id) }
            .forEach { ch ->
                scope.launch {
                    try {
                        runCatching { titleInfo.of(ch) }.onFailure { Log.w(TAG, "preload failed for ${ch.id}", it) }
                    } finally {
                        inFlight.remove(ch.id)
                    }
                }
            }
    }

    companion object {
        private const val TAG = "TmdbHeroPreloader"
        private const val MAX_PRELOAD = 5
    }
}
