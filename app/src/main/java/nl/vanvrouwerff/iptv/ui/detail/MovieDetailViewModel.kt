package nl.vanvrouwerff.iptv.ui.detail

import nl.vanvrouwerff.iptv.data.Durations
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.DisplayNames
import nl.vanvrouwerff.iptv.data.db.toDomain
import nl.vanvrouwerff.iptv.data.remote.HttpClient
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import nl.vanvrouwerff.iptv.data.tmdb.TmdbCatalogueMatcher
import nl.vanvrouwerff.iptv.data.tmdb.TmdbMovieDetailsRepository
import nl.vanvrouwerff.iptv.data.xtream.XtreamApi
import nl.vanvrouwerff.iptv.data.xtream.XtreamFields

data class MovieDetailState(
    val loading: Boolean = true,
    val channel: Channel? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isFavorite: Boolean = false,
    // Rich metadata — all optional; filled in once get_vod_info returns.
    val plot: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val genre: String? = null,
    val releaseYear: String? = null,
    val rating: String? = null,
    val durationLabel: String? = null,
    val country: String? = null,
    /**
     * Trailer URL sourced from either Xtream VOD info (`youtube_trailer`) or TMDB's
     * videos endpoint. Expressed as a fully-qualified YouTube URL so the UI can fire
     * an ACTION_VIEW intent without worrying about the source.
     */
    val trailerUrl: String? = null,
    /** TMDB landscape backdrop; the detail screen falls back to the poster without it. */
    val backdropUrl: String? = null,
    /** Up to 10 cast faces from TMDB, ordered by billing. */
    val castList: List<TmdbMovieDetailsRepository.CastEntry> = emptyList(),
    /**
     * TMDB's "similar movies" list, intersected with the user's catalogue so only
     * actually-playable titles show up. Replaces the group-title "Meer in X" rail when
     * non-empty.
     */
    val similar: List<Channel> = emptyList(),
    /** Other titles sharing the same groupTitle — the "Meer in X" rail. */
    val related: List<Channel> = emptyList(),
) {
    val hasProgress: Boolean get() = positionMs > 0L && durationMs > 0L
    val progressFraction: Float
        get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    /** True when the user has effectively finished the movie — used to offer "afspelen" instead of "hervatten". */
    val watched: Boolean get() = hasProgress && progressFraction >= 0.95f
}

@OptIn(ExperimentalCoroutinesApi::class)
class MovieDetailViewModel : ViewModel() {

    private val app = IptvApp.get()
    private val dao = app.database.channelDao()
    private val settings = app.settings
    private val activeProfileIdFlow = app.activeProfileId

    private val _state = MutableStateFlow(MovieDetailState())
    val state: StateFlow<MovieDetailState> = _state.asStateFlow()

    private var loadedId: String? = null

    /** Scope of the current [load]; cancelled on the next load so stale results can't land. */
    private var loadScope: CoroutineScope? = null

