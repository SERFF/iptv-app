package nl.vanvrouwerff.iptv.ui.channels

import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.Check
import androidx.tv.material3.Icon
import androidx.compose.runtime.Composable
import nl.vanvrouwerff.iptv.ui.components.ContextMenu
import nl.vanvrouwerff.iptv.ui.components.ContextMenuItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.R
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import nl.vanvrouwerff.iptv.ui.components.ChannelLogo
import nl.vanvrouwerff.iptv.ui.components.LocalWatchedIds
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.DisplayNames
import nl.vanvrouwerff.iptv.ui.theme.FocusStyle
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import nl.vanvrouwerff.iptv.ui.theme.tvFocus

/**
 * Netflix-style Top 10 card: a gigantic outlined ordinal sitting behind the left edge of
 * the poster. The numeral is a solid, bold glyph with a contrasting outline so it reads
 * equally well over dark and light artwork.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TopTenCard(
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
        sizing = cardSize(width, LOGO_CARD_RATIO),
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
        sizing = cardSize(width, POSTER_CARD_RATIO),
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
            }
            val (title, year) = remember(channel.name) { DisplayNames.splitYear(channel.name) }
            if (poster == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(IptvPalette.AccentDeep, IptvPalette.SurfaceLift),
                            )
                        )
                        .padding(14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = IptvPalette.TextPrimary,
                        textAlign = TextAlign.Center,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (focused || channel.id.startsWith("xt-episode:")) {
                // The artwork carries the title already, so ours only comes with the focus. An episode
                // always shows it: which one it is can't be seen on the poster of the series.
                PosterCaption(
                    title = title,
                    meta = listOfNotNull(year, DisplayNames.rating(channel.rating)?.let { "\u2605 $it" }).joinToString("  \u00B7  "),
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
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

@Composable
private fun PosterCaption(title: String, meta: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.4f to IptvPalette.BackgroundDeep.copy(alpha = 0.8f),
                    1f to IptvPalette.BackgroundDeep.copy(alpha = 0.96f),
                ),
            )
            .padding(start = 12.dp, end = 12.dp, top = 36.dp, bottom = 10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.labelMedium,
                color = IptvPalette.TextSecondary,
                maxLines = 1,
            )
        }
    }
}

/**
 * Netflix-style 3dp accent bar across the bottom edge of a card, signalling saved watch
 * progress. The unfilled remainder stays dim so the bar reads as progress, not as a
 * decorative stripe.
 */
@Composable
internal fun CardProgressBar(fraction: Float, modifier: Modifier = Modifier) {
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
internal fun FocusableCard(
    sizing: Modifier,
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
        modifier = sizing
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

private val POSTER_CARD_WIDTH = 160.dp

private val LOGO_CARD_WIDTH = 204.dp

private const val LOGO_CARD_RATIO = 0.62f

private const val POSTER_CARD_RATIO = 1.5f

/** [ratio] is height over width. Without a width the card fills its column in a grid. */
private fun cardSize(width: Dp, ratio: Float): Modifier =
    if (width == Dp.Unspecified) {
        Modifier.fillMaxWidth().aspectRatio(1f / ratio)
    } else {
        Modifier.size(width = width, height = width * ratio)
    }

internal const val MIN_VISIBLE_PROGRESS = 0.001f

@OptIn(ExperimentalTvMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun CardContextMenu(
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
    ContextMenu(title = channel.name, modifier = modifier) { firstFocus ->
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
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SeeAllCard(isPoster: Boolean, onClick: () -> Unit) {
    FocusableCard(
        sizing = if (isPoster) cardSize(POSTER_CARD_WIDTH, POSTER_CARD_RATIO) else cardSize(LOGO_CARD_WIDTH, LOGO_CARD_RATIO),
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
