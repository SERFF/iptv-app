package nl.vanvrouwerff.iptv.data.repo

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class UnzippedTest {

    private fun read(bytes: ByteArray) = bytes.inputStream().unzipped().readBytes().decodeToString()

    @Test
    fun `unpacks gzip and leaves plain text alone`() {
        val zipped = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write("<tv/>".toByteArray()) } }
        assertEquals("<tv/>", read(zipped.toByteArray()))
        assertEquals("<tv/>", read("<tv/>".toByteArray()))
        assertEquals("", read(ByteArray(0)))
    }
}
