package nl.vanvrouwerff.iptv.player

import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.catchup.Catchup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackChoicesTest {

    private val dutch = TrackOption("nl", null)
    private val english = TrackOption("en", null)
    private val described = TrackOption("nl", "Audiodescriptie")
    private val unnamed = TrackOption(null, null)

    @Test
    fun `finds the track back when the order changed`() {
        val choice = TrackChoice.of(listOf(dutch, english), 1)!!
        assertEquals(0, choice.find(listOf(english, dutch)))
    }

    @Test
    fun `tells two tracks of one language apart by name`() {
        val choice = TrackChoice.of(listOf(dutch, described), 1)!!
        assertEquals(0, choice.find(listOf(described, dutch)))
        assertEquals("same language is the next best", 1, choice.find(listOf(english, dutch)))
    }

    @Test
    fun `identical tracks are told apart by place`() {
        val choice = TrackChoice.of(listOf(dutch, dutch), 1)!!
        assertEquals(1, choice.find(listOf(dutch, dutch)))
        assertEquals(0, choice.find(listOf(dutch, english)))
    }

    @Test
    fun `a track without language or name goes by place only`() {
        val choice = TrackChoice.of(listOf(unnamed, unnamed), 1)!!
        assertEquals(1, choice.find(listOf(unnamed, unnamed)))
        assertNull(choice.find(listOf(unnamed)))
        assertNull(choice.find(listOf(dutch, english)))
    }

    @Test
    fun `nothing alike leaves the stream's own choice`() {
        assertNull(TrackChoice(0, "nl", null).find(listOf(english)))
        assertNull(TrackChoice(0, null, "Commentaar").find(listOf(english, unnamed)))
    }

    @Test
    fun `survives storing`() {
        listOf(
            PlaybackChoice(),
            PlaybackChoice(aspect = AspectMode.ZOOM, subtitlesOff = true),
            PlaybackChoice(audio = TrackChoice(2, "nl", "a|b"), subtitle = TrackChoice(0, null, null)),
        ).forEach { assertEquals(it, PlaybackChoice.of(it.toEntity("p", "k", 1L))) }
    }

    @Test
    fun `belongs to the series, and to the channel of a replay`() {
        fun item(id: String, type: ContentType) = Channel(id, "x", null, null, "u", null, type)
        assertEquals("xt-series:7", PlaybackChoice.keyOf(item("xt-episode:1", ContentType.SERIES), "xt-series:7"))
        assertNull(PlaybackChoice.keyOf(item("xt-episode:1", ContentType.SERIES), null))
        assertEquals("xt-live:5", PlaybackChoice.keyOf(item(Catchup.idOf("xt-live:5", 1L, 2L), ContentType.MOVIE), null))
        assertEquals("xt-live:5", PlaybackChoice.keyOf(item("xt-live:5", ContentType.TV), null))
    }
}
