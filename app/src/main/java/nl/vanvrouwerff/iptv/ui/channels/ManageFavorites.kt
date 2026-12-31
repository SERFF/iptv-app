package nl.vanvrouwerff.iptv.ui.channels

import nl.vanvrouwerff.iptv.data.DisplayNames
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.foundation.lazy.list.TvLazyColumn
import androidx.tv.foundation.lazy.list.items
import androidx.tv.foundation.lazy.list.itemsIndexed
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.ui.components.StateMessage
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.ui.theme.FocusStyle
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import nl.vanvrouwerff.iptv.ui.theme.tvFocus

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ManageFavoritesView(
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

internal const val REMOVED_CARD_MS = 500L
