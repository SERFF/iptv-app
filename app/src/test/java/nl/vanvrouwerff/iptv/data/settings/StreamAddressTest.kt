package nl.vanvrouwerff.iptv.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StreamAddressTest {

    private val xtream = SourceConfig.Xtream("http://host.tv:8080/", "jan", "geheim")
    private val m3u = SourceConfig.M3u("http://host.tv/get.php?username=jan&password=geheim&type=m3u_plus")

    @Test
    fun `an xtream address is filled in with today's login`() {
        val stored = StreamAddress.xtream("live", "12.ts")
        assertEquals("http://host.tv:8080/live/jan/geheim/12.ts", StreamAddress.open(stored, xtream))
        assertEquals("https://nieuw.tv/live/piet/x/12.ts", StreamAddress.open(stored, SourceConfig.Xtream("https://nieuw.tv", "piet", "x")))
    }

    @Test
    fun `odd characters in a login are encoded, also when they look like a placeholder`() {
        val source = SourceConfig.Xtream("http://h", "a b/c", "{user}#\$1")
        assertEquals("http://h/movie/a%20b%2Fc/%7Buser%7D%23\$1/9.mkv", StreamAddress.open(StreamAddress.xtream("movie", "9.mkv"), source))
    }

    @Test
    fun `an address stored whole loses its login and still plays`() {
        val whole = "http://oud.tv/series/jan/oudwachtwoord/7.mkv"
        val stored = StreamAddress.hide(whole, xtream)
        assertEquals("{host}/series/{user}/{pass}/7.mkv", stored)
        assertEquals("hiding twice changes nothing", stored, StreamAddress.hide(stored, xtream))
        assertEquals("http://host.tv:8080/series/jan/geheim/7.mkv", StreamAddress.open(stored, xtream))
        assertEquals("not converted yet", "http://host.tv:8080/series/jan/geheim/7.mkv", StreamAddress.open(whole, xtream))
    }

    @Test
    fun `a playlist address keeps its own server`() {
        listOf(
            "http://cdn.tv:80/jan/geheim/33",
            "http://cdn.tv/live/jan/geheim/33.ts",
            "http://cdn.tv/play?username=jan&password=geheim&id=3",
        ).forEach { url ->
            val stored = StreamAddress.hide(url, m3u)
            assertFalse(stored, "geheim" in stored || "jan" in stored)
            assertEquals(url, StreamAddress.open(stored, m3u))
        }
    }

    @Test
    fun `an encoded playlist login comes back exactly as it was`() {
        val source = SourceConfig.M3u("http://h/get.php?username=a%40b&password=p%2Bq")
        val url = "http://h/live/a%40b/p%2Bq/1.ts"
        assertEquals("http://h/live/{user}/{pass}/1.ts", StreamAddress.hide(url, source))
        assertEquals(url, StreamAddress.open(StreamAddress.hide(url, source), source))
    }

    @Test
    fun `addresses without a known login stay as they are`() {
        val url = "http://cdn.tv/films/janneke/geheimpje.mkv"
        assertEquals(url, StreamAddress.hide(url, m3u))
        assertEquals(url, StreamAddress.hide(url, SourceConfig.M3u("http://h/lijst.m3u")))
        assertEquals(url, StreamAddress.open(url, m3u))
        assertEquals(url, StreamAddress.hide(url, xtream))
        assertEquals(url, StreamAddress.open(url, xtream))
    }

    @Test
    fun `headers and archive times stay, the login goes`() {
        listOf(
            "http://cdn.tv/play?id=3&username=jan&password=geheim|User-Agent=VLC",
            "http://cdn.tv/timeshift/jan/geheim/{duration:60}/{Y}-{m}-{d}:{H}-{M}/3.m3u8|User-Agent=VLC",
        ).forEach { url ->
            val stored = StreamAddress.hide(url, m3u)
            assertFalse(stored, "geheim" in stored || "jan" in stored)
            assertEquals(url, StreamAddress.open(stored, m3u))
        }
        val withHeader = SourceConfig.M3u(m3u.url + "|User-Agent=VLC")
        assertEquals("http://h/{user}/{pass}/1.ts", StreamAddress.hide("http://h/jan/geheim/1.ts", withHeader))
    }
}
