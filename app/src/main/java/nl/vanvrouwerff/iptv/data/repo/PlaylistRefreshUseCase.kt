package nl.vanvrouwerff.iptv.data.repo

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.db.CategoryEntity
import nl.vanvrouwerff.iptv.data.db.ChannelDao
import nl.vanvrouwerff.iptv.data.db.ProgrammeEntity
import nl.vanvrouwerff.iptv.data.db.toEntity
import nl.vanvrouwerff.iptv.data.remote.HttpClient
import nl.vanvrouwerff.iptv.data.settings.SettingsStore
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import nl.vanvrouwerff.iptv.data.settings.StreamAddress
import nl.vanvrouwerff.iptv.data.settings.fingerprint
import nl.vanvrouwerff.iptv.data.xtream.CategoryFilter

/**
 * Single entry point for catalogue refreshes (home screen, settings, nightly worker).
 * Serialised with a mutex so two screens can't run two 2-minute bulk inserts at once;
 * [refreshing] and [lastError] are shared so every screen shows the same status.
 */
class PlaylistRefreshUseCase(
    private val settings: SettingsStore,
    private val dao: ChannelDao,
    private val describeError: (Throwable) -> String,
    private val describePartial: (Set<ContentType>) -> String,
) {

    private val mutex = Mutex()
    private val epgMutex = Mutex()

    private val _refreshing = MutableStateFlow(false)
    /** True while the catalogue (not the EPG) is being fetched and written. */
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    @Volatile private var lastResult: Result<Unit> = Result.success(Unit)
    @Volatile private var lastAttempt: String? = null

    private suspend fun attemptKey(): String =
        "${settings.sourceConfig.first()?.fingerprint()}|${settings.categoryFilter.first()}"

    private val _progress = MutableStateFlow<ImportProgress?>(null)
    /** Stage + count of the running refresh; null when idle. */
    val progress: StateFlow<ImportProgress?> = _progress.asStateFlow()

    /**
     * @param onCatalogueReady invoked as soon as channels + categories are persisted, BEFORE
     *   the EPG write runs, so the UI can drop its spinner while the EPG persists.
     */
    suspend operator fun invoke(
        force: Boolean = false,
        onCatalogueReady: () -> Unit = {},
    ): Result<Unit> {
        if (!mutex.tryLock()) {
            // Another refresh is already running: wait for it instead of starting a second one.
            mutex.withLock { }
            // Unless that one fetched something else: the source or filter was just changed.
            if (lastAttempt != attemptKey()) return invoke(force, onCatalogueReady)
            onCatalogueReady()
            return lastResult
        }
        try {
            _refreshing.value = true
            _lastError.value = null
            lastAttempt = attemptKey()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    refresh(force) {
                        _refreshing.value = false
                        onCatalogueReady()
                    }
                }
            }
            result.exceptionOrNull()?.let { err ->
                Log.w(TAG, "Refresh failed", err)
                _lastError.value = describeError(err)
            }
            lastResult = result
            return result
        } finally {
            _refreshing.value = false
            _progress.value = null
            mutex.unlock()
        }
    }

    /**
     * Refreshes only the EPG (no channels, films or series). Skipped when a full refresh is
     * running, since that one writes the EPG too.
     */
    suspend fun refreshEpg(): Result<Unit> {
        if (mutex.isLocked || !epgMutex.tryLock()) return Result.success(Unit)
        return try {
            withContext(Dispatchers.IO) {
                runCatching {
                    val repo = repository() ?: return@runCatching
                    writeEpg(repo)
                }.onFailure { Log.w(TAG, "EPG refresh failed", it) }
            }
        } finally {
            epgMutex.unlock()
        }
    }

    private suspend fun writeEpg(repo: PlaylistRepository) {
        val keys = dao.liveEpgKeys().toHashSet()
        if (keys.isEmpty()) return
        val epg = repo.fetchProgrammes(keys) ?: return
        storeProgrammes(epg.programmes, epg.complete)
    }

    private suspend fun storeProgrammes(programmes: List<ProgrammeEntity>, complete: Boolean) {
        if (programmes.isEmpty()) return
        if (complete) dao.replaceProgrammes(programmes)
        else dao.mergeProgrammes(programmes, dropBefore = System.currentTimeMillis() - EPG_HISTORY_MS)
        settings.markEpgRefresh()
        Log.i(TAG, "EPG stored: ${programmes.size} programmes, complete=$complete")
    }

    private suspend fun repository(): PlaylistRepository? =
        when (val config = settings.sourceConfig.first()) {
            null -> null
            is SourceConfig.M3u -> M3uPlaylistRepository(config.url, HttpClient.okHttp)
            is SourceConfig.Xtream -> XtreamPlaylistRepository(
                config.host,
                config.username,
                config.password,
                CategoryFilter.parse(settings.categoryFilter.first()),
            )
        }

    private suspend fun refresh(force: Boolean, onCatalogueReady: () -> Unit) {
        val source = settings.sourceConfig.first() ?: error("Geen bron geconfigureerd.")
        val repo = repository() ?: error("Geen bron geconfigureerd.")
        val storedSource = settings.catalogueSource.first()
        val newSource = storedSource != null && storedSource != source.fingerprint()

        val etag = if (force || newSource) null else settings.playlistEtag.first()
        val lastMod = if (force || newSource) null else settings.playlistLastModified.first()
        val snapshot = repo.fetch(etag, lastMod) { p -> _progress.value = p }
        if (snapshot.notModified) {
            settings.markRefreshSuccess()
            onCatalogueReady()
            epgMutex.withLock { runCatching { writeEpg(repo) } }
            return
        }

        val t0 = SystemClock.elapsedRealtime()
        val channels = snapshot.channels.mapIndexed { i, c ->
            c.copy(
                streamUrl = c.streamUrl?.let { StreamAddress.hide(it, source) },
                catchupUrl = c.catchupUrl?.let { StreamAddress.hide(it, source) },
            ).toEntity(i)
        }
        val categories = snapshot.channels
            .mapNotNull { c -> c.groupTitle?.let { it to c.type.name } }
            .distinct()
            .mapIndexed { i, (name, type) ->
                CategoryEntity(id = name, name = name, sortIndex = i, type = type)
            }
        val t1 = SystemClock.elapsedRealtime()
        Log.i(TAG, "Built ${channels.size} entities + ${categories.size} categories in ${t1 - t0}ms")

        _progress.value = ImportProgress(ImportProgress.Stage.Saving, channels.size)
        val emptied = if (newSource) emptySet() else emptiedTypes(
            stored = dao.storedTypes(),
            delivered = snapshot.channels.mapTo(HashSet()) { it.type },
        )
        val notUpdated = snapshot.failedTypes.keys + emptied
        // Keep what we have for those, unless it belongs to another source.
        val keep = if (newSource) emptyList() else notUpdated.map { it.name }
        val diff = dao.replaceAll(channels, categories, keepTypes = keep, newSource = newSource)
        if (newSource) {
            dao.clearProgrammes()
            dao.clearSeriesInfoCache()
        }
        val t2 = SystemClock.elapsedRealtime()
        Log.i(TAG, "Catalogue of ${channels.size}: ${diff.write.size} written, ${diff.remove.size} removed in ${t2 - t1}ms")

        // Commit the catalogue + validators now so a crash during the EPG write doesn't
        // force a full re-fetch on next launch.
        // Without validators after an incomplete answer: "not modified" would make it permanent.
        if (notUpdated.isEmpty()) settings.savePlaylistValidators(snapshot.etag, snapshot.lastModified)
        else settings.savePlaylistValidators(null, null)
        settings.markRefreshSuccess()
        settings.setCatalogueVersion(CATALOGUE_VERSION)
        settings.setCatalogueSource(source.fingerprint())
        if (notUpdated.isNotEmpty()) _lastError.value = describePartial(notUpdated)
        onCatalogueReady()

        storeProgrammes(snapshot.programmes, snapshot.programmesComplete)
        Log.i(TAG, "EPG write took ${SystemClock.elapsedRealtime() - t2}ms")
    }

    companion object {
        private const val TAG = "PlaylistRefresh"
        /** Bump when the stored catalogue changes in a way that only a full reload brings in. */
        const val CATALOGUE_VERSION = 19
        const val EPG_MAX_AGE_MS: Long = 6L * 3_600_000L
        /** Past programmes kept for catch-up; matches how far back the guide goes. */
        private const val EPG_HISTORY_MS: Long = 8L * 24 * 3_600_000L

        /**
         * Types we have, but of which the source suddenly delivers nothing. That is nearly always
         * a hiccup at the provider: a valid, empty answer.
         */
        internal fun emptiedTypes(stored: Collection<String>, delivered: Set<ContentType>): Set<ContentType> =
            ContentType.entries.filterTo(LinkedHashSet()) { it.name in stored && it !in delivered }
    }
}
