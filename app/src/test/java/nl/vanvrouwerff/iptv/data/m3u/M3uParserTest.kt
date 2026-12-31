package nl.vanvrouwerff.iptv.data.m3u

import nl.vanvrouwerff.iptv.data.ContentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uParserTest {

    @Test
    fun `parses single entry with all attributes`() {
        val content = """
            #EXTM3U
            #EXTINF:-1 tvg-id="npo1.nl" tvg-logo="http://logo/npo1.png" group-title="Nederland",NPO 1
            http://stream/npo1.ts
        """.trimIndent()

        val channels = M3uParser.parse(content)

        assertEquals(1, channels.size)
        val c = channels[0]
        assertEquals("npo1.nl", c.id)
        assertEquals("NPO 1", c.name)
        assertEquals("http://logo/npo1.png", c.logoUrl)
        assertEquals("Nederland", c.groupTitle)
        assertEquals("http://stream/npo1.ts", c.streamUrl)
        assertEquals("npo1.nl", c.epgChannelId)
        assertEquals(ContentType.TV, c.type)
    }

    @Test
    fun `parses entry without attributes`() {
        val content = """
            #EXTM3U
            #EXTINF:-1,Plain Channel
            http://stream/plain.ts
        """.trimIndent()

        val channels = M3uParser.parse(content)

        assertEquals(1, channels.size)
        assertEquals("Plain Channel", channels[0].name)
        assertNull(channels[0].logoUrl)
        assertNull(channels[0].groupTitle)
        assertNull(channels[0].epgChannelId)
    }

    @Test
    fun `parses multiple entries and skips comments`() {
        val content = """
            #EXTM3U
            # a comment
            #EXTINF:-1 tvg-id="a" group-title="News",A
            http://a/1
            #EXTINF:-1 tvg-id="b" group-title="Sport",B
            http://b/1
        """.trimIndent()

        val channels = M3uParser.parse(content)

        assertEquals(2, channels.size)
        assertEquals(listOf("A", "B"), channels.map { it.name })
        assertEquals(listOf("News", "Sport"), channels.map { it.groupTitle })
    }

    @Test
    fun `ignores EXTINF without following URL`() {
        val content = """
            #EXTM3U
            #EXTINF:-1,Orphan
            #EXTINF:-1,Valid
            http://valid/1
        """.trimIndent()

        val channels = M3uParser.parse(content)

        assertEquals(1, channels.size)
        assertEquals("Valid", channels[0].name)
    }

    @Test
    fun `generates stable id from name when tvg-id missing`() {
        val content = """
            #EXTM3U
            #EXTINF:-1,One
            http://one/1
            #EXTINF:-1,One
            http://one/2
        """.trimIndent()

        val channels = M3uParser.parse(content)

        assertEquals(2, channels.size)
        // Ids must be unique per position; the #index suffix guarantees that.
        assertEquals(channels.map { it.id }.toSet().size, 2)
    }

    @Test
    fun `handles empty or EXTM3U-only input`() {
        assertEquals(0, M3uParser.parse("").size)
        assertEquals(0, M3uParser.parse("#EXTM3U\n").size)
    }

    @Test
    fun `comma inside a quoted attribute does not split the name`() {
        val content = """
            #EXTM3U
            #EXTINF:-1 tvg-id="news" group-title="News, Sports",Channel One
            http://x/1
        """.trimIndent()

        val ch = M3uParser.parse(content).single()

        assertEquals("Channel One", ch.name)
        assertEquals("News, Sports", ch.groupTitle)
    }

    @Test
    fun `duplicate tvg-id keeps both channels with unique ids`() {
        val content = """
            #EXTM3U
            #EXTINF:-1 tvg-id="npo1",NPO 1 HD
            http://x/hd
            #EXTINF:-1 tvg-id="npo1",NPO 1 SD
            http://x/sd
        """.trimIndent()

        val channels = M3uParser.parse(content)

        assertEquals(listOf("npo1", "npo1#2"), channels.map { it.id })
        assertEquals(listOf("npo1", "npo1"), channels.map { it.epgChannelId })
    }

    @Test
    fun `id without tvg-id does not depend on position`() {
        val a = M3uParser.parse("#EXTINF:-1,Foo\nhttp://x/foo").single().id
        val b = M3uParser.parse("#EXTINF:-1,Bar\nhttp://x/bar\n#EXTINF:-1,Foo\nhttp://x/foo")[1].id

        assertEquals(a, b)
    }

    @Test
    fun `movie urls are typed as movies`() {
        val channels = M3uParser.parse(
            "#EXTINF:-1,Film\nhttp://x/movie/u/p/1.mp4\n#EXTINF:-1,Zender\nhttp://x/live/u/p/2.ts",
        )

        assertEquals(listOf(ContentType.MOVIE, ContentType.TV), channels.map { it.type })
    }

    @Test
    fun `EXTGRP supplies the group when group-title is missing`() {
        val ch = M3uParser.parse("#EXTINF:-1,Foo\n#EXTGRP:Kids\nhttp://x/foo").single()

        assertEquals("Kids", ch.groupTitle)
    }

    @Test
    fun `video files and series episodes are not live channels`() {
        assertEquals(ContentType.MOVIE, M3uParser.typeFor("http://x/series/u/p/9.mkv"))
        assertEquals(ContentType.MOVIE, M3uParser.typeFor("http://x/vod/film.MP4?token=1"))
        assertEquals(ContentType.TV, M3uParser.typeFor("http://x/live/u/p/2.ts"))
        assertEquals(ContentType.TV, M3uParser.typeFor("http://x/stream.m3u8"))
    }

    @Test
    fun `finds the guide in the first line`() {
        assertEquals("http://x/gids.xml.gz", M3uParser.guideUrl("""#EXTM3U x-tvg-url="http://x/gids.xml.gz" cache=1"""))
        assertEquals("https://x/a.xml", M3uParser.guideUrl("""#EXTM3U url-tvg="https://x/a.xml,https://x/b.xml""""))
        assertEquals("http://x/a.xml", M3uParser.guideUrl("\uFEFF#EXTM3U tvg-url=\"http://x/a.xml\""))
        assertEquals(null, M3uParser.guideUrl("#EXTM3U"))
        assertEquals(null, M3uParser.guideUrl("""#EXTM3U x-tvg-url="""""))
        assertEquals(null, M3uParser.guideUrl("<html>"))
    }

    @Test
    fun `headers for a stream are kept with its address`() {
        val list = """
            #EXTM3U
            #EXTINF:-1,Een
            #EXTVLCOPT:http-user-agent=VLC/3.0 (Linux; x)
            #EXTVLCOPT:http-referrer=http://site.tv/?a=1&b=2
            #EXTVLCOPT:network-caching=1000
            http://x/1.ts
            #EXTINF:-1,Twee
            http://x/2.ts|User-Agent=Kodi%2F1&x_y=nee
            #EXTINF:-1 user-agent="Drie/3",Drie
            http://x/3.ts
            #EXTINF:-1,Vier
            http://x/4.ts
        """.trimIndent()
        val streams = M3uParser.parse(list).map { StreamHeaders.split(it.streamUrl!!) }
        assertEquals(listOf("http://x/1.ts", "http://x/2.ts", "http://x/3.ts", "http://x/4.ts"), streams.map { it.url })
        assertEquals(mapOf("User-Agent" to "VLC/3.0 (Linux; x)", "Referer" to "http://site.tv/?a=1&b=2"), streams[0].headers)
        assertEquals(mapOf("User-Agent" to "Kodi/1"), streams[1].headers)
        assertEquals(mapOf("User-Agent" to "Drie/3"), streams[2].headers)
        assertEquals(emptyMap<String, String>(), streams[3].headers)

        val withDefault = M3uParser.parse(list.lineSequence(), mapOf("User-Agent" to "Lijst")).map { StreamHeaders.split(it.streamUrl!!).headers["User-Agent"] }
        assertEquals(listOf("VLC/3.0 (Linux; x)", "Kodi/1", "Drie/3", "Lijst"), withDefault)
    }

    @Test
    fun `headers don't change which channel it is`() {
        fun id(extra: String) = M3uParser.parse("#EXTINF:-1,Een\n${extra}http://x/1.ts").single().id
        assertEquals(id(""), id("#EXTVLCOPT:http-user-agent=VLC\n"))
    }

    @Test
    fun `a header that can't be sent is left out`() {
        assertEquals(emptyMap<String, String>(), StreamHeaders.split("http://x|Naam met spatie=1&=2&Leeg=&los").headers)
        assertEquals(mapOf("User-Agent" to "ab"), StreamHeaders.split("http://x|User-Agent=a%0D%0Ab").headers)
        assertEquals(mapOf("User-Agent" to "100% a+b"), StreamHeaders.split("http://x|User-Agent=100% a+b").headers)
    }

    @Test
    fun `archive per channel and for the whole list`() {
        val channels = M3uParser.parse(
            """
            #EXTM3U catchup="append" catchup-days="3" catchup-source="?t={utc}"
            #EXTINF:-1,Een
            http://x/1.m3u8
            #EXTINF:-1 catchup="shift" catchup-days="5",Twee
            http://x/2.m3u8?k=1
            #EXTINF:-1 catchup-days="0",Drie
            http://x/3.m3u8
            #EXTINF:-1,Film
            http://x/4.mp4
            """.trimIndent(),
        )
        assertEquals(listOf(3, 5, 0, 0), channels.map { it.archiveDays })
        assertEquals(listOf("http://x/1.m3u8?t={utc}", "http://x/2.m3u8?k=1&utc={utc}&lutc={lutc}", null, null), channels.map { it.catchupUrl })
        val old = M3uParser.parse("#EXTM3U\n#EXTINF:-1 tvg-rec=\"4\",A\nhttp://x/1.m3u8\n#EXTINF:-1 tvg-rec=\"0\",B\nhttp://x/2.m3u8\n#EXTINF:-1,C\nhttp://x/3.m3u8")
        assertEquals(listOf(4, 0, 0), old.map { it.archiveDays })
    }
}
