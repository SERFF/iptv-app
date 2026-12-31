package nl.vanvrouwerff.iptv.ui.categories

import java.text.Collator
import java.util.Locale
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType

/** Order of the titles within one category. */
enum class CategorySort {
    PROVIDER, NEWEST, NAME, RATING;

    fun sorted(items: List<Channel>): List<Channel> = when (this) {
        PROVIDER -> items
        NEWEST -> items.sortedByDescending { it.newSince }
        NAME -> {
            val collator = Collator.getInstance(Locale("nl", "NL")).apply { strength = Collator.SECONDARY }
            items.map { it to collator.getCollationKey(it.name) }.sortedBy { it.second }.map { it.first }
        }
        // Titles without a rating come last, in the provider's order.
        RATING -> items.sortedByDescending { it.rating }
    }

    companion object {
        /** Live channels carry no rating and no useful date. */
        fun choicesFor(type: ContentType): List<CategorySort> =
            if (type == ContentType.TV) listOf(PROVIDER, NAME) else entries

        fun next(current: CategorySort, type: ContentType): CategorySort {
            val choices = choicesFor(type)
            return choices[(choices.indexOf(current) + 1).mod(choices.size)]
        }

        fun parse(stored: String?, type: ContentType): CategorySort =
            choicesFor(type).firstOrNull { it.name == stored } ?: PROVIDER
    }
}
