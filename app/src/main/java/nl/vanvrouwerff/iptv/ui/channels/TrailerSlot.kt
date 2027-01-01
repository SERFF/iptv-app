package nl.vanvrouwerff.iptv.ui.channels

/**
 * Holds the one player behind a trailer. Whatever goes wrong while making it ends in [onError]
 * and not in a crash, and a player that was made is always released, exactly once, whether or
 * not it ever became ready.
 */
internal class TrailerSlot<V : Any>(
    private val release: (V) -> Unit,
    private val onError: (Throwable) -> Unit,
) {
    private var view: V? = null

    /** False once the player is gone; late messages from it no longer count. */
    val isActive: Boolean get() = view != null

    /** Makes and starts the player; null when that fails. */
    fun open(create: () -> V, start: (V) -> Unit): V? {
        close()
        return try {
            create().also {
                view = it
                start(it)
            }
        } catch (e: Exception) {
            failed(e)
        } catch (e: LinkageError) {
            // A WebView that is missing or half updated.
            failed(e)
        }
    }

    private fun failed(cause: Throwable): V? {
        close()
        onError(cause)
        return null
    }

    fun close() {
        val current = view ?: return
        view = null
        runCatching { release(current) }
    }
}
