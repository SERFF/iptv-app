package nl.vanvrouwerff.iptv.ui.guide

import androidx.tv.material3.Icon
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import nl.vanvrouwerff.iptv.ui.components.clockTime
import nl.vanvrouwerff.iptv.ui.components.ChannelLogo
import nl.vanvrouwerff.iptv.data.Durations
import nl.vanvrouwerff.iptv.data.DisplayNames
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.foundation.PivotOffsets
import androidx.tv.foundation.lazy.list.TvLazyColumn
import androidx.tv.foundation.lazy.list.TvLazyRow
import androidx.tv.foundation.lazy.list.itemsIndexed
import androidx.tv.foundation.lazy.list.rememberTvLazyListState
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.R
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import nl.vanvrouwerff.iptv.ui.components.StateMessage
import nl.vanvrouwerff.iptv.ui.components.rememberLastNonNull
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.catchup.Catchup
import nl.vanvrouwerff.iptv.data.db.ProgrammeEntity
import nl.vanvrouwerff.iptv.ui.theme.FocusStyle
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import nl.vanvrouwerff.iptv.ui.theme.tvFocus
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Programme guide: live channels down, 3.5 hours across. Opens on the favourites; the chip
 * row at the top switches to a category. OK on a programme that is on now zaps to it.
 */
@Composable
fun GuideScreen(
    onBack: () -> Unit,
    onPlay: (Channel, List<Channel>) -> Unit,
    onPlayItem: (Channel) -> Unit,
    vm: GuideViewModel = viewModel(),
) {
    LaunchedEffect(Unit) { vm.watch() }
    LaunchedEffect(Unit) { vm.playRequests.collect { onPlayItem(it) } }
    val state by vm.state.collectAsState()
    BackHandler(enabled = true, onBack = onBack)

    // Moves the "now" line and what counts as live while the guide stays open.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            value = System.currentTimeMillis()
        }
    }

    val focused = remember { mutableStateOf<GuideFocus?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 48.dp, vertical = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.guide_title),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = IptvPalette.TextPrimary,
                    ),
                )
                if (!state.loading && state.fromMs > 0L) {
                    Spacer(Modifier.width(20.dp))
                    DayRow(fromMs = state.fromMs, now = now, onDay = vm::goToDay, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    TimeButton(stringResource(R.string.guide_earlier)) { vm.shiftWindow(-GuideViewModel.STEP_MS) }
                    Spacer(Modifier.width(8.dp))
                    TimeButton(stringResource(R.string.guide_now)) { vm.goToNow() }
                    Spacer(Modifier.width(8.dp))
                    TimeButton(stringResource(R.string.guide_tonight)) { vm.goToTonight() }
                    Spacer(Modifier.width(8.dp))
                    TimeButton(stringResource(R.string.guide_later)) { vm.shiftWindow(GuideViewModel.STEP_MS) }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (state.loading) return@Column
            if (state.groups.isEmpty()) {
                StateMessage(
                    icon = Icons.Outlined.LiveTv,
                    art = nl.vanvrouwerff.iptv.R.drawable.state_tv,
                    title = stringResource(R.string.channels_empty_type_tv),
                    primary = stringResource(R.string.detail_back) to onBack,
                )
                return@Column
            }
            FocusedProgramme(focused, now, state.reminderKeys)
            Spacer(Modifier.height(8.dp))
            TvLazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(state.groups, key = { _, g -> g.title }) { i, g ->
                    TimeButton(DisplayNames.category(g.title), selected = i == state.groupIndex) { vm.selectGroup(i) }
                }
            }
            Spacer(Modifier.height(8.dp))
            val group = state.group ?: return@Column
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val timelineWidth = maxWidth - CHANNEL_CELL_WIDTH
                val gridHeight = maxHeight
                val window = (state.toMs - state.fromMs).coerceAtLeast(1L)
                fun x(ms: Long): Dp = timelineWidth * ((ms - state.fromMs).toFloat() / window)
                // Drawn underneath, so it runs between the rows and never through a title.
                val nowX = x(now)
                if (nowX > 0.dp && nowX < timelineWidth) {
                    Box(
                        modifier = Modifier
                            .offset(x = CHANNEL_CELL_WIDTH + nowX)
                            .padding(top = 18.dp)
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(IptvPalette.Accent),
                    )
                }
                Column {
                    TimeRuler(fromMs = state.fromMs, toMs = state.toMs, now = now, x = ::x)
                    Spacer(Modifier.height(6.dp))
                    val firstFocus = remember(state.groupIndex) { FocusRequester() }
                    LaunchedEffect(state.groupIndex, state.programmesByKey.isNotEmpty()) {
                        androidx.compose.runtime.withFrameNanos { }
                        runCatching { firstFocus.requestFocus() }
                    }
                    // The focused row rests below two whole rows, so the top one is never cut in half.
                    val listHeight = gridHeight - RULER_HEIGHT - 6.dp
                    TvLazyColumn(
                        pivotOffsets = PivotOffsets(parentFraction = (ROW_HEIGHT + 4.dp) * 2 / listHeight, childFraction = 0f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(bottom = 32.dp),
                    ) {
                        itemsIndexed(group.channels, key = { _, ch -> ch.id }) { rowIndex, ch ->
                            val programmes = ch.epgChannelId?.let { state.programmesByKey[it] }.orEmpty()
                            GuideRow(
                                channel = ch,
                                number = state.numberById[ch.id],
                                programmes = programmes,
                                now = now,
                                fromMs = state.fromMs,
                                toMs = state.toMs,
                                x = ::x,
                                timelineWidth = timelineWidth,
                                firstFocus = if (rowIndex == 0) firstFocus else null,
                                onPlay = { onPlay(ch, group.channels) },
                                onPast = { p -> vm.openPast(ch, p) },
                                onFuture = { p -> vm.toggleReminder(ch, p) },
                                reminderKeys = state.reminderKeys,
                                onFocused = { focused.value = GuideFocus(ch, it) },
                            )
                        }
                    }
                }
            }
        }
        val shownMessage = rememberLastNonNull(state.message)
        androidx.compose.animation.AnimatedVisibility(
            visible = state.message != null,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Text(
                text = shownMessage.orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                color = IptvPalette.BackgroundDeep,
                modifier = Modifier
                    .padding(bottom = 28.dp)
                    .background(Color.White, RoundedCornerShape(999.dp))
                    .padding(horizontal = 22.dp, vertical = 12.dp),
            )
        }
    }
}

