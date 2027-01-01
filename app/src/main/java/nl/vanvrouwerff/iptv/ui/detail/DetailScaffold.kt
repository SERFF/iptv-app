package nl.vanvrouwerff.iptv.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.vanvrouwerff.iptv.ui.components.DEFAULT_PIVOT
import nl.vanvrouwerff.iptv.ui.components.POSTER_ART_DELAY_MS
import nl.vanvrouwerff.iptv.ui.components.PosterArt
import nl.vanvrouwerff.iptv.ui.components.PivotColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import nl.vanvrouwerff.iptv.ui.theme.FocusStyle
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import nl.vanvrouwerff.iptv.ui.theme.tvFocus

/**
 * Shared layout for the movie and series detail screens. The first list item is a header
 * of fixed height (title, meta, actions) pinned to the bottom of the backdrop, so title and
 * buttons are always fully on screen when the page opens, whatever the plot length. The
 * sections below scroll in over a solid background as the D-pad moves down.
 */
@Composable
fun DetailScaffold(
    backdropUrl: String?,
    /** Used when there turns out to be no landscape picture. */
    posterUrl: String?,
    eyebrow: String?,
    title: String,
    meta: String?,
    headerExtra: @Composable ColumnScope.() -> Unit = {},
    actions: @Composable RowScope.() -> Unit,
    sections: LazyListScope.() -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize().background(IptvPalette.BackgroundDeep)) {
        var usePoster by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(POSTER_ART_DELAY_MS)
            usePoster = true
        }
        if (backdropUrl != null) {
            AsyncImage(
                model = backdropUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (posterUrl != null) {
            if (usePoster) {
                PosterArt(
                    url = posterUrl,
                    posterHeight = 330.dp,
                    padding = PaddingValues(top = 48.dp, end = DETAIL_H_PADDING),
                )
            }
        } else {
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(IptvPalette.AccentDeep, IptvPalette.BackgroundDeep)),
                ),
            )
        }
        // Readability scrims: dark on the left where the text sits, and a fade into the
        // page background at the bottom so the sections underneath read against black.
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to IptvPalette.BackgroundDeep.copy(alpha = 0.92f),
                    0.55f to IptvPalette.BackgroundDeep.copy(alpha = 0.55f),
                    1f to Color.Transparent,
                ),
            ),
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to IptvPalette.BackgroundDeep.copy(alpha = 0.25f),
                    0.45f to Color.Transparent,
                    0.8f to IptvPalette.BackgroundDeep.copy(alpha = 0.85f),
                    1f to IptvPalette.BackgroundDeep,
                ),
            ),
        )

        // The buttons sit at the bottom of the header; while they have focus the list stays at
        // the top, so the picture and title are not scrolled away.
        val listState = rememberLazyListState()
        var headerHasFocus by remember { mutableStateOf(true) }
        LaunchedEffect(headerHasFocus) {
            if (headerHasFocus) runCatching { listState.animateScrollToItem(0) }
        }
        PivotColumn(
            state = listState,
            pivot = { if (headerHasFocus) 0.95f else DEFAULT_PIVOT },
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "__header__") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(DETAIL_HEADER_HEIGHT)
                        .onFocusChanged { headerHasFocus = it.hasFocus },
                ) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(start = DETAIL_H_PADDING, end = 32.dp, bottom = 24.dp),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth(0.66f)) {
                            eyebrow?.let {
                                Text(
                                    text = it.uppercase(),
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
                                text = title,
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    color = IptvPalette.TextPrimary,
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!meta.isNullOrBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = IptvPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            headerExtra()
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            content = actions,
                        )
                    }
                }
            }
            sections()
            item(key = "__end__") {
                Spacer(Modifier.fillMaxWidth().height(48.dp).background(IptvPalette.BackgroundDeep))
            }
        }
    }
}

/** One titled block below the header ("Verhaal", "Cast", "Vergelijkbaar", …). */
fun LazyListScope.detailSection(
    key: String,
    title: String,
    /** For rows that scroll sideways: they run to the screen edge and bring their own padding. */
    fullWidth: Boolean = false,
    content: @Composable () -> Unit,
) {
    item(key = key) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(IptvPalette.BackgroundDeep)
                .padding(horizontal = if (fullWidth) 0.dp else DETAIL_H_PADDING)
                .padding(top = 20.dp, bottom = 8.dp),
        ) {
            Text(
                text = title,
                modifier = Modifier.padding(start = if (fullWidth) DETAIL_H_PADDING else 0.dp),
                style = MaterialTheme.typography.titleMedium.copy(
                    color = IptvPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

/**
 * Plot text as a focusable block: plain text can't take D-pad focus, so without this the
 * list would jump straight past the synopsis to the next focusable row.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FocusableTextBlock(text: String, footer: List<String> = emptyList()) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = {},
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = IptvPalette.TextSecondary,
            focusedContainerColor = FocusStyle.Fill.copy(alpha = 0.5f),
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            // Cancels the inner padding, so the text lines up with its heading.
            .offset(x = (-14).dp)
            .fillMaxWidth(0.75f)
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, focusedScale = 1f),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 27.sp),
            )
            footer.forEachIndexed { i, line ->
                Spacer(Modifier.height(if (i == 0) 14.dp else 4.dp))
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = IptvPalette.TextTertiary,
                )
            }
        }
    }
}

val DETAIL_HEADER_HEIGHT = 400.dp
val DETAIL_H_PADDING = 64.dp
