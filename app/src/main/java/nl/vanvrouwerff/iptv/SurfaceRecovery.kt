package nl.vanvrouwerff.iptv

import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.core.content.getSystemService
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * While the TV switches refresh rate, handing a frame to the display can fail. Android 10 then
 * releases the window's surface without asking for a new one: the remote still works, but the
 * picture is frozen. Re-applying the window attributes makes it fetch a surface; with a healthy
 * one that changes nothing.
 */
class SurfaceRecovery(private val activity: ComponentActivity) : DefaultLifecycleObserver {

    private val handler = Handler(Looper.getMainLooper())
    private val displays = activity.getSystemService<DisplayManager>()
    private val relayout = Runnable { activity.window.attributes = activity.window.attributes }
    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) = schedule()
    }

    override fun onStart(owner: LifecycleOwner) {
        displays?.registerDisplayListener(listener, handler)
        schedule()
    }

    override fun onStop(owner: LifecycleOwner) {
        displays?.unregisterDisplayListener(listener)
        handler.removeCallbacks(relayout)
    }

    private fun schedule() {
        handler.removeCallbacks(relayout)
        DELAYS_MS.forEach { handler.postDelayed(relayout, it) }
    }

    private companion object {
        /** The HDMI link needs a second or two to settle, and frames can get lost until then. */
        val DELAYS_MS = longArrayOf(100, 500, 1_000, 2_000, 3_500)
    }
}
