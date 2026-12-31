package nl.vanvrouwerff.iptv.player

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Pausing live television. The player only reads a minute ahead and the provider hangs up on who
 * stops reading. So while the picture stands still the broadcast is kept on disk, and from then on
 * the player reads from there. Only for plain broadcast streams; HLS stays as it was.
 */
@OptIn(UnstableApi::class)
class LivePause(private val dir: File) {

    /** Set before the item: only a live broadcast may be kept. */
    @Volatile
    var live = false

    @Volatile
    private var holding = false

    @Volatile
    private var current: Source? = null

    @Volatile
    private var pausedAt = 0L

    @Volatile
    private var delayMs = 0L

    /** How far the picture is behind the broadcast. */
    val behindMs: Long get() = delayMs + if (pausedAt > 0L) SystemClock.elapsedRealtime() - pausedAt else 0L

    /** True when what is broadcast now is being kept. */
    val isKeeping: Boolean get() = current?.isKeeping == true

    init {
        // Left behind when the app was killed.
        dir.deleteRecursively()
    }

    fun pause() {
        if (!live || pausedAt > 0L) return
        pausedAt = SystemClock.elapsedRealtime()
        holding = true
        current?.keep()
    }

    fun resume() {
        if (pausedAt == 0L) return
        // Without a file the player goes on where it was as well, but only for as long as its own buffer lasts.
        delayMs = behindMs
        pausedAt = 0L
        holding = false
    }

    /** The viewer has waited long enough: what is there can still be watched. */
    fun stopKeeping() {
        holding = false
        current?.stopKeeping()
    }

    /** For another item, or the same one from now on. */
    fun reset() {
        delayMs = 0L
        pausedAt = 0L
        holding = false
    }

    fun factory(upstream: DataSource.Factory) = DataSource.Factory { Source(upstream.createDataSource()) }

    /** Half of what is free at most, and nothing when the device is nearly full. */
    private fun room(): Long {
        dir.mkdirs()
        val free = dir.usableSpace
        return if (free < MIN_FREE_BYTES) 0L else minOf(free / 2, MAX_BYTES)
    }

    private inner class Source(private val upstream: DataSource) : DataSource {

        /** [upstream] allows one thread at a time. Fair, so a waiting reader gets its turn and sees the [spool]. */
        private val upstreamLock = ReentrantLock(true)

        @Volatile
        private var spool: LiveSpool? = null
        private var pump: Thread? = null
        private var endless = false

        @Volatile
        private var stopped = false

        val isKeeping: Boolean get() = spool != null && !stopped

        override fun open(dataSpec: DataSpec): Long {
            val length = upstream.open(dataSpec)
            endless = live && length == C.LENGTH_UNSET.toLong() && Util.inferContentType(dataSpec.uri) == C.CONTENT_TYPE_OTHER
            if (endless) {
                current = this
                // A new connection starts at the broadcast itself.
                if (holding) keep() else delayMs = 0L
            }
            return length
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            spool?.let { return readKept(it, buffer, offset, length) }
            upstreamLock.withLock {
                if (spool == null) return upstream.read(buffer, offset, length)
            }
            return readKept(spool ?: return C.RESULT_END_OF_INPUT, buffer, offset, length)
        }

        private fun readKept(spool: LiveSpool, buffer: ByteArray, offset: Int, length: Int): Int = try {
            if (length == 0) 0 else spool.read(buffer, offset, length)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException()
        }

        /** From here on everything goes through the disk, also after resuming: the delay stays. */
        @Synchronized
        fun keep() {
            if (spool != null || !endless) return
            val room = room()
            if (room == 0L) return
            val kept = LiveSpool(dir, room)
            stopped = false
            spool = kept
            pump = Thread({ pump(kept) }, "live-pause").apply { start() }
        }

        private fun pump(kept: LiveSpool) {
            val buffer = ByteArray(64 * 1024)
            var cause: IOException? = null
            try {
                while (!stopped) {
                    val n = upstreamLock.withLock { upstream.read(buffer, 0, buffer.size) }
                    if (n < 0 || !kept.write(buffer, n)) break
                }
            } catch (e: IOException) {
                cause = e
            } catch (e: InterruptedException) {
                Log.i(TAG, "stopped keeping the broadcast")
            } finally {
                stopped = true
                kept.end(cause)
                upstreamLock.withLock { runCatching { upstream.close() } }
            }
        }

        fun stopKeeping() {
            stopped = true
            spool?.end()
        }

        @Synchronized
        override fun close() {
            if (current === this) current = null
            endless = false
            val kept = spool
            if (kept == null) {
                upstream.close()
                return
            }
            // The pump closes the connection itself: it may be reading from it right now.
            stopped = true
            kept.close()
            pump?.interrupt()
            runCatching { pump?.join(CLOSE_WAIT_MS) }
            pump = null
            spool = null
        }

        override fun getUri(): Uri? = upstream.uri
        override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders
        override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)
    }

    private companion object {
        const val TAG = "LivePause"
        const val MAX_BYTES = 2L * 1024 * 1024 * 1024
        const val MIN_FREE_BYTES = 500L * 1024 * 1024
        const val CLOSE_WAIT_MS = 500L
    }
}
