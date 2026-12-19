package nl.vanvrouwerff.iptv.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinLockTest {

    @Test
    fun `hash matches only its own pin and never contains it`() {
        val stored = PinLock.hash("1234")
        assertTrue(PinLock.matches("1234", stored))
        assertFalse(PinLock.matches("1235", stored))
        assertNotEquals(stored, PinLock.hash("1234"))
    }

    @Test
    fun `garbage in storage never unlocks`() {
        listOf("", ":", "abc", "zz:zz", "00:").forEach { assertFalse(it, PinLock.matches("1234", it)) }
    }

    @Test
    fun `lock starts at the fifth miss, doubles and is capped`() {
        assertEquals(0L, PinLock.lockMs(4))
        assertEquals(30_000L, PinLock.lockMs(5))
        assertEquals(60_000L, PinLock.lockMs(6))
        assertEquals(15 * 60_000L, PinLock.lockMs(50))
    }
}
