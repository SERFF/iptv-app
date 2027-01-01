package nl.vanvrouwerff.iptv.ui.seriesdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.data.DisplayNames
import nl.vanvrouwerff.iptv.data.remote.NetErrors
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import nl.vanvrouwerff.iptv.data.xtream.XtreamFields

data class Episode(
    /** Unique ID across app: "xt-episode:{episodeId}". */
    val id: String,
    val rawId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val streamUrl: String,
    val coverUrl: String?,
    val plot: String?,
    val durationSecs: Long,
    /** Original air date in ISO "yyyy-MM-dd" form — displayed on the row when present. */
    val airDate: String? = null,
)

/** Minimal series context the player needs to record auto-advanced episodes. */
data class SeriesRef(
    val channelId: String,
    val name: String,
    val cover: String?,
)

data class NextUp(
    val episode: Episode,
    val season: SeriesSeason,
    val resumeMs: Long,
    /** True when the episode has saved progress to continue from. */
    val isResume: Boolean,
)

data class SeriesSeason(
    val number: Int,
    val label: String,
    val episodes: List<Episode>,
)

data class SeriesDetailState(
    val loading: Boolean = true,
    val error: String? = null,
    val seriesChannelId: String? = null,
    val title: String = "",
    val cover: String? = null,
    /** Landscape picture from the provider or TMDB; the screen falls back to [cover]. */
    val backdropUrl: String? = null,
    val plot: String? = null,
    val genre: String? = null,
    val rating: String? = null,
    /** 4-digit release year extracted from the series meta, when present. */
    val releaseYear: String? = null,
    val seasons: List<SeriesSeason> = emptyList(),
    val selectedSeasonNumber: Int? = null,
    val isFavorite: Boolean = false,
    /**
     * Per-season "watched episode" count. Keyed by season number. An episode counts as
     * watched once its saved progress fraction crosses WATCHED_FRACTION. Used by the season
     * chip row to render a "4 van 10" progress subtitle so the user can see at a glance
     * how far they are into each season.
     */
    val watchedCountBySeason: Map<Int, Int> = emptyMap(),
    /** Episodes with any progress at all, and those seen to the end. */
    val startedIds: Set<String> = emptySet(),
    val watchedIds: Set<String> = emptySet(),
    /** What the primary button plays: the episode in progress, or the next one to watch. */
    val nextUp: NextUp? = null,
) {
    val selectedSeason: SeriesSeason?
        get() = seasons.firstOrNull { it.number == selectedSeasonNumber } ?: seasons.firstOrNull()
}

@OptIn(ExperimentalCoroutinesApi::class)
class SeriesDetailViewModel : ViewModel() {

    private val app = IptvApp.get()
    private val dao = app.database.channelDao()
    private val activeProfileIdFlow = app.activeProfileId

    private val _state = MutableStateFlow(SeriesDetailState())
    val state: StateFlow<SeriesDetailState> = _state.asStateFlow()

    private var loadedSeriesId: String? = null

    fun retry() {
        val id = loadedSeriesId ?: return
        loadedSeriesId = null
        load(id)
    }

    /** Scope of the current [load]; cancelled on the next load so stale results can't land. */
    private var loadScope: CoroutineScope? = null

