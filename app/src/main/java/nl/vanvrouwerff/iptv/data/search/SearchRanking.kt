package nl.vanvrouwerff.iptv.data.search

/** Text matching for search: every typed word must occur, the best matches come first. */
object SearchRanking {

    private val COMBINING_MARKS = Regex("\\p{M}+")
    private val SEPARATORS = Regex("[^\\p{L}\\p{N}]+")

    /** Lowercase, without accents, punctuation as spaces: "Spider-Man: Één" → "spider man een". */
    fun normalize(text: String): String =
        java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .lowercase()
            .replace(SEPARATORS, " ")
            .trim()

    class Query(text: String) {
        val full = normalize(text)
        val words = full.split(' ').filter { it.isNotEmpty() }
        val squashed = full.replace(" ", "")
        val isEmpty get() = words.isEmpty()
    }

    /** Lower is better; null when [name] (already normalized) doesn't match. */
    fun score(name: String, query: Query): Int? {
        if (query.isEmpty) return null
        if (name == query.full) return 0
        if (name.startsWith(query.full)) return 1
        val padded = " $name"
        if (query.words.all { " $it" in padded }) return if (" ${query.full}" in padded) 2 else 3
        if (query.words.all { it in name }) return 4
        // "swat" for "S.W.A.T.", "spiderman" for "Spider-Man".
        if (query.squashed.length >= MIN_SQUASHED && query.squashed in name.replace(" ", "")) return 5
        return null
    }

    private const val MIN_SQUASHED = 4
}
