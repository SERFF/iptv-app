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
    private val shortWords = setOf("new", "top", "max", "fun", "all", "day", "pop", "war", "art")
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

    /** Drops a trailing "(2021)" when that year is already shown next to the title. */
    fun withoutYear(name: String, year: String?): String {
        if (year.isNullOrBlank()) return name
        return name.removeSuffix("($year)").trim().ifEmpty { name }
    }
}
