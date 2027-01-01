package nl.vanvrouwerff.iptv.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayNamesTest {

    private fun check(raw: String, expected: String) = assertEquals(expected, DisplayNames.clean(raw))

    @Test fun pipeWrappedPrefix() = check("|NL| HBO MAX SPORT 1 |", "HBO MAX SPORT 1")
    @Test fun pipeWrappedWithSpaces() = check("| NL | NPO 1 HD", "NPO 1 HD")
    @Test fun squareBrackets() = check("[NL] RTL 4", "RTL 4")
    @Test fun parentheses() = check("(UK) BBC One", "BBC One")
    @Test fun colonPrefix() = check("NL: Ziggo Sport", "Ziggo Sport")
    @Test fun threeLetterColonPrefix() = check("NLD: Veronica", "Veronica")
    @Test fun dashPrefix() = check("NL - SBS 6", "SBS 6")
    @Test fun pipePrefix() = check("NL | Viaplay", "Viaplay")
    @Test fun categoryKeepsInnerSeparator() = check("|NL| NEDERLAND HD | TERUGKIJKEN", "NEDERLAND HD | TERUGKIJKEN")
    @Test fun leavesNormalNames() = check("NPO 1", "NPO 1")
    @Test fun doesNotEatThreeLetterBrandBeforeDash() = check("ZDF - Info", "ZDF - Info")
    @Test fun doesNotEatBrandWithoutSeparator() = check("BBC One", "BBC One")
    @Test fun heavyBoxBars() = check("┃NL┃ NPO 1 HD", "NPO 1 HD")
    @Test fun heavyBoxBarsKeepSuffix() = check("┃NL┃ NPO 1 HD  ⏺ʳᵉᶜ", "NPO 1 HD ⏺ʳᵉᶜ")
    @Test fun prefixWithOneBar() = check("NL┃ NPO 1 HD", "NPO 1 HD")
    @Test fun longPrefixes() {
        check("MULTI┃The Meg - 2018", "The Meg - 2018")
        check("FR-HEVC┃ Locked Down (2021)", "Locked Down (2021)")
        check("VO|STFR┃ Semolina Pilchard - 2026", "Semolina Pilchard - 2026")
        check("KURD DVB-T┃ FAMILY RAPARIN HD", "FAMILY RAPARIN HD")
        check("F1 TV┃ F1 TV PRO HD [OLAV MOL]", "F1 TV PRO HD [OLAV MOL]")
        check("┃KANNADA┃Runanubandha", "Runanubandha")
        check("| PAK\u00A0| Golden Boy", "Golden Boy")
    }
    @Test fun headerLines() = check("☰☰☰☰ NL┃ JEUGD PAKKET HD ☰☰☰☰", "JEUGD PAKKET HD")
    private fun checkCategory(raw: String, expected: String) = assertEquals(expected, DisplayNames.category(raw))

    @Test fun categoryLosesCapitals() = checkCategory("|NL| NEDERLAND HD | TERUGKIJKEN", "Nederland HD | Terugkijken")
    @Test fun categoryKeepsAbbreviations() = checkCategory("NL: NPO EN ESPN 4K", "NPO en ESPN 4K")
    @Test fun categoryStartsWithCapital() = checkCategory("FOR ADULTS", "For Adults")
    @Test fun categoryKeepsWhatWasWrittenNormally() = checkCategory("Sport & LIVE", "Sport & LIVE")
    @Test fun otherLanguagesKeepTheirCode() {
        checkCategory("NL┃ NETFLIX", "Netflix")
        checkCategory("FR┃ NETFLIX", "Netflix · FR")
        checkCategory("MULTI┃ NETFLIX", "Netflix · MULTI")
        checkCategory("XMAS ❄┃ CHRISTMAS", "Christmas · XMAS")
    }
    @Test fun yearOnlyGoesWhenShownElsewhere() {
        assertEquals("De Stille Haven", DisplayNames.withoutYear("De Stille Haven (2021)", "2021"))
        assertEquals("De Stille Haven (2021)", DisplayNames.withoutYear("De Stille Haven (2021)", null))
        assertEquals("1917", DisplayNames.withoutYear("1917", "2019"))
    }

    @Test fun splitsTheYear() {
        assertEquals("De Stille Haven" to "2021", DisplayNames.splitYear("De Stille Haven (2021)"))
        assertEquals("De Stille Haven" to "2021", DisplayNames.splitYear("De Stille Haven - 2021"))
        assertEquals("1917" to null, DisplayNames.splitYear("1917"))
        assertEquals("Blade Runner 2049" to null, DisplayNames.splitYear("Blade Runner 2049"))
        assertEquals("1917" to "2019", DisplayNames.splitYear("1917 (2019)"))
    }
    @Test fun ratingInDutch() {
        assertEquals("6,5", DisplayNames.rating("6.487"))
        assertEquals("7,0", DisplayNames.rating("7"))
        assertEquals(null, DisplayNames.rating("0"))
        assertEquals(null, DisplayNames.rating("n/a"))
    }
    @Test fun sciFi() = checkCategory("NL┃ SCI-FI & FANTASY", "Sci-Fi & Fantasy")

    @Test fun neverReturnsBlank() = check("|NL|", "|NL|")
}
