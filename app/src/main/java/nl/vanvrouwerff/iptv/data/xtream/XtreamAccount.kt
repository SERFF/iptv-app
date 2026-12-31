package nl.vanvrouwerff.iptv.data.xtream

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import nl.vanvrouwerff.iptv.data.remote.HttpClient
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

/** What the provider tells about the subscription. Everything is optional: panels differ. */
data class XtreamAccount(
    /** Epoch millis; null when the provider gives no end date. */
    val expiresAt: Long?,
    val maxConnections: Int?,
    val activeConnections: Int?,
) {
    /** Whole days until the end date, 0 on the last day, negative once it has passed. */
    fun daysLeft(now: Long, zone: ZoneId): Long? = expiresAt?.let {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        ChronoUnit.DAYS.between(today, Instant.ofEpochMilli(it).atZone(zone).toLocalDate())
    }

    companion object {
        /** Null when the provider can't be reached or tells nothing useful. */
        suspend fun fetch(source: SourceConfig.Xtream): XtreamAccount? = withContext(Dispatchers.IO) {
            runCatching {
                val url = "${source.host.trimEnd('/')}/player_api.php".toHttpUrlOrNull()!!.newBuilder()
                    .addQueryParameter("username", source.username)
                    .addQueryParameter("password", source.password)
                    .build()
                HttpClient.okHttp.newCall(Request.Builder().url(url).build()).execute().use { parse(it.body!!.string()) }
            }.getOrNull()
        }

        internal fun parse(body: String): XtreamAccount? {
            val root = runCatching { HttpClient.json.parseToJsonElement(body) }.getOrNull() as? JsonObject
            val user = root?.get("user_info") as? JsonObject ?: return null
            return XtreamAccount(
                expiresAt = XtreamFields.epochMs(user["exp_date"]).takeIf { it > 0L },
                maxConnections = user["max_connections"].asCount()?.takeIf { it > 0 },
                activeConnections = user["active_cons"].asCount(),
            ).takeIf { it.expiresAt != null || it.maxConnections != null }
        }

        private fun JsonElement?.asCount(): Int? =
            (this as? JsonPrimitive)?.contentOrNull?.trim()?.toIntOrNull()?.takeIf { it >= 0 }
    }
}
