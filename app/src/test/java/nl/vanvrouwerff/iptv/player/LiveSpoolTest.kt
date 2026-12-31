package nl.vanvrouwerff.iptv.player

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.random.Random

class LiveSpoolTest {

    private val dir: File = Files.createTempDirectory("spool").toFile()

    @After
    fun clean() {
        dir.deleteRecursively()
    }

    private fun LiveSpool.readAll(step: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(step)
        while (true) {
            val n = read(buffer, 0, step)
            if (n < 0) return out.toByteArray()
            out.write(buffer, 0, n)
        }
    }

    @Test
    fun `comes out in order while it is still being written, and leaves no files`() {
        val spool = LiveSpool(dir, maxBytes = 5_000, chunkBytes = 1_000)
        val data = Random(1).nextBytes(100_000)
        val writer = thread {
            var at = 0
            while (at < data.size) {
                val n = minOf(777, data.size - at)
                assertTrue(spool.write(data.copyOfRange(at, at + n), n))
                at += n
            }
            spool.end()
        }
        assertArrayEquals(data, spool.readAll(1_301))
        writer.join()
        spool.close()
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test
    fun `never holds more than it may`() {
        val spool = LiveSpool(dir, maxBytes = 2_500, chunkBytes = 1_000)
        val writer = thread { spool.write(ByteArray(10_000), 10_000) }
        Thread.sleep(200)
        assertTrue(writer.isAlive)
        assertEquals(2_500L, dir.listFiles()!!.sumOf { it.length() })
        spool.close()
        writer.join(2_000)
        assertFalse(writer.isAlive)
    }

    @Test
    fun `what was kept can be read before the error comes`() {
        val spool = LiveSpool(dir, maxBytes = 1_000)
        spool.write(ByteArray(10), 10)
        spool.end(IOException("weg"))
        assertEquals(10, spool.read(ByteArray(50), 0, 50))
        assertEquals("weg", assertThrows(IOException::class.java) { spool.read(ByteArray(50), 0, 50) }.message)
        assertFalse(spool.write(ByteArray(1), 1))
    }

    @Test
    fun `closing wakes a waiting reader`() {
        val spool = LiveSpool(dir, maxBytes = 1_000)
        var error: Throwable? = null
        val reader = thread { error = runCatching { spool.read(ByteArray(5), 0, 5) }.exceptionOrNull() }
        Thread.sleep(100)
        spool.close()
        reader.join(2_000)
        assertTrue(error is IOException)
    }
}
