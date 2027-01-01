package nl.vanvrouwerff.iptv.ui.seriesdetail

import nl.vanvrouwerff.iptv.data.DisplayNames
import nl.vanvrouwerff.iptv.data.Durations
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.tv.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.vanvrouwerff.iptv.ui.components.PivotColumn
import nl.vanvrouwerff.iptv.ui.components.PivotRow
import androidx.compose.foundation.lazy.items
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import nl.vanvrouwerff.iptv.R
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VisibilityOff
import nl.vanvrouwerff.iptv.ui.components.ContextMenu
import nl.vanvrouwerff.iptv.ui.components.ContextMenuItem
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.ui.components.ButtonTone
import androidx.compose.ui.platform.LocalContext
import nl.vanvrouwerff.iptv.ui.detail.FocusableTextBlock
import nl.vanvrouwerff.iptv.ui.detail.detailSection
import nl.vanvrouwerff.iptv.ui.detail.DetailScaffold
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.onFocusChanged
import nl.vanvrouwerff.iptv.ui.theme.tvFocus
import nl.vanvrouwerff.iptv.ui.theme.FocusStyle

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SeriesDetailScreen(
    seriesId: String,
    preview: Channel? = null,
    onBack: () -> Unit,
    onPlayEpisode: (episode: Episode, all: List<Episode>, series: SeriesRef, resumeMs: Long) -> Unit,
    vm: SeriesDetailViewModel = viewModel(),
) {
    LaunchedEffect(seriesId) { vm.load(seriesId, preview) }
    val state by vm.state.collectAsState()

    BackHandler(enabled = true, onBack = onBack)

    DetailBody(
        state = state,
        onSelectSeason = vm::selectSeason,
        onToggleFavorite = vm::toggleFavorite,
        onRetry = vm::retry,
        onMark = vm::markWatched,
        onPlayEpisode = { ep, _, resumeMs ->
            val seriesChannelId = state.seriesChannelId ?: return@DetailBody
            onPlayEpisode(
                ep,
                state.seasons.flatMap { it.episodes },
                SeriesRef(seriesChannelId, state.title, state.cover),
                resumeMs,
            )
        },
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DetailBody(
    state: SeriesDetailState,
    onSelectSeason: (Int) -> Unit,
    onToggleFavorite: () -> Unit,
    onRetry: () -> Unit,
    onMark: (episodes: List<Episode>, watched: Boolean) -> Unit,
    onPlayEpisode: (Episode, SeriesSeason, Long) -> Unit,
) {
    // Stays set after the menu closes: its row takes the focus back.
    var menuTarget by remember { mutableStateOf<MarkTarget?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val menuReturn = remember { FocusRequester() }
    val openMenu: (MarkTarget) -> Unit = {
        menuTarget = it
        menuOpen = true
    }
    // The play button exists from the first frame (as a placeholder while episodes load),
    // so focus lands on it once and never has to jump when the data arrives.
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { playFocus.requestFocus() }
    }
    val context = LocalContext.current

    val meta = listOfNotNull(
        state.releaseYear,
        state.rating?.let { "\u2605 $it" },
        state.seasons.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.series_seasons, it, it) },
        state.genre,
    ).joinToString("  \u00B7  ")

    Box(modifier = Modifier.fillMaxSize()) {
    DetailScaffold(
        backdropUrl = state.backdropUrl,
        posterUrl = state.cover,
        eyebrow = null,
        title = DisplayNames.withoutYear(state.title, state.releaseYear),
        meta = meta,
        actions = {
            val next = state.nextUp
            AppButton(
                    icon = if (state.error != null) Icons.Filled.Refresh else Icons.Filled.PlayArrow,
                    tone = ButtonTone.Primary,
                    large = true,
                    onClick = {
                        when {
                            next != null -> onPlayEpisode(next.episode, next.season, next.resumeMs)
                            state.error != null -> onRetry()
                        }
                    },
                    modifier = Modifier.focusRequester(playFocus),
                    text = when {
                        next != null -> stringResource(
                            if (next.isResume) R.string.series_continue_episode else R.string.series_play_episode,
                            next.episode.seasonNumber,
                            next.episode.episodeNumber,
                        )
                        state.loading -> stringResource(R.string.detail_loading)
                        state.error != null -> stringResource(R.string.error_retry)
                        else -> stringResource(R.string.series_nothing_to_play)
                    },
            )
            nl.vanvrouwerff.iptv.ui.detail.DetailActionButton(
                icon = if (state.isFavorite) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                label = stringResource(R.string.rail_my_list),
                contentDescription = stringResource(
                    if (state.isFavorite) R.string.detail_remove_from_list else R.string.detail_add_to_list,
                ),
                onClick = onToggleFavorite,
            )
        },
    ) {
        state.plot?.takeIf { it.isNotBlank() }?.let { plot ->
            detailSection(key = "plot", title = context.getString(R.string.detail_section_overview)) {
                FocusableTextBlock(text = plot)
            }
        }
        detailSection(key = "episodes", title = context.getString(R.string.series_section_episodes)) {
            EpisodesBlock(
                state = state,
                onSelectSeason = onSelectSeason,
                onPlayEpisode = onPlayEpisode,
                menuTarget = menuTarget,
                menuReturn = menuReturn,
                onOpenMenu = openMenu,
            )
        }
    }
    // Only once the menu is gone: while it is there it holds on to the focus.
    LaunchedEffect(menuOpen) {
        if (menuOpen || menuTarget == null) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        runCatching { menuReturn.requestFocus() }
    }
    val target = menuTarget
    if (menuOpen && target != null) {
        val close: () -> Unit = { menuOpen = false }
        BackHandler(enabled = true, onBack = close)
        MarkMenu(
            target = target,
            state = state,
            onMark = { episodes, watched ->
                onMark(episodes, watched)
                close()
            },
            onDismiss = close,
            modifier = Modifier.align(Alignment.Center),
        )
    }
    }
}

