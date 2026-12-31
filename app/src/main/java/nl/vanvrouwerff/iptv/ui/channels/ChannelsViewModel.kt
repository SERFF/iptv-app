package nl.vanvrouwerff.iptv.ui.channels

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onStart
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.data.ContentFilter
import nl.vanvrouwerff.iptv.data.repo.PlaylistRefreshUseCase
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.DisplayNames
import nl.vanvrouwerff.iptv.data.db.ContinueWatchingEpisodeRow
import nl.vanvrouwerff.iptv.data.db.WatchedEpisodeEntity
import nl.vanvrouwerff.iptv.data.db.toDomain
import nl.vanvrouwerff.iptv.data.search.SearchRanking
import nl.vanvrouwerff.iptv.data.tmdb.MovieMatcher
import nl.vanvrouwerff.iptv.data.tmdb.SeriesMatcher
import nl.vanvrouwerff.iptv.data.tmdb.TmdbPopularRepository

data class Rail(
    val title: String,
    val channels: List<Channel>,
    /**
     * When true, clicks on items in this rail skip the detail screen and play directly
     * (with auto-resume if saved progress exists). Used for the "Verder kijken" rail.
     */
    val isDirectPlay: Boolean = false,
)

/** What is on now, and how far along it is (0..1). */
data class NowPlaying(val title: String, val progress: Float)

/** A programme on TV now or later today that matches the search text. */
data class ProgrammeHit(val channel: Channel, val title: String, val startMs: Long, val stopMs: Long) {
    val key: String get() = "${channel.id}:$startMs"
    fun isLive(now: Long): Boolean = startMs <= now
}

data class ChannelsUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    /** Stage/count of a running import, shown on the first-run loading screen. */
    val importProgress: nl.vanvrouwerff.iptv.data.repo.ImportProgress? = null,
    val selectedType: ContentType = ContentType.TV,
    /** Channels for the currently selected tab only. Keeps peak memory bounded. */
    val channels: List<Channel> = emptyList(),
    /** Tab that [channels] belongs to; trails [selectedType] for a moment after a switch. */
    val channelsType: ContentType = ContentType.TV,
    /** Tab that [rails] and [heroes] were built for. Null until the first build. */
    val railsType: ContentType? = null,
    /** Categories for the currently selected tab only. */
    val categories: List<String> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<Channel> = emptyList(),
    val programmeResults: List<ProgrammeHit> = emptyList(),
    /** "channelId:startMs" of every programme with a reminder. */
    val reminderKeys: Set<String> = emptySet(),
    /** Live channels watched lately, latest first. */
    val recentChannelIds: List<String> = emptyList(),
    val hasAnyChannels: Boolean = false,
    /**
     * Total channels in the Room cache (all tabs combined). Used by the screen to keep
     * the skeleton up until the initial bulk insert has pushed past a meaningful
     * threshold — `hasAnyChannels` flips true on the very first inserted row, which
     * otherwise lets the skeleton vanish and reappear as rows flood in.
     */
    val totalChannelCount: Int = 0,
    val lastRefreshAtMs: Long = 0L,
    val lastWatchedId: String? = null,
    val favoriteIds: Set<String> = emptySet(),
    /** EPG channel key (tvg-id) → programme on air. */
    val nowPlayingByEpgId: Map<String, NowPlaying> = emptyMap(),
    /**
     * Movies AND series episodes the user has started but not finished, sorted by most
     * recently updated. Episodes are represented as Channel objects with id prefixed
     * `xt-episode:` so MainActivity's click router sends them straight to the player.
     * Movies carry ContentType.MOVIE, episodes ContentType.SERIES — the rail filters by
     * the current tab so each tab only shows its own "Verder kijken" items.
     */
    val continueWatching: List<Channel> = emptyList(),
    /**
     * Id → progress fraction (0..1) for items with saved watch progress. Used by the card
     * rendering path to draw a thin progress bar across the bottom of any card whose id
     * appears here — regardless of whether it's on the "Verder kijken" rail.
     */
    val progressById: Map<String, Float> = emptyMap(),
    /**
     * TMDB-popular series intersected with the user's catalogue, in TMDB popularity order.
     * Only populated when the Series tab is active. Empty when TMDB isn't configured or
     * when no popular titles exist on the user's provider.
     */
    val popularSeries: List<Channel> = emptyList(),
    /**
     * TMDB-popular movies intersected with the user's catalogue, in TMDB popularity order.
     * Mirrors [popularSeries]: only populated when the Movies tab is active.
     */
    val popularMovies: List<Channel> = emptyList(),
    /** "Nieuw in je catalogus" — items added in the past 14 days (Phase 6). */
    val recentlyAdded: List<Channel> = emptyList(),
    val managingFavorites: Boolean = false,
    val recentSearches: List<String> = emptyList(),
    /** Hero trailers autoplay (Instellingen → Weergave). */
    val trailersAutoplay: Boolean = true,
    /** Tabs of which the kids profile has no category ticked: empty by choice, not by a fault. */
    val nothingTicked: Set<ContentType> = emptySet(),
    val error: String? = null,
    /**
     * Channels with `streamUrl != null`, derived once per channels-update so click handlers
     * don't re-filter the catalogue (~40k items) on every recompose.
     */
    val playableChannels: List<Channel> = emptyList(),
    /** TV channels the user has starred, in catalogue order. Only meaningful on the TV tab. */
    val favoriteChannels: List<Channel> = emptyList(),
    val hero: Channel? = null,
    /**
     * Featured rotation for the hero banner. Netflix-style: the first slot is the user's
     * last-watched item (when present), the rest are drawn from the Populair-nu rail and
     * the first items of the main category rails. Capped so the carousel stays short
     * enough that every slot gets meaningful screen time.
     */
    val heroes: List<Channel> = emptyList(),
    val rails: List<Rail> = emptyList(),
    /** Display name of the currently active profile, or null while we're still resolving it. */
    val activeProfileName: String? = null,
    val activeProfileColorArgb: Int? = null,
    val activeProfileEmoji: String? = null,
) {
    val isSearching: Boolean get() = searchQuery.isNotBlank()

    companion object {
        const val UNCATEGORIZED = "Overig"
        const val MY_LIST = "Mijn lijst"
        const val FAVORITES = "Favorieten"
        const val RECENT_CHANNELS = "Recent gekeken"
        const val CONTINUE_WATCHING = "Verder kijken"
        const val POPULAR_NOW = "Populair nu"
        const val MAX_PER_RAIL = 200
        const val MAX_RAILS = 60
    }
}

