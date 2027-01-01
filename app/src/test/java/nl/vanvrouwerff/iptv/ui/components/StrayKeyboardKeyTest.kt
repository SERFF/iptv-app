package nl.vanvrouwerff.iptv.ui.components

import android.view.KeyEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StrayKeyboardKeyTest {
    // What the keyboard of the Formuler kept sending after it had closed.
    private val onScreen = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE

    @Test
    fun `a closed on-screen keyboard cannot erase the field`() {
        assertTrue(isStrayKeyboardKey(editing = false, keyFlags = onScreen))
    }

    @Test
    fun `the open on-screen keyboard works as usual`() {
        assertFalse(isStrayKeyboardKey(editing = true, keyFlags = onScreen))
    }

    @Test
    fun `a real keyboard or remote may start typing right away`() {
        assertFalse(isStrayKeyboardKey(editing = false, keyFlags = KeyEvent.FLAG_FROM_SYSTEM))
        assertFalse(isStrayKeyboardKey(editing = false, keyFlags = 0))
    }
}
