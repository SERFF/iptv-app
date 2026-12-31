package nl.vanvrouwerff.iptv.ui.channels

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Star
import nl.vanvrouwerff.iptv.ui.components.rememberClock
import nl.vanvrouwerff.iptv.ui.components.ProfileAvatar
import nl.vanvrouwerff.iptv.data.DisplayNames
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.tv.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.foundation.lazy.list.TvLazyColumn
import androidx.tv.foundation.lazy.list.TvLazyRow
import androidx.tv.foundation.lazy.list.items
import androidx.tv.foundation.lazy.list.itemsIndexed
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.R
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.tv.foundation.PivotOffsets
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.ui.components.ChannelLogo
import nl.vanvrouwerff.iptv.ui.components.LocalWatchedIds
import nl.vanvrouwerff.iptv.ui.components.AppIconButton
import nl.vanvrouwerff.iptv.ui.components.ButtonTone
import nl.vanvrouwerff.iptv.ui.components.EnterTransition
import nl.vanvrouwerff.iptv.ui.components.Motion
import nl.vanvrouwerff.iptv.ui.components.StateMessage
import nl.vanvrouwerff.iptv.ui.components.TvTextField
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.tmdb.TmdbCatalogueMatcher
import nl.vanvrouwerff.iptv.data.tmdb.TmdbClient
import nl.vanvrouwerff.iptv.ui.theme.FocusStyle
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import nl.vanvrouwerff.iptv.ui.theme.avatarTextColor
import nl.vanvrouwerff.iptv.ui.theme.tvFocus

/**
 * Rough threshold that distinguishes "bulk insert in progress" from "user genuinely has
 * very few channels". Tuned for the common case of a 2–20k-row Xtream catalogue; below
 * this the skeleton stays up, above it the rails appear even mid-refresh.
 */
private const val SKELETON_MIN_COUNT = 50

/** How long each hero slot holds before the carousel rotates to the next one. */
private const val HERO_ROTATE_MS: Long = 9_000L

/** Full cycle for the Ken-Burns zoom — long enough to feel stately, not hypnotic. */
private const val KEN_BURNS_CYCLE_MS: Int = 12_000

/** Idle delay before a MOVIE hero swaps its backdrop for a muted YouTube trailer. */
private const val HERO_TRAILER_DELAY_MS: Long = 2_500L

private const val EMPTY_SETTLE_MS: Long = 8_000L

/** Leaves the title of the first rail and the top of its cards visible on a 540dp screen. */
private val HERO_HEIGHT = 340.dp

private const val HERO_SWAP_FOCUS_DELAY_MS: Long = 650L

private data class TypeTab(val type: ContentType, val labelRes: Int, val emptyRes: Int)

