package nl.vanvrouwerff.iptv.data

import nl.vanvrouwerff.iptv.data.live.QualityVariants
import org.junit.Assert.assertEquals
import org.junit.Test

class QualityVariantsTest {

    private fun tv(name: String, group: String? = null, guide: String? = null) =
        Channel("id-$name-$group-$guide", name, null, group, "u", guide, ContentType.TV)

    private fun names(channel: Channel, vararg others: Channel) = QualityVariants.of(channel, listOf(channel) + others).map { it.name }

    @Test
    fun `finds the same channel in other qualities, nearest and not sharper first`() {
        assertEquals(
            listOf("RTL 4 HEVC HD", "RTL 4 SD", "RTL 4 ᶠᴴᴰ", "RTL 4 [4K]"),
            names(tv("RTL 4 HD"), tv("RTL 4 [4K]"), tv("RTL 4 ᶠᴴᴰ"), tv("RTL 4 SD"), tv("RTL 4 HEVC HD"), tv("RTL 5 HD"), tv("RTL 4 +1")),
        )
        assertEquals(listOf("Eén"), names(tv("EÉN H.265 FHD"), tv("Eén"), tv("Een")))
    }

    @Test
    fun `does not mix up countries`() {
        assertEquals(listOf("RTL"), names(tv("RTL HD", "NL┃ ALGEMEEN"), tv("RTL", "NL┃ BASIS"), tv("RTL SD", "DE┃ ALLGEMEIN")))
        assertEquals(listOf("RTL"), names(tv("RTL HD", guide = "rtlhd.nl"), tv("RTL", guide = "rtl.nl"), tv("RTL SD", guide = "rtl.de")))
    }

    @Test
    fun `a name of only quality tags has no variants`() {
        assertEquals(emptyList<String>(), names(tv("4K"), tv("UHD"), tv("HD")))
    }
}
