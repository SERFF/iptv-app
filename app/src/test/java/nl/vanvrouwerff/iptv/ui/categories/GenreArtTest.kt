package nl.vanvrouwerff.iptv.ui.categories

import nl.vanvrouwerff.iptv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GenreArtTest {
    @Test
    fun recognisesProviderNames() {
        assertEquals(R.drawable.genre_sport, GenreArt.of("|NL| SPORT")?.art)
        assertEquals(R.drawable.genre_sport, GenreArt.of("NL | Formule 1 HD")?.art)
        assertEquals(R.drawable.genre_scifi, GenreArt.of("Sci-Fi & Fantasy")?.art)
        assertEquals(R.drawable.genre_kids, GenreArt.of("DE Kinderfilme")?.art)
        assertEquals(R.drawable.genre_documentary, GenreArt.of("Docu's")?.art)
        assertEquals(R.drawable.genre_action, GenreArt.of("ACTIE")?.art)
    }

    @Test
    fun staysPlainWhenNothingFits() {
        assertNull(GenreArt.of("|NL| NEDERLAND"))
        assertNull(GenreArt.of("Automatisch toegevoegd"))
        assertNull(GenreArt.of("XXX Adult Action"))
        assertNull(GenreArt.of(null))
    }
}
