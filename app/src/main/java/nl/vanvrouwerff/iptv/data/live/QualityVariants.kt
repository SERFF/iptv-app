package nl.vanvrouwerff.iptv.data.live

import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ProviderPrefix
import java.text.Normalizer
import kotlin.math.abs

/** Providers list a channel once per quality: "RTL 4 HD", "RTL 4 FHD", "RTL 4 ᴿᴬᵂ". */
object QualityVariants {

    private val RANKS = mapOf(
        "sd" to 1, "lq" to 1, "576p" to 1, "480p" to 1,
        "hd" to 2, "720p" to 2, "hq" to 2,
        "fhd" to 3, "fullhd" to 3, "1080p" to 3, "1080i" to 3,
        "uhd" to 4, "4k" to 4, "2160p" to 4, "8k" to 5,
    )
    /** Says something about the stream, but not how sharp it is. */
    private val OTHER_TAGS = setOf("hevc", "h265", "x265", "h264", "x264", "raw", "50fps", "60fps", "backup")
    private const val USUAL_RANK = 2

    private val separators = Regex("""[^\p{L}\p{M}\d+&]+""")
    private val dottedCodec = Regex("""\b([hx])\.(26[45])\b""")

    private class Name(val base: String, val rank: Int)

    /** The other qualities of [channel] in [all], the likeliest to work first: just as sharp or a bit less. */
    fun of(channel: Channel, all: List<Channel>): List<Channel> {
        val own = parse(channel.name)
        if (own.base.isEmpty()) return emptyList()
        return all.asSequence()
            .filter { it.id != channel.id && !fromAnotherCountry(channel, it) }
            .map { it to parse(it.name) }
            .filter { (_, name) -> name.base == own.base }
            .sortedWith(compareBy({ (_, name) -> name.rank > own.rank }, { (_, name) -> abs(name.rank - own.rank) }))
            .map { it.first }
            .toList()
    }

    private fun parse(name: String): Name {
        // NFKC turns the small raised letters providers like into ordinary ones.
        val plain = Normalizer.normalize(name, Normalizer.Form.NFKC).lowercase().replace(dottedCodec, "$1$2")
        val words = plain.split(separators).filter { it.isNotEmpty() }
        val base = words.filter { it !in RANKS && it !in OTHER_TAGS }.joinToString(" ")
        return Name(base, words.mapNotNull(RANKS::get).maxOrNull() ?: USUAL_RANK)
    }

    /** RTL and Discovery exist in several countries under the same name. */
    private fun fromAnotherCountry(a: Channel, b: Channel): Boolean =
        differ(ProviderPrefix.code(a.groupTitle), ProviderPrefix.code(b.groupTitle)) ||
            differ(countryOf(a.epgChannelId), countryOf(b.epgChannelId))

    private fun differ(a: String?, b: String?) = a != null && b != null && a != b

    /** Guide ids look like "npo1.nl". */
    private fun countryOf(guideId: String?): String? =
        guideId?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.length == 2 && it.all(Char::isLetter) }
}
