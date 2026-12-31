package nl.vanvrouwerff.iptv.data.settings

/** The source as it is stored, with its secret sealed, or still readable when it dates from before that. */
data class StoredSource(
    val isM3u: Boolean,
    val host: String = "",
    val username: String = "",
    val plain: String? = null,
    val sealed: String? = null,
) {
    /** What the app can work with. Opening the seal may take a while. */
    fun read(box: SecretBox): SourceState {
        if (!isM3u && (host.isBlank() || username.isBlank())) return SourceState.None
        if (plain == null && sealed == null) return if (isM3u) SourceState.None else ready("")
        // Sealed first: it is the newer of the two, should both be there.
        val secret = sealed?.let(box::open) ?: plain ?: return SourceState.Locked(isM3u, host, username)
        return if (isM3u && secret.isBlank()) SourceState.None else ready(secret)
    }

    private fun ready(secret: String) = SourceState.Ready(
        if (isM3u) SourceConfig.M3u(secret) else SourceConfig.Xtream(host, username, secret),
    )
}

sealed interface SourceState {
    data object None : SourceState
    data class Ready(val config: SourceConfig) : SourceState

    /** There is a source, but its login can't be read. Only the login has to be typed again. */
    data class Locked(val isM3u: Boolean, val host: String, val username: String) : SourceState
}