    fun load(channelId: String, preview: Channel? = null) {
        if (loadedId == channelId) return
        loadedId = channelId

        loadScope?.cancel()
        val scope = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))
        loadScope = scope

        // Reset first so the UI doesn't briefly render stale plot/related from the previous
        // film while the new data is still in flight.
        // Seed with the card the user clicked so title, artwork and Play render at once;
        // the Room row and the VOD/TMDB extras fill in behind it.
        val seed = preview?.takeIf { it.id == channelId }
        _state.value = MovieDetailState(loading = seed == null, channel = seed)

        scope.launch {
            val channel = dao.getChannelById(channelId)?.toDomain() ?: seed
            _state.update { it.copy(channel = channel, loading = false) }
            channel?.let {
                // Local and instant; must not wait for the provider.
                launch { fetchRelated(it) }
                fetchVodInfo(it)
                // After the VOD info: the release year makes the TMDB match much more precise.
                fetchTmdbDetails(it)
            }
        }

        activeProfileIdFlow
            .flatMapLatest { profileId -> dao.observeProgress(profileId, channelId) }
            .onEach { p ->
                _state.update {
                    it.copy(
                        positionMs = p?.positionMs ?: 0L,
                        durationMs = p?.durationMs ?: 0L,
                    )
                }
            }
            .launchIn(scope)

        activeProfileIdFlow
            .flatMapLatest { profileId -> dao.observeFavoriteIds(profileId) }
            .map { channelId in it }
            .onEach { fav -> _state.update { it.copy(isFavorite = fav) } }
            .launchIn(scope)
    }

    fun toggleFavorite() {
        val id = loadedId ?: return
        val fav = _state.value.isFavorite
        val profileId = activeProfileIdFlow.value
        viewModelScope.launch {
            if (fav) dao.removeFavorite(profileId, id) else dao.addFavorite(profileId, id)
        }
    }

    private suspend fun fetchVodInfo(channel: Channel) {
        // VOD info is best-effort: it enriches the screen but the core Play/Resume/Add path
        // must work without it. Silently drop failures.
        val config = settings.sourceConfig.first() as? SourceConfig.Xtream ?: return
        val vodId = channel.id.removePrefix("xt-vod:").ifBlank { return }
        runCatching {
            withContext(Dispatchers.IO) {
                val api = HttpClient.retrofitFor(config.host).create(XtreamApi::class.java)
                api.getVodInfo(config.username, config.password, vodId = vodId)
            }
        }.onSuccess { raw ->
            val meta = raw.info ?: return@onSuccess
            _state.update {
                it.copy(
                    plot = meta.plot?.takeIf { s -> s.isNotBlank() },
                    cast = meta.cast?.takeIf { s -> s.isNotBlank() },
                    director = meta.director?.takeIf { s -> s.isNotBlank() },
                    genre = meta.genre?.takeIf { s -> s.isNotBlank() },
                    releaseYear = meta.releaseDate?.take(4)?.takeIf { s -> s.length == 4 && s.all { c -> c.isDigit() } },
                    rating = DisplayNames.rating(meta.rating),
                    backdropUrl = it.backdropUrl ?: XtreamFields.firstUrl(meta.backdropPath),
                    country = meta.country?.takeIf { s -> s.isNotBlank() },
                    durationLabel = formatDuration(meta.durationSecs, meta.duration),
                    // If TMDB hasn't populated a trailer yet, use whatever Xtream provided —
                    // the TMDB fetch below will overwrite with an official Trailer when it
                    // wins the search. Providers send either a bare YouTube id or a full
                    // URL; normaliseTrailerUrl handles both.
                    trailerUrl = it.trailerUrl ?: normaliseTrailerUrl(meta.youtubeTrailer),
                )
            }
        }
    }

    /**
     * TMDB enrichment — adds cast faces, a better-curated trailer, and the
     * "Meer zoals dit" rail intersected with the user's catalogue. All best-effort:
     * detail screen keeps working when TMDB is unreachable or unconfigured.
     */
    private suspend fun fetchTmdbDetails(channel: Channel) {
        val app = IptvApp.get()
        val titleForSearch = TmdbCatalogueMatcher.normalize(channel.name)
            .ifBlank { channel.name }

        val yearFromState = _state.value.releaseYear?.toIntOrNull()
        val yearFromTitle = YEAR_REGEX.find(channel.name)?.value?.toIntOrNull()
        val year = yearFromState ?: yearFromTitle

        Log.i(TAG, "fetchTmdbDetails name=\"${channel.name}\" normalised=\"$titleForSearch\" year=$year id=${channel.id}")

        val bundle = runCatching {
            app.tmdbMovieDetails.lookupMovie(
                channelId = channel.id,
                title = titleForSearch,
                releaseYear = year,
            )
        }.getOrNull()

        if (bundle == null) {
            Log.i(TAG, "TMDB lookup returned null (no hits or unconfigured)")
            return
        }
        Log.i(
            TAG,
            "TMDB hit tmdbId=${bundle.tmdbId} trailer=${bundle.trailerYoutubeKey ?: "-"} " +
                "cast=${bundle.cast.size} similar=${bundle.similar.size}",
        )

        // First pass: push cast + trailer to the UI IMMEDIATELY. The similar-matching
        // below walks the full catalogue (170k+ movies at some providers) and can take a noticeable
        // beat on a Chromecast HD; we don't want to hold the cast avatars hostage
        // behind that scan.
        val trailer = bundle.trailerYoutubeKey?.let { "https://www.youtube.com/watch?v=$it" }
        _state.update { prev ->
            prev.copy(
                castList = bundle.cast,
                backdropUrl = bundle.backdropUrl ?: prev.backdropUrl,
                plot = prev.plot ?: bundle.info.overview,
                releaseYear = prev.releaseYear ?: bundle.info.year,
                rating = prev.rating ?: DisplayNames.rating(bundle.info.rating),
                durationLabel = prev.durationLabel ?: bundle.info.runtimeMinutes?.let { Durations.label(it * 60_000L) },
                trailerUrl = trailer ?: prev.trailerUrl,
            )
        }

        // Second pass: the "Meer zoals dit"-rail.
        if (bundle.similar.isEmpty()) return
        val startedAt = System.currentTimeMillis()
        val matched = app.tmdbMovieDetails.matchSimilar(
            similar = bundle.similar,
            excludeChannelId = channel.id,
            dao = dao,
            languages = settings.preferredLanguages(),
            filter = app.contentFilter.first(),
        )
        Log.i(
            TAG,
            "similar matched against catalogue: ${matched.size} " +
                "(took ${System.currentTimeMillis() - startedAt} ms)",
        )
        _state.update { it.copy(similar = matched) }
    }

    private suspend fun fetchRelated(channel: Channel) {
        val group = channel.groupTitle ?: return
        val rows = withContext(Dispatchers.Default) {
            dao.getRelatedByGroup(
                type = channel.type.name,
                groupTitle = group,
                excludeId = channel.id,
                limit = 20,
            ).map { it.toDomain() }
        }
        _state.update { it.copy(related = rows) }
    }

    private fun formatDuration(secs: Long?, fallback: String?): String? {
        if (secs != null && secs > 0) return Durations.label(secs * 1000)
        return fallback?.takeIf { it.isNotBlank() }
    }

    /**
     * Xtream's `youtube_trailer` is sometimes a full watch URL, sometimes a bare 11-char
     * YouTube video id. Normalise to a canonical watch URL so the UI can always just fire
     * ACTION_VIEW with it.
     */
    private fun normaliseTrailerUrl(raw: String?): String? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        if (s.startsWith("http://", ignoreCase = true) ||
            s.startsWith("https://", ignoreCase = true)
        ) return s
        // Bare 11-char ids: letters, digits, '-', '_'.
        if (YOUTUBE_ID_REGEX.matches(s)) return "https://www.youtube.com/watch?v=$s"
        return null
    }

    private companion object {
        val YEAR_REGEX = Regex("\\b(19|20)\\d{2}\\b")
        val YOUTUBE_ID_REGEX = Regex("[A-Za-z0-9_-]{11}")
        const val TAG = "MovieDetailVM"
    }
}