private val Tabs = listOf(
    TypeTab(ContentType.TV, R.string.tab_tv, R.string.channels_empty_type_tv),
    TypeTab(ContentType.MOVIE, R.string.tab_movies, R.string.channels_empty_type_movies),
    TypeTab(ContentType.SERIES, R.string.tab_series, R.string.channels_empty_type_series),
)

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
        androidx.tv.foundation.lazy.list.TvLazyListState(m?.listIndex ?: 0, m?.listOffset ?: 0)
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
    var searchVisible by remember { mutableStateOf(false) }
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
                    focusController.refocus(target.id)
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
    railsListState: androidx.tv.foundation.lazy.list.TvLazyListState =
        androidx.tv.foundation.lazy.list.rememberTvLazyListState(),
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

    Column(modifier = Modifier.fillMaxSize()) {
        if (searchVisible) {
            SearchBar(
                query = state.searchQuery,
                onQueryChange = onSearchChange,
                onClose = onCloseSearch,
                modifier = Modifier.padding(horizontal = 48.dp),
            )
        }

        if (searchVisible && !state.isSearching && state.recentSearches.isNotEmpty()) {
            RecentSearchChips(
                recents = state.recentSearches,
                onPick = onSearchChange,
                onClear = onClearRecents,
            )
        }

        when {
            searchVisible && state.isSearching -> SearchResultsView(
                query = state.searchQuery,
                results = state.searchResults,
                programmes = state.programmeResults,
                reminderKeys = state.reminderKeys,
                nowPlayingByEpgId = state.nowPlayingByEpgId,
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
                if (settled) CenterMessage(stringResource(emptyRes)) else LoadingRails()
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
                TvLazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = railsListState,
                pivotOffsets = PivotOffsets(parentFraction = if (heroHasFocus) 0.95f else RAIL_PIVOT),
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
                        nowPlayingByEpgId = state.nowPlayingByEpgId,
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
                        nowPlayingByEpgId = state.nowPlayingByEpgId,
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
                        nowPlayingByEpgId = state.nowPlayingByEpgId,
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Only composed after the viewer asked to search, so it may open the keyboard at once.
    val focusRequester = remember { FocusRequester() }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { focusRequester.requestFocus() }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        // RecognizerIntent returns the full list ranked by confidence; take the top spoken
        // phrase and feed it straight into the query so the debounced search picks it up.
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (spoken.isNotEmpty()) onQueryChange(spoken)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TvTextField(
            value = query,
            onValueChange = onQueryChange,
            label = stringResource(R.string.search_placeholder),
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null, tint = IptvPalette.TextSecondary)
            },
            imeAction = ImeAction.Search,
            startEditing = true,
            modifier = Modifier.weight(1f).focusRequester(focusRequester),
        )
        AppIconButton(
            icon = Icons.Filled.Mic,
            description = stringResource(R.string.icon_desc_voice),
            size = 48.dp,
            onClick = {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                    )
                    putExtra(
                        RecognizerIntent.EXTRA_PROMPT,
                        context.getString(R.string.search_voice),
                    )
                }
                try {
                    voiceLauncher.launch(intent)
                } catch (_: ActivityNotFoundException) {
                    // Some Android TV boxes ship without a speech recognizer — fall back to
                    // a toast rather than crashing.
                    Toast.makeText(
                        context,
                        context.getString(R.string.search_voice_unsupported),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
        )
        AppButton(text = stringResource(R.string.context_close), onClick = onClose)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RecentSearchChips(
    recents: List<String>,
    onPick: (String) -> Unit,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 48.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.search_recent),
            style = MaterialTheme.typography.labelMedium.copy(
                color = IptvPalette.TextTertiary,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
            ),
        )
        TvLazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(recents, key = { it }) { q ->
                RecentChip(label = q, onClick = { onPick(q) })
            }
            item(key = "__clear__") {
                RecentChip(
                    label = stringResource(R.string.search_clear_recent),
                    subtle = true,
                    onClick = onClear,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RecentChip(label: String, subtle: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (subtle) Color.Transparent else IptvPalette.SurfaceElevated,
            contentColor = if (subtle) IptvPalette.TextTertiary else IptvPalette.TextSecondary,
            focusedContainerColor = IptvPalette.Accent,
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchResultsView(
    query: String,
    results: List<Channel>,
    programmes: List<ProgrammeHit>,
    reminderKeys: Set<String>,
    nowPlayingByEpgId: Map<String, NowPlaying>,
    onPlay: (Channel, List<Channel>) -> Unit,
    onProgramme: (ProgrammeHit) -> Unit,
) {
    if (results.isEmpty() && programmes.isEmpty()) {
        // Still typing or indexing: only say "niets" once the answer had time to arrive.
        var settled by remember(query) { mutableStateOf(false) }
        LaunchedEffect(query) {
            kotlinx.coroutines.delay(900)
            settled = true
        }
        if (settled) {
            StateMessage(
                icon = Icons.Outlined.SearchOff,
                art = R.drawable.state_search,
                title = stringResource(R.string.search_empty, query),
                body = stringResource(R.string.search_empty_hint),
            )
        }
        return
    }

    val sections = remember(results) {
        listOf(ContentType.TV, ContentType.MOVIE, ContentType.SERIES)
            .map { type -> type to results.filter { it.type == type } }
            .filter { it.second.isNotEmpty() }
    }

    TvLazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        fun programmeRows() {
            if (programmes.isEmpty()) return
            item(key = "header_programmes") { SearchHeading(stringResource(R.string.search_section_programmes, programmes.size)) }
            items(programmes.chunked(PROGRAMME_COLUMNS), key = { row -> "programme_${row.first().key}" }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { hit ->
                        ProgrammeCard(hit, reminded = hit.key in reminderKeys, onClick = { onProgramme(hit) })
                    }
                }
            }
        }
        // A station called what was typed comes first, then what's on, then films and series.
        if (sections.firstOrNull()?.first != ContentType.TV) programmeRows()
        sections.forEach { (type, sectionItems) ->
            val columns = if (type == ContentType.TV) 4 else 5
            val gap = 16.dp
            val playable = sectionItems.filter { it.streamUrl != null }
            item(key = "header_${type.name}") {
                SearchHeading(
                    stringResource(
                        when (type) {
                            ContentType.TV -> R.string.search_section_tv
                            ContentType.MOVIE -> R.string.search_section_movies
                            ContentType.SERIES -> R.string.search_section_series
                        },
                        sectionItems.size,
                    ),
                )
            }
            items(sectionItems.chunked(columns), key = { row -> "${type.name}_${row.first().id}" }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { channel ->
                        when (type) {
                            ContentType.TV -> LogoCard(
                                channel = channel,
                                width = SEARCH_LOGO_WIDTH,
                                progressFraction = channel.epgChannelId?.let { nowPlayingByEpgId[it]?.progress },
                                nowPlaying = channel.epgChannelId?.let { nowPlayingByEpgId[it]?.title },
                                onClick = {
                                    if (channel.streamUrl != null) onPlay(channel, playable)
                                },
                            )
                            ContentType.MOVIE, ContentType.SERIES -> PosterCard(
                                channel = channel,
                                width = SEARCH_POSTER_WIDTH,
                                progressFraction = null,
                                // Series cards have a null streamUrl but must still propagate —
                                // the outer router takes them to the detail screen.
                                onClick = { onPlay(channel, playable) },
                            )
                        }
                    }
                }
            }
            if (type == ContentType.TV) programmeRows()
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = IptvPalette.TextPrimary),
        modifier = Modifier.padding(top = 8.dp),
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ProgrammeCard(hit: ProgrammeHit, reminded: Boolean, onClick: () -> Unit) {
    val now = System.currentTimeMillis()
    val live = hit.isLive(now)
    val clock = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    FocusableCard(width = PROGRAMME_CARD_WIDTH, height = 84.dp, onClick = onClick) { focused ->
        Box(modifier = Modifier.fillMaxSize().background(IptvPalette.SurfaceElevated)) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChannelLogo(
                    name = hit.channel.name,
                    url = hit.channel.logoUrl,
                    textStyle = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.size(width = 56.dp, height = 44.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = hit.title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = IptvPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = hit.channel.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = IptvPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            live -> stringResource(R.string.search_programme_live, clock.format(java.util.Date(hit.stopMs)))
                            reminded -> stringResource(R.string.search_programme_reminded, clock.format(java.util.Date(hit.startMs)))
                            focused -> stringResource(R.string.search_programme_remind, clock.format(java.util.Date(hit.startMs)))
                            else -> stringResource(R.string.search_programme_later, clock.format(java.util.Date(hit.startMs)))
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (live || reminded) IptvPalette.Accent else IptvPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (live) {
                CardProgressBar(
                    fraction = (now - hit.startMs).toFloat() / (hit.stopMs - hit.startMs).coerceAtLeast(1L),
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ManageFavoritesView(
    state: ChannelsUiState,
    onDone: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onMoveFavorite: (String, Int) -> Unit = { _, _ -> },
) {
    var orderMode by remember { mutableStateOf(false) }
    var movingId by remember { mutableStateOf<String?>(null) }
    // Manage mode is TV-only, and `state.channels`/`state.categories` are the current
    // tab's data. When we reach this view the current tab is TV, so these *are* the TV
    // channels and categories.
    val tvChannels = state.channels
    val categories = state.categories
    // null means "Alle"; default to first real category so the user doesn't face 26k items.
    var selectedCat by remember(categories) { mutableStateOf(categories.firstOrNull()) }

    val visible = remember(selectedCat, tvChannels) {
        if (selectedCat == null) tvChannels
        else tvChannels.filter { it.groupTitle == selectedCat }
    }
    val star = stringResource(R.string.favorites_marker)

    // The button that opened this screen is gone now; without a new home the focus is lost.
    val startFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { startFocus.requestFocus() }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.favorites_manage),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = IptvPalette.TextPrimary,
                ),
            )
            Spacer(Modifier.width(16.dp))
            Text(
                stringResource(if (orderMode) R.string.favorites_hint_order else R.string.favorites_hint_add),
                style = MaterialTheme.typography.bodySmall,
                color = IptvPalette.TextTertiary,
            )
            Spacer(Modifier.weight(1f))
            AppButton(text = stringResource(R.string.favorites_done), onClick = onDone)
        }

        Spacer(Modifier.height(16.dp))

        Row(modifier = Modifier.fillMaxSize()) {
            TvLazyColumn(
                modifier = Modifier
                    .width(320.dp)
                    .fillMaxHeight()
                    .background(IptvPalette.SurfaceElevated, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp)),
                contentPadding = PaddingValues(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item(key = "__order__") {
                    CategoryItem(
                        label = stringResource(R.string.favorites_order),
                        selected = orderMode,
                        onClick = {
                            orderMode = true
                            movingId = null
                        },
                    )
                }
                item(key = "__all__") {
                    CategoryItem(
                        label = stringResource(R.string.favorites_all_categories),
                        selected = !orderMode && selectedCat == null,
                        onClick = {
                            orderMode = false
                            selectedCat = null
                        },
                        modifier = if (categories.isEmpty()) Modifier.focusRequester(startFocus) else Modifier,
                    )
                }
                items(categories, key = { it }) { cat ->
                    CategoryItem(
                        label = DisplayNames.category(cat),
                        selected = !orderMode && selectedCat == cat,
                        onClick = {
                            orderMode = false
                            selectedCat = cat
                        },
                        modifier = if (cat == categories.first()) Modifier.focusRequester(startFocus) else Modifier,
                    )
                }
            }

            Spacer(Modifier.width(16.dp))

            if (orderMode) {
                val favs = remember(state.favoriteIds, tvChannels) {
                    inFavoriteOrder(tvChannels, state.favoriteIds)
                }
                if (favs.isEmpty()) {
                    StateMessage(
                        icon = Icons.Outlined.Info,
                        art = R.drawable.state_list,
                        title = stringResource(R.string.favorites_empty_title),
                        body = stringResource(R.string.favorites_empty_hint),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                } else {
                    val orderListState = androidx.tv.foundation.lazy.list.rememberTvLazyListState()
                    TvLazyColumn(
                        state = orderListState,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 48.dp),
                    ) {
                        itemsIndexed(favs, key = { _, ch -> ch.id }) { index, ch ->
                            val moving = movingId == ch.id
                            Box(
                                modifier = Modifier.onPreviewKeyEvent { event ->
                                    if (!moving || event.nativeKeyEvent.action != android.view.KeyEvent.ACTION_DOWN) {
                                        return@onPreviewKeyEvent false
                                    }
                                    when (event.nativeKeyEvent.keyCode) {
                                        android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                                            if (index > 0) onMoveFavorite(ch.id, -1)
                                            true
                                        }
                                        android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                                            if (index < favs.lastIndex) onMoveFavorite(ch.id, +1)
                                            true
                                        }
                                        android.view.KeyEvent.KEYCODE_BACK -> {
                                            movingId = null
                                            true
                                        }
                                        else -> false
                                    }
                                },
                            ) {
                                ChannelListRow(
                                    channel = ch,
                                    trailing = if (moving) "\u2195" else "${index + 1}",
                                    onClick = { movingId = if (moving) null else ch.id },
                                )
                            }
                        }
                    }
                }
            } else if (visible.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.channels_empty_type_tv),
                        style = MaterialTheme.typography.titleMedium,
                        color = IptvPalette.TextSecondary,
                    )
                }
            } else {
                TvLazyColumn(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 48.dp),
                ) {
                    items(visible, key = { it.id }) { ch ->
                        val isFav = ch.id in state.favoriteIds
                        ChannelListRow(
                            channel = ch,
                            trailing = if (isFav) star else null,
                            onClick = { onToggleFavorite(ch.id) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ChannelListRow(
    channel: Channel,
    trailing: String?,
    nowPlaying: String? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = IptvPalette.SurfaceElevated,
            contentColor = IptvPalette.TextPrimary,
            focusedContainerColor = FocusStyle.Fill,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                nowPlaying?.let {
                    Text(
                        text = stringResource(R.string.epg_now_prefix, it),
                        style = MaterialTheme.typography.labelSmall,
                        color = IptvPalette.AccentSoft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            channel.groupTitle?.let {
                Text(
                    text = DisplayNames.category(it),
                    style = MaterialTheme.typography.labelSmall,
                    color = IptvPalette.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.titleMedium,
                    color = IptvPalette.Accent,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CategoryItem(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) IptvPalette.AccentStrong else Color.Transparent,
            contentColor = if (selected) Color.White else IptvPalette.TextSecondary,
            focusedContainerColor = if (selected) IptvPalette.AccentStrong else FocusStyle.Fill,
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TopBar(
    selected: ContentType,
    onSelect: (ContentType) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenGuide: (() -> Unit)? = null,
    onManageChannels: (() -> Unit)? = null,
    onRefresh: () -> Unit,
    refreshing: Boolean,
    lastRefreshAtMs: Long,
    error: String?,
    activeProfileName: String?,
    activeProfileColorArgb: Int?,
    activeProfileEmoji: String?,
    selectedTabFocusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 48.dp, end = 48.dp, top = 22.dp, bottom = 14.dp)
            .onFocusChanged { onFocusChanged(it.hasFocus) }
            // ▲ from anywhere lands on the current tab instead of on whichever icon is nearest.
            // Nothing above this bar; without this ▲ wanders sideways to a slightly taller button.
            .onPreviewKeyEvent { it.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP }
            .focusProperties {
                enter = { if (it == FocusDirection.Up) selectedTabFocusRequester else FocusRequester.Default }
            }
            .focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black, letterSpacing = 1.sp),
            color = IptvPalette.Accent,
            maxLines = 1,
        )
        Spacer(Modifier.width(20.dp))
        Tabs.forEach { tab ->
            val isSelected = tab.type == selected
            TabPill(
                label = stringResource(tab.labelRes),
                selected = isSelected,
                onClick = { onSelect(tab.type) },
                focusRequester = if (isSelected) selectedTabFocusRequester else null,
            )
            Spacer(Modifier.width(4.dp))
        }
        TabPill(label = stringResource(R.string.categories_open), selected = false, onClick = onOpenCategories)
        if (onOpenGuide != null) {
            Spacer(Modifier.width(4.dp))
            TabPill(label = stringResource(R.string.guide_open), selected = false, onClick = onOpenGuide)
        }
        // The status gets whatever is left and the buttons after it always keep their place:
        // in a plain row the last one (Instellingen) was pushed off a 960dp screen.
        Box(modifier = Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
            SourceStatusPill(
                refreshing = refreshing,
                lastRefreshAtMs = lastRefreshAtMs,
                error = error,
                onClick = onRefresh,
            )
        }
        Text(
            text = rememberClock().value,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = IptvPalette.TextSecondary,
        )
        Spacer(Modifier.width(16.dp))
        if (onManageChannels != null) {
            AppIconButton(Icons.Filled.StarBorder, stringResource(R.string.favorites_manage), onManageChannels)
            Spacer(Modifier.width(10.dp))
        }
        AppIconButton(Icons.Filled.Search, stringResource(R.string.icon_desc_search), onOpenSearch)
        Spacer(Modifier.width(10.dp))
        if (activeProfileName != null) {
            ProfileChip(activeProfileName, activeProfileColorArgb, activeProfileEmoji, onOpenProfiles)
            Spacer(Modifier.width(10.dp))
        }
        AppIconButton(Icons.Filled.Settings, stringResource(R.string.channels_settings_hint), onOpenSettings)
    }
}

/** Only speaks up when something is going on: refreshing, failed, or a catalogue over a day old. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourceStatusPill(
    refreshing: Boolean,
    lastRefreshAtMs: Long,
    error: String?,
    onClick: () -> Unit,
) {
    val ageMs = System.currentTimeMillis() - lastRefreshAtMs
    val label = when {
        refreshing -> stringResource(R.string.status_refreshing)
        error != null -> stringResource(R.string.status_error)
        lastRefreshAtMs == 0L -> stringResource(R.string.status_never)
        ageMs > STALE_THRESHOLD_MS -> stringResource(R.string.status_stale, humanDuration(ageMs))
        else -> return
    }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    Surface(
        onClick = { if (!refreshing) onClick() },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = IptvPalette.SurfaceElevated.copy(alpha = 0.7f),
            contentColor = if (error != null && !refreshing) IptvPalette.AccentSoft else IptvPalette.TextSecondary,
            focusedContainerColor = FocusStyle.Fill,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, FocusStyle.ChipScale),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (refreshing) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 2.dp,
                    color = IptvPalette.Accent,
                )
            } else {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ProfileChip(name: String, colorArgb: Int?, emoji: String?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val color = colorArgb?.let { Color(it) } ?: IptvPalette.AccentStrong
    val description = stringResource(R.string.profile_current, name)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = color,
            contentColor = avatarTextColor(color),
            focusedContainerColor = color,
            focusedContentColor = avatarTextColor(color),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .size(40.dp)
            .semantics { contentDescription = description }
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, CircleShape, 1.1f),
    ) {
        ProfileAvatar(emoji, name, letterSize = MaterialTheme.typography.titleMedium.fontSize)
    }
}

@Composable
private fun humanDuration(ms: Long): String {
    val abs = ms.coerceAtLeast(0)
    val minutes = abs / 60_000
    val hours = abs / 3_600_000
    val days = abs / 86_400_000
    return when {
        minutes < 1 -> stringResource(R.string.duration_just_now)
        minutes < 60 -> stringResource(R.string.duration_minutes_ago, minutes.toInt())
        hours < 24 -> stringResource(R.string.duration_hours_ago, hours.toInt())
        else -> stringResource(R.string.duration_days_ago, days.toInt())
    }
}

// Older than this and we show the "stale" variant instead of "ok".
private const val STALE_THRESHOLD_MS: Long = 24L * 3_600_000L

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) IptvPalette.AccentStrong else Color.Transparent,
            contentColor = if (selected) Color.White else IptvPalette.TextSecondary,
            focusedContainerColor = if (selected) IptvPalette.AccentStrong else FocusStyle.Fill,
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, FocusStyle.ChipScale)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroCarousel(
    heroes: List<Channel>,
    isAtTop: () -> Boolean,
    onFocusChange: (Boolean) -> Unit = {},
    focusController: RailFocusController? = null,
    hoverChannel: Channel? = null,
    trailersEnabled: Boolean = true,
    lastWatchedId: String?,
    nowPlayingByEpgId: Map<String, NowPlaying>,
    progressById: Map<String, Float>,
    onPlay: (Channel) -> Unit,
    onMoreInfo: (Channel) -> Unit,
) {
    if (heroes.isEmpty()) return
    // Single focus requester shared across rotations so the Play button keeps focus.
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // This item leaves and re-enters the list while scrolling; only the first time may it
        // take the focus, or it snatches it from a card further down.
        if (focusController != null && !focusController.claimInitialFocus()) return@LaunchedEffect
        if (focusController?.hasPendingRestore() == true) {
            // A rail card is about to reclaim focus. If it never shows up (catalogue
            // changed meanwhile), fall back to the hero so focus isn't lost.
            kotlinx.coroutines.delay(RESTORE_FALLBACK_MS)
            if (focusController.hasPendingRestore()) {
                focusController.abandonRestore()
                runCatching { focusRequester.requestFocus() }
            }
        } else {
            runCatching { focusRequester.requestFocus() }
        }
    }

    // Returning from the player: re-grab focus on the Play button so the D-pad has a clear
    // landing spot. Without this the user lands somewhere unpredictable (often the top-bar)
    // after the PlayerActivity finishes and MainActivity resumes.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            // Only when the user is at the top — deeper in the rails, grabbing the hero
            // would scroll them away from where they were.
            if (event == Lifecycle.Event.ON_RESUME && isAtTop() && focusController?.focusedCard == null) {
                runCatching { focusRequester.requestFocus() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var index by remember(heroes) { mutableStateOf(0) }
    var manualStep by remember { mutableStateOf(0) }
    val step: (Int) -> Unit = { delta ->
        index = ((index + delta) % heroes.size + heroes.size) % heroes.size
        manualStep++
    }
    // After a manual step the old banner (and its focused Play button) leaves the
    // composition; hand focus to the new banner's Play button once the swap has settled.
    LaunchedEffect(manualStep) {
        if (manualStep > 0) {
            kotlinx.coroutines.delay(HERO_SWAP_FOCUS_DELAY_MS)
            runCatching { focusRequester.requestFocus() }
        }
    }
    // Pause while the hero holds focus: rotating swaps the focused Play button out of the
    // composition (focus jumps away) and OK could start a title the user didn't see.
    var heroFocused by remember { mutableStateOf(false) }
    if (heroes.size > 1 && !heroFocused) {
        LaunchedEffect(heroes) {
            while (true) {
                kotlinx.coroutines.delay(HERO_ROTATE_MS)
                index = (index + 1) % heroes.size
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxWidth().onFocusChanged {
            heroFocused = it.hasFocus
            onFocusChange(it.hasFocus)
            if (it.hasFocus) focusController?.onHeroFocused()
        },
    ) {
        AnimatedContent(
            targetState = index.coerceIn(0, heroes.lastIndex),
            transitionSpec = { fadeIn(tween(600)) togetherWith fadeOut(tween(600)) },
            label = "hero-carousel",
        ) { i ->
            val channel = heroes[i]
            HeroBanner(
                channel = channel,
                isLastWatched = channel.id == lastWatchedId,
                nowPlaying = channel.epgChannelId?.let { nowPlayingByEpgId[it]?.title },
                progressFraction = progressById[channel.id],
                focusRequester = focusRequester,
                hoverChannel = hoverChannel,
                trailersEnabled = trailersEnabled,
                onPrev = if (heroes.size > 1) ({ step(-1) }) else null,
                onNext = if (heroes.size > 1) ({ step(+1) }) else null,
                onPlay = { onPlay(channel) },
                onMoreInfo = { onMoreInfo(channel) },
            )
        }
        if (heroes.size > 1) {
            HeroDots(
                total = heroes.size,
                current = index.coerceIn(0, heroes.lastIndex),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp),
            )
        }
    }
}

@Composable
private fun HeroDots(total: Int, current: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(total) { i ->
            val active = i == current
            val width by animateDpAsState(if (active) 22.dp else 6.dp, tween(Motion.STANDARD, easing = Motion.Enter), label = "dot")
            Box(
                modifier = Modifier
                    .size(width = width, height = 6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (active) Color.White else Color.White.copy(alpha = 0.4f),
                    ),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroBanner(
    channel: Channel,
    isLastWatched: Boolean,
    nowPlaying: String?,
    progressFraction: Float?,
    focusRequester: FocusRequester? = null,
    hoverChannel: Channel? = null,
    trailersEnabled: Boolean = true,
    onPrev: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    onPlay: () -> Unit,
    onMoreInfo: () -> Unit = {},
) {
    // Single-hero fallback path (TV tab): create a local requester + focus on first
    // composition so the original TV-tab behaviour (focus the Play button) still works.
    val localFocus = remember { FocusRequester() }
    val activeFocus = focusRequester ?: localFocus
    LaunchedEffect(focusRequester == null) {
        if (focusRequester == null) runCatching { localFocus.requestFocus() }
    }

    if (channel.type == ContentType.TV) {
        CompactTvHero(
            channel = channel,
            isLastWatched = isLastWatched,
            nowPlaying = nowPlaying,
            focusRequester = activeFocus,
            onPlay = onPlay,
        )
        return
    }

    // Trailer state — after a short idle window on a MOVIE hero we crossfade the
    // backdrop into a muted YouTube trailer. Falls back silently if TMDB has no key or the
    // YouTube player errors out.
    var trailerKey by remember(channel.id) { mutableStateOf<String?>(null) }
    var trailerActive by remember(channel.id) { mutableStateOf(false) }
    var trailerMuted by remember(channel.id) { mutableStateOf(true) }
    var backdropUrl by remember(channel.id) { mutableStateOf<String?>(null) }
    if (channel.type == ContentType.MOVIE && TmdbClient.isConfigured) {
        LaunchedEffect(channel.id, trailersEnabled) {
            val bundle = lookupHeroBundle(channel)
            backdropUrl = bundle?.backdropUrl
            if (!trailersEnabled) {
                trailerActive = false
                return@LaunchedEffect
            }
            val key = bundle?.trailerYoutubeKey ?: return@LaunchedEffect
            trailerKey = key
            kotlinx.coroutines.delay(HERO_TRAILER_DELAY_MS)
            trailerActive = true
        }
    }

    // Focused rail card repaints the hero background (debounced upstream).
    var hoverBackdrop by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(hoverChannel?.id) {
        val hover = hoverChannel
        hoverBackdrop = when {
            hover == null || hover.id == channel.id -> null
            hover.type == ContentType.MOVIE && TmdbClient.isConfigured ->
                lookupHeroBundle(hover)?.backdropUrl ?: hover.logoUrl
            hover.type == ContentType.SERIES -> hover.logoUrl
            else -> null
        }
    }
    val trailerAlpha = animateFloatAsState(
        targetValue = if (trailerActive && trailerKey != null && hoverBackdrop == null) 1f else 0f,
        animationSpec = tween(600),
        label = "hero-trailer-alpha",
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(HERO_HEIGHT)
            .padding(horizontal = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(IptvPalette.SurfaceLift),
    ) {
        val isPoster = channel.type != ContentType.TV
        val logo = channel.logoUrl

        if (isPoster && (backdropUrl ?: logo) != null) {
            AsyncImage(
                model = backdropUrl ?: logo,
                contentDescription = channel.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(IptvPalette.AccentDeep, IptvPalette.SurfaceLift),
                        )
                    ),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (logo != null) {
                    AsyncImage(
                        model = logo,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .padding(end = 96.dp)
                            .size(width = 360.dp, height = 220.dp),
                    )
                }
            }
        }

        val trailerShown by remember { androidx.compose.runtime.derivedStateOf { trailerAlpha.value > 0f } }
        if (trailerKey != null && (trailerShown || trailerActive)) {
            Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = trailerAlpha.value }) {
                HeroTrailerPlayer(
                    youtubeKey = trailerKey!!,
                    modifier = Modifier.fillMaxSize(),
                    muted = trailerMuted,
                    onError = { trailerActive = false },
                )
            }
        }

        androidx.compose.animation.Crossfade(
            targetState = hoverBackdrop,
            animationSpec = tween(500),
            label = "hero-hover-backdrop",
        ) { url ->
            if (url != null) {
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to IptvPalette.BackgroundDeep.copy(alpha = 0.95f),
                        0.55f to IptvPalette.BackgroundDeep.copy(alpha = 0.35f),
                        1f to Color.Transparent,
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.75f to Color.Transparent,
                        1f to IptvPalette.BackgroundDeep.copy(alpha = 0.6f),
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.55f)
                .padding(start = 48.dp, top = 28.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            // Status pills — show at most one so we don't stack too much chrome over the art.
            when {
                isLastWatched -> {
                    AccentPill(text = stringResource(R.string.channels_last_watched))
                    Spacer(Modifier.height(16.dp))
                }
                else -> Unit
            }
            channel.groupTitle?.takeIf { !channel.name.startsWith(it) }?.let {
                Text(
                    text = DisplayNames.category(it).uppercase(),
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = IptvPalette.TextSecondary,
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
            }
            Text(
                text = channel.name,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    color = IptvPalette.TextPrimary,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (progressFraction != null && progressFraction > MIN_VISIBLE_PROGRESS) {
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(IptvPalette.SurfaceElevated),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                            .background(IptvPalette.Accent),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            val showSound = trailerActive && trailerKey != null && hoverBackdrop == null
            var focusedButton by remember { mutableStateOf(-1) }
            val lastButton = when {
                showSound -> 2
                channel.type == ContentType.MOVIE -> 1
                else -> 0
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.onPreviewKeyEvent { event ->
                    if (event.nativeKeyEvent.action != android.view.KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                    when (event.nativeKeyEvent.keyCode) {
                        android.view.KeyEvent.KEYCODE_DPAD_LEFT ->
                            if (focusedButton == 0 && onPrev != null) { onPrev(); true } else false
                        android.view.KeyEvent.KEYCODE_DPAD_RIGHT ->
                            if (focusedButton == lastButton && onNext != null) { onNext(); true } else false
                        else -> false
                    }
                },
            ) {
                AppButton(
                    text = heroCtaLabel(channel.type, progressFraction),
                    icon = Icons.Filled.PlayArrow,
                    tone = ButtonTone.Primary,
                    large = true,
                    onClick = onPlay,
                    modifier = Modifier
                        .focusRequester(activeFocus)
                        .onFocusChanged { if (it.isFocused) focusedButton = 0 },
                )
                if (channel.type == ContentType.MOVIE) {
                    Spacer(Modifier.width(14.dp))
                    AppButton(
                        text = stringResource(R.string.hero_more_info),
                        icon = Icons.Outlined.Info,
                        tone = ButtonTone.OnMedia,
                        large = true,
                        onClick = onMoreInfo,
                        modifier = Modifier.onFocusChanged { if (it.isFocused) focusedButton = 1 },
                    )
                }
                if (showSound) {
                    Spacer(Modifier.width(14.dp))
                    AppIconButton(
                        icon = if (trailerMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        description = stringResource(if (trailerMuted) R.string.hero_sound_on else R.string.hero_sound_off),
                        tone = ButtonTone.OnMedia,
                        size = 46.dp,
                        onClick = { trailerMuted = !trailerMuted },
                        modifier = Modifier.onFocusChanged { if (it.isFocused) focusedButton = 2 },
                    )
                }
            }
        }
    }
}

@Composable
private fun heroCtaLabel(type: ContentType, progressFraction: Float?): String = when {
    // A resumable title deserves a different CTA — Netflix-style "Hervatten". Once the
    // fraction crosses the watched threshold we show "Afspelen" so the user can rewatch
    // from the start instead of jumping to credits.
    type != ContentType.TV &&
        progressFraction != null &&
        progressFraction in 0.001f..0.95f ->
        stringResource(R.string.detail_resume)
    type == ContentType.SERIES -> stringResource(R.string.hero_view_series)
    else -> stringResource(R.string.channels_play)
}

@Composable
private fun AccentPill(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
            ),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RailRow(
    rail: Rail,
    onSeeAll: (() -> Unit)? = null,
    focusController: RailFocusController? = null,
    onContextMenu: (Channel) -> Unit = {},
    contentType: ContentType,
    progressById: Map<String, Float>,
    nowPlayingByEpgId: Map<String, NowPlaying> = emptyMap(),
    onPlay: (Channel) -> Unit,
    onHover: ((Channel?) -> Unit)? = null,
) {
    // Populair-nu morphs into the Netflix-style Top 10 treatment when we have at least 3
    // matches, with the oversized numeral to the left of each poster. The cutoff keeps the
    // effect from firing on very small providers where only one or two items match.
    val isTopTen = (rail.title == ChannelsUiState.POPULAR_NOW) &&
        contentType != ContentType.TV &&
        rail.channels.size >= 3
    val cleanTitle = remember(rail.title) { DisplayNames.category(rail.title) }
    val railTitle = if (isTopTen) stringResource(R.string.rail_top_ten) else cleanTitle
    val restoreId = focusController?.restoreIdFor(rail.title)
    val open: (Channel) -> Unit = { channel ->
        // Only when leaving this screen; live TV and "Verder kijken" open the player on top.
        if (!rail.isDirectPlay && channel.type != ContentType.TV) focusController?.freeze()
        onPlay(channel)
    }
    val rowState = remember(rail.title) {
        androidx.tv.foundation.lazy.list.TvLazyListState(focusController?.restoreIndexFor(rail.title) ?: 0, 0)
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 48.dp, end = 48.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = railTitle,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = IptvPalette.TextPrimary,
                ),
            )
        }
        if (isTopTen) {
            val topTen = remember(rail.channels) { rail.channels.take(10) }
            TvLazyRow(
                state = rowState,
                // Top-10 cards are noticeably wider because of the left-side numeral, so
                // a touch more outer padding keeps the first rank from getting clipped.
                contentPadding = PaddingValues(start = 48.dp, end = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(topTen) { i, channel ->
                    TopTenCard(
                        rank = i + 1,
                        channel = channel,
                        progressFraction = progressById[channel.id],
                        onClick = { open(channel) },
                        onHover = onHover,
                        focusRequester = cardRequesterFor(channel, restoreId, focusController),
                        onFocused = { focusController?.onCardFocused(rail.title, channel, i) },
                        onBlurred = { focusController?.onCardBlurred(channel.id) },
                        onLongClick = { onContextMenu(channel) },
                    )
                }
            }
        } else {
            TvLazyRow(
                state = rowState,
                contentPadding = PaddingValues(horizontal = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(rail.channels, key = { _, ch -> ch.id }) { i, channel ->
                    val progress = progressById[channel.id]
                    val onAir = channel.epgChannelId?.let { nowPlayingByEpgId[it] }
                    val requester = cardRequesterFor(channel, restoreId, focusController)
                    val onFocused: () -> Unit = { focusController?.onCardFocused(rail.title, channel, i) }
                    val onBlurred: () -> Unit = { focusController?.onCardBlurred(channel.id) }
                    val onLongClick: () -> Unit = { onContextMenu(channel) }
                    when (contentType) {
                        ContentType.TV -> LogoCard(
                            channel = channel,
                            progressFraction = onAir?.progress,
                            nowPlaying = onAir?.title,
                            onClick = { open(channel) },
                            focusRequester = requester,
                            onFocused = onFocused,
                            onBlurred = onBlurred,
                            onLongClick = onLongClick,
                        )
                        ContentType.MOVIE, ContentType.SERIES ->
                            PosterCard(
                                channel = channel,
                                progressFraction = progress,
                                onClick = { open(channel) },
                                onHover = onHover,
                                focusRequester = requester,
                                onFocused = onFocused,
                                onBlurred = onBlurred,
                                onLongClick = onLongClick,
                            )
                    }
                }
                if (onSeeAll != null) {
                    item(key = "__see_all__") {
                        SeeAllCard(
                            isPoster = contentType != ContentType.TV,
                            onClick = onSeeAll,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Netflix-style Top 10 card: a gigantic outlined ordinal sitting behind the left edge of
 * the poster. The numeral is a solid, bold glyph with a contrasting outline so it reads
 * equally well over dark and light artwork.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopTenCard(
    rank: Int,
    channel: Channel,
    progressFraction: Float?,
    onClick: () -> Unit,
    onHover: ((Channel?) -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onBlurred: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    // Layout: a Row where the rank numeral takes the left third and the poster sits on top
    // of its right portion. Mirrors the Netflix spec: numeral is huge, ~80 % of the card
    // height, partly overlapped by the poster's left edge.
    Row(
        modifier = Modifier.width(248.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(92.dp)
                .height(252.dp)
                // Drawn once and kept as a texture: outlined glyphs this size are slow on a TV box.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
            contentAlignment = Alignment.Center,
        ) {
            // Outlined mega-numeral — stroked so it reads as an accented rank marker
            // regardless of the poster's brightness. A 180 sp glyph in a 92 dp box is
            // just wide enough to peek out from behind the poster on the left.
            Text(
                text = rank.toString(),
                style = androidx.compose.ui.text.TextStyle(
                    fontSize = 180.sp,
                    lineHeight = 180.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-8).sp,
                    drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = 4f,
                        join = androidx.compose.ui.graphics.StrokeJoin.Round,
                    ),
                ),
                color = IptvPalette.TextPrimary.copy(alpha = 0.9f),
            )
        }
        // The poster overlaps the numeral's right edge by ~16 dp, the way Netflix mounts it.
        Box(modifier = Modifier.offset(x = (-16).dp)) {
            PosterCard(
                channel = channel,
                progressFraction = progressFraction,
                onClick = onClick,
                onHover = onHover,
                focusRequester = focusRequester,
                onFocused = onFocused,
                onBlurred = onBlurred,
                onLongClick = onLongClick,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun LogoCard(
    channel: Channel,
    width: Dp = LOGO_CARD_WIDTH,
    progressFraction: Float?,
    nowPlaying: String? = null,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onBlurred: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    FocusableCard(
        width = width,
        height = width * LOGO_CARD_RATIO,
        onClick = onClick,
        onLongClick = onLongClick,
        focusRequester = focusRequester,
        onFocusChange = { if (it) onFocused() else onBlurred() },
    ) { focused ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(IptvPalette.SurfaceElevated, IptvPalette.SurfaceLift),
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            // Logo above, text below: on top of each other they were both hard to read.
            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ChannelLogo(
                        name = channel.name,
                        url = channel.logoUrl,
                        textStyle = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = channel.name,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = IptvPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!nowPlaying.isNullOrBlank()) {
                    Text(
                        text = nowPlaying,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (focused) IptvPalette.TextPrimary else IptvPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (progressFraction != null && progressFraction > 0f) {
                CardProgressBar(
                    fraction = progressFraction,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PosterCard(
    channel: Channel,
    width: Dp = POSTER_CARD_WIDTH,
    progressFraction: Float?,
    onClick: () -> Unit,
    onHover: ((Channel?) -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onBlurred: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    FocusableCard(
        width = width,
        height = width * 1.5f,
        onClick = onClick,
        onLongClick = onLongClick,
        focusRequester = focusRequester,
        onFocusChange = { focused ->
            onHover?.invoke(if (focused) channel else null)
            if (focused) onFocused() else onBlurred()
        },
    ) { focused ->
        Box(modifier = Modifier.fillMaxSize()) {
            var poster by remember(channel.id, channel.logoUrl) {
                mutableStateOf(channel.logoUrl?.takeIf { it.isNotBlank() })
            }
            var ownPosterFailed by remember(channel.id, channel.logoUrl) { mutableStateOf(poster == null) }
            if (ownPosterFailed) {
                LaunchedEffect(channel.id) { poster = IptvApp.get().tmdbPosters.posterFor(channel) }
            }
            if (poster != null) {
                AsyncImage(
                    model = poster,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Crop,
                    onError = {
                        poster = null
                        ownPosterFailed = true
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(IptvPalette.AccentDeep, IptvPalette.SurfaceLift),
                            )
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = channel.name.take(2).uppercase(),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Black,
                            color = Color.White.copy(alpha = 0.85f),
                        ),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .fillMaxHeight(0.4f)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, IptvPalette.BackgroundDeep.copy(alpha = 0.92f)),
                        )
                    )
            )
            Text(
                text = channel.name,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = if (focused) Color.White else IptvPalette.TextPrimary,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (channel.id in LocalWatchedIds.current) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(IptvPalette.BackgroundDeep.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = stringResource(R.string.watched),
                        tint = IptvPalette.Success,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else if (progressFraction != null && progressFraction > MIN_VISIBLE_PROGRESS) {
                CardProgressBar(
                    fraction = progressFraction,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
    }
}

/**
 * Netflix-style 3dp accent bar across the bottom edge of a card, signalling saved watch
 * progress. The unfilled remainder stays dim so the bar reads as progress, not as a
 * decorative stripe.
 */
@Composable
private fun CardProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp)
            .background(IptvPalette.SurfaceLift.copy(alpha = 0.7f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(IptvPalette.Accent),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FocusableCard(
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
    content: @Composable (focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = IptvPalette.SurfaceLift,
            contentColor = IptvPalette.TextPrimary,
            focusedContainerColor = IptvPalette.SurfaceLift,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .size(width = width, height = height)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                // Only real changes: every card reports "not focused" when it first appears,
                // and during a scroll that wiped the hover state of the card that has focus.
                if (it.isFocused != focused) {
                    focused = it.isFocused
                    onFocusChange?.invoke(it.isFocused)
                }
            }
            .tvFocus(focused, shape, FocusStyle.CardScale, FocusStyle.CardBorder, glow = 18.dp),
    ) {
        content(focused)
    }
}

@Composable
private fun CenterMessage(text: String) {
    StateMessage(icon = Icons.Outlined.Info, art = R.drawable.state_tv, title = text)
}

/**
 * Placeholder layout shown while the initial refresh fills Room. Mirrors the real Netflix
 * layout (hero + poster rails) so the page doesn't visually jump when content arrives.
 * A slow alpha pulse provides just enough motion to feel alive without distracting.
 */
@Composable
private fun ChannelsSkeleton(progress: nl.vanvrouwerff.iptv.data.repo.ImportProgress? = null) {
    val pulse = rememberSkeletonPulse()
    val block = IptvPalette.SurfaceElevated

    Column(modifier = Modifier.fillMaxSize()) {
        // Top-bar placeholder (title + tab pills).
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkeletonBlock(width = 120.dp, height = 22.dp, color = block, pulse = pulse)
            Spacer(Modifier.width(36.dp))
            repeat(3) {
                SkeletonBlock(width = 92.dp, height = 34.dp, shape = RoundedCornerShape(999.dp), color = block, pulse = pulse)
                Spacer(Modifier.width(8.dp))
            }
            Spacer(Modifier.weight(1f))
            SkeletonBlock(width = 140.dp, height = 24.dp, shape = RoundedCornerShape(999.dp), color = block, pulse = pulse)
        }
        LoadingRails(pulse, progress)
    }
}

@Composable
private fun rememberSkeletonPulse(): androidx.compose.runtime.State<Float> =
    rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(animation = tween(900), repeatMode = RepeatMode.Reverse),
        label = "pulse",
    )

/** Hero and two rails in grey, for as long as the content is on its way. */
@Composable
private fun LoadingRails(
    pulse: androidx.compose.runtime.State<Float> = rememberSkeletonPulse(),
    progress: nl.vanvrouwerff.iptv.data.repo.ImportProgress? = null,
) {
    val block = IptvPalette.SurfaceElevated
    Column(modifier = Modifier.fillMaxSize()) {
        // Hero banner placeholder, carrying the import progress on a first run.
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            SkeletonBlock(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 48.dp),
                width = null,
                height = HERO_HEIGHT,
                shape = RoundedCornerShape(24.dp),
                color = block,
                pulse = pulse,
            )
            importProgressLabel(progress)?.let { label ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = IptvPalette.Accent,
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = IptvPalette.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }
        }

        Spacer(Modifier.height(28.dp))

        // Two rail rows so the eye understands what's coming.
        repeat(2) { rail ->
            Column(modifier = Modifier.fillMaxWidth()) {
                SkeletonBlock(
                    modifier = Modifier.padding(start = 48.dp, bottom = 12.dp),
                    width = 180.dp,
                    height = 18.dp,
                    color = block,
                    pulse = pulse,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    repeat(5) {
                        SkeletonBlock(
                            width = 168.dp,
                            height = 252.dp,
                            shape = RoundedCornerShape(14.dp),
                            color = block,
                            pulse = pulse,
                        )
                    }
                }
            }
            if (rail == 0) Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SkeletonBlock(
    width: Dp?,
    height: Dp,
    color: Color,
    pulse: androidx.compose.runtime.State<Float>,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(8.dp),
    modifier: Modifier = Modifier,
) {
    val baseModifier = if (width != null) modifier.size(width = width, height = height)
    else modifier.height(height)
    Box(modifier = baseModifier.graphicsLayer { alpha = pulse.value }.clip(shape).background(color))
}

@Composable
private fun EmptyState(onOpenSettings: () -> Unit, onRetry: () -> Unit) {
    StateMessage(
        icon = Icons.Outlined.LiveTv,
        art = R.drawable.state_tv,
        title = stringResource(R.string.channels_empty),
        body = stringResource(R.string.channels_empty_hint),
        primary = stringResource(R.string.channels_refresh) to onRetry,
        secondary = stringResource(R.string.channels_open_settings) to onOpenSettings,
    )
}

@Composable
private fun ErrorState(message: String, onRetry: () -> Unit, onOpenSettings: () -> Unit) {
    StateMessage(
        icon = Icons.Outlined.CloudOff,
        art = R.drawable.state_offline,
        title = stringResource(R.string.channels_load_failed),
        body = message,
        primary = stringResource(R.string.error_retry) to onRetry,
        secondary = stringResource(R.string.channels_open_settings) to onOpenSettings,
    )
}

private val POSTER_CARD_WIDTH = 160.dp
private val LOGO_CARD_WIDTH = 204.dp
private const val LOGO_CARD_RATIO = 0.62f
/** Five posters / four logos fit exactly between the 48dp margins of a 960dp screen. */
private val SEARCH_POSTER_WIDTH = 160.dp
private val SEARCH_LOGO_WIDTH = 204.dp
/** Where a focused card comes to rest: high enough to show the whole card plus the next title. */
private const val RAIL_PIVOT = 0.115f
private const val MIN_VISIBLE_PROGRESS = 0.001f
private const val PROGRAMME_COLUMNS = 3
private val PROGRAMME_CARD_WIDTH = 277.dp
private const val REMOVED_CARD_MS = 500L
private const val SEARCH_RETURN_FRAMES = 20
private const val KEY_HINT_MS = 9_000L
private var hintsShown = false
private const val EXIT_WINDOW_MS = 2_500L
private const val RESTORE_FALLBACK_MS: Long = 800L

/**
 * Remembers which rail card had focus so the rails view can put the user back there after
 * a detail screen, and hands out a one-shot restore target to the matching card.
 */
@androidx.compose.runtime.Stable
class RailFocusController(
    private val type: ContentType,
    initial: RailFocusMemory?,
    private val listState: androidx.tv.foundation.lazy.list.TvLazyListState,
    private val onRemember: (ContentType, RailFocusMemory?) -> Unit,
) {
    private var pending by mutableStateOf(initial)

    fun hasPendingRestore(): Boolean = pending != null
    fun restoreIdFor(railKey: String): String? = pending?.takeIf { it.railKey == railKey }?.itemId
    fun restoreIndexFor(railKey: String): Int = pending?.takeIf { it.railKey == railKey }?.itemIndex ?: 0
    fun restored() { pending = null }
    fun abandonRestore() { pending = null }

    var focusedCard: Channel? = null
        private set
    private val requesters = HashMap<String, FocusRequester>()

    fun register(itemId: String, requester: FocusRequester) { requesters[itemId] = requester }
    fun unregister(itemId: String, requester: FocusRequester) {
        if (requesters[itemId] === requester) requesters.remove(itemId)
    }
    fun refocus(itemId: String): Boolean =
        requesters[itemId]?.let { runCatching { it.requestFocus() }.isSuccess } ?: false

    /** Set once the viewer opens something: focus shuffling during teardown must not erase the spot. */
    private var frozen = false

    fun freeze() { frozen = true }

    private var initialFocusClaimed = false

    /** True once: the first caller may place the initial focus. */
    fun claimInitialFocus(): Boolean = !initialFocusClaimed.also { initialFocusClaimed = true }

    fun onCardBlurred(itemId: String) {
        if (focusedCard?.id == itemId) focusedCard = null
    }

    fun onCardFocused(railKey: String, channel: Channel, itemIndex: Int) {
        focusedCard = channel
        if (frozen) return
        onRemember(
            type,
            RailFocusMemory(
                railKey = railKey,
                itemId = channel.id,
                itemIndex = itemIndex,
                listIndex = listState.firstVisibleItemIndex,
                listOffset = listState.firstVisibleItemScrollOffset,
            ),
        )
    }

    fun onHeroFocused() {
        focusedCard = null
        if (pending == null && !frozen) onRemember(type, null)
    }
}

@Composable
private fun cardRequesterFor(
    channel: Channel,
    restoreId: String?,
    controller: RailFocusController?,
): FocusRequester? {
    if (controller == null) return null
    val requester = remember { FocusRequester() }
    DisposableEffect(channel.id, requester) {
        controller.register(channel.id, requester)
        onDispose { controller.unregister(channel.id, requester) }
    }
    if (restoreId != null && channel.id == restoreId) {
        LaunchedEffect(Unit) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { requester.requestFocus() }.isSuccess) controller.restored()
        }
    }
    return requester
}

@OptIn(ExperimentalTvMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun CardContextMenu(
    channel: Channel,
    isFavorite: Boolean,
    hasProgress: Boolean,
    onToggleFavorite: () -> Unit,
    onRemoveFromContinue: () -> Unit,
    onMarkWatched: () -> Unit,
    onManageChannels: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
    Box(
        modifier = Modifier
            .fillMaxSize()
            // Reaches up over the top bar as well, which sits outside this box.
            .drawBehind {
                val above = 160.dp.toPx()
                drawRect(
                    IptvPalette.BackgroundDeep.copy(alpha = 0.72f),
                    topLeft = androidx.compose.ui.geometry.Offset(0f, -above),
                    size = androidx.compose.ui.geometry.Size(size.width, size.height + above),
                )
            },
    )
    EnterTransition(modifier = modifier, offsetY = 24.dp) { Column(
        modifier = Modifier
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup()
            .width(420.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(IptvPalette.SurfaceLift)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = channel.name,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                color = IptvPalette.TextPrimary,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        val isTv = channel.type == ContentType.TV
        val watched = channel.id in LocalWatchedIds.current
        ContextMenuItem(
            label = stringResource(
                when {
                    isTv && isFavorite -> R.string.context_favorite_remove
                    isTv -> R.string.context_favorite_add
                    isFavorite -> R.string.detail_remove_from_list
                    else -> R.string.detail_add_to_list
                },
            ),
            icon = when {
                isTv -> if (isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder
                else -> if (isFavorite) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder
            },
            onClick = onToggleFavorite,
            modifier = Modifier.focusRequester(firstFocus),
        )
        if (isTv) {
            ContextMenuItem(stringResource(R.string.favorites_manage), Icons.AutoMirrored.Filled.List, onManageChannels)
        } else {
            if (hasProgress && !watched) {
                ContextMenuItem(stringResource(R.string.context_remove_continue), Icons.Filled.RemoveCircleOutline, onRemoveFromContinue)
            }
            if (watched) {
                // Forgetting the position is what makes a title unseen again.
                ContextMenuItem(stringResource(R.string.context_mark_unwatched), Icons.Filled.VisibilityOff, onRemoveFromContinue)
            } else {
                ContextMenuItem(stringResource(R.string.context_mark_watched), Icons.Filled.Check, onMarkWatched)
            }
        }
        ContextMenuItem(stringResource(R.string.context_close), Icons.Filled.Close, onDismiss)
    } }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ContextMenuItem(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = IptvPalette.SurfaceElevated,
            contentColor = IptvPalette.TextPrimary,
            focusedContainerColor = FocusStyle.Fill,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SeeAllCard(isPoster: Boolean, onClick: () -> Unit) {
    FocusableCard(
        width = if (isPoster) POSTER_CARD_WIDTH else LOGO_CARD_WIDTH,
        height = if (isPoster) POSTER_CARD_WIDTH * 1.5f else LOGO_CARD_WIDTH * LOGO_CARD_RATIO,
        onClick = onClick,
    ) { focused ->
        Box(
            modifier = Modifier.fillMaxSize().background(IptvPalette.SurfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = if (focused) Color.White else IptvPalette.TextSecondary,
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.rail_see_all),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = if (focused) Color.White else IptvPalette.TextSecondary,
                    ),
                )
            }
        }
    }
}

private suspend fun lookupHeroBundle(channel: Channel) = runCatching {
    IptvApp.get().tmdbMovieDetails.lookupMovie(
        channelId = channel.id,
        title = TmdbCatalogueMatcher.normalize(channel.name).ifBlank { channel.name },
        releaseYear = null,
    )
}.getOrNull()

/**
 * Live-TV hero: a compact "last watched" card with Now/Next, so the favourites rail sits
 * directly underneath in view instead of below a 340dp banner of a channel logo.
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun CompactTvHero(
    channel: Channel,
    isLastWatched: Boolean,
    nowPlaying: String?,
    focusRequester: FocusRequester,
    onPlay: () -> Unit,
) {
    var nextTitle by remember(channel.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(channel.epgChannelId, nowPlaying) {
        val key = channel.epgChannelId ?: return@LaunchedEffect
        nextTitle = runCatching {
            IptvApp.get().database.channelDao()
                .getNextProgrammeFor(key, System.currentTimeMillis())?.title
        }.getOrNull()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 48.dp)
            .height(COMPACT_TV_HERO_HEIGHT)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(IptvPalette.SurfaceElevated, IptvPalette.SurfaceLift),
                ),
            )
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 180.dp, height = 104.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(IptvPalette.SurfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            ChannelLogo(
                name = channel.name,
                url = channel.logoUrl,
                textStyle = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.fillMaxSize().padding(12.dp),
            )
        }
        Spacer(Modifier.width(24.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (isLastWatched) {
                AccentPill(text = stringResource(R.string.channels_last_watched))
                Spacer(Modifier.height(8.dp))
            }
            Text(
                text = channel.name,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    color = IptvPalette.TextPrimary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!nowPlaying.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.epg_now_prefix, nowPlaying),
                    style = MaterialTheme.typography.bodyMedium,
                    color = IptvPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            nextTitle?.let {
                Text(
                    text = stringResource(R.string.player_banner_next, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = IptvPalette.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        AppButton(
            text = stringResource(R.string.channels_watch),
            icon = Icons.Filled.PlayArrow,
            tone = ButtonTone.Primary,
            large = true,
            onClick = onPlay,
            modifier = Modifier
                .focusProperties { right = FocusRequester.Cancel }
                .focusRequester(focusRequester),
        )
    }
}

private val COMPACT_TV_HERO_HEIGHT = 140.dp

@Composable
private fun importProgressLabel(progress: nl.vanvrouwerff.iptv.data.repo.ImportProgress?): String? {
    if (progress == null) return null
    val count = java.text.NumberFormat.getIntegerInstance(java.util.Locale("nl", "NL")).format(progress.count)
    return when (progress.stage) {
        nl.vanvrouwerff.iptv.data.repo.ImportProgress.Stage.Downloading -> stringResource(R.string.import_downloading)
        nl.vanvrouwerff.iptv.data.repo.ImportProgress.Stage.Live -> stringResource(R.string.import_live, count)
        nl.vanvrouwerff.iptv.data.repo.ImportProgress.Stage.Movies -> stringResource(R.string.import_movies, count)
        nl.vanvrouwerff.iptv.data.repo.ImportProgress.Stage.Series -> stringResource(R.string.import_series, count)
        nl.vanvrouwerff.iptv.data.repo.ImportProgress.Stage.Saving -> stringResource(R.string.import_saving, count)
    }
}
