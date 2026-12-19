package nl.vanvrouwerff.iptv.data.xtream

import org.junit.Assert.assertEquals
import org.junit.Test

class XtreamUrlsTest {

    @Test
    fun `builds plain stream urls unchanged`() {
        assertEquals(
            "http://host.tv:8080/live/user/pass/123.ts",
            XtreamUrls.stream("http://host.tv:8080/", "live", "user", "pass", "123.ts"),
        )
    }

    @Test
    fun `encodes credentials with reserved characters`() {
        assertEquals(
            "http://host.tv/movie/us%20er/p%23ss%2Fw/9.mkv",
            XtreamUrls.stream("http://host.tv", "movie", "us er", "p#ss/w", "9.mkv"),
        )
    }

    @Test
    fun `rebase moves a stored episode to the current login`() {
        assertEquals(
            "http://nieuw.tv:80/series/jan/nieuw/55.mkv".replace(":80", ""),
            XtreamUrls.rebase("http://oud.tv:8080/series/jan/oud/55.mkv", "http://nieuw.tv", "jan", "nieuw"),
        )
    }

    @Test
    fun `rebase leaves other addresses alone`() {
        val url = "http://cdn.tv/films/55.mkv"
        assertEquals(url, XtreamUrls.rebase(url, "http://nieuw.tv", "jan", "nieuw"))
    }
}
