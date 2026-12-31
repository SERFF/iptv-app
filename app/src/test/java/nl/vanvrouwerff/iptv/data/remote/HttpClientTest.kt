package nl.vanvrouwerff.iptv.data.remote

import org.junit.Assert.assertEquals
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpClientTest {

    @Test
    fun `redacts credentials in query strings and stream paths`() {
        assertEquals(
            "--> GET http://h/player_api.php?username=***&password=***&action=get_live_streams",
            HttpClient.redact("--> GET http://h/player_api.php?username=jan&password=geheim&action=get_live_streams"),
        )
        assertEquals(
            "--> GET http://h/live/***/***/1.ts",
            HttpClient.redact("--> GET http://h/live/jan/geheim/1.ts"),
        )
    }

    @Test
    fun `addresses with a login stay out of the cache`() {
        listOf(
            "http://h/player_api.php?username=u&password=p",
            "http://h/xmltv.php?username=u&password=p",
            "http://h/live/u/p/1.ts",
        ).forEach { assertTrue(it, HttpClient.hasLogin(it.toHttpUrl())) }
        assertFalse(HttpClient.hasLogin("https://image.tmdb.org/t/p/w500/x.jpg".toHttpUrl()))
    }
}
