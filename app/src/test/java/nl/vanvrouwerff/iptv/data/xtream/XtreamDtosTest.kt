package nl.vanvrouwerff.iptv.data.xtream

import kotlinx.serialization.builtins.ListSerializer
import nl.vanvrouwerff.iptv.data.remote.HttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class XtreamDtosTest {

    @Test
    fun `one nameless film does not fail the whole list`() {
        val list = HttpClient.json.decodeFromString(
            ListSerializer(XtreamVodStream.serializer()),
            """[{"stream_id":1,"name":"Film"},{"stream_id":2,"name":null},{"name":"zonder id"}]""",
        )
        assertEquals(listOf("Film", "", "zonder id"), list.map { it.name })
        assertNull(list[2].streamId)
    }

    @Test
    fun `empty vod info arrays decode as empty info`() {
        val info = HttpClient.json.decodeFromString(
            XtreamVodInfoResponse.serializer(),
            """{"info":[],"movie_data":[]}""",
        )
        assertEquals(XtreamVodInfoMeta(), info.info)
    }
}
