package nl.vanvrouwerff.iptv.ui.guide

import nl.vanvrouwerff.iptv.data.db.ProgrammeEntity
import nl.vanvrouwerff.iptv.data.live.LiveGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideStateTest {

    private fun groups(vararg titles: String) = titles.map { LiveGroup(it, emptyList()) }

    private val open = GuideState(
        loading = false,
        groups = groups("Sport", "Volwassenen"),
        groupIndex = 1,
        numberById = mapOf("a" to 1),
        fromMs = 10L,
        toMs = 20L,
        programmesByKey = mapOf("k" to listOf(ProgrammeEntity("k", 10L, 20L, "Film", null))),
    )

    @Test
    fun `keeps the chosen category when favourites appear in front of it`() {
        val next = open.withChannels(groups("Favorieten", "Sport", "Volwassenen"), emptyMap())
        assertEquals("Volwassenen", next.group?.title)
    }

    @Test
    fun `falls back to the first group when the chosen one is gone`() {
        assertEquals("Sport", open.withChannels(groups("Sport"), emptyMap()).group?.title)
        assertNull(open.withChannels(emptyList(), emptyMap()).group)
    }

    @Test
    fun `a new viewer starts without the previous channels and programmes`() {
        val next = open.forNewViewer()
        assertTrue(next.loading)
        assertTrue(next.groups.isEmpty() && next.programmesByKey.isEmpty() && next.numberById.isEmpty())
        assertEquals(10L, next.fromMs)
    }
}
