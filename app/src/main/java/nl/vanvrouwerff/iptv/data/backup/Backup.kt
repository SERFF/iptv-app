package nl.vanvrouwerff.iptv.data.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import nl.vanvrouwerff.iptv.data.db.FavoriteEntity
import nl.vanvrouwerff.iptv.data.db.PlaybackChoiceEntity
import nl.vanvrouwerff.iptv.data.db.ProfileEntity
import nl.vanvrouwerff.iptv.data.db.ReminderEntity
import nl.vanvrouwerff.iptv.data.db.WatchProgressEntity
import nl.vanvrouwerff.iptv.data.db.WatchedEpisodeEntity

/**
 * Everything the viewers made themselves; the catalogue comes from the provider again. Never holds
 * the PIN, and the [login] only when the viewer asked for that.
 */
@Serializable
data class Backup(
    val app: String = APP,
    val version: Int = VERSION,
    val createdAt: Long,
    val activeProfileId: String,
    val profiles: List<ProfileEntity>,
    val favorites: List<FavoriteEntity> = emptyList(),
    val progress: List<WatchProgressEntity> = emptyList(),
    val episodes: List<WatchedEpisodeEntity> = emptyList(),
    val choices: List<PlaybackChoiceEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val preferences: BackupPreferences = BackupPreferences(),
    val login: BackupLogin? = null,
) {
    fun encode(): ByteArray = json.encodeToString(serializer(), this).toByteArray()

    /** Rows of profiles that are not in the file would never be seen or removed again. */
    private fun consistent(): Backup {
        val ids = profiles.mapTo(HashSet()) { it.id }
        return copy(
            profiles = profiles.distinctBy { it.id },
            favorites = favorites.filter { it.profileId in ids },
            progress = progress.filter { it.profileId in ids },
            episodes = episodes.filter { it.profileId in ids },
            choices = choices.filter { it.profileId in ids },
            reminders = reminders.filter { it.profileId in ids },
        )
    }

    sealed interface Reading {
        data class Ok(val backup: Backup) : Reading
        data object NotABackup : Reading
        /** Made by a later version of the app, with things this one doesn't know. */
        data object TooNew : Reading
    }

    companion object {
        const val APP = "iptv-player"
        const val VERSION = 1

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun read(file: ByteArray): Reading {
            val head = runCatching { json.decodeFromString(Head.serializer(), file.decodeToString()) }.getOrNull()
            if (head?.app != APP) return Reading.NotABackup
            if (head.version > VERSION) return Reading.TooNew
            val backup = runCatching { json.decodeFromString(serializer(), file.decodeToString()) }.getOrNull()
            if (backup == null || backup.profiles.none { it.id.isNotBlank() }) return Reading.NotABackup
            return Reading.Ok(backup.consistent())
        }
    }

    @Serializable
    private data class Head(val app: String = "", val version: Int = 0)
}

/** Settings by the name they are stored under. */
@Serializable
data class BackupPreferences(
    val strings: Map<String, String> = emptyMap(),
    val numbers: Map<String, Int> = emptyMap(),
    val switches: Map<String, Boolean> = emptyMap(),
)

@Serializable
data class BackupLogin(
    val m3uUrl: String? = null,
    val host: String? = null,
    val username: String? = null,
    val password: String? = null,
)
