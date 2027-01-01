package nl.vanvrouwerff.iptv

import nl.vanvrouwerff.iptv.data.ContentFilter
import nl.vanvrouwerff.iptv.data.Viewer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.backup.BackupKeeper
import nl.vanvrouwerff.iptv.data.crash.CrashReports
import nl.vanvrouwerff.iptv.data.db.IptvDatabase
import nl.vanvrouwerff.iptv.data.remote.HttpClient
import nl.vanvrouwerff.iptv.data.remote.NetErrors
import nl.vanvrouwerff.iptv.data.reminders.Reminders
import nl.vanvrouwerff.iptv.data.repo.EpgRefreshWorker
import nl.vanvrouwerff.iptv.data.repo.Housekeeping
import nl.vanvrouwerff.iptv.data.repo.PlaylistRefreshScheduler
import nl.vanvrouwerff.iptv.data.repo.PlaylistRefreshUseCase
import nl.vanvrouwerff.iptv.data.series.NextUp
import nl.vanvrouwerff.iptv.data.series.SeriesRepository
import nl.vanvrouwerff.iptv.data.series.WatchedMarks
import nl.vanvrouwerff.iptv.data.settings.LoginProtection
import nl.vanvrouwerff.iptv.data.settings.SettingsStore
import nl.vanvrouwerff.iptv.data.tmdb.TmdbHeroPreloader
import nl.vanvrouwerff.iptv.data.tmdb.TmdbMovieDetailsRepository
import nl.vanvrouwerff.iptv.data.tmdb.TmdbTitleInfo
import nl.vanvrouwerff.iptv.data.tmdb.TmdbPopularRepository
import nl.vanvrouwerff.iptv.data.tmdb.TmdbPosters

/**
 * Poor man's DI. For a weekend-sized project a handful of lazy singletons beats
 * pulling in Hilt and its compiler round-trip. Swap later if it stops fitting.
 */
class IptvApp : Application(), ImageLoaderFactory {

    val settings: SettingsStore by lazy { SettingsStore(this) }
    val database: IptvDatabase by lazy { IptvDatabase.get(this) }
    val refreshUseCase: PlaylistRefreshUseCase by lazy {
        PlaylistRefreshUseCase(
            settings = settings,
            dao = database.channelDao(),
            describeError = { NetErrors.describe(this, it) },
            describePartial = { types ->
                getString(
                    when {
                        types.size > 1 && ContentType.TV in types -> R.string.refresh_partial_more
                        types.size > 1 -> R.string.refresh_partial_both
                        ContentType.TV in types -> R.string.refresh_partial_channels
                        ContentType.MOVIE in types -> R.string.refresh_partial_movies
                        else -> R.string.refresh_partial_series
                    },
                )
            },
        )
    }
    val backups: BackupKeeper by lazy { BackupKeeper(settings, database.backupDao()) }
    val housekeeping: Housekeeping by lazy { Housekeeping(database.channelDao()) }
    val seriesRepository: SeriesRepository by lazy { SeriesRepository(database.channelDao()) }
    val nextUp: NextUp by lazy { NextUp(database.channelDao(), settings, seriesRepository) }
    val watchedMarks: WatchedMarks by lazy { WatchedMarks(database.channelDao(), nextUp) }
    val reminders: Reminders by lazy { Reminders(database.channelDao(), appScope, viewer) }
    val tmdbPopular: TmdbPopularRepository by lazy {
        TmdbPopularRepository(database.channelDao())
    }
    val tmdbMovieDetails: TmdbMovieDetailsRepository by lazy {
        TmdbMovieDetailsRepository()
    }
    val titleInfo: TmdbTitleInfo by lazy { TmdbTitleInfo(tmdbMovieDetails) }
    val tmdbPosters: TmdbPosters by lazy { TmdbPosters() }
    val tmdbHeroPreloader: TmdbHeroPreloader by lazy {
        TmdbHeroPreloader(titleInfo)
    }

    /**
     * App-scoped coroutine context for long-lived collectors — the one below keeps the
     * active-profile StateFlow hot so any `.value` read elsewhere returns immediately
     * instead of blocking on a first-emit from DataStore.
     */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Active profile id as a hot StateFlow. Seeded with the built-in "default" id so
     * the very first read (which can happen before DataStore has emitted anything)
     * resolves to a sensible, existing profile row instead of null.
     */
    val activeProfileId: StateFlow<String> by lazy {
        settings.activeProfileId.stateIn(
            scope = appScope,
            started = SharingStarted.Eagerly,
            initialValue = IptvDatabase.DEFAULT_PROFILE_ID,
        )
    }

    /** The active profile together with its kids setting; null until both are known. */
    val viewer: StateFlow<Viewer?> by lazy {
        combine(settings.activeProfileId, database.profileDao().observeProfiles(), Viewer::of)
            .distinctUntilChanged()
            .stateIn(appScope, SharingStarted.Eagerly, null)
    }

    /** What the active profile may see. Emits nothing until the profile is known. */
    val contentFilter: Flow<ContentFilter> by lazy { viewer.filterNotNull().map { it.filter }.distinctUntilChanged() }

    /** True while the active profile is a kids profile. */
    val kidsMode: StateFlow<Boolean> by lazy {
        viewer.mapNotNull { it?.isKids }.stateIn(appScope, SharingStarted.Eagerly, false)
    }

    /** The channel to open right after start-up, when the viewer asked for that and it still exists. */
    suspend fun lastChannelToStartOn(): String? {
        if (!settings.startOnLastChannel.first()) return null
        val profileId = settings.activeProfileId.first()
        val id = settings.recentChannelIds(profileId).first().firstOrNull() ?: return null
        val channel = database.channelDao().getChannelById(id) ?: return null
        val profile = database.profileDao().getProfile(profileId) ?: return null
        return id.takeIf { ContentFilter.of(profile).allows(ContentType.TV, channel.groupTitle) }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // First, so a crash further on in start-up is reported too.
        CrashReports.start(this, settings.sourceConfig, appScope)
        // Must wire up OkHttp before anyone touches it — repositories grab it via
        // HttpClient.okHttp for Retrofit construction, and Coil below reuses the same
        // instance so connection pools aren't fragmented.
        HttpClient.init(this)

        // Apply the nightly-refresh schedule on every app start AND reapply whenever the
        // user toggles the switch or changes the hour. Distinct-until-changed means that
        // incidental DataStore emissions don't re-enqueue the worker unnecessarily.
        appScope.launch {
            combine(settings.autoRefreshEnabled, settings.autoRefreshHour, ::Pair)
                .distinctUntilChanged()
                .collect { (enabled, hour) ->
                    PlaylistRefreshScheduler.apply(this@IptvApp, enabled, hour)
                }
        }
        appScope.launch { LoginProtection(settings, database).run() }
        EpgRefreshWorker.schedule(this)
        reminders.start()
    }

    /**
     * Explicit Coil configuration. Defaults allocate ~15% of heap to memory cache
     * unbounded in absolute terms — on a 4 GB Formuler that can mean 300+ MB of poster
     * bitmaps squatting on the heap. We cap it at 64 MB (enough for one full screen
     * plus one look-ahead rail of posters) and 200 MB on disk so re-scrolling a rail
     * is instant. Shares the app's OkHttp so the connection pool is one, not two.
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient { HttpClient.okHttp }
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizeBytes(64 * 1024 * 1024)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(200L * 1024 * 1024)
                .build()
        }
        .crossfade(true)
        .respectCacheHeaders(false)
        .build()

    companion object {
        private lateinit var instance: IptvApp
        fun get(): IptvApp = instance
    }
}