private data class GuideFocus(val channel: Channel, val programme: ProgrammeEntity?)

/** What the focused cell is about and what OK does with it; in the grid itself there is little room. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FocusedProgramme(focus: State<GuideFocus?>, now: Long, reminderKeys: Set<String>) {
    val current = focus.value
    val p = current?.programme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(INFO_HEIGHT)
            .background(IptvPalette.SurfaceLift.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (current == null) return@Row
        ChannelLogo(
            name = current.channel.name,
            url = current.channel.logoUrl,
            textStyle = MaterialTheme.typography.titleMedium,
            modifier = Modifier.width(76.dp).height(46.dp),
        )
        Spacer(Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = p?.title ?: current.channel.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = IptvPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (p == null) stringResource(R.string.guide_no_data) else listOfNotNull(
                    current.channel.name,
                    "${clockTime(p.startMs)} \u2013 ${clockTime(p.stopMs)}",
                    stringResource(R.string.guide_time_left, Durations.label(p.stopMs - now))
                        .takeIf { p.startMs <= now && p.stopMs > now },
                ).joinToString("  \u00B7  "),
                style = MaterialTheme.typography.labelLarge,
                color = IptvPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            p?.description?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it.replace('\n', ' '),
                    style = MaterialTheme.typography.bodySmall,
                    color = IptvPalette.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val action = when {
            p == null || (p.startMs <= now && p.stopMs > now) -> Icons.Filled.PlayArrow to R.string.guide_ok_watch
            p.startMs > now ->
                if (GuideViewModel.reminderKey(current.channel.id, p.startMs) in reminderKeys) {
                    Icons.Filled.NotificationsActive to R.string.guide_ok_forget
                } else {
                    Icons.Filled.Notifications to R.string.guide_ok_remind
                }
            Catchup.isAvailable(current.channel, p.startMs, p.stopMs, now) -> Icons.Filled.Replay to R.string.guide_ok_replay
            else -> null
        }
        if (action != null) {
            Spacer(Modifier.width(18.dp))
            Icon(action.first, contentDescription = null, tint = IptvPalette.AccentSoft, modifier = Modifier.width(20.dp).height(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(action.second),
                style = MaterialTheme.typography.labelLarge,
                color = IptvPalette.TextPrimary,
                maxLines = 1,
            )
        }
    }
}

/** One chip per day the guide covers; the day on screen is marked and kept in view. */
@Composable
private fun DayRow(fromMs: Long, now: Long, onDay: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val zone = ZoneId.systemDefault()
    val today = GuideDays.dayOf(now, zone)
    val shown = GuideDays.dayOf(fromMs, zone)
    val days = remember(today) { GuideDays.around(today) }
    val index = days.indexOf(shown)
    val listState = rememberTvLazyListState((index - 1).coerceAtLeast(0))
    LaunchedEffect(index) { if (index >= 0) listState.animateScrollToItem((index - 1).coerceAtLeast(0)) }
    TvLazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        itemsIndexed(days, key = { _, day -> day.toEpochDay() }) { _, day ->
            TimeButton(dayLabel(day, today), selected = day == shown) { onDay(day) }
        }
    }
}

