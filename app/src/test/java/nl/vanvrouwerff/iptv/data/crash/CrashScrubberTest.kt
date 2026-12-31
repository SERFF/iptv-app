package nl.vanvrouwerff.iptv.data.crash

import io.sentry.Breadcrumb
import io.sentry.SentryEvent
import io.sentry.protocol.Device
import io.sentry.protocol.Message
import io.sentry.protocol.SentryException
import io.sentry.protocol.SentryThread
import io.sentry.protocol.User
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class CrashScrubberTest {

    private val scrubber = CrashScrubber()

    @Test
    fun `addresses and logins disappear from text`() {
        val samples = listOf(
            "Bad url http://tv.example.com:8080/live/kijker/geheim/12.ts here",
            "GET /movie/kijker/geheim/12.mkv failed",
            "player_api.php?username=kijker&password=geheim&action=x",
            """{"username":"kijker","password":"geheim"}""",
            "Authorization: Bearer geheim",
            "rtmp://kijker:geheim@192.0.2.10/app",
            "refused by 192.0.2.10:8080",
        )
        samples.forEach { sample ->
            val clean = scrubber.text(sample)
            listOf("kijker", "geheim", "example.com", "192.0.2.10").forEach {
                assertFalse("$it in: $clean", clean.contains(it))
            }
        }
    }

    @Test
    fun `ordinary messages stay readable`() {
        listOf(
            "Index 5 out of bounds for length 3",
            "lateinit property player has not been initialized",
            "Attempt to invoke nl.vanvrouwerff.iptv.player.PlayerActivity.onStart()",
        ).forEach { assertEquals(it, scrubber.text(it)) }
    }

    @Test
    fun `the current source is recognised in any form`() {
        scrubber.protect(SourceConfig.Xtream("http://tv.example.com:8080", "kijker", "ge heim&1"))
        val clean = scrubber.text("tv.example.com not verified, KIJKER / ge heim&1 / ge+heim%261")
        assertEquals("[verborgen] not verified, [verborgen] / [verborgen] / [verborgen]", clean)

        scrubber.protect(SourceConfig.M3u("http://lijst.example.com/get.php?u=kijker&p=geheim"))
        assertEquals("[verborgen] [verborgen] [verborgen]", scrubber.text("lijst.example.com kijker geheim"))
    }

    @Test
    fun `a report has no user, server or provider answer`() {
        val event = SentryEvent().apply {
            user = User().apply { id = "installatie-1" }
            serverName = "woonkamer"
            contexts.setDevice(Device().apply { name = "Tv van Kijker"; id = "abc" })
            message = Message().apply { message = "open http://tv.example.com/x"; params = listOf("geheim") }
            setExtra("url", "http://tv.example.com/x")
            exceptions = listOf(
                exception("java.net", "UnknownHostException", "Unable to resolve host \"tv.example.com\""),
                exception("java.lang", "IllegalStateException", "http://tv.example.com/x failed"),
                exception("java.lang", "IllegalStateException", "No player"),
            )
            threads = listOf(SentryThread().apply { name = "OkHttp tv.example.com" })
            breadcrumbs = listOf(Breadcrumb.http("http://tv.example.com/x", "GET"), Breadcrumb("PlayerActivity"))
        }

        val clean = scrubber.event(event)

        assertNull(clean.user)
        assertNull(clean.serverName)
        assertNull(clean.contexts.device?.name)
        assertNull(clean.contexts.device?.id)
        assertEquals("open [verborgen]", clean.message?.message)
        assertNull(clean.message?.params)
        assertNull(clean.getExtra("url"))
        assertEquals(listOf(null, "[verborgen] failed", "No player"), clean.exceptions?.map { it.value })
        assertEquals("OkHttp", clean.threads?.single()?.name)
        assertEquals(listOf("PlayerActivity"), clean.breadcrumbs?.map { it.message })
    }

    @Test
    fun `breadcrumbs lose addresses, requests go entirely`() {
        assertNull(scrubber.breadcrumb(Breadcrumb.http("http://tv.example.com/x", "GET")))
        val crumb = Breadcrumb("naar http://tv.example.com/x").apply { setData("extra", "password=geheim") }
        val clean = scrubber.breadcrumb(crumb)
        assertEquals("naar [verborgen]", clean?.message)
        assertEquals("password=[verborgen]", clean?.data?.get("extra"))
    }

    private fun exception(module: String, type: String, value: String) = SentryException().apply {
        this.module = module
        this.type = type
        this.value = value
    }
}
