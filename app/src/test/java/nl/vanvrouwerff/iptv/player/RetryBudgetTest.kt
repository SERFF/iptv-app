package nl.vanvrouwerff.iptv.player

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryBudgetTest {

    @Test
    fun `an episode that keeps loading gets one more try and then a message`() {
        assertEquals(1, retryBudget(PlaybackException.ERROR_CODE_TIMEOUT, null, live = false))
        assertEquals(1, retryBudget(PlaybackException.ERROR_CODE_TIMEOUT, null, live = true))
    }

    @Test
    fun `the message comes within a minute`() {
        val tries = 1 + retryBudget(PlaybackException.ERROR_CODE_TIMEOUT, null, live = false)
        assertTrue(tries * STUCK_LOADING_MS < 60_000)
    }

    @Test
    fun `a lost connection is retried longer for live television`() {
        val code = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
        assertEquals(4, retryBudget(code, null, live = true))
        assertEquals(2, retryBudget(code, null, live = false))
    }

    @Test
    fun `a refusal by the server is asked once more`() {
        val code = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        assertEquals(1, retryBudget(code, 404, live = true))
        assertEquals(2, retryBudget(code, 503, live = false))
    }

    @Test
    fun `a film the device cannot decode fails right away`() {
        val code = PlaybackException.ERROR_CODE_DECODING_FAILED
        assertEquals(0, retryBudget(code, null, live = false))
        assertEquals(1, retryBudget(code, null, live = true))
    }
}