    fun load(seriesId: String, preview: nl.vanvrouwerff.iptv.data.Channel? = null) {
        if (loadedSeriesId == seriesId) return
        loadedSeriesId = seriesId

        loadScope?.cancel()
        val scope = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))
        loadScope = scope

        val channelId = "xt-series:$seriesId"
        val seed = preview?.takeIf { it.id == channelId }
        val previous = _state.value.takeIf { it.seriesChannelId == channelId }
        _state.value = SeriesDetailState(
            seriesChannelId = channelId,
            title = seed?.name ?: previous?.title.orEmpty(),
            cover = seed?.logoUrl ?: previous?.cover,
        )
        userPickedSeason = false

        // Favorite flag: reactive off the shared favorites flow for the active profile.
        activeProfileIdFlow
            .flatMapLatest { profileId -> dao.observeFavoriteIds(profileId) }
            .map { channelId in it }
            .onEach { fav -> _state.update { it.copy(isFavorite = fav) } }
            .launchIn(scope)

        scope.launch {
            val fallback = dao.getChannelById(channelId)
            _state.update {
                it.copy(
                    title = fallback?.name?.let(DisplayNames::clean) ?: it.title,
                    cover = fallback?.logoUrl ?: it.cover,
                )
            }

            val config = app.settings.sourceConfig.first() as? SourceConfig.Xtream
            if (config == null) {
                _state.update { it.copy(loading = false, error = app.getString(R.string.series_needs_xtream)) }
                return@launch
            }

            val result = runCatching {
                withContext(Dispatchers.IO) { app.seriesRepository.load(seriesId, config) }
            }

            result.fold(
                onSuccess = { (meta, seasons) ->
                    _state.update { prev ->
                        prev.copy(
                            loading = false,
                            error = null,
                            title = meta?.name?.takeIf { it.isNotBlank() }?.let(DisplayNames::clean) ?: prev.title,
                            cover = meta?.cover?.takeIf { it.isNotBlank() } ?: prev.cover,
                            plot = meta?.plot?.takeIf { it.isNotBlank() },
                            genre = meta?.genre?.takeIf { it.isNotBlank() },
                            rating = DisplayNames.rating(meta?.rating),
                            backdropUrl = prev.backdropUrl ?: XtreamFields.firstUrl(meta?.backdropPath),
                            releaseYear = meta?.releaseDate?.take(4)
                                ?.takeIf { y -> y.length == 4 && y.all { it.isDigit() } },
                            seasons = seasons,
                            selectedSeasonNumber = seasons.firstOrNull()?.number,
                        )
                    }
                    subscribeToEpisodeProgress(seasons, scope)
                    addTmdbInfo()
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(loading = false, error = NetErrors.describe(app, err))
                    }
                },
            )
        }
    }

    /** Fills in what the provider left out. */
    private suspend fun addTmdbInfo() {
        val info = app.titleInfo.series(_state.value.title) ?: return
        _state.update {
            it.copy(
                backdropUrl = info.backdropUrl ?: it.backdropUrl,
                plot = it.plot ?: info.overview,
                rating = it.rating ?: DisplayNames.rating(info.rating),
                releaseYear = it.releaseYear ?: info.year,
            )
        }
    }

    private fun subscribeToEpisodeProgress(seasons: List<SeriesSeason>, scope: CoroutineScope) {
        val allEpisodeIds = seasons.flatMap { s -> s.episodes.map { it.id } }
        if (allEpisodeIds.isEmpty()) {
            _state.update { it.copy(watchedCountBySeason = emptyMap()) }
            return
        }
        // Bucket episode IDs per season once — flowOn filters row-level progress into
        // watched counts using these buckets on every Room emission.
        val idToSeason: Map<String, Int> = buildMap {
            seasons.forEach { s -> s.episodes.forEach { put(it.id, s.number) } }
        }
        activeProfileIdFlow
            .flatMapLatest { profileId ->
                val chunks = allEpisodeIds.chunked(PROGRESS_QUERY_CHUNK)
                    .map { dao.observeProgressForIds(profileId, it) }
                combine(chunks) { parts -> parts.flatMap { it } }
            }
            .map { rows ->
                val watched = rows
                    .filter { it.durationMs > 0L && it.positionMs.toFloat() / it.durationMs >= WATCHED_FRACTION }
                    .mapTo(HashSet()) { it.channelId }
                Triple(rows.mapTo(HashSet()) { it.channelId }, watched, computeNextUp(seasons, rows))
            }
            .onEach { (started, watched, nextUp) ->
                _state.update { st ->
                    st.copy(
                        startedIds = started,
                        watchedIds = watched,
                        watchedCountBySeason = watched.mapNotNull(idToSeason::get).groupingBy { it }.eachCount(),
                        nextUp = nextUp,
                        // Open on the season the user is in, until they pick one themselves.
                        selectedSeasonNumber = if (!userPickedSeason && nextUp != null) {
                            nextUp.season.number
                        } else st.selectedSeasonNumber,
                    )
                }
            }
            .launchIn(scope)
    }

    private var userPickedSeason = false

    fun selectSeason(seasonNumber: Int) {
        userPickedSeason = true
        if (_state.value.selectedSeasonNumber == seasonNumber) return
        _state.update { it.copy(selectedSeasonNumber = seasonNumber) }
    }

    fun toggleFavorite() {
        val id = _state.value.seriesChannelId ?: return
        val isFav = _state.value.isFavorite
        val profileId = activeProfileIdFlow.value
        viewModelScope.launch {
            if (isFav) dao.removeFavorite(profileId, id) else dao.addFavorite(profileId, id)
        }
    }

    fun markWatched(episodes: List<Episode>, watched: Boolean) {
        // Finishing a season moves "next up" to the next one; the list must not jump along.
        userPickedSeason = true
        val profileId = activeProfileIdFlow.value
        // App scope: finding the next episode may need the network, and must survive leaving.
        app.appScope.launch {
            runCatching {
                if (watched) app.watchedMarks.markWatched(profileId, episodes)
                else app.watchedMarks.markUnwatched(profileId, episodes)
            }
        }
    }

    private companion object {
        /** Mirrors the screen-side constant: an episode counts as "bekeken" at 95 %. */
        const val WATCHED_FRACTION = 0.95f
        const val PROGRESS_QUERY_CHUNK = 500
    }
}

/**
 * The episode the primary button should play. The most recently touched episode wins: if
 * it isn't (nearly) finished we resume it, otherwise the following episode in broadcast
 * order starts from the top. No progress at all → the very first episode.
 */
internal fun computeNextUp(
    seasons: List<SeriesSeason>,
    progress: List<nl.vanvrouwerff.iptv.data.db.WatchProgressEntity>,
): NextUp? {
    val ordered = seasons.flatMap { s -> s.episodes.map { it to s } }
    if (ordered.isEmpty()) return null
    val latest = progress
        .filter { it.positionMs > 0L }
        .maxByOrNull { it.updatedAt }
    val first = ordered.first()
    if (latest == null) return NextUp(first.first, first.second, 0L, isResume = false)
    val index = ordered.indexOfFirst { it.first.id == latest.channelId }
    if (index < 0) return NextUp(first.first, first.second, 0L, isResume = false)
    val finished = latest.durationMs > 0L &&
        latest.positionMs.toFloat() / latest.durationMs >= NEXT_UP_WATCHED_FRACTION
    if (!finished) {
        val (ep, season) = ordered[index]
        // An episode that only waits in "Verder kijken" has a token position of a millisecond.
        val started = latest.positionMs > NEXT_UP_TOKEN_MS
        return NextUp(ep, season, if (started) latest.positionMs else 0L, isResume = started)
    }
    val next = ordered.getOrNull(index + 1) ?: first
    return NextUp(next.first, next.second, 0L, isResume = false)
}

private const val NEXT_UP_WATCHED_FRACTION = 0.95f
private const val NEXT_UP_TOKEN_MS = 1L
