package nl.vanvrouwerff.iptv.ui.categories

import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import org.junit.Assert.assertEquals
import org.junit.Test

class CategorySortTest {

    private fun film(name: String, rating: Float = 0f, newSince: Long = 0) =
        Channel(name, name, null, null, "", null, ContentType.MOVIE, rating = rating, newSince = newSince)

    private fun CategorySort.names(vararg films: Channel) = sorted(films.toList()).map { it.name }

    @Test
    fun `name ignores case and accents`() {
        assertEquals(listOf("Abel", "Echo", "élan", "zebra"), CategorySort.NAME.names(film("zebra"), film("Echo"), film("Abel"), film("élan")))
    }

    @Test
    fun `newest first`() {
        assertEquals(listOf("c", "a", "b"), CategorySort.NEWEST.names(film("a", newSince = 5), film("b"), film("c", newSince = 9)))
    }

    @Test
    fun `unrated titles come last in their own order`() {
        assertEquals(
            listOf("good", "fair", "x", "a"),
            CategorySort.RATING.names(film("x"), film("fair", 6f), film("a"), film("good", 8.1f)),
        )
    }

    @Test
    fun `live channels skip rating and date`() {
        assertEquals(CategorySort.NAME, CategorySort.next(CategorySort.PROVIDER, ContentType.TV))
        assertEquals(CategorySort.PROVIDER, CategorySort.next(CategorySort.NAME, ContentType.TV))
        assertEquals(CategorySort.PROVIDER, CategorySort.parse("RATING", ContentType.TV))
        assertEquals(CategorySort.RATING, CategorySort.parse("RATING", ContentType.SERIES))
    }
}
