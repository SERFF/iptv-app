package nl.vanvrouwerff.iptv.data

/** Strips provider noise ("|NL| ", "NL: ", trailing "|") from channel and category names for display. */
object DisplayNames {

    private const val BARS = "|┃│｜ǀ"
    private val bracketed = Regex("""^\s*[$BARS\[(]\s*[A-Za-z]{2,3}\s*[$BARS\])]\s*""")
    private val colon = Regex("""^\s*[A-Z]{2,3}\s*:\s*""")
    private val dashOrPipe = Regex("""^\s*[A-Z]{2}\s*[$BARS\-–]\s+""")
    private val edgeSeparators = Regex("""^[\s$BARS\-–:•·]+|[\s$BARS\-–:•·]+$""")

    private val repeatedSpaces = Regex("""\s{2,}""")

    fun clean(raw: String): String {
        var s = ProviderPrefix.strip(raw.trim { it == '☰' || it.isWhitespace() })
        s = bracketed.replaceFirst(s, "")
        s = colon.replaceFirst(s, "")
        s = dashOrPipe.replaceFirst(s, "")
        s = edgeSeparators.replace(s, "")
        s = repeatedSpaces.replace(s, " ")
        return s.ifBlank { raw.trim() }
    }

    private val word = Regex("""\p{L}[\p{L}']*""")
    private val lowercaseWords = setOf("en", "of", "de", "het", "van", "voor", "in", "op", "met", "uit", "the", "for", "and", "to", "und", "der", "die", "das", "et", "la", "le", "les")
    private val shortWords = setOf("new", "top", "max", "fun", "all", "day", "pop", "war", "art", "sci", "fi")
    private val abbreviations = setOf("ESPN", "HEVC", "IPTV", "UEFA", "FIFA", "DAZN", "FULLHD", "MOTOGP", "NASA", "XXXX")

    /**
     * A category the provider wrote in capitals reads as "Nederland HD", not "NEDERLAND HD".
     * Other languages keep their code, or a large catalogue shows "Netflix" five times.
     */
    fun category(raw: String): String {
        val code = ProviderPrefix.code(raw)?.takeIf { it != HOME_LANGUAGE }
        val name = inNormalCase(clean(raw))
        return if (code == null) name else "$name · $code"
    }

    private const val HOME_LANGUAGE = "NL"

    private fun inNormalCase(name: String): String {
        if (name.any { it.isLowerCase() }) return name
        var first = true
        return word.replace(name) { match ->
            val text = match.value
            val lower = text.lowercase()
            val capitalised = lower.replaceFirstChar { it.uppercase() }
            val result = when {
                lower in lowercaseWords -> if (first) capitalised else lower
                lower in shortWords -> capitalised
                text.length <= 3 || text in abbreviations -> text
                else -> capitalised
            }
            first = false
            result
        }
    }

    private val yearAtEnd = Regex("""^(.+?)\s*(?:\(((?:19|20)\d{2})\)|\s[-–]\s*((?:19|20)\d{2}))\s*$""")

    /** "De Stille Haven (2021)" or "De Stille Haven - 2021" as title and year; the year is null without one. */
    fun splitYear(name: String): Pair<String, String?> {
        val match = yearAtEnd.find(name) ?: return name to null
        return match.groupValues[1].trim() to match.groupValues[2].ifEmpty { match.groupValues[3] }
    }

    /** "6.487" and "6,5" as "6,5"; null when there is no rating. */
    fun rating(raw: String?): String? = rating(raw?.trim()?.replace(',', '.')?.toFloatOrNull() ?: 0f)

    fun rating(outOfTen: Float): String? =
        if (outOfTen > 0f) String.format(java.util.Locale.forLanguageTag("nl-NL"), "%.1f", outOfTen) else null

    /** Drops a trailing "(2021)" when that year is already shown next to the title. */
    fun withoutYear(name: String, year: String?): String {
        if (year.isNullOrBlank()) return name
        return splitYear(name).let { (title, own) -> if (own == year) title else name }
    }
}
