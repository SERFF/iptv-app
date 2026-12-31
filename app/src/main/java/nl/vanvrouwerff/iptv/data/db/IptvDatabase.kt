package nl.vanvrouwerff.iptv.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ChannelEntity::class,
        CategoryEntity::class,
        FavoriteEntity::class,
        WatchProgressEntity::class,
        WatchedEpisodeEntity::class,
        ProgrammeEntity::class,
        SeriesInfoCacheEntity::class,
        TmdbPopularCacheEntity::class,
        ProfileEntity::class,
        ReminderEntity::class,
        PlaybackChoiceEntity::class,
    ],
    version = 23,
    exportSchema = true,
)
abstract class IptvDatabase : RoomDatabase() {
    abstract fun channelDao(): ChannelDao
    abstract fun profileDao(): ProfileDao
    abstract fun backupDao(): BackupDao

    companion object {
        @Volatile private var instance: IptvDatabase? = null

        /** The built-in profile every install starts with. Always present; cannot be deleted. */
        const val DEFAULT_PROFILE_ID = "default"
        const val DEFAULT_PROFILE_NAME = "Hoofdprofiel"
        // Pleasant accent tint for the default avatar; users can pick their own for new profiles.
        const val DEFAULT_PROFILE_COLOR_ARGB: Int = 0xFFE53935.toInt()

        internal val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS playback_choices (" +
                        "profileId TEXT NOT NULL, " +
                        "itemKey TEXT NOT NULL, " +
                        "aspect TEXT, " +
                        "audio TEXT, " +
                        "subtitle TEXT, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(profileId, itemKey))",
                )
            }
        }

        /** Unused since version 14, which moved its contents to the favourites. */
        internal val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS watchlist")
            }
        }

        private val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE channels ADD COLUMN catchupUrl TEXT")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS favorites (" +
                        "channelId TEXT NOT NULL, " +
                        "addedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(channelId))",
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS watch_progress (" +
                        "channelId TEXT NOT NULL, " +
                        "positionMs INTEGER NOT NULL, " +
                        "durationMs INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(channelId))",
                )
            }
        }

        /**
         * v8 → v9: introduce multi-profile support.
         *
         * 1. Create the `profiles` table and seed a single "Hoofdprofiel" row. Every
         *    pre-upgrade favorite / progress / episode belongs to this profile.
         * 2. Rebuild `favorites`, `watch_progress`, and `watched_episodes` with a
         *    `profileId` column and composite primary key. SQLite can't ALTER a PK in
         *    place, so we create the new table, copy rows over assigning the default
         *    profile, drop the old table, and rename.
         */
        /**
         * v11 → v12: per-profile "Bewaar voor later" watchlist, parallel to favourites.
         * Phase 7.
         */
        /** v12 → v13: user-sortable favourites. Existing order (time added) is kept. */
        /**
         * v13 → v14: films/series have one list ("Mijn lijst" = favourites). Everything the
         * user saved in "Bewaar voor later" moves into it, appended in the order it was saved.
         */
        /**
         * v17 → v18: reminders per profile. Until now every profile got all of them, so each
         * existing profile keeps a copy.
         */
        internal val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE reminders_new (" +
                        "profileId TEXT NOT NULL, " +
                        "channelId TEXT NOT NULL, " +
                        "startMs INTEGER NOT NULL, " +
                        "stopMs INTEGER NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "channelName TEXT NOT NULL, " +
                        "PRIMARY KEY(profileId, channelId, startMs))",
                )
                db.execSQL(
                    "INSERT INTO reminders_new (profileId, channelId, startMs, stopMs, title, channelName) " +
                        "SELECT p.id, r.channelId, r.startMs, r.stopMs, r.title, r.channelName " +
                        "FROM reminders r CROSS JOIN profiles p",
                )
                db.execSQL("DROP TABLE reminders")
                db.execSQL("ALTER TABLE reminders_new RENAME TO reminders")
            }
        }

        /** v19 → v20: categories a kids profile may see. */
        internal val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN allowedCategories TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v18 → v19: rating and date from the provider, to sort by. Filled by the next full reload. */
        internal val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE channels ADD COLUMN rating REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE channels ADD COLUMN providerAddedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v16 → v17: kids profiles. */
        private val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN isKids INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v15 → v16: programme reminders set from the guide. */
        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS reminders (" +
                        "channelId TEXT NOT NULL, " +
                        "startMs INTEGER NOT NULL, " +
                        "stopMs INTEGER NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "channelName TEXT NOT NULL, " +
                        "PRIMARY KEY(channelId, startMs))",
                )
            }
        }

        /** v14 → v15: catch-up archive depth per live channel (filled on the next refresh). */
        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE channels ADD COLUMN archiveDays INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "INSERT OR IGNORE INTO favorites (profileId, channelId, addedAt, position) " +
                        "SELECT profileId, channelId, addedAt, addedAt FROM watchlist",
                )
                db.execSQL("DELETE FROM watchlist")
            }
        }

        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE favorites ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE favorites SET position = addedAt")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS watchlist (" +
                        "profileId TEXT NOT NULL, " +
                        "channelId TEXT NOT NULL, " +
                        "addedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(profileId, channelId))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_watchlist_profileId ON watchlist(profileId)")
            }
        }

        /**
         * v10 → v11: track when each channel first appeared in the catalogue so the home
         * screen can surface a "Nieuw in je catalogus" rail. Pre-existing rows get a
         * timestamp 30 days in the past so they DON'T pollute the "new" rail on first run
         * after upgrade; freshly added items get a current timestamp via the refresh path.
         */
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val thirtyDaysAgo = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
                db.execSQL("ALTER TABLE channels ADD COLUMN addedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE channels SET addedAt = $thirtyDaysAgo")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_channels_addedAt ON channels(addedAt)")
            }
        }

        /**
         * v9 → v10: optional emoji-avatar override for profiles. Existing rows keep their
         * colour-and-initial tile (avatarEmoji NULL). Phase 3 (profile picker on cold start).
         */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN avatarEmoji TEXT")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val now = System.currentTimeMillis()
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS profiles (" +
                        "id TEXT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "colorArgb INTEGER NOT NULL, " +
                        "sortIndex INTEGER NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(id))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_profiles_sortIndex ON profiles(sortIndex)")
                db.execSQL(
                    "INSERT OR IGNORE INTO profiles (id, name, colorArgb, sortIndex, createdAt) " +
                        "VALUES ('$DEFAULT_PROFILE_ID', '$DEFAULT_PROFILE_NAME', " +
                        "$DEFAULT_PROFILE_COLOR_ARGB, 0, $now)",
                )

                db.execSQL(
                    "CREATE TABLE favorites_new (" +
                        "profileId TEXT NOT NULL, " +
                        "channelId TEXT NOT NULL, " +
                        "addedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(profileId, channelId))",
                )
                db.execSQL(
                    "INSERT INTO favorites_new (profileId, channelId, addedAt) " +
                        "SELECT '$DEFAULT_PROFILE_ID', channelId, addedAt FROM favorites",
                )
                db.execSQL("DROP TABLE favorites")
                db.execSQL("ALTER TABLE favorites_new RENAME TO favorites")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_favorites_profileId ON favorites(profileId)")

                db.execSQL(
                    "CREATE TABLE watch_progress_new (" +
                        "profileId TEXT NOT NULL, " +
                        "channelId TEXT NOT NULL, " +
                        "positionMs INTEGER NOT NULL, " +
                        "durationMs INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(profileId, channelId))",
                )
                db.execSQL(
                    "INSERT INTO watch_progress_new (profileId, channelId, positionMs, durationMs, updatedAt) " +
                        "SELECT '$DEFAULT_PROFILE_ID', channelId, positionMs, durationMs, updatedAt FROM watch_progress",
                )
                db.execSQL("DROP TABLE watch_progress")
                db.execSQL("ALTER TABLE watch_progress_new RENAME TO watch_progress")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_watch_progress_profileId ON watch_progress(profileId)")

                db.execSQL(
                    "CREATE TABLE watched_episodes_new (" +
                        "profileId TEXT NOT NULL, " +
                        "episodeId TEXT NOT NULL, " +
                        "seriesChannelId TEXT NOT NULL, " +
                        "seriesName TEXT NOT NULL, " +
                        "seasonNumber INTEGER NOT NULL, " +
                        "episodeNumber INTEGER NOT NULL, " +
                        "episodeTitle TEXT NOT NULL, " +
                        "streamUrl TEXT NOT NULL, " +
                        "coverUrl TEXT, " +
                        "durationSecs INTEGER NOT NULL, " +
                        "firstWatchedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(profileId, episodeId))",
                )
                db.execSQL(
                    "INSERT INTO watched_episodes_new (profileId, episodeId, seriesChannelId, seriesName, " +
                        "seasonNumber, episodeNumber, episodeTitle, streamUrl, coverUrl, durationSecs, firstWatchedAt) " +
                        "SELECT '$DEFAULT_PROFILE_ID', episodeId, seriesChannelId, seriesName, " +
                        "seasonNumber, episodeNumber, episodeTitle, streamUrl, coverUrl, durationSecs, firstWatchedAt " +
                        "FROM watched_episodes",
                )
                db.execSQL("DROP TABLE watched_episodes")
                db.execSQL("ALTER TABLE watched_episodes_new RENAME TO watched_episodes")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_watched_episodes_profileId ON watched_episodes(profileId)",
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS tmdb_popular_cache (" +
                        "cacheKey TEXT NOT NULL, " +
                        "payloadJson TEXT NOT NULL, " +
                        "fetchedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(cacheKey))",
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS series_info_cache (" +
                        "seriesId TEXT NOT NULL, " +
                        "payloadJson TEXT NOT NULL, " +
                        "fetchedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(seriesId))",
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS programmes (" +
                        "channelKey TEXT NOT NULL, " +
                        "startMs INTEGER NOT NULL, " +
                        "stopMs INTEGER NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "description TEXT, " +
                        "PRIMARY KEY(channelKey, startMs))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_programmes_channelKey ON programmes(channelKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_programmes_startMs_stopMs ON programmes(startMs, stopMs)")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS watched_episodes (" +
                        "episodeId TEXT NOT NULL, " +
                        "seriesChannelId TEXT NOT NULL, " +
                        "seriesName TEXT NOT NULL, " +
                        "seasonNumber INTEGER NOT NULL, " +
                        "episodeNumber INTEGER NOT NULL, " +
                        "episodeTitle TEXT NOT NULL, " +
                        "streamUrl TEXT NOT NULL, " +
                        "coverUrl TEXT, " +
                        "durationSecs INTEGER NOT NULL, " +
                        "firstWatchedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(episodeId))",
                )
            }
        }

        internal val MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
            MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18,
            MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23,
        )

        fun get(context: Context): IptvDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    IptvDatabase::class.java,
                    "iptv.db",
                )
                    .addMigrations(*MIGRATIONS)
                    .addCallback(object : RoomDatabase.Callback() {
                        // Fresh installs skip migrations entirely — Room just builds tables
                        // from the entity definitions. Seed the default profile here so the
                        // app never sees a zero-profile state.
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            val now = System.currentTimeMillis()
                            db.execSQL(
                                "INSERT OR IGNORE INTO profiles (id, name, colorArgb, sortIndex, createdAt) " +
                                    "VALUES ('$DEFAULT_PROFILE_ID', '$DEFAULT_PROFILE_NAME', " +
                                    "$DEFAULT_PROFILE_COLOR_ARGB, 0, $now)",
                            )
                        }
                    })
                    // Only pre-v2 databases (no migration path) may be wiped; a forgotten
                    // future migration must fail loudly instead of silently erasing profiles.
                    .fallbackToDestructiveMigrationFrom(1)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
