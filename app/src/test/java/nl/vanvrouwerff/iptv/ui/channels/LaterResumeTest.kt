package nl.vanvrouwerff.iptv.ui.channels

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

class LaterResumeTest {
    private val owner = object : LifecycleOwner {
        override val lifecycle: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    }

    @Test
    fun `a screen that is already showing does not count as a resume`() {
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        var calls = 0
        owner.lifecycle.onLaterResume { calls++ }
        assertEquals(0, calls)
    }

    @Test
    fun `coming back from the player does`() {
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        var calls = 0
        owner.lifecycle.onLaterResume { calls++ }
        owner.lifecycle.currentState = Lifecycle.State.STARTED
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        assertEquals(1, calls)
    }
}
