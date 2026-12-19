package nl.vanvrouwerff.iptv.data

/** One way to write a length of time, everywhere in the app: "45 s", "9 min", "1 u 12 min". */
object Durations {
    fun label(ms: Long): String {
        if (ms < 60_000) return "${(ms / 1000).coerceAtLeast(0)} s"
        val minutes = ms / 60_000
        val hours = minutes / 60
        val rest = minutes % 60
        return when {
            hours == 0L -> "$rest min"
            rest == 0L -> "$hours u"
            else -> "$hours u $rest min"
        }
    }
}
