package nl.vanvrouwerff.iptv.ui.categories

import coil.compose.AsyncImage
import nl.vanvrouwerff.iptv.ui.components.Motion
import nl.vanvrouwerff.iptv.ui.components.StateMessage
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.tween
import androidx.compose.animation.Crossfade
import nl.vanvrouwerff.iptv.data.DisplayNames
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import nl.vanvrouwerff.iptv.ui.components.PivotGrid
import androidx.compose.foundation.lazy.grid.items
import nl.vanvrouwerff.iptv.ui.components.PivotColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.ui.channels.CategoryItem
import nl.vanvrouwerff.iptv.ui.channels.LogoCard
import nl.vanvrouwerff.iptv.ui.channels.PosterCard
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

/**
 * Browse every category of one content type: category list on the left, all of its items
 * in a lazy grid on the right. Unlike the home rails this has no per-rail or rail-count cap,
 * so nothing the provider offers is only reachable through search.
 */
@Composable
fun CategoriesScreen(
    type: ContentType,
    initialCategory: String?,
    onBack: () -> Unit,
    onOpen: (Channel, List<Channel>) -> Unit,
    vm: CategoriesViewModel = viewModel(key = "categories-${type.name}"),
) {
    LaunchedEffect(type, initialCategory) { vm.load(type, initialCategory) }
    val state by vm.state.collectAsState()
    BackHandler(enabled = true, onBack = onBack)

    val selectedFocus = remember { FocusRequester() }
    var focusedOnce = remember { booleanArrayOf(false) }
    LaunchedEffect(state.selected, state.categories.isNotEmpty()) {
        if (!focusedOnce[0] && state.selected != null) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { selectedFocus.requestFocus() }.isSuccess) focusedOnce[0] = true
        }
    }

    val titleRes = when (type) {
        ContentType.TV -> R.string.tab_tv
        ContentType.MOVIE -> R.string.tab_movies
        ContentType.SERIES -> R.string.tab_series
    }
    val countRes = when (type) {
        ContentType.TV -> R.plurals.categories_channels
        ContentType.MOVIE -> R.plurals.categories_movies
        ContentType.SERIES -> R.plurals.categories_series
    }

    val nowPlaying by vm.nowPlaying.collectAsState()
    // Resting on a category shows it, so OK isn't needed. Leaving the list cancels that:
    // a grid that changes under the focus would lose it.
    var resting by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(resting) {
        resting?.let {
            kotlinx.coroutines.delay(PREVIEW_DELAY_MS)
            vm.select(it)
        }
    }

    Box(Modifier.fillMaxSize()) {
    GenreBackdrop(GenreArt.of(state.selected), Modifier.align(Alignment.TopEnd))
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 48.dp, end = 48.dp, top = 24.dp),
    ) {
        Row(modifier = Modifier.height(64.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = IptvPalette.TextSecondary,
                modifier = Modifier.width(336.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = state.selected?.let(DisplayNames::category).orEmpty(),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = IptvPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.itemsReady && state.items.isNotEmpty()) {
                    Text(
                        text = pluralStringResource(countRes, state.items.size, state.items.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = IptvPalette.TextSecondary,
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
            AppButton(
                text = stringResource(
                    when (state.sort) {
                        CategorySort.PROVIDER -> R.string.sort_provider
                        CategorySort.NEWEST -> R.string.sort_newest
                        CategorySort.NAME -> R.string.sort_name
                        CategorySort.RATING -> R.string.sort_rating
                    },
                ),
                onClick = vm::cycleSort,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxSize()) {
            val selectedIndex = state.categories.indexOf(state.selected).coerceAtLeast(0)
            val listState = remember(state.categories.isNotEmpty()) {
                androidx.compose.foundation.lazy.LazyListState(selectedIndex, 0)
            }
            PivotColumn(
                state = listState,
                modifier = Modifier
                    .width(300.dp)
                    .fillMaxHeight()
                    .background(IptvPalette.SurfaceLift.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp)),
                contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(state.categories, key = { _, c -> c }) { _, cat ->
                    val isSelected = cat == state.selected
                    Box(
                        modifier = (if (isSelected) Modifier.focusRequester(selectedFocus) else Modifier)
                            .onFocusChanged {
                                if (it.hasFocus) resting = cat else if (resting == cat) resting = null
                            },
                    ) {
                        CategoryItem(
                            label = remember(cat) { DisplayNames.category(cat) },
                            selected = isSelected,
                            onClick = { vm.select(cat) },
                        )
                    }
                }
            }
            Spacer(Modifier.width(24.dp))
            val playable = remember(state.items) { state.items.filter { it.streamUrl != null } }
            if (state.nothingAllowed || (state.itemsReady && state.items.isEmpty())) {
                StateMessage(
                    icon = Icons.Outlined.Info,
                    art = R.drawable.state_tv,
                    title = stringResource(if (state.nothingAllowed) R.string.profile_empty_type else R.string.categories_empty),
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            } else {
                val gridState = remember(state.itemsCategory, state.sort) { LazyGridState() }
                PivotGrid(
                    state = gridState,
                    columns = GridCells.Fixed(if (type == ContentType.TV) 3 else 4),
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 48.dp, start = 12.dp, end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    items(state.items, key = { it.id }) { channel ->
                        when (type) {
                            ContentType.TV -> LogoCard(
                                channel = channel,
                                width = Dp.Unspecified,
                                progressFraction = channel.epgChannelId?.let { nowPlaying[it]?.progress },
                                nowPlaying = channel.epgChannelId?.let { nowPlaying[it]?.title },
                                onClick = { if (channel.streamUrl != null) onOpen(channel, playable) },
                            )
                            ContentType.MOVIE, ContentType.SERIES -> PosterCard(
                                channel = channel,
                                width = Dp.Unspecified,
                                progressFraction = null,
                                onClick = { onOpen(channel, playable) },
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

private const val PREVIEW_DELAY_MS = 300L

/** The genre picture in the top right corner, dissolving into the page to the left and below. */
@Composable
private fun GenreBackdrop(genre: Genre?, modifier: Modifier) {
    Crossfade(targetState = genre, animationSpec = tween(Motion.SLOW), label = "genre", modifier = modifier) { shown ->
        if (shown != null) {
            val travel = GENRE_ART_HEIGHT - GENRE_STRIP_HEIGHT
            val top = (GENRE_ART_HEIGHT.value * shown.focusY - GENRE_SUBJECT_Y.value).coerceIn(0f, travel.value)
            AsyncImage(
                model = shown.art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(0f, 2f * top / travel.value - 1f),
                modifier = Modifier
                    .width(GENRE_ART_WIDTH)
                    .height(GENRE_STRIP_HEIGHT)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithCache {
                        val fromLeft = Brush.horizontalGradient(0f to Color.Transparent, 0.45f to Color.Black)
                        val toBottom = Brush.verticalGradient(0.4f to Color.Black, 1f to Color.Transparent)
                        onDrawWithContent {
                            drawContent()
                            drawRect(fromLeft, blendMode = BlendMode.DstIn)
                            drawRect(toBottom, blendMode = BlendMode.DstIn)
                        }
                    },
            )
        }
    }
}

private val GENRE_ART_WIDTH = 480.dp
private val GENRE_ART_HEIGHT = 264.dp
private val GENRE_STRIP_HEIGHT = 170.dp
private val GENRE_SUBJECT_Y = 52.dp
