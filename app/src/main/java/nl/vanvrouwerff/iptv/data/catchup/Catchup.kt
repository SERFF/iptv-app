package nl.vanvrouwerff.iptv.data.catchup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.remote.HttpClient
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import nl.vanvrouwerff.iptv.data.settings.StreamAddress
import nl.vanvrouwerff.iptv.data.xtream.XtreamUrls
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.time.ZoneId

/** Catch-up (terugkijken): which programmes can be replayed and from where. */
object Catchup {

    const val ID_PREFIX = "catchup:"
    private const val MAX_ARCHIVE_DAYS = 31
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** Server time zone per host; only successful lookups are kept, so an outage is retried. */
    private val zones = java.util.concurrent.ConcurrentHashMap<String, ZoneId>()

    /** True when [channel] keeps an archive that still covers a programme starting at [startMs]. */
    fun isAvailable(channel: Channel, startMs: Long, stopMs: Long, now: Long): Boolean =
        channel.type == ContentType.TV &&
            channel.archiveDays > 0 &&
            (channel.catchupUrl != null || channel.id.startsWith(LIVE_PREFIX)) &&
            startMs < now &&
            startMs >= now - channel.archiveDays * DAY_MS &&
            stopMs > startMs

    fun isCatchupId(id: String): Boolean = id.startsWith(ID_PREFIX)

    /** A replayed programme, as its item id tells. */
    data class Replay(val channelId: String, val startMs: Long, val stopMs: Long) {
        val lengthMs: Long get() = stopMs - startMs
    }

    fun idOf(channelId: String, startMs: Long, stopMs: Long): String = "$ID_PREFIX$channelId:$startMs:$stopMs"

    fun parseId(id: String): Replay? {
        if (!isCatchupId(id)) return null
        val parts = id.removePrefix(ID_PREFIX).split(':')
        if (parts.size < 3) return null
        val start = parts[parts.size - 2].toLongOrNull() ?: return null
        val stop = parts.last().toLongOrNull() ?: return null
        val channelId = parts.dropLast(2).joinToString(":")
        return Replay(channelId, start, stop).takeIf { stop > start && channelId.isNotEmpty() }
    }

    /**
     * Which of the replay [ids] are out of the archive, so their position is of no use any more.
     * Of a channel that isn't in the catalogue (now) the archive is taken to be the longest usual.
     */
    fun expired(ids: List<String>, archiveDays: Map<String, Int>, now: Long): List<String> = ids.filter { id ->
        val replay = parseId(id) ?: return@filter true
        val days = archiveDays[replay.channelId]?.takeIf { it > 0 } ?: MAX_ARCHIVE_DAYS
        replay.startMs < now - days * DAY_MS
    }

    /**
     * Builds a playable item for the programme [startMs]..[stopMs] on [channel], or null when its
     * archive can't be reached. A programme that is still running is replayed up to now.
     */
    suspend fun item(channel: Channel, title: String, startMs: Long, stopMs: Long): Channel? {
        val source = IptvApp.get().settings.sourceConfig.first() ?: return null
        val now = System.currentTimeMillis()
        val end = minOf(stopMs, now)
        val url = when (source) {
            is SourceConfig.Xtream -> XtreamUrls.timeshift(
                host = source.host,
                username = source.username,
                password = source.password,
                streamId = channel.id.removePrefix(LIVE_PREFIX).ifBlank { return null },
                startMs = startMs,
                durationMinutes = ((end - startMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1),
                serverZone = serverZone(source),
            )
            is SourceConfig.M3u -> {
                val template = StreamAddress.open(channel.catchupUrl ?: return null, source)
                val zone = xtreamServer(template)?.let { serverZone(it) } ?: ZoneId.systemDefault()
                CatchupTemplate.fill(template, startMs, end, now, zone)
            }
        }
        return Channel(
            id = idOf(channel.id, startMs, stopMs),
            name = "${channel.name} · $title",
            logoUrl = channel.logoUrl,
            groupTitle = channel.groupTitle,
            streamUrl = url,
            epgChannelId = null,
            type = ContentType.MOVIE,
        )
    }

    /** A playlist made by an Xtream server writes its times the way that server does. */
    private fun xtreamServer(template: String): SourceConfig.Xtream? {
        val url = template.substringBefore('|').toHttpUrlOrNull() ?: return null
        val path = url.pathSegments
        if (path.size != 6 || path[0] != "timeshift") return null
        return SourceConfig.Xtream("${url.scheme}://${url.host}:${url.port}", path[1], path[2])
    }

    private suspend fun serverZone(source: SourceConfig.Xtream): ZoneId {
        zones[source.host]?.let { return it }
        val zone = withContext(Dispatchers.IO) {
            runCatching {
                val url = "${source.host.trimEnd('/')}/player_api.php".toHttpUrlOrNull()!!.newBuilder()
                    .addQueryParameter("username", source.username)
                    .addQueryParameter("password", source.password)
                    .build()
                HttpClient.okHttp.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    val root = HttpClient.json.parseToJsonElement(r.body!!.string()).jsonObject
                    val id = (root["server_info"] as? JsonObject)?.get("timezone")?.jsonPrimitive?.contentOrNull
                    id?.let(ZoneId::of)
                }
            }.getOrNull()
        } ?: return ZoneId.systemDefault()
        zones[source.host] = zone
        return zone
    }

    private const val LIVE_PREFIX = "xt-live:"
}