/** What was long-pressed: an episode, or a season chip when [episode] is null. */
private data class MarkTarget(val season: SeriesSeason, val episode: Episode?)

@Composable
private fun MarkMenu(
    target: MarkTarget,
    state: SeriesDetailState,
    onMark: (episodes: List<Episode>, watched: Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val season = target.season
    val episode = target.episode
    ContextMenu(
        title = if (episode == null) season.label
        else stringResource(R.string.series_episode_prefix, episode.episodeNumber) + "  " + episode.title,
        modifier = modifier,
    ) { firstFocus ->
        val choices = buildList {
            if (episode != null) {
                if (episode.id !in state.watchedIds) add(Triple(R.string.context_mark_watched, listOf(episode), true))
                if (episode.id in state.startedIds) add(Triple(R.string.context_mark_unwatched, listOf(episode), false))
            }
            if (season.episodes.any { it.id !in state.watchedIds }) {
                add(Triple(R.string.context_mark_season_watched, season.episodes, true))
            }
            if (season.episodes.any { it.id in state.startedIds }) {
                add(Triple(R.string.context_mark_season_unwatched, season.episodes, false))
            }
        }
        choices.forEachIndexed { i, (label, episodes, watched) ->
            ContextMenuItem(
                label = stringResource(label),
                icon = if (watched) Icons.Filled.Check else Icons.Filled.VisibilityOff,
                onClick = { onMark(episodes, watched) },
                modifier = if (i == 0) Modifier.focusRequester(firstFocus) else Modifier,
            )
        }
        ContextMenuItem(stringResource(R.string.context_close), Icons.Filled.Close, onDismiss)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpisodesBlock(
    state: SeriesDetailState,
    onSelectSeason: (Int) -> Unit,
    onPlayEpisode: (Episode, SeriesSeason, Long) -> Unit,
    menuTarget: MarkTarget?,
    menuReturn: FocusRequester,
    onOpenMenu: (MarkTarget) -> Unit,
) {
    when {
        state.loading -> {
            Text(
                text = stringResource(R.string.detail_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = IptvPalette.TextSecondary,
            )
            return
        }
        state.error != null && state.seasons.isEmpty() -> {
            Text(
                text = state.error,
                style = MaterialTheme.typography.bodyMedium,
                color = IptvPalette.TextSecondary,
            )
            return
        }
    }
    SeasonRow(
        seasons = state.seasons,
        selected = state.selectedSeasonNumber,
        watchedCountBySeason = state.watchedCountBySeason,
        onSelect = onSelectSeason,
        menuReturnSeason = menuTarget?.takeIf { it.episode == null }?.season?.number,
        menuReturn = menuReturn,
        onLongPress = { onOpenMenu(MarkTarget(it, episode = null)) },
    )
    val season = state.selectedSeason
    val episodes = season?.episodes.orEmpty()
    if (season != null && episodes.isNotEmpty()) {
        val watched = state.watchedCountBySeason[season.number] ?: 0
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.season_progress, watched, episodes.size),
            style = MaterialTheme.typography.labelSmall.copy(
                color = IptvPalette.TextTertiary,
                letterSpacing = 1.sp,
            ),
        )
    }
    Spacer(Modifier.height(10.dp))
    if (season == null || episodes.isEmpty()) {
        Text(
            text = stringResource(R.string.series_no_episodes),
            style = MaterialTheme.typography.bodyMedium,
            color = IptvPalette.TextSecondary,
        )
        return
    }
    val activeSeason: SeriesSeason = season
    val episodeListState = remember(activeSeason.number) {
        androidx.compose.foundation.lazy.LazyListState()
    }
    val nextUpIndex = state.nextUp
        ?.takeIf { it.season.number == activeSeason.number }
        ?.let { n -> episodes.indexOfFirst { it.id == n.episode.id } }
        ?: -1
    LaunchedEffect(activeSeason.number, nextUpIndex) {
        // Not after marking by hand: the viewer is somewhere in the list, and focus would get lost.
        if (nextUpIndex >= 0 && menuTarget == null) runCatching { episodeListState.scrollToItem(nextUpIndex) }
    }
    // Fixed-height inner list: nested inside the page's lazy column, and tall enough to
    // show several episodes at once on a 540dp screen.
    PivotColumn(
        state = episodeListState,
        modifier = Modifier.fillMaxWidth().height(EPISODE_LIST_HEIGHT),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 4.dp),
    ) {
        items(episodes, key = { it.id }) { ep ->
            EpisodeRow(
                episode = ep,
                onClick = { resumeMs -> onPlayEpisode(ep, activeSeason, resumeMs) },
                onLongClick = { onOpenMenu(MarkTarget(activeSeason, ep)) },
                modifier = if (ep.id == menuTarget?.episode?.id) Modifier.focusRequester(menuReturn) else Modifier,
            )
        }
    }
}

private val EPISODE_LIST_HEIGHT = 420.dp

@OptIn(ExperimentalTvMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun SeasonRow(
    seasons: List<SeriesSeason>,
    selected: Int?,
    watchedCountBySeason: Map<Int, Int>,
    onSelect: (Int) -> Unit,
    menuReturnSeason: Int?,
    menuReturn: FocusRequester,
    onLongPress: (SeriesSeason) -> Unit,
) {
    if (seasons.isEmpty()) return
    val selectedFocus = remember { FocusRequester() }
    PivotRow(
        state = rememberLazyListState(seasons.indexOfFirst { it.number == selected }.coerceAtLeast(0)),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        // Coming from above or below, start at the season on screen.
        modifier = Modifier
            .offset(x = (-6).dp)
            .focusProperties { onEnter = { selectedFocus.requestFocus() } }
            .focusGroup(),
    ) {
        items(seasons, key = { it.number }) { season ->
            val watched = watchedCountBySeason[season.number] ?: 0
            val total = season.episodes.size
            SeasonChip(
                label = season.label,
                selected = season.number == selected,
                // Show a tiny dot + count only when partially watched. A fully-watched
                // season gets a ✓; a completely unwatched season gets nothing extra so
                // the chip stays light.
                trailing = when {
                    total == 0 -> null
                    watched >= total -> "\u2713"
                    watched > 0 -> "$watched/$total"
                    else -> null
                },
                onClick = { onSelect(season.number) },
                onLongClick = { onLongPress(season) },
                modifier = Modifier
                    .then(if (season.number == selected) Modifier.focusRequester(selectedFocus) else Modifier)
                    .then(if (season.number == menuReturnSeason) Modifier.focusRequester(menuReturn) else Modifier),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SeasonChip(
    label: String,
    selected: Boolean,
    trailing: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) IptvPalette.AccentStrong else Color.Transparent,
            contentColor = if (selected) Color.White else IptvPalette.TextSecondary,
            focusedContainerColor = if (selected) IptvPalette.AccentStrong else FocusStyle.Fill,
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, FocusStyle.ChipScale),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
            )
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) Color.White else IptvPalette.AccentSoft,
                    ),
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpisodeRow(
    episode: Episode,
    onClick: (resumeMs: Long) -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Read per-episode progress from Room so we can show a resume hint + progress bar.
    // Scoped to the active profile — progress doesn't leak across profile switches.
    val app = nl.vanvrouwerff.iptv.IptvApp.get()
    val dao = app.database.channelDao()
    val profileId by app.activeProfileId.collectAsState()
    val progress by remember(episode.id, profileId) {
        dao.observeProgress(profileId, episode.id)
    }.collectAsState(initial = null)
    val positionMs = progress?.positionMs ?: 0L
    val durationMs = progress?.durationMs ?: 0L
    val hasProgress = positionMs > 0L && durationMs > 0L
    val fraction = if (hasProgress) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val watched = hasProgress && fraction >= WATCHED_FRACTION

    var rowFocused by remember { mutableStateOf(false) }
    val episodeShape = RoundedCornerShape(10.dp)
    Surface(
        // If the user already finished the episode, resume at 0 instead of bouncing to
        // the credits roll.
        onClick = { onClick(if (hasProgress && !watched) positionMs else 0L) },
        onLongClick = onLongClick,
        shape = ClickableSurfaceDefaults.shape(episodeShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = IptvPalette.SurfaceLift,
            contentColor = IptvPalette.TextPrimary,
            focusedContainerColor = FocusStyle.Fill,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { rowFocused = it.isFocused }
            .tvFocus(rowFocused, episodeShape),
    ) {
        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        EpisodeThumb(episode.coverUrl)
        Column(
            modifier = Modifier.weight(1f).padding(start = 16.dp, end = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.series_episode_prefix, episode.episodeNumber),
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = IptvPalette.TextTertiary,
                        fontWeight = FontWeight.Bold,
                    ),
                    modifier = Modifier.width(44.dp),
                )
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (watched) {
                    Text(
                        text = stringResource(R.string.episode_watched),
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = IptvPalette.Success,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
                if (episode.durationSecs > 0) {
                    Text(
                        text = formatSecs(episode.durationSecs),
                        style = MaterialTheme.typography.labelSmall,
                        color = IptvPalette.TextTertiary,
                    )
                }
            }
            episode.airDate?.let { date ->
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.episode_airdate, formatAirDate(date)),
                    style = MaterialTheme.typography.labelMedium,
                    color = IptvPalette.TextTertiary,
                )
            }
            episode.plot?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = IptvPalette.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasProgress && !watched) {
                Spacer(Modifier.height(6.dp))
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = IptvPalette.Accent,
                    trackColor = Color.White.copy(alpha = 0.18f),
                )
            }
        }
        }
    }
}

@Composable
private fun EpisodeThumb(url: String?) {
    Box(
        modifier = Modifier
            .size(width = 128.dp, height = 72.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(IptvPalette.SurfaceElevated),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = IptvPalette.TextTertiary, modifier = Modifier.size(28.dp))
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Fraction above which a saved resume position is treated as "watched". */
private const val WATCHED_FRACTION = 0.95f

private val AirDateFormat = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale("nl"))

/** "2023-03-01" → "1 maart 2023"; anything a provider writes differently is shown as it is. */
private fun formatAirDate(raw: String): String =
    runCatching { java.time.LocalDate.parse(raw.trim()).format(AirDateFormat) }.getOrDefault(raw)

private fun formatSecs(secs: Long): String = if (secs <= 0) "" else Durations.label(secs * 1000)
