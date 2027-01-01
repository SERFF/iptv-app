package nl.vanvrouwerff.iptv.ui.channels

import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueWatchingTest {

    private fun item(id: String, type: ContentType) =
        Channel(id = id, name = id, logoUrl = null, groupTitle = null, streamUrl = "x", epgChannelId = null, type = type)

    @Test
    fun `many recent episodes leave the films where they are`() {
        val films = (1..5).map { item("film$it", ContentType.MOVIE) to it.toLong() }
        val episodes = (1..20).map { item("afl$it", ContentType.SERIES) to 100L + it }

        val list = newestFirst(films, episodes)

        assertEquals(listOf("film5", "film4", "film3", "film2", "film1"), list.filter { it.type == ContentType.MOVIE }.map { it.id })
        assertEquals(20, list.count { it.type == ContentType.SERIES })
    }

    @Test
    fun `the latest comes first, whatever its kind`() {
        val list = newestFirst(
            listOf(item("film", ContentType.MOVIE) to 2L),
            listOf(item("oud", ContentType.SERIES) to 1L, item("nieuw", ContentType.SERIES) to 3L),
        )
        assertEquals(listOf("nieuw", "film", "oud"), list.map { it.id })
    }
}
