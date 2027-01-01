package nl.vanvrouwerff.iptv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundRefusalTest {
    private val day = 24L * 60 * 60 * 1000
    private val refusal = SoundRefusal(8, "box|tv [2, 5]", 100 * day)

    @Test
    fun `survives being stored`() {
        assertEquals(refusal, SoundRefusal.decode(refusal.encode()))
        assertNull(SoundRefusal.decode(null))
        assertNull(SoundRefusal.decode("rommel"))
        assertNull(SoundRefusal.decode("a|b|c"))
    }

    @Test
    fun `only holds for the same television and for a while`() {
        assertTrue(refusal.holds("box|tv [2, 5]", 101 * day))
        assertFalse(refusal.holds("box|receiver [2, 5, 6]", 101 * day))
        assertFalse(refusal.holds("box|tv [2, 5]", 115 * day))
        assertFalse("a clock that was set back", refusal.holds("box|tv [2, 5]", 99 * day))
    }

    private class Decision : StereoDecision() {
        val mixed = mutableListOf<Int>()
        override fun mixToStereo(channels: Int) { mixed += channels }
    }

    @Test
    fun `remembered only once stereo really opened`() {
        val stereo = Decision().apply { onDecoded(8) }
        assertNull(stereo.provenRefusal())
        assertTrue(stereo.tryStereo())
        assertNull("stereo may fail as well", stereo.provenRefusal())
        stereo.onNewPlayer()
        stereo.onOutputOpened()
        assertNull("another title, nothing proven", stereo.provenRefusal())
        stereo.onDecoded(8)
        assertEquals(8, stereo.provenRefusal())
        assertNull("once is enough", stereo.provenRefusal())
    }

    @Test
    fun `surround that works is not remembered`() {
        val stereo = Decision().apply { onDecoded(6); onOutputOpened() }
        assertFalse(stereo.tryStereo())
        assertNull(stereo.provenRefusal())
        assertTrue(stereo.mixed.isEmpty())
    }

    @Test
    fun `a remembered refusal leaves smaller layouts alone`() {
        val stereo = Decision().apply { startFrom(8) }
        assertEquals(listOf(8), stereo.mixed)
        stereo.onDecoded(8)
        stereo.onOutputOpened()
        assertNull("it was known already", stereo.provenRefusal())
    }
}
