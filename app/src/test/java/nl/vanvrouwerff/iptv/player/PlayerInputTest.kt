package nl.vanvrouwerff.iptv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerInputTest {

    @Test
    fun `held seek key adds up and jumps once`() {
        val seek = SeekGesture()
        // The player's own position moves on meanwhile; the steps count from where it started.
        seek.add(10_000, positionMs = 60_000, durationMs = 600_000)
        seek.add(10_000, positionMs = 60_400, durationMs = 600_000)
        seek.add(-5_000, positionMs = 60_800, durationMs = 600_000)
        assertEquals(75_000L, seek.targetMs)
        assertEquals(75_000L, seek.release())
        assertNull(seek.release())
        assertNull(seek.targetMs)
    }

    @Test
    fun `seeking stays within the title`() {
        val seek = SeekGesture()
        seek.add(-30_000, positionMs = 10_000, durationMs = 600_000)
        assertEquals(0L, seek.release())
        seek.add(60_000, positionMs = 590_000, durationMs = 600_000)
        assertEquals(600_000L, seek.release())
        seek.add(60_000, positionMs = 590_000, durationMs = -1L)
        assertEquals(650_000L, seek.release())
    }

    @Test
    fun `live goes round, a season stops`() {
        assertEquals(0, stepIndex(9, +1, 10, wraps = true))
        assertEquals(9, stepIndex(0, -1, 10, wraps = true))
        assertNull(stepIndex(9, +1, 10, wraps = false))
        assertEquals(5, stepIndex(4, +1, 10, wraps = false))
        assertNull(stepIndex(0, +1, 0, wraps = true))
    }

    @Test
    fun `channel numbers start at one`() {
        assertEquals(0, indexOfNumber(1, 10))
        assertEquals(9, indexOfNumber(10, 10))
        assertNull(indexOfNumber(0, 10))
        assertNull(indexOfNumber(11, 10))
    }
}
