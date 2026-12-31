package nl.vanvrouwerff.iptv.data.catchup

import nl.vanvrouwerff.iptv.data.m3u.StreamHeaders
import java.time.Instant
import java.time.ZoneId

/**
 * Address of a playlist channel's archive, with places for the times: `…?utc={utc}&lutc={lutc}`.
 * Playlists describe their archive in half a dozen ways; [of] turns each into such an address.
 */
object CatchupTemplate {

    private val FLUSSONIC = Regex("""^(https?://[^/]+/.+)/([^/?]*?)(\.m3u8|\.ts|mpegts)(\?.*)?$""")
    private val XTREAM = Regex("""^(https?://[^/]+)/(?:live/)?([^/]+)/([^/]+)/([^/.?]+)(?:\.[a-z0-9]+)?$""")

    /** Null when [kind] is unknown or doesn't fit [stream]. [stream] may carry headers. */
    fun of(kind: String, stream: String, source: String?): String? {
        val address = StreamHeaders.split(stream)
        val url = address.url
        val template = when (kind.lowercase()) {
            "default" -> source?.let { if (it.startsWith("http")) it else url + it }
            "append" -> source?.let { url + it }
            "shift", "timeshift" -> url + (if ('?' in url) "&" else "?") + "utc={utc}&lutc={lutc}"
            "flussonic", "flussonic-hls", "flussonic-ts", "fs" -> FLUSSONIC.find(url)?.destructured?.let { (base, name, ending, query) ->
                if (ending == ".m3u8") "$base/$name-{utc}-{duration}.m3u8$query" else "$base/archive-{utc}-{duration}.ts$query"
            }
            "xc" -> XTREAM.find(url)?.destructured?.let { (host, user, pass, id) ->
                "$host/timeshift/$user/$pass/{duration:60}/{Y}-{m}-{d}:{H}-{M}/$id.m3u8"
            }
            else -> null
        }
        return template?.let { StreamHeaders.join(it, address.headers) }
    }

    private val PLACE = Regex("""\$?\{([A-Za-z]+)(?::([^}]*))?\}""")

    /** [zone] is for the parts of a written date, such as `{Y}`; the rest counts from 1970. */
    fun fill(template: String, startMs: Long, stopMs: Long, nowMs: Long, zone: ZoneId): String = PLACE.replace(template) { place ->
        val option = place.groupValues[2]
        val start = startMs / 1000
        val value = when (place.groupValues[1]) {
            "utc", "start" -> moment(startMs, option, zone)
            "utcend", "end" -> moment(stopMs, option, zone)
            "lutc", "now", "timestamp" -> moment(nowMs, option, zone)
            "duration" -> portion((stopMs - startMs) / 1000, option)
            "offset" -> portion(nowMs / 1000 - start, option)
            "Y", "m", "d", "H", "M", "S" -> written(startMs, place.groupValues[1], zone)
            else -> null
        }
        // Not ours, for instance the place where the login goes.
        value ?: place.value
    }

    private fun moment(ms: Long, format: String, zone: ZoneId): String =
        if (format.isEmpty()) (ms / 1000).toString() else written(ms, format, zone)

    /** Seconds, or that divided by [unit] and rounded up: `{duration:60}` is in minutes. */
    private fun portion(seconds: Long, unit: String): String {
        val per = unit.toLongOrNull()?.takeIf { it > 0 } ?: 1L
        return ((seconds + per - 1) / per).toString()
    }

    private fun written(ms: Long, format: String, zone: ZoneId): String {
        val time = Instant.ofEpochMilli(ms).atZone(zone)
        return format.map { c ->
            when (c) {
                'Y' -> "%04d".format(time.year)
                'm' -> "%02d".format(time.monthValue)
                'd' -> "%02d".format(time.dayOfMonth)
                'H' -> "%02d".format(time.hour)
                'M' -> "%02d".format(time.minute)
                'S' -> "%02d".format(time.second)
                else -> c.toString()
            }
        }.joinToString("")
    }
}
