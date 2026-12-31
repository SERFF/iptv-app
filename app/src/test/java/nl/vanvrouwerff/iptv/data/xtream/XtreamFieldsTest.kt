package nl.vanvrouwerff.iptv.data.xtream

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import nl.vanvrouwerff.iptv.data.remote.HttpClient
import org.junit.Assert.assertEquals
import org.junit.Test

class XtreamFieldsTest {

    @Test
    fun `rating comes as text or number`() {
        assertEquals(7.4f, XtreamFields.rating(JsonPrimitive("7.4"), null))
        assertEquals(7.4f, XtreamFields.rating(JsonPrimitive(7.4), null))
        assertEquals(7.4f, XtreamFields.rating(JsonPrimitive("7,4"), null))
    }

    @Test
    fun `rating out of five fills in when the other is empty`() {
        assertEquals(8f, XtreamFields.rating(JsonPrimitive(""), JsonPrimitive(4)))
        assertEquals(8f, XtreamFields.rating(JsonPrimitive("0"), JsonPrimitive("4")))
    }

    @Test
    fun `nonsense counts as no rating`() {
        assertEquals(0f, XtreamFields.rating(JsonPrimitive("N/A"), JsonNull))
        assertEquals(0f, XtreamFields.rating(JsonPrimitive("74"), null))
        assertEquals(0f, XtreamFields.rating(JsonPrimitive("NaN"), null))
    }

    @Test
    fun `date is in seconds`() {
        assertEquals(1_700_000_000_000L, XtreamFields.epochMs(JsonPrimitive("1700000000")))
        assertEquals(0L, XtreamFields.epochMs(JsonPrimitive("")))
        assertEquals(0L, XtreamFields.epochMs(null))
    }

    @Test
    fun `odd values do not fail the list`() {
        val json = """[{"stream_id":1,"name":"A","rating":null,"rating_5based":"","added":"x"},{"stream_id":2,"name":"B","rating":[],"added":1700000000}]"""
        assertEquals(2, HttpClient.json.decodeFromString(ListSerializer(XtreamVodStream.serializer()), json).size)
    }
}
