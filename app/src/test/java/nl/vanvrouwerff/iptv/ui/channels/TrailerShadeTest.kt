package nl.vanvrouwerff.iptv.ui.channels

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerShadeTest {
    private fun shadeAt(x: Float): Float {
        val (from, to) = TRAILER_SHADE.zipWithNext().first { (_, b) -> x <= b.first }
        return from.second + (to.second - from.second) * (x - from.first) / (to.first - from.first)
    }

    private fun contrast(text: Color, x: Float): Float {
        val behind = IptvPalette.BackgroundDeep.copy(alpha = shadeAt(x)).compositeOver(Color.White)
        return (text.luminance() + 0.05f) / (behind.luminance() + 0.05f)
    }

    @Test
    fun `text stays readable over an all white trailer`() {
        for (step in 0..100) {
            val x = HERO_TEXT_WIDTH * step / 100
            assertTrue("title at $x", contrast(IptvPalette.TextPrimary, x) >= 4.5f)
            assertTrue("story at $x", contrast(IptvPalette.TextSecondary, x) >= 4.5f)
        }
    }

    @Test
    fun `the right side of the trailer stays clear`() {
        assertEquals(0f, shadeAt(1f), 0f)
        assertTrue(shadeAt(0.8f) <= 0.25f)
    }
}
