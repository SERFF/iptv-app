package nl.vanvrouwerff.iptv.data.xtream

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class XtreamAccountTest {

    @Test
    fun `reads text and numbers`() {
        val expected = XtreamAccount(1_800_000_000_000L, 2, 1)
        assertEquals(expected, XtreamAccount.parse("""{"user_info":{"exp_date":"1800000000","max_connections":"2","active_cons":"1"}}"""))
        assertEquals(expected, XtreamAccount.parse("""{"user_info":{"exp_date":1800000000,"max_connections":2,"active_cons":1}}"""))
    }

    @Test
    fun `no end date is not an expired one`() {
        val account = XtreamAccount.parse("""{"user_info":{"exp_date":null,"max_connections":"1"}}""")
        assertEquals(XtreamAccount(null, 1, null), account)
        assertNull(account!!.daysLeft(0L, ZoneId.of("UTC")))
    }

    @Test
    fun `nothing useful gives nothing`() {
        assertNull(XtreamAccount.parse("""{"user_info":{"auth":0}}"""))
        assertNull(XtreamAccount.parse("""{"user_info":[]}"""))
        assertNull(XtreamAccount.parse("<html>502</html>"))
    }

    @Test
    fun `days are counted by date`() {
        val zone = ZoneId.of("Europe/Amsterdam")
        fun at(text: String) = ZonedDateTime.parse("$text+01:00").toInstant().toEpochMilli()
        val account = XtreamAccount(at("2027-01-05T00:30:00"), null, null)
        assertEquals(5L, account.daysLeft(at("2026-12-31T23:00:00"), zone))
        assertEquals(0L, account.daysLeft(at("2027-01-05T20:00:00"), zone))
        assertEquals(-1L, account.daysLeft(at("2027-01-06T08:00:00"), zone))
    }
}
