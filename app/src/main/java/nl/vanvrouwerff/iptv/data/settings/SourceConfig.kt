package nl.vanvrouwerff.iptv.data.settings

sealed interface SourceConfig {
    data class M3u(val url: String) : SourceConfig
    data class Xtream(val host: String, val username: String, val password: String) : SourceConfig
}

/** Identifies the provider account (not the password), hashed so it can be stored freely. */
fun SourceConfig.fingerprint(): String {
    val identity = when (this) {
        is SourceConfig.M3u -> "m3u|$url"
        is SourceConfig.Xtream -> "xtream|${host.trimEnd('/').lowercase()}|$username"
    }
    return java.security.MessageDigest.getInstance("SHA-256")
        .digest(identity.toByteArray())
        .joinToString("") { "%02x".format(it) }
}
