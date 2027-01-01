package nl.vanvrouwerff.iptv.ui.channels

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BannerPauseTest {

    private class Screen : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the banner stands still while the app is out of sight`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val screen = Screen().apply { lifecycle.currentState = Lifecycle.State.RESUMED }
        var steps = 0
        val job = launch {
            screen.repeatWhileResumed {
                while (true) {
                    delay(9_000)
                    steps++
                }
            }
        }
        advanceTimeBy(27_001)
        assertEquals(3, steps)

        screen.lifecycle.currentState = Lifecycle.State.STARTED
        runCurrent()
        advanceTimeBy(3_600_000)
        assertEquals(3, steps)

        screen.lifecycle.currentState = Lifecycle.State.RESUMED
        runCurrent()
        advanceTimeBy(9_001)
        assertEquals(4, steps)
        job.cancel()
    }
}
