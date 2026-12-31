package nl.vanvrouwerff.iptv.data.m3u

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Request headers that go with an address, written behind it the way playlists do:
 * `http://host/1.ts|User-Agent=VLC&Referer=http%3A%2F%2Fsite`.
 */
object StreamHeaders {

    data class Address(val url: String, val headers: Map<String, String>)

    fun split(address: String): Address {
        val bar = address.indexOf('|')
        if (bar < 0) return Address(address, emptyMap())
        val headers = LinkedHashMap<String, String>()
        address.substring(bar + 1).split('&').forEach { pair ->
            val value = pair.substringAfter('=', "")
            // A lone "%" or "+" in a hand-written value is meant as it stands.
            val decoded = runCatching { URLDecoder.decode(value.replace("+", "%2B"), "UTF-8") }.getOrDefault(value)
            headers.addHeader(pair.substringBefore('='), decoded)
        }
        return Address(address.substring(0, bar).trimEnd(), headers)
    }

    fun join(url: String, headers: Map<String, String>): String =
        if (headers.isEmpty()) url
        else headers.entries.joinToString("&", "$url|") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8").replace("+", "%20")}" }

    /** Puts in what may be sent as a header; anything else would make every request fail. */
    fun MutableMap<String, String>.addHeader(name: String, value: String) {
        val proper = when (name.trim().lowercase()) {
            "user-agent", "http-user-agent" -> "User-Agent"
            "referer", "referrer", "http-referrer", "http-referer" -> "Referer"
            "origin", "http-origin" -> "Origin"
            else -> name.trim()
        }
        val clean = value.trim().filter { it in ' '..'~' }
        if (proper.isNotEmpty() && proper.all { it.isLetterOrDigit() && it.code < 128 || it == '-' } && clean.isNotEmpty()) put(proper, clean)
    }
}
