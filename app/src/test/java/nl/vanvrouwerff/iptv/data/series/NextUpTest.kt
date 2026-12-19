package nl.vanvrouwerff.iptv.data.series

import nl.vanvrouwerff.iptv.ui.seriesdetail.Episode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextUpTest {

    private fun episode(season: Int, number: Int) = Episode(
        id = "$season-$number",
        rawId = "$season$number",
        seasonNumber = season,
        episodeNumber = number,
        title = "Aflevering $number",
        streamUrl = "http://x/$season/$number",
        coverUrl = null,
        plot = null,
        durationSecs = 60,
        airDate = null,
    )

    private val all = listOf(episode(1, 1), episode(1, 2), episode(2, 1))

    @Test
    fun `continues into the next season and stops after the last`() {
        assertEquals("1-2", NextUp.episodeAfter(all, "1-1")?.id)
        assertEquals("2-1", NextUp.episodeAfter(all, "1-2")?.id)
        assertNull(NextUp.episodeAfter(all, "2-1"))
        assertNull(NextUp.episodeAfter(all, "weg"))
    }
}
