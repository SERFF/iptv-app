package nl.vanvrouwerff.iptv.data

/** The language or package tag providers put before a name: "NL┃ ", "┃EN┃ ", "FR-HEVC┃ ", "|IR| ". */
object ProviderPrefix {

    private const val SPACE = """[\s\u00A0]"""
    private val pattern = Regex(
        """^$SPACE*(?:[|┃│｜]$SPACE*)?([\p{L}\d+]{2,9}(?:[ |\-][\p{L}\d+\-]{1,6})?)[\s\u00A0❄]*[┃│｜]$SPACE*""" +
            """|^$SPACE*\|$SPACE*([\p{L}\d+]{2,9})$SPACE*\|$SPACE*""",
    )

    fun code(raw: String?): String? {
        val match = pattern.find(raw ?: return null) ?: return null
        return match.groupValues.drop(1).first { it.isNotEmpty() }.uppercase()
    }

    fun strip(raw: String): String = pattern.replaceFirst(raw, "")
}
