package nl.vanvrouwerff.iptv.data.series

import android.util.Log
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import nl.vanvrouwerff.iptv.data.DisplayNames
import nl.vanvrouwerff.iptv.data.db.ChannelDao
import nl.vanvrouwerff.iptv.data.db.SeriesInfoCacheEntity
import nl.vanvrouwerff.iptv.data.remote.HttpClient
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import nl.vanvrouwerff.iptv.data.xtream.XtreamApi
import nl.vanvrouwerff.iptv.data.xtream.XtreamEpisode
import nl.vanvrouwerff.iptv.data.xtream.XtreamSeriesInfoMeta
import nl.vanvrouwerff.iptv.data.xtream.XtreamSeriesInfoResponse
import nl.vanvrouwerff.iptv.data.xtream.XtreamUrls
import nl.vanvrouwerff.iptv.ui.seriesdetail.Episode
import nl.vanvrouwerff.iptv.ui.seriesdetail.SeriesSeason

/** Seasons and episodes of one series, cached for a day. Used by the detail screen and "Verder kijken". */
class SeriesRepository(private val dao: ChannelDao) {

    data class SeriesInfo(val meta: XtreamSeriesInfoMeta?, val seasons: List<SeriesSeason>)

    suspend fun load(seriesId: String, config: SourceConfig.Xtream): SeriesInfo {
        val raw = cachedOrFetched(seriesId, config)
        return SeriesInfo(raw.info, buildSeasons(raw, config))
    }

    private suspend fun cachedOrFetched(seriesId: String, config: SourceConfig.Xtream): XtreamSeriesInfoResponse {
        val now = System.currentTimeMillis()
        val cache = dao.getSeriesInfoCache(seriesId)
        val cached = cache?.let {
            runCatching {
                HttpClient.json.decodeFromString(XtreamSeriesInfoResponse.serializer(), it.payloadJson)
            }.getOrNull()
        }
        if (cached != null && now - cache.fetchedAt < CACHE_TTL_MS) return cached

        val api = HttpClient.retrofitFor(config.host).create(XtreamApi::class.java)
        val raw = runCatching { api.getSeriesInfo(config.username, config.password, seriesId = seriesId) }
            .getOrElse { error ->
                // Provider down: yesterday's episode list still plays.
                Log.w(TAG, "series info failed, cached=${cached != null}", error)
                return cached ?: throw error
            }
        runCatching {
            val payload = HttpClient.json.encodeToString(XtreamSeriesInfoResponse.serializer(), raw)
            dao.putSeriesInfoCache(SeriesInfoCacheEntity(seriesId = seriesId, payloadJson = payload, fetchedAt = now))
        }
        return raw
    }

    companion object {
        private const val TAG = "SeriesRepository"
        private const val CACHE_TTL_MS: Long = 24L * 3_600_000L

        internal fun buildSeasons(raw: XtreamSeriesInfoResponse, config: SourceConfig.Xtream): List<SeriesSeason> {
            val metaByNumber = raw.seasons.associateBy { it.seasonNumber.asInt(0) }
            return episodesBySeason(raw.episodes).mapNotNull { (number, episodes) ->
                val mapped = episodes.mapNotNull { mapEpisode(it, number, config) }.sortedBy { it.episodeNumber }
                if (mapped.isEmpty()) return@mapNotNull null
                val label = metaByNumber[number]?.name?.takeIf { it.isNotBlank() } ?: "Seizoen $number"
                SeriesSeason(number = number, label = label, episodes = mapped)
            }.sortedBy { it.number }
        }

        /** Panels send `{"1": […], "2": […]}`, or `[[…], […]]` when season numbers happen to be sequential. */
        private fun episodesBySeason(json: JsonElement?): Map<Int, List<XtreamEpisode>> = when (json) {
            is JsonObject -> json.entries.mapNotNull { (key, list) ->
                key.toIntOrNull()?.let { it to decodeEpisodes(list) }
            }.toMap()
            is JsonArray -> json.mapIndexedNotNull { i, list ->
                (list as? JsonArray)?.let { (i + 1) to decodeEpisodes(it) }
            }.toMap()
            else -> emptyMap()
        }

        /** Decodes episodes one by one when the list as a whole fails, so one bad entry costs one episode. */
        private fun decodeEpisodes(list: JsonElement): List<XtreamEpisode> {
            val serializer = XtreamEpisode.serializer()
            return runCatching { HttpClient.json.decodeFromJsonElement(ListSerializer(serializer), list) }
                .getOrElse {
                    (list as? JsonArray).orEmpty().mapNotNull { item ->
                        runCatching { HttpClient.json.decodeFromJsonElement(serializer, item) }
                            .recoverCatching {
                                HttpClient.json.decodeFromJsonElement(serializer, JsonObject((item as JsonObject) - "info"))
                            }
                            .getOrNull()
                    }
                }
        }

        private fun mapEpisode(ep: XtreamEpisode, seasonNumber: Int, config: SourceConfig.Xtream): Episode? {
            val rawId = ep.id.asText() ?: return null
            val ext = ep.containerExtension?.takeIf { it.isNotBlank() } ?: "mp4"
            val number = ep.episodeNum.asInt(0)
            return Episode(
                id = "xt-episode:$rawId",
                rawId = rawId,
                seasonNumber = seasonNumber,
                episodeNumber = number,
                title = ep.title?.let(DisplayNames::clean)?.takeIf { it.isNotBlank() } ?: "Aflevering $number",
                streamUrl = XtreamUrls.stream(config.host, "series", config.username, config.password, "$rawId.$ext"),
                coverUrl = ep.info?.movieImage?.takeIf { it.isNotBlank() },
                plot = ep.info?.plot?.takeIf { it.isNotBlank() },
                durationSecs = ep.info?.durationSecs ?: 0L,
                airDate = (ep.info?.airDate ?: ep.info?.releaseDate)?.takeIf { it.isNotBlank() },
            )
        }

        private fun JsonElement?.asText(): String? =
            (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.takeIf { it.isNotBlank() }

        private fun JsonElement?.asInt(default: Int): Int = asText()?.toIntOrNull() ?: default
    }
}
