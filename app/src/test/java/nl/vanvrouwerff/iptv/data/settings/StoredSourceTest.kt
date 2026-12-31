package nl.vanvrouwerff.iptv.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class StoredSourceTest {

    private class Box(var hasKey: Boolean = true) : SecretBox {
        override fun seal(secret: String) = if (hasKey) "sealed:$secret" else null
        override fun open(sealed: String) = if (hasKey) sealed.removePrefix("sealed:") else null
    }

    private val box = Box()

    @Test
    fun `a login from an earlier version and a sealed one read the same`() {
        val expected = SourceState.Ready(SourceConfig.Xtream("http://h", "jan", "pw"))
        assertEquals(expected, StoredSource(false, "http://h", "jan", plain = "pw").read(box))
        assertEquals(expected, StoredSource(false, "http://h", "jan", sealed = "sealed:pw").read(box))
        assertEquals(
            SourceState.Ready(SourceConfig.M3u("http://h/x.m3u")),
            StoredSource(true, sealed = "sealed:http://h/x.m3u").read(box),
        )
    }

    @Test
    fun `without the key only the login is lost, not the source`() {
        box.hasKey = false
        assertEquals(
            SourceState.Locked(isM3u = false, host = "http://h", username = "jan"),
            StoredSource(false, "http://h", "jan", sealed = "sealed:pw").read(box),
        )
        assertEquals(SourceState.Locked(true, "", ""), StoredSource(true, sealed = "sealed:x").read(box))
    }

    @Test
    fun `an empty password is allowed, an empty address is no source`() {
        assertEquals(SourceState.Ready(SourceConfig.Xtream("http://h", "jan", "")), StoredSource(false, "http://h", "jan").read(box))
        assertEquals(SourceState.None, StoredSource(false, "", "jan", plain = "pw").read(box))
        assertEquals(SourceState.None, StoredSource(true, plain = " ").read(box))
        assertEquals(SourceState.None, StoredSource(true).read(box))
    }
}
