package nl.vanvrouwerff.iptv.ui.channels

import nl.vanvrouwerff.iptv.data.search.SearchRanking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NormalizeForSearchTest {

    @Test
    fun stripsAccentsAndCase() {
        assertEquals("pokemon", SearchRanking.normalize("Pokémon"))
        assertEquals("creme brulee", SearchRanking.normalize("  Crème Brûlée "))
    }

    @Test
    fun accentlessQueryMatchesAccentedTitle() {
        assertTrue(SearchRanking.normalize("Pokémon: De Film").contains(SearchRanking.normalize("pokemon")))
    }
}
