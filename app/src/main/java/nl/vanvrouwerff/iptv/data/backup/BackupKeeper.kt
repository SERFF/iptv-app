package nl.vanvrouwerff.iptv.data.backup

import kotlinx.coroutines.flow.first
import nl.vanvrouwerff.iptv.data.db.BackupDao
import nl.vanvrouwerff.iptv.data.settings.SettingsStore
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import nl.vanvrouwerff.iptv.data.settings.StreamAddress

/** Makes a [Backup] of what is on this device, and puts one back. */
class BackupKeeper(private val settings: SettingsStore, private val dao: BackupDao) {

    suspend fun make(withLogin: Boolean, now: Long = System.currentTimeMillis()): Backup {
        val source = settings.sourceConfig.first()
        return Backup(
            createdAt = now,
            activeProfileId = settings.activeProfileId.first(),
            profiles = dao.profiles(),
            favorites = dao.favorites(),
            progress = dao.progress(),
            // An address that still shows where it goes may show the login as well.
            episodes = dao.episodes().mapNotNull { episode ->
                val hidden = source?.let { StreamAddress.hide(episode.streamUrl, it) } ?: episode.streamUrl
                episode.copy(streamUrl = hidden).takeUnless { "://" in hidden }
            },
            choices = dao.choices(),
            reminders = dao.reminders(),
            preferences = settings.exportPreferences(),
            login = if (withLogin) source?.let(::loginOf) else null,
        )
    }

    /** Replaces the profiles and all that belongs to them. True when the source changed too. */
    suspend fun restore(backup: Backup): Boolean {
        dao.replaceAll(backup)
        val ids = backup.profiles.map { it.id }
        val active = listOf(settings.activeProfileId.first(), backup.activeProfileId).firstOrNull { it in ids } ?: ids.first()
        settings.importPreferences(backup.preferences, active)
        val login = backup.login ?: return false
        when {
            !login.m3uUrl.isNullOrBlank() -> settings.saveM3u(login.m3uUrl)
            !login.host.isNullOrBlank() && !login.username.isNullOrBlank() ->
                settings.saveXtream(login.host, login.username, login.password.orEmpty())
            else -> return false
        }
        return true
    }

    private fun loginOf(source: SourceConfig) = when (source) {
        is SourceConfig.M3u -> BackupLogin(m3uUrl = source.url)
        is SourceConfig.Xtream -> BackupLogin(host = source.host, username = source.username, password = source.password)
    }
}
