package nl.vanvrouwerff.iptv.player

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StereoFallbackTest {

    private fun FloatArray.side(offset: Int) = filterIndexed { i, _ -> i % 2 == offset }

    @Test
    fun `left and right get equally much of every mix`() {
        for (n in 3..8) {
            val mix = stereoMix(n)
            assertEquals(n * 2, mix.size)
            assertEquals(mix.side(0).sum(), mix.side(1).sum(), 0.001f)
        }
    }

    @Test
    fun `speech in the middle reaches both sides and bass is left out`() {
        val mix = stereoMix(8)
        assertEquals(0.5f, mix[4], 0.01f)
        assertEquals(0.5f, mix[5], 0.01f)
        assertEquals(0f, mix[6], 0f)
        assertEquals(0f, mix[7], 0f)
    }

    @Test
    fun `left stays left and right stays right`() {
        val mix = stereoMix(8)
        for (left in listOf(0, 4, 6)) assertTrue(mix[left * 2] > 0f && mix[left * 2 + 1] == 0f)
        for (right in listOf(1, 5, 7)) assertTrue(mix[right * 2] == 0f && mix[right * 2 + 1] > 0f)
    }

    @Test
    fun `a network that stalls is not mistaken for missing sound`() {
        assertFalse(waitsForSound(hasAudio = true, hasOutput = false, loadedMs = 200))
        assertFalse(waitsForSound(hasAudio = true, hasOutput = true, loadedMs = 30_000))
        assertFalse(waitsForSound(hasAudio = false, hasOutput = false, loadedMs = 30_000))
        assertTrue(waitsForSound(hasAudio = true, hasOutput = false, loadedMs = 30_000))
    }

    @Test
    fun `only a failed output counts as a sound output error`() {
        assertTrue(isSoundOutputError(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))
        assertFalse(isSoundOutputError(PlaybackException.ERROR_CODE_TIMEOUT))
    }
}
