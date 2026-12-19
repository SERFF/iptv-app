package nl.vanvrouwerff.iptv.data.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRankingTest {

    private fun score(name: String, query: String) =
        SearchRanking.score(SearchRanking.normalize(name), SearchRanking.Query(query))

    @Test
    fun `accents, case and punctuation don't matter`() {
        assertEquals("creme brulee", SearchRanking.normalize("  Crème Brûlée! "))
        assertEquals(0, score("Pokémon", "pokemon"))
        assertNotNull(score("Spider-Man: No Way Home", "spider man"))
        assertNotNull(score("Spider-Man", "spiderman"))
        assertNotNull(score("S.W.A.T.", "swat"))
    }

    @Test
    fun `words may come in any order and half typed`() {
        assertNotNull(score("De Stille Haven", "haven stil"))
        assertNull(score("De Stille Haven", "haven film"))
    }

    @Test
    fun `better matches rank higher`() {
        val names = listOf("Het Journaal Extra", "Jeugdjournaal", "Journaal", "Journaal 20:00")
        assertEquals(
            listOf("Journaal", "Journaal 20:00", "Het Journaal Extra", "Jeugdjournaal"),
            names.sortedBy { score(it, "journaal") },
        )
    }

    @Test
    fun `an empty query matches nothing`() {
        assertNull(score("Film", "  - "))
        assertTrue(SearchRanking.Query("").isEmpty)
    }
}