/**
 * Pure derivations from raw state — no I/O, no allocation amplification. Hoisted out of
 * the data class so the ViewModel can run them off-main once per input change instead of
 * Compose re-evaluating them on every recomposition.
 */
private object ChannelsDerivations {
    fun playable(channels: List<Channel>): List<Channel> =
        channels.filter { it.streamUrl != null }

    fun favorites(
        selectedType: ContentType,
        channels: List<Channel>,
        favoriteIds: Set<String>,
    ): List<Channel> =
        if (selectedType != ContentType.TV || favoriteIds.isEmpty()) emptyList()
        else inFavoriteOrder(channels, favoriteIds)

    fun hero(
        selectedType: ContentType,
        channels: List<Channel>,
        lastWatchedId: String?,
    ): Channel? {
        if (lastWatchedId != null) {
            channels.firstOrNull { it.id == lastWatchedId }?.let { return it }
        }
        // Series rows carry a null streamUrl — clicking one opens the detail screen, not
        // the player. Requiring streamUrl here would blank the Series tab entirely.
        return if (selectedType == ContentType.SERIES) channels.firstOrNull()
        else channels.firstOrNull { it.streamUrl != null }
    }

    /**
     * Up to [HERO_CAROUSEL_MAX] featured titles for the rotating hero banner. Dedup by id,
     * prefer posters with artwork (logoUrl) so the carousel has visual weight on each slot.
     * Order: last-watched first, then popular rail, then the first representative card from
     * each category. Live-TV tab keeps the single-item behaviour (no carousel) because live
     * channel logos don't carry the kind of hero-quality artwork posters do.
     */
    fun heroes(
        selectedType: ContentType,
        channels: List<Channel>,
        lastWatchedId: String?,
        popularMovies: List<Channel>,
        popularSeries: List<Channel>,
        continueWatching: List<Channel>,
    ): List<Channel> {
        if (channels.isEmpty()) return emptyList()
        if (selectedType == ContentType.TV) {
            return listOfNotNull(hero(selectedType, channels, lastWatchedId))
        }
        val seen = HashSet<String>()
        val out = mutableListOf<Channel>()
        fun tryAdd(ch: Channel?) {
            if (ch == null) return
            if (out.size >= HERO_CAROUSEL_MAX) return
            if (!seen.add(ch.id)) return
            // Hero banner relies on a backdrop image — drop anything without one so the
            // carousel never rotates into a flat gradient slot mid-cycle.
            if (ch.logoUrl.isNullOrBlank()) return
            out.add(ch)
        }
        // 1. Last-watched (if it's in this tab's channel list).
        if (lastWatchedId != null) {
            tryAdd(channels.firstOrNull { it.id == lastWatchedId })
        }
        // 2. Most recently started item in this tab.
        continueWatching.firstOrNull { it.type == selectedType }?.let(::tryAdd)
        // 3. Top of the populair-nu rail for this tab.
        val popular = when (selectedType) {
            ContentType.MOVIE -> popularMovies
            ContentType.SERIES -> popularSeries
            else -> emptyList()
        }
        popular.take(3).forEach(::tryAdd)
        // 4. Representative first item from a diverse set of categories. `distinctBy`
        //    groupTitle keeps the carousel visually varied.
        channels.asSequence()
            .filter { !it.logoUrl.isNullOrBlank() }
            .distinctBy { it.groupTitle }
            .take(HERO_CAROUSEL_MAX)
            .forEach(::tryAdd)
        if (out.isEmpty()) hero(selectedType, channels, lastWatchedId)?.let(::tryAdd)
        return out
    }

    const val HERO_CAROUSEL_MAX: Int = 5

