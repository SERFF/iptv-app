package nl.vanvrouwerff.iptv.data

import nl.vanvrouwerff.iptv.data.db.ProfileEntity

/**
 * What a profile may see. A kids profile never sees adult categories; once categories are ticked
 * for it, it sees only those. Anything new or renamed at the provider then stays hidden until ticked.
 */
data class ContentFilter(val isKids: Boolean, val allowed: Set<String> = emptySet()) {

    /** True when only the ticked categories may be shown. */
    val onlyTicked: Boolean get() = isKids && allowed.isNotEmpty()

    fun allows(type: ContentType, category: String?): Boolean = when {
        !isKids -> true
        AdultContent.isAdultCategory(category) -> false
        allowed.isEmpty() -> true
        else -> category != null && key(type, category) in allowed
    }

    fun allows(channel: Channel): Boolean = allows(channel.type, channel.groupTitle)

    fun filter(channels: List<Channel>): List<Channel> = if (isKids) channels.filter(::allows) else channels

    /** The ticked categories of [type], or null when this filter is not limited to those. */
    fun tickedOf(type: ContentType): List<String>? {
        if (!onlyTicked) return null
        val prefix = key(type, "")
        return allowed.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
    }

    companion object {
        /** The same name can be a category of channels, films and series, so the type is part of it. */
        fun key(type: ContentType, category: String): String = "${type.name}:$category"

        fun of(profile: ProfileEntity): ContentFilter = ContentFilter(profile.isKids, parse(profile.allowedCategories))

        fun parse(stored: String): Set<String> = stored.split('\n').filterTo(LinkedHashSet()) { it.isNotBlank() }

        fun format(allowed: Set<String>): String = allowed.joinToString("\n")
    }
}
