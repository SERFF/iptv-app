package nl.vanvrouwerff.iptv.ui.channels

import androidx.compose.material.icons.automirrored.filled.List
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.vanvrouwerff.iptv.ui.components.PivotColumn
import androidx.compose.foundation.lazy.items
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import nl.vanvrouwerff.iptv.R
import androidx.compose.animation.slideInVertically
import nl.vanvrouwerff.iptv.ui.components.EnterTransition
import nl.vanvrouwerff.iptv.ui.components.Motion
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

/**
 * Rough threshold that distinguishes "bulk insert in progress" from "user genuinely has
 * very few channels". Tuned for the common case of a 2–20k-row Xtream catalogue; below
 * this the skeleton stays up, above it the rails appear even mid-refresh.
 */
private const val SKELETON_MIN_COUNT = 50

private const val EMPTY_SETTLE_MS: Long = 8_000L

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ChannelsScreen(
    onOpenSettings: () -> Unit,
    onOpenProfiles: () -> Unit,
    onExit: () -> Unit,
    onOpenCategories: (ContentType, String?) -> Unit = { _, _ -> },
    onOpenGuide: () -> Unit = {},
    onPlay: (Channel, List<Channel>) -> Unit,
    onPlayDirect: (Channel) -> Unit,
    onOpenDetail: (Channel) -> Unit,
    vm: ChannelsViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    val hoverChannel by vm.settledHoverChannel.collectAsState()
    // Passed on as it is: read only by the cards that show it.
    val nowPlaying = vm.nowPlaying.collectAsStateWithLifecycle()

    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                // Keep the skeleton up while the first refresh is still running. Room emits
                // mid-bulk-insert with only a handful of rows, which — combined with the
                // single-row `hasAnyChannels` flip — used to drop us into the rails view
                // with 3 channels, then flash as the real data arrived. Keeping the
                // skeleton up until the table crosses SKELETON_MIN_COUNT rows avoids that
                // flicker. We still exit via !refreshing so a genuinely-tiny playlist
                // (say 8 channels) isn't stuck on skeleton forever.
                (state.loading || state.refreshing) &&
                    state.totalChannelCount < SKELETON_MIN_COUNT ->
                    ChannelsSkeleton(progress = state.importProgress)

                state.error != null && !state.hasAnyChannels ->
                    ErrorState(
                        message = state.error ?: stringResource(R.string.error_generic),
                        onRetry = vm::refresh,
                        onOpenSettings = onOpenSettings,
                    )

                !state.hasAnyChannels ->
                    EmptyState(onOpenSettings = onOpenSettings, onRetry = vm::refresh)

                else -> NetflixLayout(
                    state = state,
                    nowPlaying = nowPlaying,
                    hoverChannel = hoverChannel,
                    focusMemoryFor = vm::focusMemoryFor,
                    onRememberFocus = vm::rememberFocus,
                    onSelectType = vm::selectType,
                    onOpenCategories = onOpenCategories,
                    onOpenGuide = onOpenGuide,
                    onOpenSettings = onOpenSettings,
                    onOpenProfiles = onOpenProfiles,
                    onExit = onExit,
                    onRefresh = vm::refresh,
                    onPlay = onPlay,
                    onPlayDirect = onPlayDirect,
                    onOpenDetail = onOpenDetail,
                    onHover = vm::onHoverChannel,
                    onSetManaging = vm::setManagingFavorites,
                    onRemoveFromContinue = vm::removeFromContinueWatching,
                    onMarkWatched = vm::markWatched,
                    onToggleReminder = vm::toggleReminder,
                    onToggleFavorite = vm::toggleFavorite,
                    onMoveFavorite = vm::moveFavorite,
                    onSearchChange = vm::setSearchQuery,
                    onPrepareSearch = vm::prepareSearch,
                    onRememberSearch = vm::rememberCurrentSearch,
                    onClearRecents = vm::clearRecentSearches,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NetflixLayout(
    state: ChannelsUiState,
    nowPlaying: State<Map<String, NowPlaying>>,
    hoverChannel: Channel?,
    focusMemoryFor: (ContentType) -> RailFocusMemory?,
    onRememberFocus: (ContentType, RailFocusMemory?) -> Unit,
    onSelectType: (ContentType) -> Unit,
    onOpenCategories: (ContentType, String?) -> Unit,
    onOpenGuide: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfiles: () -> Unit,
    onExit: () -> Unit,
    onRefresh: () -> Unit,
    onPlay: (Channel, List<Channel>) -> Unit,
    onPlayDirect: (Channel) -> Unit,
    onOpenDetail: (Channel) -> Unit,
    onHover: (Channel?) -> Unit,
    onSetManaging: (Boolean) -> Unit,
    onRemoveFromContinue: (String) -> Unit,
    onMarkWatched: (String) -> Unit,
    onToggleReminder: (ProgrammeHit) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onMoveFavorite: (String, Int) -> Unit,
    onSearchChange: (String) -> Unit,
    onPrepareSearch: () -> Unit,
    onRememberSearch: () -> Unit,
    onClearRecents: () -> Unit,
) {
    // Shared across the whole layout so BACK from anywhere inside the rails can jump
    // straight to the top (and the TopBar's tab pills) without the user having to crawl
    // back row-by-row through 60 rails of posters.
    // Focus restore: only when this layout is freshly composed (coming back from a detail
    // screen) and only for the tab that was active then. A tab switch or cold start (no
    // memory) lands on the hero as before.
    val initialType = remember { state.selectedType }
    val initialMemory = remember { focusMemoryFor(state.selectedType) }
    val railsListState = remember(state.selectedType) {
        val m = initialMemory?.takeIf { state.selectedType == initialType }
        androidx.compose.foundation.lazy.LazyListState(m?.listIndex ?: 0, m?.listOffset ?: 0)
    }
    val focusController = remember(state.selectedType) {
        RailFocusController(
            type = state.selectedType,
            initial = initialMemory?.takeIf { state.selectedType == initialType },
            listState = railsListState,
            onRemember = onRememberFocus,
        )
    }
    val tabFocusRequester = remember { FocusRequester() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Coming back from a detail screen with a search still open: show its results again.
    var searchVisible by remember { mutableStateOf(state.isSearching) }
    var contextTarget by remember { mutableStateOf<Channel?>(null) }
    // Tracked via onFocusChanged on the TopBar wrapper — lets us fall BACK through to the
    // system (exit app) only when focus is already on the tabs, instead of bouncing the
    // user between tabs and exit on every press.
    var topBarHasFocus by remember { mutableStateOf(false) }

    // BACK while the search bar is open: close it and clear the query so we return to
    // the rails view in a clean state rather than leaving stale results behind.
    var searchReturnId by remember { mutableStateOf<String?>(null) }
    val openSearch: () -> Unit = {
        searchReturnId = focusController.focusedCard?.id
        searchVisible = true
        onPrepareSearch()
    }
    val closeSearch: () -> Unit = {
        searchVisible = false
        onSearchChange("")
        // The focused field or result disappears with the search; go back to the card the
        // viewer came from, or else to the tabs, once the rails are there again.
        scope.launch {
            val id = searchReturnId
            repeat(SEARCH_RETURN_FRAMES) {
                androidx.compose.runtime.withFrameNanos { }
                if (id != null && focusController.refocus(id)) return@launch
            }
            runCatching { tabFocusRequester.requestFocus() }
        }
    }
    BackHandler(enabled = searchVisible, onBack = closeSearch)

    BackHandler(enabled = state.managingFavorites && contextTarget == null) { onSetManaging(false) }

    // On the top bar BACK leaves the app, but only when pressed twice: one press too many on
    // the way up from a deep rail shouldn't throw the viewer out.
    var exitArmed by remember { mutableStateOf(false) }
    LaunchedEffect(exitArmed) {
        if (exitArmed) {
            kotlinx.coroutines.delay(EXIT_WINDOW_MS)
            exitArmed = false
        }
    }
    BackHandler(enabled = topBarHasFocus && !searchVisible && !state.managingFavorites && contextTarget == null) {
        if (exitArmed) onExit() else exitArmed = true
    }

    // BACK anywhere inside the rails (hero, posters, any scroll position): snap the list
    // to the top and hand focus to the active tab pill so the user can immediately switch
    // between TV / films / series. Only falls through (exit app) when focus is already on
    // the TopBar.
    BackHandler(
        enabled = !state.managingFavorites &&
            !searchVisible &&
            !state.isSearching &&
            !topBarHasFocus,
    ) {
        scope.launch {
            runCatching { railsListState.scrollToItem(0) }
            runCatching { tabFocusRequester.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action != android.view.KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                if (searchVisible || state.managingFavorites || contextTarget != null) return@onPreviewKeyEvent false
                when (event.nativeKeyEvent.keyCode) {
                    android.view.KeyEvent.KEYCODE_MENU -> {
                        val card = focusController.focusedCard
                        when {
                            card != null -> contextTarget = card
                            state.selectedType == ContentType.TV -> onSetManaging(true)
                            else -> onOpenSettings()
                        }
                        true
                    }
                    android.view.KeyEvent.KEYCODE_SETTINGS -> {
                        onOpenSettings()
                        true
                    }
                    android.view.KeyEvent.KEYCODE_SEARCH,
                    android.view.KeyEvent.KEYCODE_MEDIA_PLAY,
                    android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        openSearch()
                        true
                    }
                    else -> false
                }
            },
    ) {
        TopBar(
            selected = state.selectedType,
            onSelect = onSelectType,
            onOpenSettings = onOpenSettings,
            onOpenProfiles = onOpenProfiles,
            onOpenSearch = openSearch,
            onOpenCategories = { onOpenCategories(state.selectedType, null) },
            onOpenGuide = onOpenGuide.takeIf { state.selectedType == ContentType.TV },
            onRefresh = onRefresh,
            onManageChannels = { onSetManaging(true) }.takeIf { state.selectedType == ContentType.TV && !state.managingFavorites },
            refreshing = state.refreshing,
            lastRefreshAtMs = state.lastRefreshAtMs,
            error = state.error,
            activeProfileName = state.activeProfileName,
            activeProfileColorArgb = state.activeProfileColorArgb,
            activeProfileEmoji = state.activeProfileEmoji,
            selectedTabFocusRequester = tabFocusRequester,
            onFocusChanged = { topBarHasFocus = it },
        )

        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val type = state.selectedType
                    val managing = state.managingFavorites
                    val ready = managing || state.railsType == type
                    // Enter-only and keyed: two live copies would share one scroll state and
                    // one set of focus targets, and the old copy would already show new data.
                    if (ready) androidx.compose.runtime.key(type, managing) { EnterTransition(offsetY = 18.dp) {
                        when {
                            type == ContentType.TV && managing ->
                                ManageFavoritesView(
                                    state = state,
                                    onDone = { onSetManaging(false) },
                                    onToggleFavorite = onToggleFavorite,
                                    onMoveFavorite = onMoveFavorite,
                                )
                            else -> RailsView(
                                state = state,
                                nowPlaying = nowPlaying,
                                railsListState = railsListState,
                                focusController = focusController,
                                hoverChannel = hoverChannel,
                                searchVisible = searchVisible,
                                onCloseSearch = closeSearch,
                                onPlay = onPlay,
                                onPlayDirect = onPlayDirect,
                                onOpenDetail = onOpenDetail,
                                onHover = onHover,
                                onSearchChange = onSearchChange,
                                onRememberSearch = onRememberSearch,
                                onClearRecents = onClearRecents,
                                onSeeAll = { category -> onOpenCategories(type, category) },
                                onContextMenu = { contextTarget = it },
                                onToggleReminder = onToggleReminder,
                            )
                        }
                    } }
                }
            }
            KeyHintStrip(state = state, modifier = Modifier.align(Alignment.BottomCenter))
            androidx.compose.animation.AnimatedVisibility(
                visible = exitArmed,
                enter = fadeIn(tween(Motion.QUICK)) + slideInVertically(tween(Motion.STANDARD, easing = Motion.Enter)) { it },
                exit = fadeOut(tween(Motion.STANDARD)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Text(
                    text = stringResource(R.string.exit_confirm),
                    style = MaterialTheme.typography.titleSmall,
                    color = IptvPalette.BackgroundDeep,
                    modifier = Modifier
                        .padding(bottom = 28.dp)
                        .background(Color.White, RoundedCornerShape(999.dp))
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                )
            }
            contextTarget?.let { target ->
                val close: () -> Unit = {
                    contextTarget = null
                    // The menu keeps focus inside for as long as it is there.
                    scope.launch {
                        repeat(SEARCH_RETURN_FRAMES) {
                            androidx.compose.runtime.withFrameNanos { }
                            if (contextTarget == null && focusController.refocus(target.id)) return@launch
                        }
                    }
                }
                BackHandler(enabled = true, onBack = close)
                CardContextMenu(
                    channel = target,
                    isFavorite = target.id in state.favoriteIds,
                    hasProgress = (state.progressById[target.id] ?: 0f) > 0f,
                    onToggleFavorite = {
                        onToggleFavorite(target.id)
                        close()
                    },
                    onRemoveFromContinue = {
                        onRemoveFromContinue(target.id)
                        close()
                        // The card is about to vanish, and the focus with it.
                        scope.launch {
                            kotlinx.coroutines.delay(REMOVED_CARD_MS)
                            if (focusController.focusedCard == null && !topBarHasFocus) {
                                runCatching { tabFocusRequester.requestFocus() }
                            }
                        }
                    },
                    onMarkWatched = {
                        onMarkWatched(target.id)
                        close()
                    },
                    onManageChannels = {
                        contextTarget = null
                        onSetManaging(true)
                    },
                    onDismiss = close,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}

/**
 * Thin, non-focusable remote-key legend pinned to the bottom of the screen. Context-aware:
 * the hint set depends on the current tab and whether the user is in manage mode. Kept
 * deliberately compact (one row, pill background) so it doesn't compete with rails.
 */
@Composable
private fun KeyHintStrip(
    state: ChannelsUiState,
    modifier: Modifier = Modifier,
) {
    val hints = listOf(R.string.keyhint_ok_play, R.string.keyhint_ok_hold, R.string.keyhint_search)
    // Explains itself once per app start, then stays out of the way of the posters.
    var visible by remember { mutableStateOf(!hintsShown) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(KEY_HINT_MS)
        hintsShown = true
        visible = false
    }
    androidx.compose.animation.AnimatedVisibility(
        // Manage mode explains itself in its own header.
        visible = visible && !state.managingFavorites,
        enter = fadeIn(tween(Motion.STANDARD)),
        exit = fadeOut(tween(Motion.SLOW)),
        modifier = modifier,
    ) { Row(
        modifier = Modifier
            .padding(horizontal = 48.dp, vertical = 14.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(IptvPalette.BackgroundDeep)
            .border(1.dp, IptvPalette.Outline, RoundedCornerShape(999.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        hints.forEach { res ->
            Text(
                text = stringResource(res),
                style = MaterialTheme.typography.labelMedium,
                color = IptvPalette.TextPrimary,
                maxLines = 1,
            )
        }
    } }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RailsView(
    state: ChannelsUiState,
    nowPlaying: State<Map<String, NowPlaying>>,
    railsListState: androidx.compose.foundation.lazy.LazyListState =
        androidx.compose.foundation.lazy.rememberLazyListState(),
    focusController: RailFocusController? = null,
    hoverChannel: Channel? = null,
    searchVisible: Boolean = false,
    onCloseSearch: () -> Unit = {},
    onPlay: (Channel, List<Channel>) -> Unit,
    onPlayDirect: (Channel) -> Unit,
    onOpenDetail: (Channel) -> Unit = {},
    onHover: (Channel?) -> Unit = {},
    onSearchChange: (String) -> Unit,
    onRememberSearch: () -> Unit = {},
    onClearRecents: () -> Unit = {},
    onSeeAll: (String) -> Unit = {},
    onContextMenu: (Channel) -> Unit = {},
    onToggleReminder: (ProgrammeHit) -> Unit = {},
) {
    val rails = state.rails
    val hero = state.hero
    // Carousel when we have multiple featured items (Movies/Series tab), single hero
    // when the selected tab only offered one candidate (TV, or an empty match).
    val heroes = state.heroes.ifEmpty { listOfNotNull(hero) }
    val emptyRes = Tabs.firstOrNull { it.type == state.selectedType }?.emptyRes
        ?: R.string.channels_empty

    val searchField = remember { FocusRequester() }
    // Nobody typed this search (a recent one, or back from a detail screen): go to the results.
    var focusResults by remember { mutableStateOf(state.isSearching) }

    Column(modifier = Modifier.fillMaxSize()) {
        if (searchVisible) {
            SearchBar(
                fieldFocus = searchField,
                query = state.searchQuery,
                onQueryChange = onSearchChange,
                onClose = onCloseSearch,
                modifier = Modifier.padding(horizontal = 48.dp),
            )
        }

        if (searchVisible && !state.isSearching && state.recentSearches.isNotEmpty()) {
            RecentSearchChips(
                recents = state.recentSearches,
                // These chips disappear with the focus on them; without a new place it jumps to the tabs.
                onPick = { recent ->
                    runCatching { searchField.requestFocus() }
                    focusResults = true
                    onSearchChange(recent)
                },
                onClear = {
                    runCatching { searchField.requestFocus() }
                    onClearRecents()
                },
            )
        }

        when {
            searchVisible && state.isSearching -> SearchResultsView(
                query = state.searchQuery,
                results = state.searchResults,
                programmes = state.programmeResults,
                reminderKeys = state.reminderKeys,
                nowPlaying = nowPlaying,
                takeFocus = focusResults,
                onFocusTaken = { focusResults = false },
                onPlay = { ch, list ->
                    onRememberSearch()
                    onPlay(ch, list)
                },
                onProgramme = { hit ->
                    onRememberSearch()
                    if (hit.isLive(System.currentTimeMillis())) onPlay(hit.channel, listOf(hit.channel)) else onToggleReminder(hit)
                },
            )
            rails.isEmpty() || hero == null -> {
                // A large catalogue takes a few seconds to come out of the database.
                var settled by remember(state.selectedType) { mutableStateOf(state.totalChannelCount == 0) }
                LaunchedEffect(state.selectedType) {
                    kotlinx.coroutines.delay(EMPTY_SETTLE_MS)
                    settled = true
                }
                when {
                    state.selectedType in state.nothingTicked -> CenterMessage(stringResource(R.string.profile_empty_type))
                    settled -> CenterMessage(stringResource(emptyRes))
                    else -> LoadingRails()
                }
            }
            else -> {
                val leadingTitles = setOf(
                    ChannelsUiState.CONTINUE_WATCHING,
                    ChannelsUiState.POPULAR_NOW,
                    ChannelsUiState.MY_LIST,
                    ChannelsUiState.FAVORITES,
                    ChannelsUiState.RECENT_CHANNELS,
                )
                val leadingRails = rails.filter { it.title in leadingTitles }
                val categoryRails = rails.filter { it.title !in leadingTitles }
                // The hero's buttons sit at its bottom edge; keep the list at the very top while
                // they have focus, or the picture above them scrolls off the screen.
                var heroHasFocus by remember { mutableStateOf(false) }
                LaunchedEffect(heroHasFocus) {
                    if (heroHasFocus) runCatching { railsListState.animateScrollToItem(0) }
                }
                PivotColumn(
                modifier = Modifier.fillMaxSize(),
                state = railsListState,
                pivot = { if (heroHasFocus) 0.95f else RAIL_PIVOT },
                contentPadding = PaddingValues(top = 2.dp, bottom = 64.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                item {
                    HeroCarousel(
                        heroes = heroes,
                        isAtTop = { railsListState.firstVisibleItemIndex == 0 },
                        onFocusChange = { heroHasFocus = it },
                        focusController = focusController,
                        hoverChannel = hoverChannel,
                        trailersEnabled = state.trailersAutoplay,
                        lastWatchedId = state.lastWatchedId,
                        nowPlaying = nowPlaying,
                        progressById = state.progressById,
                        onPlay = { ch ->
                            when (ch.type) {
                                ContentType.TV -> onPlay(ch, state.playableChannels)
                                ContentType.MOVIE -> onPlayDirect(ch)
                                // An episode from "Verder kijken" has no detail screen of its own.
                                ContentType.SERIES ->
                                    if (ch.id.startsWith("xt-episode:")) onPlayDirect(ch) else onOpenDetail(ch)
                            }
                        },
                        onMoreInfo = onOpenDetail,
                    )
                }
                items(leadingRails, key = { it.title }) { rail ->
                    RailRow(
                        rail = rail,
                        focusController = focusController,
                        onContextMenu = onContextMenu,
                        contentType = state.selectedType,
                        progressById = state.progressById,
                        onHover = onHover,
                        nowPlaying = nowPlaying,
                        onPlay = { ch ->
                            if (rail.isDirectPlay) {
                                // "Verder kijken": skip the detail screen; auto-resume.
                                onPlayDirect(ch)
                            } else {
                                val list = rail.channels.filter { it.streamUrl != null }
                                onPlay(ch, list)
                            }
                        },
                    )
                }
                if (state.recentlyAdded.isNotEmpty() && state.selectedType != ContentType.TV) {
                    item(key = "rail_recently_added") {
                        RailRow(
                            rail = Rail(
                                title = stringResource(R.string.rail_recently_added),
                                channels = state.recentlyAdded,
                            ),
                            focusController = focusController,
                            onContextMenu = onContextMenu,
                            contentType = state.selectedType,
                            progressById = state.progressById,
                            onHover = onHover,
                            onPlay = { ch -> onPlay(ch, state.recentlyAdded) },
                        )
                    }
                }
                items(categoryRails, key = { it.title }) { rail ->
                    RailRow(
                        rail = rail,
                        onSeeAll = { onSeeAll(rail.title) },
                        focusController = focusController,
                        onContextMenu = onContextMenu,
                        contentType = state.selectedType,
                        progressById = state.progressById,
                        onHover = onHover,
                        nowPlaying = nowPlaying,
                        onPlay = { ch ->
                            if (rail.isDirectPlay) {
                                // "Verder kijken": skip the detail screen; auto-resume.
                                onPlayDirect(ch)
                            } else {
                                val list = rail.channels.filter { it.streamUrl != null }
                                onPlay(ch, list)
                            }
                        },
                    )
                }
            }
            }
        }
    }
}

/** Where a focused card comes to rest: high enough to show the whole card plus the next title. */
private const val RAIL_PIVOT = 0.115f

private const val SEARCH_RETURN_FRAMES = 20

private const val KEY_HINT_MS = 9_000L

private var hintsShown = false
private const val EXIT_WINDOW_MS = 2_500L
