package nl.vanvrouwerff.iptv.data.series

import nl.vanvrouwerff.iptv.data.remote.HttpClient
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import nl.vanvrouwerff.iptv.data.xtream.XtreamSeriesInfoResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesRepositoryTest {

    private val source = SourceConfig.Xtream("http://host.tv:8080", "user", "pass")

    private fun seasons(json: String) = SeriesRepository.buildSeasons(
        HttpClient.json.decodeFromString(XtreamSeriesInfoResponse.serializer(), json),
        source,
    )

    @Test
    fun `an episode with an empty info array does not break the series`() {
        val result = seasons(
            """{"info":[],"episodes":{"1":[
                {"id":"11","episode_num":1,"title":"Een","info":{"duration_secs":60}},
                {"id":"12","episode_num":2,"title":"Twee","info":[]}]}}""",
        )
        assertEquals(listOf("Een", "Twee"), result.single().episodes.map { it.title })
        assertEquals(60L, result.single().episodes[0].durationSecs)
        assertEquals(0L, result.single().episodes[1].durationSecs)
    }

    @Test
    fun `a malformed field costs the info, not the episode`() {
        val result = seasons(
            """{"episodes":{"1":[
                {"id":1,"episode_num":"1","title":"Een","info":{"duration_secs":"onbekend","plot":"x"}},
                {"id":2,"episode_num":"2","title":"Twee"}]}}""",
        )
        assertEquals(listOf(1, 2), result.single().episodes.map { it.episodeNumber })
        assertNull(result.single().episodes[0].plot)
    }

    @Test
    fun `seasons may also come as a plain list`() {
        val result = seasons("""{"episodes":[[{"id":1,"episode_num":1}],[{"id":2,"episode_num":1}]]}""")
        assertEquals(listOf(1, 2), result.map { it.number })
        assertEquals("Aflevering 1", result[0].episodes.single().title)
    }

    @Test
    fun `episodes without id and empty seasons are dropped`() {
        assertTrue(seasons("""{"episodes":{"1":[{"title":"zonder id"}],"2":[]}}""").isEmpty())
        assertTrue(seasons("""{"episodes":[]}""").isEmpty())
    }
}
