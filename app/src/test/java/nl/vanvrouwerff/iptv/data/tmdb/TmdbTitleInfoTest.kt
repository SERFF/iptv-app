package nl.vanvrouwerff.iptv.data.tmdb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TmdbTitleInfoTest {

    private fun item(id: Long, name: String, original: String? = null) =
        TmdbTvItem(id = id, name = name, originalName = original)

    @Test fun takesTheSameTitle() {
        val results = listOf(item(1, "The Office (Extras)"), item(2, "The Office"))
        assertEquals(2L, TmdbTitleInfo.pickSeries("The Office (2005)", results)?.id)
    }

    @Test fun originalTitleCounts() =
        assertEquals(3L, TmdbTitleInfo.pickSeries("La Casa de Papel", listOf(item(3, "Money Heist", "La Casa de Papel")))?.id)

    @Test fun anotherSeriesIsNoMatch() =
        assertNull(TmdbTitleInfo.pickSeries("Undercover", listOf(item(4, "Undercover Boss"))))

    @Test fun dutchOverview() {
        fun of(language: String, text: String?) = TmdbTranslation(language, TmdbTranslatedText(text))
        assertEquals("Verhaal", overviewOf(TmdbTranslations(listOf(of("de", "Geschichte"), of("nl", "Verhaal"))), "Story"))
        assertEquals("Story", overviewOf(TmdbTranslations(listOf(of("nl", ""))), "Story"))
        assertEquals("Vervolg op Dune", overviewOf(null, "Vervolg op *Dune*"))
        assertNull(overviewOf(null, ""))
    }

    @Test fun year() {
        assertEquals("2005", "2005-03-24".year())
        assertNull("".year())
    }
}
