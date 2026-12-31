package nl.vanvrouwerff.iptv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentFilterTest {

    private val ticked = setOf(ContentFilter.key(ContentType.TV, "NL KIDS"), ContentFilter.key(ContentType.MOVIE, "Animatie"))

    @Test
    fun `other profiles see everything, also when categories were ticked before`() {
        assertTrue(ContentFilter(isKids = false, allowed = ticked).allows(ContentType.TV, "XXX"))
        assertNull(ContentFilter(isKids = false, allowed = ticked).tickedOf(ContentType.TV))
    }

    @Test
    fun `without a choice only adult categories are hidden`() {
        val filter = ContentFilter(isKids = true)
        assertTrue(filter.allows(ContentType.TV, "Nederland"))
        assertTrue(filter.allows(ContentType.TV, null))
        assertFalse(filter.allows(ContentType.TV, "XXX"))
    }

    @Test
    fun `with a choice only the ticked categories remain`() {
        val filter = ContentFilter(isKids = true, allowed = ticked)
        assertTrue(filter.allows(ContentType.TV, "NL KIDS"))
        assertFalse(filter.allows(ContentType.TV, "Nederland"))
        assertFalse(filter.allows(ContentType.TV, null))
        assertFalse(filter.allows(ContentType.SERIES, "Animatie"))
        assertEquals(listOf("Animatie"), filter.tickedOf(ContentType.MOVIE))
        assertEquals(emptyList<String>(), filter.tickedOf(ContentType.SERIES))
    }

    @Test
    fun `an adult category stays hidden even when it was ticked`() {
        assertFalse(ContentFilter(true, setOf(ContentFilter.key(ContentType.TV, "Adult"))).allows(ContentType.TV, "Adult"))
    }

    @Test
    fun `survives storing`() {
        assertEquals(ticked, ContentFilter.parse(ContentFilter.format(ticked)))
        assertEquals(emptySet<String>(), ContentFilter.parse(""))
    }
}
