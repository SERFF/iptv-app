package nl.vanvrouwerff.iptv.data.repo

import nl.vanvrouwerff.iptv.data.ContentType
import org.junit.Assert.assertEquals
import org.junit.Test

class EmptiedTypesTest {

    private val all = listOf("TV", "MOVIE", "SERIES")

    @Test
    fun `a stored type that comes back empty is kept`() {
        assertEquals(
            setOf(ContentType.MOVIE),
            PlaylistRefreshUseCase.emptiedTypes(all, setOf(ContentType.TV, ContentType.SERIES)),
        )
        assertEquals(ContentType.entries.toSet(), PlaylistRefreshUseCase.emptiedTypes(all, emptySet()))
    }

    @Test
    fun `nothing to keep when everything came in or was never there`() {
        assertEquals(emptySet<ContentType>(), PlaylistRefreshUseCase.emptiedTypes(all, ContentType.entries.toSet()))
        assertEquals(emptySet<ContentType>(), PlaylistRefreshUseCase.emptiedTypes(listOf("TV"), setOf(ContentType.TV)))
        assertEquals(emptySet<ContentType>(), PlaylistRefreshUseCase.emptiedTypes(emptyList(), emptySet()))
    }
}
