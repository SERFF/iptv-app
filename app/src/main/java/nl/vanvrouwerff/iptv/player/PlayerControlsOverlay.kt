package nl.vanvrouwerff.iptv.player

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.List
import nl.vanvrouwerff.iptv.ui.components.clockTime
import nl.vanvrouwerff.iptv.data.Durations
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.R
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.ui.components.ButtonTone
import nl.vanvrouwerff.iptv.ui.components.Motion
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

/** What the playback controls show about the current item. */
data class ControlsUi(
    val title: String,
    /** "S2:A5 · Episode title" for series, group/category for others. */
    val subtitle: String?,
    val isLive: Boolean,
    val hasNextEpisode: Boolean,
    val hasPreviousChannel: Boolean = false,
    val canStartOver: Boolean = false,
    val isFavorite: Boolean = false,
    /** Channel, programme and what follows; live TV only. */
    val live: BannerInfo? = null,
    /** Where a held seek key is heading; null when nobody is seeking. */
    val seekTargetMs: Long? = null,
    /** Bumped by the activity to pull focus back to the timebar (e.g. after a seek key). */
    val focusToken: Int,
)

/**
 * App-styled playback controls replacing Media3's default controller: title, a focusable
 * timebar (◀▶ seek, OK play/pause), elapsed and remaining time, and quick actions.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlayerControlsOverlay(
    ui: ControlsUi,
    playerProvider: () -> ExoPlayer?,
    onPlayPause: () -> Unit,
    behindLiveMs: () -> Long,
    onGoLive: () -> Unit,
    onSeekBy: (deltaMs: Long) -> Unit,
    onOpenTracks: () -> Unit,
    onFromStart: () -> Unit,
    onNextEpisode: () -> Unit,
    onPreviousChannel: () -> Unit,
    onStartOver: () -> Unit,
    onOpenChannelList: () -> Unit,
    onToggleFavorite: () -> Unit,
    onInteraction: () -> Unit,
) {
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(true) }
    // Whole seconds, so the screen isn't drawn anew for nothing.
    var behindSecs by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    val seekTarget by rememberUpdatedState(ui.seekTargetMs)
    LaunchedEffect(ui.seekTargetMs) { ui.seekTargetMs?.let { positionMs = it } }
    LaunchedEffect(Unit) {
        while (true) {
            playerProvider()?.let { p ->
                positionMs = seekTarget ?: p.currentPosition.coerceAtLeast(0L)
                durationMs = p.duration.takeIf { it > 0 } ?: 0L
                bufferedMs = p.bufferedPosition.coerceAtLeast(0L)
                // Intent, not state: the button must not flip to "Afspelen" while buffering.
                playing = p.playWhenReady
                behindSecs = (behindLiveMs() / 1000).takeIf { it >= BEHIND_LIVE_SECS } ?: 0L
                speed = p.playbackParameters.speed.coerceAtLeast(0.1f)
            }
            kotlinx.coroutines.delay(POLL_MS)
        }
    }

    val timebarFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(ui.focusToken) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching {
            if (ui.isLive || durationMs <= 0L) playFocus.requestFocus() else timebarFocus.requestFocus()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.55f),
                    0.25f to Color.Transparent,
                    0.6f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.85f),
                ),
            ),
    ) {
        if (ui.live != null) InfoBanner(ui.live, Modifier.align(Alignment.TopStart))
        else Column(modifier = Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 32.dp, end = 200.dp)) {
            Text(
                text = ui.title,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ui.subtitle?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = IptvPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 48.dp, vertical = 28.dp)
                .onPreviewKeyEvent { onInteraction(); false },
        ) {
            if (!ui.isLive && durationMs > 0L) {
                Timebar(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    bufferedMs = bufferedMs,
                    modifier = Modifier.focusRequester(timebarFocus),
                    onPlayPause = onPlayPause,
                    onSeekBy = onSeekBy,
                )
                Spacer(Modifier.height(8.dp))
                Row {
                    Text(
                        text = "${formatClock(positionMs)} / ${formatClock(durationMs)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                    )
                    Spacer(Modifier.weight(1f))
                    val leftMs = ((durationMs - positionMs) / speed).toLong()
                    Text(
                        text = stringResource(
                            R.string.player_remaining,
                            Durations.label(durationMs - positionMs),
                            clockTime(System.currentTimeMillis() + leftMs),
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = IptvPalette.TextSecondary,
                    )
                }
                Spacer(Modifier.height(14.dp))
            } else if (ui.isLive) {
                Text(
                    text = if (behindSecs == 0L) stringResource(R.string.player_live) else stringResource(R.string.player_behind_live, formatClock(behindSecs * 1000)),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (behindSecs == 0L) IptvPalette.Accent else Color.White,
                )
                Spacer(Modifier.height(12.dp))
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ControlButton(
                    icon = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    label = stringResource(if (playing) R.string.player_pause else R.string.player_play),
                    onClick = onPlayPause,
                    modifier = Modifier.focusRequester(playFocus),
                )
                if (ui.isLive && behindSecs > 0L) {
                    ControlButton(
                        icon = Icons.Filled.SkipNext,
                        label = stringResource(R.string.player_go_live),
                        onClick = onGoLive,
                    )
                }
                if (ui.isLive) {
                    ControlButton(
                        icon = Icons.AutoMirrored.Filled.List,
                        label = stringResource(R.string.player_channel_list),
                        onClick = onOpenChannelList,
                    )
                } else {
                    ControlButton(
                        icon = Icons.Filled.Subtitles,
                        label = stringResource(R.string.player_tracks),
                        onClick = onOpenTracks,
                    )
                }
                if (!ui.isLive) {
                    ControlButton(
                        icon = Icons.Filled.Replay,
                        label = stringResource(R.string.detail_play_from_start),
                        onClick = onFromStart,
                    )
                }
                if (ui.canStartOver) {
                    ControlButton(
                        icon = Icons.Filled.Replay,
                        label = stringResource(R.string.player_start_over),
                        onClick = onStartOver,
                    )
                }
                if (ui.hasPreviousChannel) {
                    ControlButton(
                        icon = Icons.Filled.SwapHoriz,
                        label = stringResource(R.string.player_previous_channel),
                        onClick = onPreviousChannel,
                    )
                }
                if (ui.isLive) {
                    ControlButton(
                        icon = if (ui.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        label = stringResource(if (ui.isFavorite) R.string.player_favorite_on else R.string.player_favorite_off),
                        onClick = onToggleFavorite,
                    )
                    ControlButton(
                        icon = Icons.Filled.Subtitles,
                        label = stringResource(R.string.player_options),
                        onClick = onOpenTracks,
                    )
                }
                if (ui.hasNextEpisode) {
                    ControlButton(
                        icon = Icons.Filled.SkipNext,
                        label = stringResource(R.string.player_next_episode),
                        onClick = onNextEpisode,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(if (ui.isLive) R.string.player_controls_hint_live else R.string.player_controls_hint),
                style = MaterialTheme.typography.labelMedium,
                color = IptvPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Timebar(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    modifier: Modifier,
    onPlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onPlayPause,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action != android.view.KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                val repeat = event.nativeKeyEvent.repeatCount
                when (event.nativeKeyEvent.keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { onSeekBy(-seekStepMs(repeat)); true }
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { onSeekBy(seekStepMs(repeat)); true }
                    else -> false
                }
            },
    ) {
        val fraction = animateFloatAsState(
            targetValue = (positionMs.toFloat() / durationMs).coerceIn(0f, 1f),
            animationSpec = tween(Motion.QUICK),
            label = "position",
        )
        val buffered = (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f)
        val grow = animateFloatAsState(if (focused) 1f else 0f, tween(Motion.QUICK), label = "timebar-focus")
        Canvas(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(28.dp)) {
            val thickness = (4.dp + 3.dp * grow.value).toPx()
            val y = size.height / 2
            fun line(color: Color, to: Float) {
                if (to <= 0f) return
                drawLine(color, Offset(0f, y), Offset(size.width * to, y), thickness, StrokeCap.Round)
            }
            line(Color.White.copy(alpha = 0.25f), 1f)
            line(Color.White.copy(alpha = 0.35f), buffered)
            line(IptvPalette.Accent, fraction.value)
            val knob = Offset(size.width * fraction.value, y)
            drawCircle(IptvPalette.Accent, radius = (5.dp + 1.dp * grow.value).toPx(), center = knob)
            if (grow.value > 0f) {
                drawCircle(Color.White, radius = (10.dp * grow.value).toPx(), center = knob)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ControlButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppButton(text = label, icon = icon, onClick = onClick, modifier = modifier, tone = ButtonTone.OnMedia)
}

/** 10 s per press, accelerating to 30 s and 60 s while the key is held. */
internal fun seekStepMs(repeatCount: Int): Long = when {
    repeatCount < 5 -> 10_000L
    repeatCount < 15 -> 30_000L
    else -> 60_000L
}

internal fun formatClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private const val POLL_MS = 500L
/** A shorter delay is not worth mentioning: a live stream is never exactly live. */
private const val BEHIND_LIVE_SECS = 5L
