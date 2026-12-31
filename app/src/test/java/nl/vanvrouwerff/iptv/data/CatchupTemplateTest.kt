package nl.vanvrouwerff.iptv.data

import nl.vanvrouwerff.iptv.data.catchup.Catchup
import nl.vanvrouwerff.iptv.data.catchup.CatchupTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CatchupTemplateTest {

    private val amsterdam = ZoneId.of("Europe/Amsterdam")
    private val start = ZonedDateTime.of(2026, 9, 25, 21, 5, 0, 0, amsterdam).toInstant().toEpochMilli()
    private val stop = start + 55 * 60_000L + 30_000L
    private val now = start + 7_200_000L
    private val s = start / 1000

    private fun url(kind: String, stream: String, source: String? = null) =
        CatchupTemplate.of(kind, stream, source)?.let { CatchupTemplate.fill(it, start, stop, now, amsterdam) }

    @Test
    fun `address of its own`() {
        assertEquals("http://a/x?b=$s&e=${s + 3330}", url("default", "http://h/1.ts", "http://a/x?b=\${start}&e=\${end}"))
        assertEquals("http://h/1.ts?d=3330&o=7200&n=${s + 7200}", url("append", "http://h/1.ts", "?d={duration}&o={offset}&n=\${timestamp}"))
        assertEquals("http://h/1.ts?t=20260925210500", url("append", "http://h/1.ts", "?t={utc:YmdHMS}"))
        assertNull(url("append", "http://h/1.ts"))
        assertNull(url("iets", "http://h/1.ts"))
    }

    @Test
    fun `known kinds of servers`() {
        assertEquals("http://h/1.m3u8?utc=$s&lutc=${s + 7200}", url("shift", "http://h/1.m3u8"))
        assertEquals("http://h/npo/index-$s-3330.m3u8?token=a", url("flussonic", "http://h/npo/index.m3u8?token=a"))
        assertEquals("http://h/a/npo/archive-$s-3330.ts", url("fs", "http://h/a/npo/mpegts"))
        assertNull(url("flussonic", "http://h/npo"))
        listOf("http://h:80/jan/pw/12", "http://h:80/live/jan/pw/12.ts").forEach {
            assertEquals("http://h:80/timeshift/jan/pw/56/2026-09-25:21-05/12.m3u8", url("xc", it))
        }
    }

    @Test
    fun `headers stay behind the address and other places stay open`() {
        assertEquals("http://h/{user}/1.ts?utc=$s&lutc=${s + 7200}|User-Agent=a%20b", url("shift", "http://h/{user}/1.ts|User-Agent=a%20b"))
    }

    @Test
    fun `a playlist channel can be replayed when it has an archive`() {
        val channel = Channel("npo1", "NPO 1", null, null, "u", "npo1", ContentType.TV, archiveDays = 3, catchupUrl = "u?utc={utc}")
        assertTrue(Catchup.isAvailable(channel, start, stop, now))
        assertFalse(Catchup.isAvailable(channel.copy(catchupUrl = null), start, stop, now))
    }
}
