package nl.vanvrouwerff.iptv.data

import nl.vanvrouwerff.iptv.data.update.LatestVersion
import nl.vanvrouwerff.iptv.data.update.UpdateCheck
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateCheckTest {

    @Test
    fun `only a higher version code is newer`() {
        val json = """{"versionCode": 3, "versionName": "0.3.0", "notes": "Sneller", "later": true}"""
        assertEquals(UpdateCheck.Result.Newer(LatestVersion(3, "0.3.0", "Sneller")), UpdateCheck.read(json, installed = 2))
        assertEquals(UpdateCheck.Result.UpToDate, UpdateCheck.read(json, installed = 3))
        assertEquals(UpdateCheck.Result.UpToDate, UpdateCheck.read(json, installed = 4))
    }

    @Test
    fun `something else at the address is a failure`() {
        assertEquals(UpdateCheck.Result.Failed, UpdateCheck.read("<html>404</html>", installed = 2))
        assertEquals(UpdateCheck.Result.Failed, UpdateCheck.read("""{"versionName": "0.3.0"}""", installed = 2))
    }
}
