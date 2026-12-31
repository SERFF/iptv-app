package nl.vanvrouwerff.iptv.data

import nl.vanvrouwerff.iptv.data.catchup.Catchup
import nl.vanvrouwerff.iptv.data.xtream.XtreamUrls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CatchupTest {

    private val amsterdam = ZoneId.of("Europe/Amsterdam")
    private val start = ZonedDateTime.of(2026, 9, 25, 21, 20, 0, 0, amsterdam).toInstant().toEpochMilli()
    private val hour = 3_600_000L
    private val channel = Channel("xt-live:1359", "NPO 1", null, null, "u", "npo1.nl", ContentType.TV, archiveDays = 3)

    @Test fun timeshiftUrlUsesServerLocalTime() {
        val url = XtreamUrls.timeshift("http://host:80", "user", "pass", "1359", start, 55, amsterdam)
        assertEquals("http://host/timeshift/user/pass/55/2026-09-25:21-20/1359.m3u8", url)
    }

    @Test fun timeshiftUrlConvertsFromUtcServer() {
        val url = XtreamUrls.timeshift("http://host", "user", "pass", "1359", start, 55, ZoneId.of("UTC"))
        assertEquals("http://host/timeshift/user/pass/55/2026-09-25:19-20/1359.m3u8", url)
    }

    @Test fun availableWithinArchive() =
        assertTrue(Catchup.isAvailable(channel, start, start + hour, start + 5 * hour))

    @Test fun notAvailableBeyondArchive() =
        assertFalse(Catchup.isAvailable(channel, start, start + hour, start + 4 * 24 * hour))

    @Test fun notAvailableWithoutArchive() =
        assertFalse(Catchup.isAvailable(channel.copy(archiveDays = 0), start, start + hour, start + 5 * hour))

    @Test fun idCanBeReadBack() {
        val id = Catchup.idOf(channel.id, start, start + hour)
        assertEquals(Catchup.Replay("xt-live:1359", start, start + hour), Catchup.parseId(id))
        assertEquals(null, Catchup.parseId("xt-live:1359"))
        assertEquals(null, Catchup.parseId("catchup:xt-live:1359:123"))
    }

    @Test fun positionIsKeptWhileInTheArchive() {
        val id = Catchup.idOf(channel.id, start, start + hour)
        val days = mapOf(channel.id to 3)
        assertEquals(emptyList<String>(), Catchup.expired(listOf(id), days, start + 71 * hour))
        assertEquals(listOf(id), Catchup.expired(listOf(id), days, start + 73 * hour))
        // Not in the catalogue right now: that may be a hiccup at the provider.
        assertEquals(emptyList<String>(), Catchup.expired(listOf(id), emptyMap(), start + 73 * hour))
        assertEquals(listOf(id), Catchup.expired(listOf(id), emptyMap(), start + 32 * 24 * hour))
    }

    @Test fun notAvailableForFutureProgramme() =
        assertFalse(Catchup.isAvailable(channel, start, start + hour, start - hour))
}