    fun rails(
        selectedType: ContentType,
        channels: List<Channel>,
        categories: List<String>,
        favoriteIds: Set<String>,
        continueWatching: List<Channel>,
        popularSeries: List<Channel>,
        popularMovies: List<Channel>,
        recentChannelIds: List<String>,
    ): List<Rail> {
        if (channels.isEmpty()) return emptyList()
        return buildList {
            if (selectedType != ContentType.TV) {
                val cw = continueWatching.filter { it.type == selectedType }
                if (cw.isNotEmpty()) {
                    add(
                        Rail(
                            title = ChannelsUiState.CONTINUE_WATCHING,
                            channels = cw.take(ChannelsUiState.MAX_PER_RAIL),
                            isDirectPlay = true,
                        ),
                    )
                }
            }
            if (selectedType == ContentType.SERIES && popularSeries.isNotEmpty()) {
                add(Rail(ChannelsUiState.POPULAR_NOW, popularSeries.take(ChannelsUiState.MAX_PER_RAIL)))
            }
            if (selectedType == ContentType.MOVIE && popularMovies.isNotEmpty()) {
                add(Rail(ChannelsUiState.POPULAR_NOW, popularMovies.take(ChannelsUiState.MAX_PER_RAIL)))
            }
            if (favoriteIds.isNotEmpty()) {
                val favs = inFavoriteOrder(channels, favoriteIds)
                if (favs.isNotEmpty()) {
                    val title = if (selectedType == ContentType.TV) ChannelsUiState.FAVORITES else ChannelsUiState.MY_LIST
                    add(Rail(title, favs.take(ChannelsUiState.MAX_PER_RAIL)))
                }
            }
            if (selectedType == ContentType.TV && recentChannelIds.size > 1) {
                val recent = inFavoriteOrder(channels, LinkedHashSet(recentChannelIds))
                if (recent.size > 1) add(Rail(ChannelsUiState.RECENT_CHANNELS, recent))
            }
            val grouped = channels.groupBy { it.groupTitle ?: ChannelsUiState.UNCATEGORIZED }
            val categoryRails = buildList {
                categories.forEach { cat -> grouped[cat]?.let { add(cat to it) } }
                grouped[ChannelsUiState.UNCATEGORIZED]?.let { add(ChannelsUiState.UNCATEGORIZED to it) }
                grouped.forEach { (cat, chs) ->
                    if (cat != ChannelsUiState.UNCATEGORIZED && cat !in categories) add(cat to chs)
                }
            }.map { (title, chs) -> Rail(title, chs.take(ChannelsUiState.MAX_PER_RAIL)) }
            addAll(categoryRails.take(ChannelsUiState.MAX_RAILS - size))
        }.distinctBy { it.title }
    }
}

