package nl.vanvrouwerff.iptv.data

import nl.vanvrouwerff.iptv.data.db.ProfileEntity

/** Who is watching. One value, so a new profile is never combined with the old one's filter. */
data class Viewer(val profileId: String, val filter: ContentFilter) {
    val isKids: Boolean get() = filter.isKids

    companion object {
        /** Null while the profile isn't known (yet): better to show nothing than adult channels to a child. */
        fun of(activeId: String, profiles: List<ProfileEntity>): Viewer? =
            profiles.firstOrNull { it.id == activeId }?.let { Viewer(it.id, ContentFilter.of(it)) }
    }
}
