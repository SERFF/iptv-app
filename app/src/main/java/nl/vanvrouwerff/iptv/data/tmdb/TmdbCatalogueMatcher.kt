package nl.vanvrouwerff.iptv.data.tmdb

import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ProviderPrefix

/**
 * Shared fuzzy title-matcher core. TMDB returns clean titles ("Dune: Part Two"); Xtream
 * provider titles are routinely cluttered with year suffixes, language tags, and release
 * tags ("4K Film: Dune Part Two 2024"). Normalise both sides before comparing.
 *
 * The match is intentionally conservative — we only surface titles that ALSO exist in the
 * user's catalogue. A rail full of "you can't watch this" items would be frustrating.
 *
 * SeriesMatcher and MovieMatcher are thin type-specific wrappers around this core; they
 * only differ in how they extract candidate titles from their TMDB DTO (name/originalName
 * vs title/originalTitle).
 */
object TmdbCatalogueMatcher {

    private val QualityPrefix = Regex("^(4k|hd|fhd|uhd|sd)\\s*[:|-]\\s*")
    private val TypePrefix = Regex("^(series|serie|tv|film|movie|vod)\\s*[:|-]\\s*")
    private val ReleaseTags = setOf("hevc", "4k", "uhd", "fhd", "hd", "3d", "1080p", "720p", "multi")

    /**
     * Title without language prefix, "[NL Gesproken]", year and release tags, in lowercase
     * letters and digits. Runs over the whole catalogue (170k+ films), so it walks the text once.
     */
    fun normalize(raw: String): String {
        var s = ProviderPrefix.strip(raw).trim().lowercase()
        s = QualityPrefix.replaceFirst(s, "")
        s = TypePrefix.replaceFirst(s, "")
        val words = ArrayList<String>(8)
        val word = StringBuilder()
        var i = 0
        while (i <= s.length) {
            val c = if (i < s.length) s[i] else ' '
            if (c in 'a'..'z' || c in '0'..'9') {
                word.append(c)
            } else {
                if (word.isNotEmpty()) words += word.toString()
                word.setLength(0)
                if (c == '[') i = s.indexOf(']', i).takeIf { it > 0 } ?: i
            }
            i++
        }
        val title = words.filterNot(::isYear).toMutableList()
        while (title.size > 1 && title.last() in ReleaseTags) title.removeAt(title.lastIndex)
        return title.ifEmpty { words.take(1) }.joinToString(" ")
    }

    private fun isYear(word: String) =
        word.length == 4 && (word.startsWith("19") || word.startsWith("20")) && word.all { it.isDigit() }

    /** Lower is better: the viewer's own languages first, then multi-language, then the rest. */
    fun languageRank(category: String?, languages: List<String>): Int {
        val code = ProviderPrefix.code(category)?.substringBefore('-')
        val index = languages.indexOf(code)
        return when {
            index >= 0 -> index
            code == "MULTI" || code == null -> languages.size
            else -> languages.size + 1
        }
    }

    /**
     * The catalogue entries that match a TMDB list, in TMDB order. Titles often exist once per
     * language; [languages] decides which one wins.
     */
    fun <T> match(
        tmdb: List<T>,
        titles: (T) -> List<String>,
        catalogue: List<Channel>,
        languages: List<String>,
    ): List<Channel> {
        val wanted = tmdb.map { item -> titles(item).map(::normalize).filter { it.isNotEmpty() } }
        val keys = wanted.flatten().toHashSet()
        if (keys.isEmpty() || catalogue.isEmpty()) return emptyList()

        val best = HashMap<String, Channel>(keys.size * 2)
        catalogue.forEach { ch ->
            val key = normalize(ch.name)
            if (key !in keys) return@forEach
            val current = best[key]
            if (current == null ||
                languageRank(ch.groupTitle, languages) < languageRank(current.groupTitle, languages)
            ) best[key] = ch
        }
        return wanted.mapNotNull { names -> names.firstNotNullOfOrNull { best[it] } }.distinctBy { it.id }
    }
}
