package nl.vanvrouwerff.iptv.data.crash

import io.sentry.Breadcrumb
import io.sentry.SentryEvent
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Takes everything out of a crash report that says who is watching or what: the user, stream
 * addresses, servers and logins. What remains is where in the code it went wrong.
 */
internal class CrashScrubber {

    /** Literal pieces of the current source (server, username, password), longest first. */
    @Volatile
    private var secrets: List<String> = emptyList()

    fun protect(source: SourceConfig?) {
        secrets = when (source) {
            null -> emptyList()
            is SourceConfig.M3u -> partsOf(source.url)
            is SourceConfig.Xtream -> partsOf(source.host) + source.username + source.password
        }
            .flatMap { listOf(it, java.net.URLEncoder.encode(it, "UTF-8")) }
            .filter { it.length >= MIN_SECRET_LENGTH }
            .distinct()
            .sortedByDescending { it.length }
    }

    private fun partsOf(address: String): List<String> {
        val url = address.toHttpUrlOrNull() ?: return listOf(address)
        val query = url.queryParameterNames.flatMap { url.queryParameterValues(it) }.filterNotNull()
        return listOf(address, url.host, url.username, url.password) + query
    }

    fun text(raw: String): String {
        val withoutSecrets = secrets.fold(raw) { text, secret -> text.replace(secret, HIDDEN, ignoreCase = true) }
        return PATTERNS.fold(withoutSecrets) { text, (pattern, replacement) -> pattern.replace(text, replacement) }
    }

    fun event(event: SentryEvent): SentryEvent {
        event.user = null
        event.request = null
        event.serverName = null
        event.setExtras(null)
        event.contexts.device?.apply {
            name = null
            id = null
        }
        event.message?.apply {
            message = message?.let(::text)
            formatted = formatted?.let(::text)
            params = null
        }
        event.exceptions?.forEach { e ->
            // These quote servers, addresses or the provider's answer; the type says enough.
            val quotesData = QUOTING_PACKAGES.any { e.module.orEmpty().startsWith(it) }
            e.value = if (quotesData) null else e.value?.let(::text)
        }
        // OkHttp names its threads after the server they talk to.
        event.threads?.forEach { t ->
            t.name = t.name?.let { if (it.startsWith("OkHttp")) "OkHttp" else text(it) }
        }
        event.breadcrumbs = event.breadcrumbs?.mapNotNull(::breadcrumb)
        return event
    }

    /** Null for a breadcrumb that is about a request: it would be an address and nothing else. */
    fun breadcrumb(crumb: Breadcrumb): Breadcrumb? {
        if (crumb.type == "http" || crumb.category == "http") return null
        crumb.message = crumb.message?.let(::text)
        crumb.data.toMap().forEach { (key, value) ->
            if (value is String) crumb.setData(key, text(value))
        }
        return crumb
    }

    private companion object {
        const val HIDDEN = "[verborgen]"

        /** Shorter ones would hit ordinary words, and every message would become unreadable. */
        const val MIN_SECRET_LENGTH = 3

        val QUOTING_PACKAGES = listOf(
            "java.net",
            "javax.net",
            "okhttp3",
            "retrofit2",
            "androidx.media3.datasource",
            "kotlinx.serialization",
        )

        val PATTERNS = listOf(
            // Any address, up to the next space or quote.
            Regex("""\b[a-z][a-z0-9+.-]*://[^\s"'<>]+""", RegexOption.IGNORE_CASE) to HIDDEN,
            // Xtream paths without the server: /live/user/password/123.ts
            Regex("""/(live|movie|series|timeshift)/[^\s"'<>]+""", RegexOption.IGNORE_CASE) to "/$1/$HIDDEN",
            // username=x, "password": "x", token: x
            Regex(
                """("?\b(?:username|user|password|passwd|pass|pwd|token|api_?key|authorization|mac)"?\s*[=:]\s*)("[^"]*"|(?:Bearer\s+)?[^\s&,;}"]+)""",
                RegexOption.IGNORE_CASE,
            ) to "$1$HIDDEN",
            Regex("""\b\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?\b""") to HIDDEN,
            Regex("""[\w.+-]+@[\w-]+(?:\.[\w-]+)+""") to HIDDEN,
        )
    }
}
