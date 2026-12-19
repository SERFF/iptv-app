package nl.vanvrouwerff.iptv.player

/** Countdown arithmetic for the sleep timer; times are milliseconds of elapsed realtime. */
internal object SleepTimer {
    val CHOICES_MINUTES = listOf(0, 30, 60, 90)
    /** Stop when the episode that is playing has finished, however long that takes. */
    const val AFTER_EPISODE = -1
    const val NOTICE_MS = 60_000L
    private const val FADE_MS = 10_000L

    /** 1 until the last ten seconds, then down to 0. */
    fun volume(remainingMs: Long): Float = (remainingMs.toFloat() / FADE_MS).coerceIn(0f, 1f)

    /** Minutes are rounded up: a 30-minute timer starts at "30 min", not "29 min". */
    fun minutesLeft(remainingMs: Long): Int = ((remainingMs + 59_999) / 60_000).toInt().coerceAtLeast(0)
}
