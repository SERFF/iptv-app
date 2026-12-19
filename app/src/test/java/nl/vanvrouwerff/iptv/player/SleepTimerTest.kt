package nl.vanvrouwerff.iptv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SleepTimerTest {

    @Test
    fun `sound fades in the last ten seconds only`() {
        assertEquals(1f, SleepTimer.volume(60_000), 0f)
        assertEquals(0.5f, SleepTimer.volume(5_000), 0.001f)
        assertEquals(0f, SleepTimer.volume(-200), 0f)
    }

    @Test
    fun `minutes are rounded up`() {
        assertEquals(30, SleepTimer.minutesLeft(30 * 60_000L))
        assertEquals(30, SleepTimer.minutesLeft(30 * 60_000L - 500))
        assertEquals(0, SleepTimer.minutesLeft(0))
    }
}
