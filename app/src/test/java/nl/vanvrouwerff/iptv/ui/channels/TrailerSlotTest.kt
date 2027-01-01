package nl.vanvrouwerff.iptv.ui.channels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerSlotTest {

    private val released = mutableListOf<String>()
    private val errors = mutableListOf<Throwable>()
    private val slot = TrailerSlot<String>(release = { released += it }, onError = { errors += it })

    @Test
    fun `a player that never became ready is still released, once`() {
        assertEquals("a", slot.open({ "a" }, {}))
        assertTrue(slot.isActive)
        slot.close()
        slot.close()
        assertFalse(slot.isActive)
        assertEquals(listOf("a"), released)
    }

    @Test
    fun `a player that cannot be made is reported and does not crash`() {
        assertNull(slot.open({ throw IllegalStateException("too many requests") }, {}))
        assertNull(slot.open({ throw UnsatisfiedLinkError() }, {}))
        assertEquals(2, errors.size)
        assertTrue(released.isEmpty())
    }

    @Test
    fun `a player that fails while starting is released and reported`() {
        assertNull(slot.open({ "a" }, { throw IllegalStateException() }))
        assertEquals(listOf("a"), released)
        assertEquals(1, errors.size)
        assertFalse(slot.isActive)
    }

    @Test
    fun `a next player releases the one before it`() {
        repeat(200) { slot.open({ "p$it" }, {}) }
        assertEquals(199, released.size)
        slot.close()
        assertEquals(200, released.distinct().size)
    }

    @Test
    fun `an error while releasing does not crash`() {
        val broken = TrailerSlot<String>(release = { error("gone") }, onError = { errors += it })
        broken.open({ "a" }, {})
        broken.close()
        assertFalse(broken.isActive)
        assertTrue(errors.isEmpty())
    }
}
