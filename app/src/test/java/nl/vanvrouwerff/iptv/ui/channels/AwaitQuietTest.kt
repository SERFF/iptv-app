package nl.vanvrouwerff.iptv.ui.channels

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AwaitQuietTest {
    @Test
    fun `without key presses it takes just the quiet time`() = runTest {
        MutableStateFlow(0).awaitQuiet(2_500)
        assertEquals(2_500, currentTime)
    }

    @Test
    fun `every key press starts the quiet time again`() = runTest {
        val presses = MutableStateFlow(0)
        launch {
            repeat(3) {
                delay(1_000)
                presses.value++
            }
        }
        presses.awaitQuiet(2_500)
        assertEquals(3_000 + 2_500, currentTime)
    }
}
