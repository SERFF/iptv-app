package nl.vanvrouwerff.iptv.ui.channels

import nl.vanvrouwerff.iptv.data.DisplayNames
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nl.vanvrouwerff.iptv.ui.components.PivotRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

/** What is on [channel] now. Recomposes the caller only when that changes, not on every tick. */
@Composable
internal fun onAir(channel: Channel, nowPlaying: State<Map<String, NowPlaying>>?): NowPlaying? {
    val key = channel.epgChannelId
    if (key == null || nowPlaying == null) return null
    return remember(key, nowPlaying) { derivedStateOf { nowPlaying.value[key] } }.value
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun RailRow(
    rail: Rail,
    onSeeAll: (() -> Unit)? = null,
    focusController: RailFocusController? = null,
    onContextMenu: (Channel) -> Unit = {},
    contentType: ContentType,
    progressById: Map<String, Float>,
    nowPlaying: State<Map<String, NowPlaying>>? = null,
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
        LazyListState(focusController?.restoreIndexFor(rail.title) ?: 0, 0)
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
            PivotRow(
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
            PivotRow(
                state = rowState,
                contentPadding = PaddingValues(horizontal = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(rail.channels, key = { _, ch -> ch.id }) { i, channel ->
                    val progress = progressById[channel.id]
                    val onAir = onAir(channel, nowPlaying)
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
 * Remembers which rail card had focus so the rails view can put the user back there after
 * a detail screen, and hands out a one-shot restore target to the matching card.
 */
@androidx.compose.runtime.Stable
class RailFocusController(
    private val type: ContentType,
    initial: RailFocusMemory?,
    private val listState: LazyListState,
    private val onRemember: (ContentType, RailFocusMemory?) -> Unit,
) {
    private var pending by mutableStateOf(initial)
    private var initialFocusClaimed = false

    fun hasPendingRestore(): Boolean = pending != null
    fun restoreIdFor(railKey: String): String? = pending?.takeIf { it.railKey == railKey }?.itemId
    fun restoreIndexFor(railKey: String): Int = pending?.takeIf { it.railKey == railKey }?.itemIndex ?: 0
    fun restored() {
        pending = null
        // The hero may only be built after this, and would take the focus away again.
        initialFocusClaimed = true
    }
    fun abandonRestore() { pending = null }

    var focusedCard: Channel? = null
        private set
    private val requesters = HashMap<String, FocusRequester>()

    fun register(itemId: String, requester: FocusRequester) { requesters[itemId] = requester }
    fun unregister(itemId: String, requester: FocusRequester) {
        if (requesters[itemId] === requester) requesters.remove(itemId)
    }
    fun refocus(itemId: String): Boolean =
        requesters[itemId]?.let { runCatching { it.requestFocus() }.getOrDefault(false) } ?: false

    /** Set once the viewer opens something: focus shuffling during teardown must not erase the spot. */
    private var frozen = false

    fun freeze() {
        // The spot was noted when the card got focus, while the list was still moving there.
        val left = lastFocus
        if (!frozen && left != null && focusedCard?.id == left.itemId) onRemember(type, left.at(listState))
        frozen = true
    }

    private var lastFocus: RailFocusMemory? = null

    private fun RailFocusMemory.at(list: LazyListState) =
        copy(listIndex = list.firstVisibleItemIndex, listOffset = list.firstVisibleItemScrollOffset)

    /** True once: the first caller may place the initial focus. */
    fun claimInitialFocus(): Boolean = !initialFocusClaimed.also { initialFocusClaimed = true }

    fun onCardBlurred(itemId: String) {
        if (focusedCard?.id == itemId) focusedCard = null
    }

    fun onCardFocused(railKey: String, channel: Channel, itemIndex: Int) {
        focusedCard = channel
        if (frozen) return
        val memory = RailFocusMemory(
            railKey = railKey,
            itemId = channel.id,
            itemIndex = itemIndex,
            listIndex = 0,
            listOffset = 0,
        ).at(listState)
        lastFocus = memory
        onRemember(type, memory)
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
            if (runCatching { requester.requestFocus() }.getOrDefault(false)) controller.restored()
        }
    }
    return requester
}
