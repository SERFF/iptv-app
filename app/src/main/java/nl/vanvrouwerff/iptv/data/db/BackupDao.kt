package nl.vanvrouwerff.iptv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import nl.vanvrouwerff.iptv.data.backup.Backup

/** Whole tables of what the viewers made, for all profiles together. */
@Dao
interface BackupDao {

    @Query("SELECT * FROM profiles ORDER BY sortIndex, createdAt")
    suspend fun profiles(): List<ProfileEntity>

    @Query("SELECT * FROM favorites")
    suspend fun favorites(): List<FavoriteEntity>

    @Query("SELECT * FROM watch_progress")
    suspend fun progress(): List<WatchProgressEntity>

    @Query("SELECT * FROM watched_episodes")
    suspend fun episodes(): List<WatchedEpisodeEntity>

    @Query("SELECT * FROM playback_choices")
    suspend fun choices(): List<PlaybackChoiceEntity>

    @Query("SELECT * FROM reminders")
    suspend fun reminders(): List<ReminderEntity>

    /** All or nothing: when anything fails, what was there stays. */
    @Transaction
    suspend fun replaceAll(backup: Backup) {
        clearProfiles()
        clearFavorites()
        clearProgress()
        clearEpisodes()
        clearChoices()
        clearReminders()
        insertProfiles(backup.profiles)
        insertFavorites(backup.favorites)
        insertProgress(backup.progress)
        insertEpisodes(backup.episodes)
        insertChoices(backup.choices)
        insertReminders(backup.reminders)
    }

    @Query("DELETE FROM profiles")
    suspend fun clearProfiles()

    @Query("DELETE FROM favorites")
    suspend fun clearFavorites()

    @Query("DELETE FROM watch_progress")
    suspend fun clearProgress()

    @Query("DELETE FROM watched_episodes")
    suspend fun clearEpisodes()

    @Query("DELETE FROM playback_choices")
    suspend fun clearChoices()

    @Query("DELETE FROM reminders")
    suspend fun clearReminders()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfiles(rows: List<ProfileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorites(rows: List<FavoriteEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProgress(rows: List<WatchProgressEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpisodes(rows: List<WatchedEpisodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChoices(rows: List<PlaybackChoiceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminders(rows: List<ReminderEntity>)
}
