package nl.vanvrouwerff.iptv.data.series

import nl.vanvrouwerff.iptv.data.db.WatchProgressEntity
import nl.vanvrouwerff.iptv.ui.seriesdetail.Episode
import nl.vanvrouwerff.iptv.ui.seriesdetail.SeriesSeason
import nl.vanvrouwerff.iptv.ui.seriesdetail.computeNextUp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchedMarksTest {

    private fun episode(season: Int, number: Int, secs: Long = 0) = Episode(
        id = "s$season-e$number", rawId = "", seasonNumber = season, episodeNumber = number, title = "",
        streamUrl = "", coverUrl = null, plot = null, durationSecs = secs,
    )

    private val one = SeriesSeason(1, "1", (1..3).map { episode(1, it) })
    private val two = SeriesSeason(2, "2", (1..3).map { episode(2, it) })

    @Test
    fun `after a whole season the next one is up`() {
        val rows = WatchedMarks.watchedProgress("p", one.episodes, emptyMap(), now = 1_000)
        assertEquals("s2-e1", computeNextUp(listOf(one, two), rows)?.episode?.id)
        assertEquals(1_000L, rows.last().updatedAt)
    }

    @Test
    fun `the best known duration counts`() {
        val known = WatchProgressEntity("p", "s1-e1", positionMs = 5, durationMs = 90_000, updatedAt = 1)
        val rows = WatchedMarks.watchedProgress(
            "p", listOf(episode(1, 1, secs = 60), episode(1, 2, secs = 60), episode(1, 3)), mapOf("s1-e1" to known), 1_000,
        )
        assertEquals(listOf(90_000L, 60_000L, 1L), rows.map { it.durationMs })
        assertTrue(rows.all { it.positionMs == it.durationMs })
    }
}
