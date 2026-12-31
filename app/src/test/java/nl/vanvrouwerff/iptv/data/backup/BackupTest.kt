package nl.vanvrouwerff.iptv.data.backup

import nl.vanvrouwerff.iptv.data.db.FavoriteEntity
import nl.vanvrouwerff.iptv.data.db.ProfileEntity
import nl.vanvrouwerff.iptv.data.db.WatchProgressEntity
import nl.vanvrouwerff.iptv.data.settings.PhoneSetupServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {

    private val profile = ProfileEntity("p1", "Opa \"Jan\" é", -1, 0, 1L, avatarEmoji = "🦊", isKids = true, allowedCategories = "Kids")
    private val backup = Backup(
        createdAt = 5L,
        activeProfileId = "p1",
        profiles = listOf(profile),
        favorites = listOf(FavoriteEntity("p1", "tv:1", 2L, position = 9L)),
        progress = listOf(WatchProgressEntity("p1", "movie:3", 10L, 100L, 4L)),
        preferences = BackupPreferences(strings = mapOf("player_aspect" to "ZOOM"), switches = mapOf("trailers_autoplay" to false)),
    )

    @Test
    fun `what goes in comes out`() {
        assertEquals(Backup.Reading.Ok(backup), Backup.read(backup.encode()))
    }

    @Test
    fun `without asking there is no login in the file`() {
        assertFalse("password" in backup.encode().decodeToString())
    }

    @Test
    fun `other files are refused`() {
        listOf("", "geen json", "[]", "{}", """{"app":"iets-anders","version":1}""", """{"app":"iptv-player","version":1}""")
            .forEach { assertEquals(it, Backup.Reading.NotABackup, Backup.read(it.toByteArray())) }
        assertEquals(Backup.Reading.NotABackup, Backup.read(backup.copy(profiles = emptyList()).encode()))
    }

    @Test
    fun `a file from a later version is recognised, also when its contents changed`() {
        assertEquals(Backup.Reading.TooNew, Backup.read("""{"app":"iptv-player","version":2,"profiles":"anders"}""".toByteArray()))
    }

    @Test
    fun `unknown fields do no harm`() {
        val more = backup.encode().decodeToString().replaceFirst("{", """{"nieuw":[1],""")
        assertEquals(Backup.Reading.Ok(backup), Backup.read(more.toByteArray()))
    }

    @Test
    fun `rows of a profile that is not there are left out`() {
        val stray = backup.copy(favorites = backup.favorites + FavoriteEntity("weg", "tv:2", 1L))
        assertEquals(Backup.Reading.Ok(backup), Backup.read(stray.encode()))
    }

    @Test
    fun `the file is taken out of the form byte for byte`() {
        val file = backup.encode()
        val body = "--xyz\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.json\"\r\nContent-Type: application/json\r\n\r\n"
            .toByteArray() + file + "\r\n--xyz--\r\n".toByteArray()
        assertArrayEquals(file, PhoneSetupServer.multipartFile(body, "xyz"))
        assertNull(PhoneSetupServer.multipartFile(body, "ander"))
        assertNull(PhoneSetupServer.multipartFile(body, null))
        assertNull(PhoneSetupServer.multipartFile("--xyz\r\nafgebroken".toByteArray(), "xyz"))
    }
}
