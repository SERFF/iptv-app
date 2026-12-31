package nl.vanvrouwerff.iptv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class PivotScrollTest {

    @Test
    fun `the item goes to its fixed place, from both sides`() {
        assertEquals(200f, pivotScroll(offset = 500f, size = 100f, containerSize = 1000f, pivot = 0.3f), 0.01f)
        assertEquals(-250f, pivotScroll(offset = 50f, size = 100f, containerSize = 1000f, pivot = 0.3f), 0.01f)
        assertEquals(0f, pivotScroll(offset = 300f, size = 100f, containerSize = 1000f, pivot = 0.3f), 0.01f)
    }

    @Test
    fun `an item that would stick out goes against the end`() {
        assertEquals(400f, pivotScroll(offset = 600f, size = 800f, containerSize = 1000f, pivot = 0.3f), 0.01f)
        assertEquals(0f, pivotScroll(offset = 500f, size = 500f, containerSize = 1000f, pivot = 0.95f), 0.01f)
    }

    @Test
    fun `an item larger than the list keeps its start at the fixed place`() {
        assertEquals(0f, pivotScroll(offset = 300f, size = 1500f, containerSize = 1000f, pivot = 0.3f), 0.01f)
    }
}
