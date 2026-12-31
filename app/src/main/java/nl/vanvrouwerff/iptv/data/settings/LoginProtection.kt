package nl.vanvrouwerff.iptv.data.settings

import android.util.Log
import kotlinx.coroutines.flow.first
import nl.vanvrouwerff.iptv.data.db.IptvDatabase
import nl.vanvrouwerff.iptv.data.remote.HttpClient

/**
 * Takes the login out of everything earlier versions stored: the settings, the stream addresses
 * and the HTTP cache. Can be broken off at any point; the next start goes on with it.
 */
class LoginProtection(private val settings: SettingsStore, private val database: IptvDatabase) {

    suspend fun run() {
        settings.sealSecrets()
        if (settings.addressesHidden.first()) return
        val source = settings.sourceConfig.first() ?: return
        runCatching {
            val changed = database.channelDao().hideLogins { StreamAddress.hide(it, source) }
            HttpClient.clearCache()
            if (changed > 0) shred()
            settings.markAddressesHidden()
            Log.i(TAG, "Login taken out of $changed addresses")
        }.onFailure { Log.w(TAG, "Hiding addresses failed: ${it.javaClass.simpleName}") }
    }

    /** SQLite only marks overwritten text as free; rewriting the file really removes it. */
    private fun shred() {
        val db = database.openHelper.writableDatabase
        db.execSQL("VACUUM")
        db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
    }

    private companion object {
        const val TAG = "LoginProtection"
    }
}
