package nl.vanvrouwerff.iptv.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkLogoTest {

    private val clear = 0
    private val black = 0xFF101010.toInt()
    private val white = 0xFFFFFFFF.toInt()
    private val red = 0xFFE02030.toInt()

    private fun logo(vararg parts: Pair<Int, Int>) = parts.flatMap { (color, count) -> List(count) { color } }.toIntArray()

    @Test fun blackLettersOnNothing() = assertTrue(isDarkLogo(logo(clear to 80, black to 20)))
    @Test fun whiteLettersOnNothing() = assertFalse(isDarkLogo(logo(clear to 80, white to 20)))
    @Test fun colourStaysReadable() = assertFalse(isDarkLogo(logo(clear to 70, black to 15, red to 15)))
    @Test fun ownBackground() = assertFalse(isDarkLogo(logo(black to 100)))
    @Test fun emptyPicture() = assertFalse(isDarkLogo(logo(clear to 100)))
    @Test fun noPixels() = assertFalse(isDarkLogo(IntArray(0)))
}
