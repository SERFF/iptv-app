package nl.vanvrouwerff.iptv.ui.channels

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants.PlayerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrailerVisibleTest {

    @Test
    fun `the picture stays until the trailer plays and returns after it`() {
        assertEquals(false, trailerVisible(PlayerState.UNSTARTED))
        assertEquals(true, trailerVisible(PlayerState.PLAYING))
        assertEquals(false, trailerVisible(PlayerState.ENDED))
    }

    @Test
    fun `waiting for data changes nothing`() {
        assertNull(trailerVisible(PlayerState.BUFFERING))
        assertNull(trailerVisible(PlayerState.PAUSED))
    }
}
