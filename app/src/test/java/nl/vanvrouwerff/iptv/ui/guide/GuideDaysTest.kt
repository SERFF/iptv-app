package nl.vanvrouwerff.iptv.ui.guide

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class GuideDaysTest {

    private val zone = ZoneId.of("Europe/Amsterdam")
    private fun at(text: String) = ZonedDateTime.parse("$text[Europe/Amsterdam]").toInstant().toEpochMilli()

    @Test
    fun `seven days back, three ahead`() {
        val days = GuideDays.around(LocalDate.of(2026, 1, 2))
        assertEquals(11, days.size)
        assertEquals(LocalDate.of(2025, 12, 26), days.first())
        assertEquals(LocalDate.of(2026, 1, 5), days.last())
    }

    @Test
    fun `another day keeps the time of day, also when the clock changes`() {
        // Summer time starts on 29 March 2026.
        val from = at("2026-03-28T20:30:00+01:00")
        assertEquals(at("2026-03-29T20:30:00+02:00"), GuideDays.sameTimeOn(LocalDate.of(2026, 3, 29), from, zone))
    }

    @Test
    fun `evening starts at eight`() {
        assertEquals(at("2026-07-01T20:00:00+02:00"), GuideDays.evening(LocalDate.of(2026, 7, 1), zone))
    }

    @Test
    fun `just after midnight is the new day`() {
        assertEquals(LocalDate.of(2026, 7, 2), GuideDays.dayOf(at("2026-07-02T00:00:00+02:00"), zone))
    }
}