data class RailFocusMemory(
    val railKey: String,
    val itemId: String,
    val itemIndex: Int,
    val listIndex: Int,
    val listOffset: Int,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ChannelsViewModel : ViewModel() {

    private val app = IptvApp.get()
    private val dao = app.database.channelDao()
    private val profileDao = app.database.profileDao()

    private val _state = MutableStateFlow(ChannelsUiState())
    val state: StateFlow<ChannelsUiState> = _state.asStateFlow()

    // Hover-focused channel for the hero-backdrop swap (Phase 2). Set when a rail card
    // gains focus, cleared on focus-loss. Kept separate from `_state` so rapid focus
    // changes during a scroll don't churn the main UI state.
    private val _hoverChannel = MutableStateFlow<Channel?>(null)
    val hoverChannel: StateFlow<Channel?> = _hoverChannel.asStateFlow()

    /**
     * Debounced hover for the hero backdrop swap: fast D-pad scrolling passes over many
     * cards, and only the one the user settles on should repaint the hero.
     */
    val settledHoverChannel: StateFlow<Channel?> = _hoverChannel
        .debounce(HOVER_SETTLE_MS)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // Last focused rail card per tab, so returning from a detail screen (which disposes the
    // ChannelsScreen composition) lands the user where they left off. Plain map: it's only
    // read once when the rails view is recreated, so it doesn't need to be observable.
    private val focusMemories = mutableMapOf<ContentType, RailFocusMemory>()

    fun focusMemoryFor(type: ContentType): RailFocusMemory? = focusMemories[type]

    @Volatile private var searchIndexReady = false

    /** Builds the index while the viewer still reaches for the keyboard. */
    fun prepareSearch() {
        viewModelScope.launch { searchIndexFlow.first { it != null } }
    }

    private class SearchIndex(
        val ids: Array<String>,
        val names: Array<String>,
        val types: Array<String>,
        val groups: Array<String?>,
    )

    private val searchIndexFlow: StateFlow<SearchIndex?> =
        combine(dao.observeChannelCount(), app.settings.lastRefreshSuccessAt) { count, refreshedAt -> count to refreshedAt }
        .distinctUntilChanged()
        .debounce { if (searchIndexReady) 500L else 0L }
        .map {
            val rows = dao.searchIndexRows()
            // Every row brings its own copy of the category name; keep one of each.
            val names = HashMap<String, String>()
            SearchIndex(
                ids = Array(rows.size) { i -> rows[i].id },
                names = Array(rows.size) { i -> SearchRanking.normalize(DisplayNames.clean(rows[i].name)) },
                types = Array(rows.size) { i -> rows[i].type },
                groups = Array(rows.size) { i -> rows[i].groupTitle?.let { names.getOrPut(it) { it } } },
            ).also { searchIndexReady = true }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    private suspend fun runSearch(index: SearchIndex, query: String): List<Channel> {
        val parsed = SearchRanking.Query(query)
        if (parsed.isEmpty) return emptyList()
        val filter = app.contentFilter.first()
        val types = ContentType.entries.associateBy { it.name }
        val hits = index.ids.indices
            // Before the cap per type, or hidden titles would push out the ones that may be shown.
            .filter { i -> !filter.isKids || types[index.types[i]]?.let { filter.allows(it, index.groups[i]) } == true }
            .mapNotNull { i -> SearchRanking.score(index.names[i], parsed)?.let { score -> i to score } }
            .groupBy { (i, _) -> index.types[i] }
            .values
            .flatMap { group -> group.sortedBy { it.second }.take(SEARCH_LIMIT_PER_TYPE) }
            .map { (i, _) -> index.ids[i] }
        if (hits.isEmpty()) return emptyList()
        val byId = hits.chunked(500)
            .flatMap { dao.getChannelsByIds(it) }
            .associateBy { it.id }
        return hits.mapNotNull { byId[it]?.toDomain() }
    }

    private suspend fun searchProgrammes(query: String): List<ProgrammeHit> {
        val text = query.trim()
        if (text.length < MIN_PROGRAMME_QUERY) return emptyList()
        val byKey = channelsByType.getValue(ContentType.TV).value
            .filter { !it.epgChannelId.isNullOrBlank() && it.streamUrl != null }
            .groupBy { it.epgChannelId }
        val favorites = _state.value.favoriteIds
        val now = System.currentTimeMillis()
        return dao.searchProgrammes(text, now, now + PROGRAMME_SEARCH_WINDOW_MS, PROGRAMME_QUERY_LIMIT)
            .mapNotNull { p ->
                val channels = byKey[p.channelKey] ?: return@mapNotNull null
                // Providers list the same station in several qualities; one card is enough.
                val channel = channels.firstOrNull { it.id in favorites } ?: channels.first()
                ProgrammeHit(channel, p.title, p.startMs, p.stopMs)
            }
            .distinctBy { it.key }
            .take(PROGRAMME_RESULTS)
    }

    /** OK on a programme that hasn't started yet. */
    fun toggleReminder(hit: ProgrammeHit) {
        val existing = hit.key in _state.value.reminderKeys
        viewModelScope.launch { app.reminders.toggle(hit.channel, hit.title, hit.startMs, hit.stopMs, existing) }
    }

    fun rememberFocus(type: ContentType, memory: RailFocusMemory?) {
        if (memory == null) focusMemories.remove(type) else focusMemories[type] = memory
    }

    fun onHoverChannel(channel: Channel?) {
        _hoverChannel.value = channel
    }

    // Dedicated flows so Room queries only re-subscribe when selection / query actually change.
    private val selectedTypeFlow = MutableStateFlow(ContentType.TV)
    private val searchQueryFlow = MutableStateFlow("")
    private val activeProfileIdFlow = app.activeProfileId

    // Keep one hot StateFlow per content type so tab switches are instant after the first
    // load. `flatMapLatest` on selectedType would otherwise cancel the previous query and
    // force Room to re-read 20–40k rows each time the user flips tabs. Eager `stateIn` keeps
    // all three warm; memory cost is bounded by `limitFor` plus the country filter.
    //
    // They load one after the other, television first: all at once they compete for the same
    // disk and triple the memory needed in the first second.
    private val typesLoaded = MutableStateFlow(0)

    private val channelsByType: Map<ContentType, StateFlow<List<Channel>>> =
        ContentType.values().associateWith { type ->
            app.contentFilter.flatMapLatest { filter ->
                // In SQL where possible: past the row limit a ticked category would go missing.
                val groups = filter.tickedOf(type)?.takeIf { it.size <= MAX_GROUPS_IN_QUERY }
                val rows = if (groups == null) dao.observeChannelsByType(type.name, limitFor(type))
                else dao.observeChannelsInGroups(type.name, groups, limitFor(type))
                rows.map { list -> filter.filter(list.map { it.toDomain() }.distinctBy { it.id }) }
            }
                .onStart {
                    withTimeoutOrNull(LOAD_TURN_TIMEOUT_MS) { typesLoaded.first { it >= LOAD_ORDER.indexOf(type) } }
                }
                .onEach { typesLoaded.update { turn -> maxOf(turn, LOAD_ORDER.indexOf(type) + 1) } }
                .flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
        }

    private val categoriesByType: Map<ContentType, StateFlow<List<String>>> =
        ContentType.values().associateWith { type ->
            combine(dao.observeCategoriesByType(type.name), app.contentFilter) { rows, filter ->
                rows.map { it.name }.distinct().filter { filter.allows(type, it) }
            }
                .flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
        }

    init {
        app.contentFilter
            .onEach { filter ->
                val none = ContentType.entries.filterTo(HashSet()) { filter.tickedOf(it)?.isEmpty() == true }
                _state.update { it.copy(nothingTicked = none) }
            }
            .launchIn(viewModelScope)

        app.settings.trailersAutoplay
            .onEach { on -> _state.update { it.copy(trailersAutoplay = on) } }
            .launchIn(viewModelScope)

        // Emit the cached slice for the selected tab. Because each `channelsByType` entry is
        // a warm StateFlow, switching tabs re-emits the already-computed list synchronously —
        // the expensive Room query + entity mapping only runs once per type, in the background.
        selectedTypeFlow
            .flatMapLatest { type -> channelsByType.getValue(type).map { type to it } }
            .onEach { (type, channels) ->
                _state.update { it.copy(loading = false, channels = channels, channelsType = type) }
            }
            .launchIn(viewModelScope)

        selectedTypeFlow
            .flatMapLatest { type -> categoriesByType.getValue(type) }
            .onEach { cats -> _state.update { it.copy(categories = cats) } }
            .launchIn(viewModelScope)

        // "Nieuw in je catalogus": observe channels added in the last 14 days. Window is
        // computed once at subscription — fine since the rail is informative, not strict.
        val cutoff = System.currentTimeMillis() - RECENTLY_ADDED_WINDOW_MS
        combine(selectedTypeFlow, app.contentFilter, ::Pair)
            .flatMapLatest { (type, filter) ->
                val groups = filter.tickedOf(type)?.takeIf { it.size <= MAX_GROUPS_IN_QUERY }
                val rows = if (groups == null) dao.observeRecentlyAdded(type.name, cutoff, RECENTLY_ADDED_LIMIT)
                else dao.observeRecentlyAddedInGroups(type.name, groups, cutoff, RECENTLY_ADDED_LIMIT)
                rows.map { list -> filter.filter(list.map { it.toDomain() }) }
            }
            .flowOn(Dispatchers.Default)
            .onEach { items -> _state.update { it.copy(recentlyAdded = items) } }
            .launchIn(viewModelScope)

        // Global search over every type, accent-insensitive. The index is built lazily on the
        // first non-blank query and rebuilt when the catalogue size changes.
        searchQueryFlow.debounce(200)
            .map { it.trim() }
            .distinctUntilChanged()
            .flatMapLatest { q ->
                if (q.isBlank()) flowOf(emptyList<Channel>() to emptyList())
                else searchIndexFlow.filterNotNull().map { index -> runSearch(index, q) to searchProgrammes(q) }
            }
            .flowOn(Dispatchers.Default)
            .onEach { (results, programmes) ->
                _state.update { it.copy(searchResults = results, programmeResults = programmes) }
            }
            .launchIn(viewModelScope)

        app.reminders.all
            .onEach { list -> _state.update { s -> s.copy(reminderKeys = list.mapTo(HashSet()) { "${it.channelId}:${it.startMs}" }) } }
            .launchIn(viewModelScope)

        activeProfileIdFlow
            .flatMapLatest { app.settings.recentChannelIds(it) }
            .onEach { ids -> _state.update { it.copy(recentChannelIds = ids) } }
            .launchIn(viewModelScope)


        // Favourites / last-watched / recent searches are per-profile: re-subscribe whenever
        // the active profile id changes so switching profiles swaps these lists atomically.
        activeProfileIdFlow
            .flatMapLatest { dao.observeFavoriteIds(it) }
            // Insertion-ordered so the favourites rail follows the user's own order.
            .map { LinkedHashSet(it) }
            .onEach { ids -> _state.update { it.copy(favoriteIds = ids) } }
            .launchIn(viewModelScope)

        activeProfileIdFlow
            .flatMapLatest { app.settings.lastWatchedChannelId(it) }
            .onEach { id -> _state.update { it.copy(lastWatchedId = id) } }
            .launchIn(viewModelScope)

        activeProfileIdFlow
            .flatMapLatest { app.settings.recentSearches(it) }
            .onEach { list -> _state.update { it.copy(recentSearches = list) } }
            .launchIn(viewModelScope)

        // Active-profile name for the TopBar chip. Looks up the name by id so the chip
        // always reflects the current row in the profiles table, even after a rename.
        combine(activeProfileIdFlow, profileDao.observeProfiles()) { id, profiles ->
            profiles.firstOrNull { it.id == id }
        }
            .onEach { p ->
                _state.update {
                    it.copy(
                        activeProfileName = p?.name,
                        activeProfileColorArgb = p?.colorArgb,
                        activeProfileEmoji = p?.avatarEmoji,
                    )
                }
            }
            .launchIn(viewModelScope)

        app.settings.lastRefreshSuccessAt
            .onEach { ts -> _state.update { it.copy(lastRefreshAtMs = ts) } }
            .launchIn(viewModelScope)

        // Refresh status is owned by the shared use case, so a refresh started from the
        // settings screen or the nightly worker shows up here too.
        app.refreshUseCase.refreshing
            .onEach { r -> _state.update { it.copy(refreshing = r) } }
            .launchIn(viewModelScope)
        app.refreshUseCase.lastError
            .onEach { e -> _state.update { it.copy(error = e) } }
            .launchIn(viewModelScope)
        app.refreshUseCase.progress
            .onEach { p -> _state.update { it.copy(importProgress = p) } }
            .launchIn(viewModelScope)

        // EPG "now playing" per channel. We tick the clock every minute so the list stays
        // current without needing to refetch XMLTV — the table is static, only the
        // `now` cutoff moves.
        val nowTicker = flow {
            while (true) {
                emit(System.currentTimeMillis())
                delay(EPG_TICK_MS)
            }
        }
        nowTicker
            .flatMapLatest { now -> dao.observeNowPlaying(now).map { list -> now to list } }
            .map { (now, list) ->
                list.associate { it.channelKey to NowPlaying(it.title, fraction(now - it.startMs, it.stopMs - it.startMs)) }
            }
            .flowOn(Dispatchers.Default)
            .onEach { map -> _state.update { it.copy(nowPlayingByEpgId = map) } }
            .launchIn(viewModelScope)

        dao.observeChannelCount()
            .onEach { count ->
                _state.update {
                    it.copy(hasAnyChannels = count > 0, totalChannelCount = count)
                }
            }
            .launchIn(viewModelScope)

        // Continue-watching list, merged across movies + series episodes. The Movies and
        // Series tabs each filter this list to their own type before rendering, so both
        // tabs get a "Verder kijken" rail populated from the same source of truth.
        activeProfileIdFlow.flatMapLatest { profileId ->
            combine(
                dao.observeContinueWatching(
                    profileId = profileId,
                    type = ContentType.MOVIE.name,
                    finishThresholdMs = CONTINUE_FINISH_THRESHOLD_MS,
                    limit = CONTINUE_LIMIT,
                ),
                dao.observeContinueWatchingEpisodes(
                    profileId = profileId,
                    finishThresholdMs = CONTINUE_FINISH_THRESHOLD_MS,
                    limit = CONTINUE_LIMIT,
                ),
                app.contentFilter,
            ) { movieRows, episodeRows, filter ->
                movieRows.filter { filter.allows(ContentType.MOVIE, it.channel.groupTitle) } to
                    allowedEpisodes(episodeRows, filter)
            }
        }.map { (movieRows, episodeRows) ->
            val progress = mutableMapOf<String, Float>()
            val items = buildList<Pair<Channel, Long>> {
                movieRows.forEach { row ->
                    val ch = row.channel.toDomain()
                    progress[ch.id] = fraction(row.positionMs, row.durationMs)
                    add(ch to row.progressUpdatedAt)
                }
                episodeRows.forEach { row ->
                    val ch = row.episode.toContinueWatchingChannel()
                    progress[ch.id] = fraction(row.positionMs, row.durationMs)
                    add(ch to row.progressUpdatedAt)
                }
            }
            items.sortedByDescending { it.second }
                .map { it.first }
                .take(CONTINUE_LIMIT) to progress.toMap()
        }
            .flowOn(Dispatchers.Default)
            .onEach { (list, progress) ->
                _state.update { it.copy(continueWatching = list, progressById = progress) }
            }
            .launchIn(viewModelScope)

        // "Populair nu" rails (Movies + Series). Two layers of caching:
        //  1. The matched-IDs cache (24h) lets the rail render at cold start as soon as the
        //     catalogue Flow emits — no waiting on TMDB or 32k-row title normalisation.
        //  2. If the cache is stale/missing, we fetch TMDB and re-run matching in the
        //     background, then overwrite the cache and re-emit. Fresh users still get the
        //     rail on first launch, just after the usual one-time match.
        setupPopularRail(
            type = ContentType.MOVIE,
            cacheKey = TmdbPopularRepository.KEY_MATCHED_POPULAR_MOVIES,
            fetchTmdb = { app.tmdbPopular.getPopularMovies() },
            match = { tmdb, chans -> MovieMatcher.match(tmdb, chans, app.settings.preferredLanguages()) },
            emit = { list -> _state.update { it.copy(popularMovies = list) } },
        )
        setupPopularRail(
            type = ContentType.SERIES,
            cacheKey = TmdbPopularRepository.KEY_MATCHED_POPULAR_SERIES,
            fetchTmdb = { app.tmdbPopular.getPopularTv() },
            match = { tmdb, chans -> SeriesMatcher.match(tmdb, chans, app.settings.preferredLanguages()) },
            emit = { list -> _state.update { it.copy(popularSeries = list) } },
        )

        // Derived view fields (rails, hero, favoriteChannels, playableChannels). Computed
        // off-main once per input change, NOT per recompose. Crucially, the EPG ticker
        // (which writes nowPlayingByEpgId) is not in the input set, so rails don't get
        // rebuilt every minute just because "Now on" labels updated.
        _state
            .map { s ->
                DerivationInputs(
                    selectedType = s.channelsType,
                    channels = s.channels,
                    categories = s.categories,
                    favoriteIds = s.favoriteIds,
                    continueWatching = s.continueWatching,
                    popularSeries = s.popularSeries,
                    popularMovies = s.popularMovies,
                    lastWatchedId = s.lastWatchedId,
                    recentChannelIds = s.recentChannelIds,
                )
            }
            .distinctUntilChanged()
            .map { inputs ->
                DerivedFields(
                    type = inputs.selectedType,
                    playable = ChannelsDerivations.playable(inputs.channels),
                    favorites = ChannelsDerivations.favorites(
                        inputs.selectedType, inputs.channels, inputs.favoriteIds,
                    ),
                    hero = ChannelsDerivations.hero(
                        inputs.selectedType, inputs.channels, inputs.lastWatchedId,
                    ),
                    heroes = ChannelsDerivations.heroes(
                        inputs.selectedType,
                        inputs.channels,
                        inputs.lastWatchedId,
                        inputs.popularMovies,
                        inputs.popularSeries,
                        inputs.continueWatching,
                    ),
                    rails = ChannelsDerivations.rails(
                        inputs.selectedType,
                        inputs.channels,
                        inputs.categories,
                        inputs.favoriteIds,
                        inputs.continueWatching,
                        inputs.popularSeries,
                        inputs.popularMovies,
                        inputs.recentChannelIds,
                    ),
                )
            }
            .flowOn(Dispatchers.Default)
            .onEach { d ->
                _state.update {
                    it.copy(
                        playableChannels = d.playable,
                        favoriteChannels = d.favorites,
                        hero = d.hero,
                        heroes = d.heroes,
                        rails = d.rails,
                        railsType = d.type,
                    )
                }
                // Warm TMDB cache for the hero rail so the trailer-key is ready when the
                // hero carousel rotates to a MOVIE item (no per-rotation network stall).
                app.tmdbHeroPreloader.warm(d.heroes)
            }
            .launchIn(viewModelScope)

        // Only refresh when the cached catalogue is stale. Running the 30-60s Xtream pull
        // on every cold start makes the Formuler feel sluggish. When we DO refresh, it
        // runs in the background — the user browses cached data immediately while the
        // source-status pill shows "Vernieuwen…".
        viewModelScope.launch {
            val last = app.settings.lastRefreshSuccessAt.first()
            val ageMs = System.currentTimeMillis() - last
            val outdated = last != 0L &&
                app.settings.catalogueVersion.first() < PlaylistRefreshUseCase.CATALOGUE_VERSION
            val epgAge = System.currentTimeMillis() - app.settings.lastEpgRefreshAt.first()
            when {
                outdated -> app.appScope.launch { app.refreshUseCase(force = true) }
                last == 0L || ageMs > FRESH_THRESHOLD_MS -> refresh()
                epgAge > PlaylistRefreshUseCase.EPG_MAX_AGE_MS -> app.appScope.launch { app.refreshUseCase.refreshEpg() }
            }
        }
    }

    fun selectType(type: ContentType) {
        if (selectedTypeFlow.value == type) return
        selectedTypeFlow.value = type
        searchQueryFlow.value = ""
        _state.update {
            it.copy(
                selectedType = type,
                // Leaving manage mode when switching away from TV is less confusing.
                managingFavorites = if (type == ContentType.TV) it.managingFavorites else false,
                searchQuery = "",
                searchResults = emptyList(),
                programmeResults = emptyList(),
            )
        }
    }

    fun setSearchQuery(query: String) {
        searchQueryFlow.value = query
        _state.update { it.copy(searchQuery = query) }
    }

    /** Promote the current query to "recents". Called when the user picks a result. */
    fun rememberCurrentSearch() {
        val q = _state.value.searchQuery.trim()
        if (q.isBlank()) return
        viewModelScope.launch {
            app.settings.pushRecentSearch(activeProfileIdFlow.value, q)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            app.settings.clearRecentSearches(activeProfileIdFlow.value)
        }
    }

    fun setManagingFavorites(enabled: Boolean) {
        if (_state.value.managingFavorites == enabled) return
        _state.update { it.copy(managingFavorites = enabled) }
    }

    fun removeFromContinueWatching(channelId: String) {
        val profileId = activeProfileIdFlow.value
        viewModelScope.launch { dao.clearProgress(profileId, channelId) }
    }

    fun markWatched(channelId: String) {
        val profileId = activeProfileIdFlow.value
        viewModelScope.launch {
            val existing = dao.getProgress(profileId, channelId)
            val duration = existing?.durationMs?.takeIf { it > 0 } ?: 1L
            dao.saveProgress(
                nl.vanvrouwerff.iptv.data.db.WatchProgressEntity(
                    profileId = profileId,
                    channelId = channelId,
                    positionMs = duration,
                    durationMs = duration,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            if (channelId.startsWith("xt-episode:")) {
                app.appScope.launch { runCatching { app.nextUp.offerAfter(profileId, channelId) } }
            }
        }
    }

    fun moveFavorite(channelId: String, delta: Int) {
        val profileId = activeProfileIdFlow.value
        viewModelScope.launch { dao.moveFavorite(profileId, channelId, delta) }
    }

    fun toggleFavorite(channelId: String) {
        val isFav = channelId in _state.value.favoriteIds
        val profileId = activeProfileIdFlow.value
        viewModelScope.launch {
            if (isFav) dao.removeFavorite(profileId, channelId)
            else dao.addFavorite(profileId, channelId)
        }
    }

    fun refresh() {
        if (_state.value.refreshing) return
        // App scope: the refresh (and its EPG write) must survive leaving this screen.
        app.appScope.launch { app.refreshUseCase() }
    }

    /**
     * Sets up a cache-first "Populair nu" rail. The matched channel IDs are the source of
     * truth: seeded from the 24h cache on launch (so the rail appears the instant Room
     * emits channels), then refreshed in the background when stale. Each refresh overwrites
     * the IDs Flow, which fans out through the hydration combine below and re-emits the
     * latest order/contents.
     */
    private fun <T> setupPopularRail(
        type: ContentType,
        cacheKey: String,
        fetchTmdb: suspend () -> List<T>,
        match: suspend (List<T>, List<Channel>) -> List<Channel>,
        emit: (List<Channel>) -> Unit,
    ) {
        val idsFlow = MutableStateFlow<List<String>>(emptyList())

        // Hydrate cached/fresh IDs against the currently-loaded catalogue. Missing IDs are
        // silently dropped (e.g. after a source change renamed or removed the entry).
        combine(idsFlow, channelsByType.getValue(type)) { ids, channels ->
            if (ids.isEmpty() || channels.isEmpty()) emptyList()
            else {
                val byId = channels.associateBy { it.id }
                ids.mapNotNull { byId[it] }
            }
        }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
            .onEach(emit)
            .launchIn(viewModelScope)

        viewModelScope.launch {
            val cached = runCatching { app.tmdbPopular.readMatchedIds(cacheKey) }.getOrNull()
            if (cached != null && cached.ids.isNotEmpty()) {
                // Paint the rail from yesterday's result immediately — even if stale, a
                // stale rail beats a blank one while we decide whether to refresh.
                idsFlow.value = cached.ids
            }
            // An empty result is never fresh: it may date from before the import was complete.
            var upToDate = cached != null && cached.ids.isNotEmpty() && app.tmdbPopular.isFresh(cached) &&
                cached.fetchedAt >= (app.settings.lastRefreshSuccessAt.first() ?: 0L)

            // Every later emission means the catalogue itself changed, so match again.
            channelsByType.getValue(type).filter { it.isNotEmpty() }.collectLatest { channels ->
                if (upToDate) {
                    upToDate = false
                    return@collectLatest
                }
                val tmdb = runCatching { fetchTmdb() }.getOrDefault(emptyList())
                if (tmdb.isEmpty()) return@collectLatest
                val newIds = withContext(Dispatchers.Default) { match(tmdb, channels) }.map { it.id }
                // The cache is shared: a kids profile with a few categories would empty it for the others.
                if (!app.contentFilter.first().onlyTicked) {
                    runCatching { app.tmdbPopular.writeMatchedIds(cacheKey, newIds) }
                }
                idsFlow.value = newIds
            }
        }
    }

    /** An episode only knows its series; the category is that of the series in the catalogue. */
    private suspend fun allowedEpisodes(
        rows: List<ContinueWatchingEpisodeRow>,
        filter: ContentFilter,
    ): List<ContinueWatchingEpisodeRow> {
        if (!filter.isKids || rows.isEmpty()) return rows
        val series = dao.getChannelsByIds(rows.map { it.episode.seriesChannelId }.distinct()).associateBy { it.id }
        return rows.filter { row ->
            series[row.episode.seriesChannelId]?.let { filter.allows(ContentType.SERIES, it.groupTitle) } == true
        }
    }

    private fun limitFor(type: ContentType): Int = when (type) {
        // TV needs to cover favorites management, so give it headroom over the usual ~26k.
        ContentType.TV -> 40000
        // Movies/Series only feed the rails (200 items × 60 rails = 12k); cap well above that.
        ContentType.MOVIE, ContentType.SERIES -> 20000
    }

    private companion object {
        const val SEARCH_LIMIT_PER_TYPE = 60
        /** SQLite on Android 10 takes at most 999 values in one query. */
        const val MAX_GROUPS_IN_QUERY = 900
        const val MIN_PROGRAMME_QUERY = 3
        const val PROGRAMME_QUERY_LIMIT = 200
        const val PROGRAMME_RESULTS = 6
        const val PROGRAMME_SEARCH_WINDOW_MS = 24L * 3_600_000L
        const val HOVER_SETTLE_MS = 350L
        const val CONTINUE_LIMIT = 20
        const val CONTINUE_FINISH_THRESHOLD_MS = 30_000L
        // One EPG tick per minute keeps the "Now on" labels live without hammering Room.
        const val EPG_TICK_MS = 60_000L
        val LOAD_ORDER = listOf(ContentType.TV, ContentType.MOVIE, ContentType.SERIES)
        const val LOAD_TURN_TIMEOUT_MS = 2_000L
        // Catalogue cache older than this triggers an automatic refresh; newer is reused.
        const val FRESH_THRESHOLD_MS: Long = 6L * 3_600_000L
        // Window for "Nieuw in je catalogus" rail — items added within the last 14 days.
        const val RECENTLY_ADDED_LIMIT = 60
        const val RECENTLY_ADDED_WINDOW_MS: Long = 14L * 24 * 3_600_000L
    }
}

private fun WatchedEpisodeEntity.toContinueWatchingChannel(): Channel = Channel(
    id = episodeId,
    name = "${DisplayNames.clean(seriesName)}\u00A0\u00B7\u00A0S${seasonNumber}:A${episodeNumber}",
    logoUrl = coverUrl,
    groupTitle = seriesName,
    streamUrl = streamUrl,
    epgChannelId = null,
    type = ContentType.SERIES,
)

internal fun fraction(position: Long, duration: Long): Float =
    if (duration <= 0L) 0f else (position.toFloat() / duration).coerceIn(0f, 1f)

private data class DerivationInputs(
    val selectedType: ContentType,
    val channels: List<Channel>,
    val categories: List<String>,
    val favoriteIds: Set<String>,
    val continueWatching: List<Channel>,
    val popularSeries: List<Channel>,
    val popularMovies: List<Channel>,
    val lastWatchedId: String?,
    val recentChannelIds: List<String>,
)

private data class DerivedFields(
    val type: ContentType,
    val playable: List<Channel>,
    val favorites: List<Channel>,
    val hero: Channel?,
    val heroes: List<Channel>,
    val rails: List<Rail>,
)

/** Channels that are favourites, in the order of [favoriteIds] (the user's own order). */
internal fun inFavoriteOrder(channels: List<Channel>, favoriteIds: Set<String>): List<Channel> {
    val byId = channels.associateBy { it.id }
    return favoriteIds.mapNotNull { byId[it] }
}
