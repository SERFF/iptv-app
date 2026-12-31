package nl.vanvrouwerff.iptv.data.tmdb

import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import org.junit.Assert.assertEquals
import org.junit.Test

class TmdbCatalogueMatcherTest {

    private fun check(raw: String, expected: String) = assertEquals(expected, TmdbCatalogueMatcher.normalize(raw))

    @Test
    fun `reduces provider titles to the bare title`() {
        check("NL┃ Love of Your Life - 2026", "love of your life")
        check("MULTI┃The Meg - 2018", "the meg")
        check("NL┃ Penny's Shadow [NL Gesproken]", "penny s shadow")
        check("NL┃ Never Let Go HEVC", "never let go")
        check("TR-3D┃ Avatar 3D", "avatar")
        check("4K: Dune: Part Two (2024)", "dune part two")
        check("Film: Dune: Part Two", "dune part two")
        check("Dune: Part Two", "dune part two")
    }

    @Test
    fun `keeps a title that is itself a year or a tag`() {
        check("EN┃ 1917 (2019)", "1917")
        check("1917", "1917")
        check("NL┃ HD", "hd")
        check("NL┃ [onleesbaar", "onleesbaar")
        check("", "")
    }

    private fun film(id: String, name: String, group: String?) =
        Channel(id = id, name = name, logoUrl = null, groupTitle = group, streamUrl = null, epgChannelId = null, type = ContentType.MOVIE)

    @Test
    fun `prefers the viewer's language and keeps the TMDB order`() {
        val catalogue = listOf(
            film("fr", "Dune", "FR┃ ACTION"), film("en", "Dune", "EN┃ ACTION"), film("nl", "Dune", "NL┃ ACTIE"),
            film("de", "Up", "DE┃ KINDER"), film("multi", "Up", "MULTI┃ KIDS"),
        )
        val hits = TmdbCatalogueMatcher.match(listOf("Up", "Alien", "Dune"), { listOf(it) }, catalogue, listOf("NL", "EN"))
        assertEquals(listOf("multi", "nl"), hits.map { it.id })
    }
}
