package nl.vanvrouwerff.iptv.data.reminders

import kotlinx.coroutines.test.runTest
import nl.vanvrouwerff.iptv.data.ContentFilter
import nl.vanvrouwerff.iptv.data.db.ChannelEntity
import nl.vanvrouwerff.iptv.data.db.ReminderEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemindersTest {

    private val channels = mapOf("adult" to "XXX", "kids" to "NL┃ KIDS").mapValues { (id, group) ->
        ChannelEntity(id, id, null, group, "http://x/$id", null, 0, "TV")
    }

    private fun reminder(channelId: String) = ReminderEntity("p", channelId, 0L, 1L, channelId, channelId)

    private suspend fun pick(isKids: Boolean, vararg ids: String) =
        Reminders.firstAllowed(ids.map(::reminder), ContentFilter(isKids)) { channels[it] }?.channelId

    @Test
    fun `an adult reminder does not hold up the next one in a kids profile`() = runTest {
        assertEquals("kids", pick(true, "adult", "kids"))
        assertNull(pick(true, "adult"))
    }

    @Test
    fun `a channel we do not know stays silent in a kids profile`() = runTest {
        assertEquals("kids", pick(true, "gone", "kids"))
    }

    @Test
    fun `other profiles get the first one`() = runTest {
        assertEquals("adult", pick(false, "adult", "kids"))
        assertNull(pick(false))
    }
}
