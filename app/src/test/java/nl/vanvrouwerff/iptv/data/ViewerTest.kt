package nl.vanvrouwerff.iptv.data

import nl.vanvrouwerff.iptv.data.db.ProfileEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewerTest {

    private fun profile(id: String, kids: Boolean) =
        ProfileEntity(id = id, name = id, colorArgb = 0, sortIndex = 0, createdAt = 0L, isKids = kids)

    @Test
    fun `takes the kids setting of the active profile`() {
        val profiles = listOf(profile("ouder", false), profile("kind", true))
        assertEquals(Viewer("ouder", ContentFilter(false)), Viewer.of("ouder", profiles))
        assertEquals(Viewer("kind", ContentFilter(true)), Viewer.of("kind", profiles))
    }

    @Test
    fun `a profile that is not loaded yet is unknown, not an adult`() {
        assertNull(Viewer.of("kind", listOf(profile("ouder", false))))
        assertNull(Viewer.of("kind", emptyList()))
    }
}