@Composable
private fun dayLabel(day: LocalDate, today: LocalDate): String = when (day) {
    today -> stringResource(R.string.guide_today)
    today.minusDays(1) -> stringResource(R.string.guide_yesterday)
    today.plusDays(1) -> stringResource(R.string.guide_tomorrow)
    else -> day.format(DayFormat)
}

private val DayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale("nl", "NL"))

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TimeButton(label: String, selected: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) IptvPalette.AccentStrong else IptvPalette.SurfaceElevated,
            contentColor = if (selected) Color.White else IptvPalette.TextSecondary,
            focusedContainerColor = if (selected) IptvPalette.AccentStrong else FocusStyle.Fill,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, FocusStyle.ChipScale),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun TimeRuler(fromMs: Long, toMs: Long, now: Long, x: (Long) -> Dp) {
    Box(modifier = Modifier.fillMaxWidth().height(RULER_HEIGHT)) {
        for (t in fromMs until toMs step GuideViewModel.HALF_HOUR_MS) {
            // Makes room for the current time where the two would overlap.
            if (now in (t - RULER_CLEARANCE_MS / 2)..(t + RULER_CLEARANCE_MS)) continue
            Text(
                text = clockTime(t),
                style = MaterialTheme.typography.labelSmall,
                color = IptvPalette.TextTertiary,
                modifier = Modifier.offset(x = CHANNEL_CELL_WIDTH + x(t)),
            )
        }
        if (now in fromMs until toMs) {
            Text(
                text = clockTime(now),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .offset(x = CHANNEL_CELL_WIDTH + x(now) - NOW_PILL_WIDTH / 2 + 1.dp)
                    .width(NOW_PILL_WIDTH)
                    .background(IptvPalette.AccentStrong, RoundedCornerShape(999.dp))
                    .padding(vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun GuideRow(
    channel: Channel,
    number: Int?,
    programmes: List<ProgrammeEntity>,
    now: Long,
    fromMs: Long,
    toMs: Long,
    x: (Long) -> Dp,
    timelineWidth: Dp,
    firstFocus: FocusRequester?,
    onPlay: () -> Unit,
    onPast: (ProgrammeEntity) -> Unit,
    onFuture: (ProgrammeEntity) -> Unit,
    reminderKeys: Set<String>,
    onFocused: (ProgrammeEntity?) -> Unit,
) {
    Row(modifier = Modifier.height(ROW_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier.width(CHANNEL_CELL_WIDTH).padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = number?.toString().orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = IptvPalette.TextTertiary,
                maxLines = 1,
                modifier = Modifier.width(34.dp),
            )
            ChannelLogo(
                name = channel.name,
                url = channel.logoUrl,
                textStyle = MaterialTheme.typography.labelMedium,
                modifier = Modifier.width(44.dp).height(28.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = channel.name,
                style = MaterialTheme.typography.labelLarge,
                color = IptvPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(modifier = Modifier.width(timelineWidth).fillMaxHeight()) {
            val visible = programmes.filter { it.stopMs > fromMs && it.startMs < toMs }
            if (visible.isEmpty()) {
                GuideCell(
                    title = stringResource(R.string.guide_no_data),
                    live = true,
                    modifier = Modifier
                        .width(timelineWidth)
                        .onFocusChanged { if (it.isFocused) onFocused(null) }
                        .then(if (firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier),
                    onClick = onPlay,
                )
            } else {
                val liveIndex = visible.indexOfFirst { it.startMs <= now && it.stopMs > now }
                visible.forEachIndexed { i, p ->
                    val start = maxOf(p.startMs, fromMs)
                    val end = minOf(p.stopMs, toMs)
                    val live = p.startMs <= now && p.stopMs > now
                    val past = p.stopMs <= now
                    val replayable = past && Catchup.isAvailable(channel, p.startMs, p.stopMs, now)
                    val takesFirstFocus = firstFocus != null && i == (if (liveIndex >= 0) liveIndex else 0)
                    val reminded = GuideViewModel.reminderKey(channel.id, p.startMs) in reminderKeys
                    val width = (x(end) - x(start) - 2.dp).coerceAtLeast(8.dp)
                    GuideCell(
                        // Too narrow to read; the panel above names the focused programme.
                        title = if (width < MIN_TITLE_WIDTH) "" else p.title,
                        time = if (width < MIN_TITLE_WIDTH) "" else clockTime(p.startMs),
                        icon = when {
                            replayable -> Icons.Filled.Replay
                            reminded -> Icons.Filled.NotificationsActive
                            else -> null
                        },
                        live = live,
                        elapsed = if (live) ((now - start).toFloat() / (end - start).coerceAtLeast(1L)).coerceIn(0f, 1f) else 0f,
                        dimmed = past && !replayable,
                        modifier = Modifier
                            .offset(x = x(start))
                            .width(width)
                            .onFocusChanged { if (it.isFocused) onFocused(p) }
                            .then(if (takesFirstFocus) Modifier.focusRequester(firstFocus!!) else Modifier),
                        onClick = {
                            when {
                                live -> onPlay()
                                past -> onPast(p)
                                else -> onFuture(p)
                            }
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GuideCell(
    title: String,
    live: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    dimmed: Boolean = false,
    time: String = "",
    icon: ImageVector? = null,
    elapsed: Float = 0f,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(6.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (live) IptvPalette.SurfaceElevated else IptvPalette.SurfaceLift,
            contentColor = when {
                live -> IptvPalette.TextPrimary
                dimmed -> IptvPalette.TextTertiary
                else -> IptvPalette.TextSecondary
            },
            focusedContainerColor = FocusStyle.Fill,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .fillMaxHeight()
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, focusedScale = 1f),
    ) {
        if (elapsed > 0f) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(elapsed).background(IptvPalette.Accent.copy(alpha = 0.16f)))
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (time.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        Icon(icon, contentDescription = null, tint = IptvPalette.AccentSoft, modifier = Modifier.width(12.dp).height(12.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = time,
                        style = MaterialTheme.typography.labelSmall,
                        color = IptvPalette.TextTertiary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

private val MIN_TITLE_WIDTH = 44.dp
private val CHANNEL_CELL_WIDTH = 210.dp
private val ROW_HEIGHT = 48.dp
private val RULER_HEIGHT = 20.dp
private val INFO_HEIGHT = 74.dp
private val NOW_PILL_WIDTH = 40.dp
private const val RULER_CLEARANCE_MS = 18 * 60_000L
