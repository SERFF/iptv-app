package nl.vanvrouwerff.iptv.player

import nl.vanvrouwerff.iptv.data.Durations
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerControlsFormatTest {

    @Test
    fun seekStepAcceleratesWhileHeld() {
        assertEquals(10_000L, seekStepMs(0))
        assertEquals(30_000L, seekStepMs(5))
        assertEquals(60_000L, seekStepMs(20))
    }

    @Test
    fun formatsClockAndRemaining() {
        assertEquals("4:05", formatClock(245_000))
        assertEquals("1:02:03", formatClock(3_723_000))
        assertEquals("1 u 12 min", Durations.label(72L * 60_000))
        assertEquals("2 u", Durations.label(120L * 60_000))
        assertEquals("9 min", Durations.label(9L * 60_000 + 30_000))
        assertEquals("45 s", Durations.label(45_000))
    }
}
