package nl.vanvrouwerff.iptv.data.tmdb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TmdbPostersTest {

    private fun film(title: String, date: String?, poster: String? = "/$date.jpg", original: String? = null) =
        TmdbMovieItem(id = 1, title = title, originalTitle = original, posterPath = poster, releaseDate = date)

    private fun pick(name: String, vararg films: TmdbMovieItem) =
        TmdbPosters.pick(name, films.toList())?.substringAfterLast('/')

    @Test fun `zelfde titel en jaar wint van een remake`() {
        assertEquals("1991-12-10.jpg", pick("Hook - 1991", film("Hook", "2019-01-01"), film("Hook", "1991-12-10")))
    }

    @Test fun `een jaar ernaast mag`() {
        assertEquals("2022-12-30.jpg", pick("Chor Nikal Ke Bhaga - 2023", film("Chor Nikal Ke Bhaga", "2022-12-30")))
    }

    @Test fun `andere titel of ander jaar geeft geen poster`() {
        assertNull(pick("Roma - 2018", film("Roma Termini", "2018-01-01")))
        assertNull(pick("Roma - 2018", film("Roma", "1972-03-16")))
    }

    @Test fun `zonder jaar telt de eerste met dezelfde titel`() {
        assertEquals("2018-08-25.jpg", pick("Roma", film("Roma", "2018-08-25"), film("Roma", "1972-03-16")))
    }

    @Test fun `oorspronkelijke titel telt ook en zonder poster niet`() {
        assertEquals("2026-01-01.jpg", pick("Os Crentes - 2026", film("The Believers", "2026-01-01", original = "Os Crentes")))
        assertNull(pick("Roma - 2018", film("Roma", "2018-08-25", poster = null)))
    }
}
