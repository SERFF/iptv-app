package nl.vanvrouwerff.iptv.data.xtream

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Values that panels send as text, number, empty string or not at all. */
internal object XtreamFields {

    /** Rating out of ten; 0 when there is none. Some panels only fill the one out of five. */
    fun rating(outOfTen: JsonElement?, outOfFive: JsonElement?): Float {
        number(outOfTen)?.takeIf { it > 0 && it <= 10 }?.let { return it.toFloat() }
        return number(outOfFive)?.takeIf { it > 0 && it <= 5 }?.let { (it * 2).toFloat() } ?: 0f
    }

    /** Unix seconds to epoch millis; 0 when missing or not a date. */
    fun epochMs(seconds: JsonElement?): Long =
        number(seconds)?.toLong()?.takeIf { it in 1..MAX_SECONDS }?.times(1000) ?: 0L

    /** First picture address in a text or a list of them; panels send either. */
    fun firstUrl(value: JsonElement?): String? {
        val candidates = (value as? JsonArray)?.toList() ?: listOfNotNull(value)
        return candidates.firstNotNullOfOrNull { item ->
            (item as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        }
    }

    private fun number(value: JsonElement?): Double? =
        (value as? JsonPrimitive)?.contentOrNull?.trim()?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() }

    private const val MAX_SECONDS = 9_999_999_999L
}
