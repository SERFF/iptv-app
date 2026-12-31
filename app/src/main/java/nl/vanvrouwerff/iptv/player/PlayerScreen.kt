package nl.vanvrouwerff.iptv.player

import androidx.compose.material.icons.filled.PlayArrow
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.ui.components.rememberClock
import nl.vanvrouwerff.iptv.data.DisplayNames
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import nl.vanvrouwerff.iptv.ui.components.PivotColumn
import androidx.compose.foundation.lazy.items
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import nl.vanvrouwerff.iptv.R
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.style.TextAlign
import androidx.tv.material3.Icon
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.ui.components.ButtonTone
import nl.vanvrouwerff.iptv.ui.components.Motion
import nl.vanvrouwerff.iptv.ui.components.rememberLastNonNull
import nl.vanvrouwerff.iptv.ui.theme.FocusStyle
import nl.vanvrouwerff.iptv.ui.theme.tvFocus
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

@OptIn(UnstableApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun PlayerScreen(
    playerProvider: () -> ExoPlayer?,
    aspectMode: AspectMode,
    banner: BannerInfo?,
    numericInput: String,
    unknownNumber: Int? = null,
    buffering: Boolean,
    reconnecting: Boolean,
    errorState: ErrorState?,
    tracksOverlayVisible: Boolean,
    tracksSnapshot: TracksSnapshot,
    controllerVisible: Boolean,
    subtitleDelayMs: Long,
    displayedCues: List<Cue>,
    statsOverlayVisible: Boolean,
    statsSnapshot: StatsSnapshot?,
    nextEpisode: NextEpisodeInfo?,
    isSeriesEpisode: Boolean = false,
    currentItemId: String? = null,
    channelList: ChannelListUi? = null,
    controls: ControlsUi? = null,
    onPlayPause: () -> Unit = {},
    behindLiveMs: () -> Long = { 0L },
    onGoLive: () -> Unit = {},
    onSeekBy: (Long) -> Unit = {},
    onOpenTracks: () -> Unit = {},
    onFromStart: () -> Unit = {},
    onNextEpisode: () -> Unit = {},
    onPreviousChannel: () -> Unit = {},
    onStartOver: () -> Unit = {},
    onOpenChannelList: () -> Unit = {},
    onToggleFavorite: () -> Unit = {},
    onControlsInteraction: () -> Unit = {},
    onSelectChannelGroup: (Int) -> Unit = {},
    onZapFromList: (ChannelGroup, nl.vanvrouwerff.iptv.data.Channel) -> Unit = { _, _ -> },
    onPlayerViewReady: (PlayerView) -> Unit,
    onSelectAspect: (AspectMode) -> Unit,
    onSelectAudio: (trackIndex: Int, groupIndex: Int) -> Unit,
    onSelectSubtitle: (trackIndex: Int?, groupIndex: Int?) -> Unit,
    onChangeSubtitleDelay: (Long) -> Unit,
    sleepRemainingMs: Long = 0L,
    /** The running choice from [SleepTimer.CHOICES_MINUTES], or [SleepTimer.AFTER_EPISODE]. */
    sleepChoice: Int = 0,
    onSelectSleep: (minutes: Int) -> Unit = {},
    /** Null for live TV, which has no speed to choose. */
    speed: Float? = null,
    onSelectSpeed: (Float) -> Unit = {},
    onRetryStream: () -> Unit,
    onAlternative: (Channel) -> Unit,
    onSkipError: () -> Unit,
    onExitOnError: () -> Unit,
    onPlayNextEpisodeNow: () -> Unit,
    onCancelNextEpisode: () -> Unit,
) {
    var playerViewHandle by remember { mutableStateOf<PlayerView?>(null) }
    // Kept after they are cleared, so each overlay fades out with its content still in it.
    val shownBanner = rememberLastNonNull(banner)
    val shownStats = rememberLastNonNull(statsSnapshot)
    val shownControls = rememberLastNonNull(controls)
    val shownChannelList = rememberLastNonNull(channelList)
    val shownError = rememberLastNonNull(errorState)
    val shownNextEpisode = rememberLastNonNull(nextEpisode)
    val shownNumber = rememberLastNonNull(numericInput.ifEmpty { unknownNumber?.toString() })
    val shownNumberUnknown = rememberLastNonNull(
        if (numericInput.isNotEmpty()) false else unknownNumber?.let { true },
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    // Our own Compose controls (PlayerControlsOverlay) replace Media3's.
                    useController = false
                    // So does our own loading indicator.
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    // We render subtitles ourselves (see the SubtitleView below) so we can
                    // apply a user-controlled delay. Hide Media3's internal SubtitleView so
                    // cues aren't drawn twice.
                    subtitleView?.visibility = android.view.View.INVISIBLE
                    // Focusable so it can receive D-pad events directed at the controller
                    // (seek, pause, etc). We don't request focus immediately — the Activity
                    // forwards the first OK press, which in turn focuses a controller button.
                    isFocusable = true
                    isFocusableInTouchMode = true
                    // Android would lay a light veil over the picture while this has focus.
                    defaultFocusHighlightEnabled = false
                    descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    resizeMode = aspectResizeMode(aspectMode)
                    player = playerProvider()
                    playerViewHandle = this
                    onPlayerViewReady(this)
                }
            },
            update = { view ->
                view.resizeMode = aspectResizeMode(aspectMode)
                if (view.player == null) view.player = playerProvider()
                // When a Compose overlay panel opens, release focus from the PlayerView so
                // the panel's first focusable Surface can grab it — otherwise D-pad input
                // keeps hitting the Activity's onKeyDown and never reaches the panel.
                val panelOpen = tracksOverlayVisible || channelList != null || controls != null ||
                    errorState != null || nextEpisode != null
                view.isFocusable = !panelOpen
                view.isFocusableInTouchMode = !panelOpen
                view.descendantFocusability = if (panelOpen) {
                    ViewGroup.FOCUS_BLOCK_DESCENDANTS
                } else {
                    ViewGroup.FOCUS_AFTER_DESCENDANTS
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Our own subtitle layer — the same Media3 SubtitleView used internally by
        // PlayerView, but fed with our delayed cue stream instead. Uses the user's default
        // captioning style so the appearance matches the OS preferences.
        AndroidView(
            factory = { ctx ->
                SubtitleView(ctx).apply {
                    setUserDefaultStyle()
                    setUserDefaultTextSize()
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            update = { view -> view.setCues(displayedCues) },
            modifier = Modifier.fillMaxSize(),
        )

        // Top-left: channel info banner.
        AnimatedVisibility(
            visible = banner != null && channelList == null && controls == null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 3 },
            exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { -it / 3 },
            modifier = Modifier.align(Alignment.TopStart),
        ) {
            shownBanner?.let { InfoBanner(it) }
        }

        // Top-right clock — shown whenever any chrome is up (controller or banner) and no
        // other TopEnd overlay is active, to avoid double-stacking. The Formuler home has
        // no clock; at live-TV "is my show ending soon?" it's genuinely useful.
        val clockVisible =
            (controllerVisible || banner != null) &&
                numericInput.isEmpty() && unknownNumber == null &&
                !statsOverlayVisible &&
                !tracksOverlayVisible
        AnimatedVisibility(
            visible = clockVisible,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.TopEnd),
        ) {
            ClockOverlay()
        }

        // Stats overlay — top-right under the numeric OSD when visible.
        AnimatedVisibility(
            visible = statsOverlayVisible && statsSnapshot != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.TopEnd),
        ) {
            shownStats?.let { StatsOverlay(it) }
        }

        // Playback controls (VOD: timebar + actions, live: actions).
        AnimatedVisibility(
            visible = controls != null,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(220)),
            modifier = Modifier.fillMaxSize(),
        ) {
            shownControls?.let { ui ->
                PlayerControlsOverlay(
                    ui = ui,
                    playerProvider = playerProvider,
                    onPlayPause = onPlayPause,
                    behindLiveMs = behindLiveMs,
                    onGoLive = onGoLive,
                    onSeekBy = onSeekBy,
                    onOpenTracks = onOpenTracks,
                    onFromStart = onFromStart,
                    onNextEpisode = onNextEpisode,
                    onPreviousChannel = onPreviousChannel,
                    onStartOver = onStartOver,
                    onOpenChannelList = onOpenChannelList,
                    onToggleFavorite = onToggleFavorite,
                    onInteraction = onControlsInteraction,
                )
            }
        }

        // Live-TV channel list — left-hand side, full height.
        AnimatedVisibility(
            visible = channelList != null,
            enter = fadeIn(tween(Motion.QUICK)) + slideInHorizontally(tween(Motion.STANDARD, easing = Motion.Enter)) { -it / 3 },
            exit = fadeOut(tween(Motion.QUICK)) + slideOutHorizontally(tween(Motion.STANDARD)) { -it / 3 },
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            shownChannelList?.let { ui ->
                ChannelListOverlay(
                    groups = ui.groups,
                    groupIndex = ui.groupIndex,
                    currentChannelId = ui.currentChannelId,
                    nowByChannelId = ui.nowByChannelId,
                    channelNumberOf = ui.channelNumberOf,
                    onSelectGroup = onSelectChannelGroup,
                    onZap = onZapFromList,
                )
            }
        }

        // Tracks panel — right-hand side, vertically centred.
        AnimatedVisibility(
            visible = tracksOverlayVisible,
            enter = fadeIn(tween(Motion.QUICK)) + slideInHorizontally(tween(Motion.STANDARD, easing = Motion.Enter)) { it / 3 },
            exit = fadeOut(tween(Motion.QUICK)) + slideOutHorizontally(tween(Motion.STANDARD)) { it / 3 },
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            TracksOverlay(
                snapshot = tracksSnapshot,
                aspectMode = aspectMode,
                subtitleDelayMs = subtitleDelayMs,
                onSelectAudio = onSelectAudio,
                onSelectSubtitle = onSelectSubtitle,
                onSelectAspect = onSelectAspect,
                onChangeSubtitleDelay = onChangeSubtitleDelay,
                sleepRemainingMs = sleepRemainingMs,
                sleepChoice = sleepChoice,
                isSeriesEpisode = isSeriesEpisode,
                onSelectSleep = onSelectSleep,
                speed = speed,
                onSelectSpeed = onSelectSpeed,
            )
        }

        AnimatedVisibility(
            visible = sleepRemainingMs in 1..SleepTimer.NOTICE_MS,
            enter = fadeIn(tween(Motion.STANDARD)) + slideInVertically(tween(Motion.STANDARD, easing = Motion.Enter)) { -it },
            exit = fadeOut(tween(Motion.QUICK)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Text(
                text = stringResource(R.string.player_sleep_soon, (sleepRemainingMs / 1000).toInt()),
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                modifier = Modifier
                    .padding(top = 28.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(IptvPalette.BackgroundDeep.copy(alpha = 0.9f))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }

        // Waiting for the stream. Appears with a delay: a quick zap shouldn't flash a spinner.
        AnimatedVisibility(
            visible = (buffering || reconnecting) && errorState == null,
            enter = fadeIn(tween(Motion.STANDARD, delayMillis = 450)),
            exit = fadeOut(tween(Motion.QUICK)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            LoadingIndicator(reconnecting)
        }

        // Error overlay eats the full screen and grabs focus so the user can recover.
        AnimatedVisibility(
            visible = errorState != null,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(220)),
            modifier = Modifier.fillMaxSize(),
        ) {
            shownError?.let {
                ErrorOverlay(
                    state = it,
                    onAlternative = onAlternative,
                    onRetry = onRetryStream,
                    onSkip = onSkipError,
                    onExit = onExitOnError,
                )
            }
        }

        // Numeric channel input OSD, top-right. After the error screen, so it shows on top of it.
        AnimatedVisibility(
            visible = numericInput.isNotEmpty() || unknownNumber != null,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.TopEnd),
        ) {
            NumericOsd(shownNumber.orEmpty(), unknown = shownNumberUnknown == true)
        }

        // "Volgende aflevering" countdown overlay — bottom-right when the current series
        // episode is about to end and the queue has another episode waiting. Does not
        // block focus (keeps it on the player controller) so the user can still scrub.
        // Above the timebar while the controls are up, so neither hides the other.
        val nextEpisodeLift by animateDpAsState(
            if (controls != null) 116.dp else 0.dp,
            tween(Motion.STANDARD, easing = Motion.Enter),
            label = "nextEpisodeLift",
        )
        AnimatedVisibility(
            visible = nextEpisode != null && errorState == null,
            enter = fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 4 },
            exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { it / 4 },
            modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = nextEpisodeLift),
        ) {
            shownNextEpisode?.let {
                NextEpisodeOverlay(
                    info = it,
                    onPlayNow = onPlayNextEpisodeNow,
                    onCancel = onCancelNextEpisode,
                )
            }
        }

        // Skip Intro — pure time-heuristic: offered at the start of any series episode and
        // gone after SKIP_INTRO_OFFER_MS, so it doesn't sit over the picture (and hold the
        // D-pad focus) for a minute and a half.
        // Keyed on the playing item so the position poll and "dismissed" flag reset when
        // the player auto-advances to the next episode.
        key(currentItemId) {
            SkipIntroOverlay(
                playerProvider = playerProvider,
                isSeriesEpisode = isSeriesEpisode,
                suppressed = errorState != null || nextEpisode != null || controls != null || tracksOverlayVisible,
                onHidden = { playerViewHandle?.requestFocus() },
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SkipIntroOverlay(
    playerProvider: () -> ExoPlayer?,
    isSeriesEpisode: Boolean,
    suppressed: Boolean,
    onHidden: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!isSeriesEpisode) return

    var positionMs by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            positionMs = playerProvider()?.currentPosition ?: 0L
            if (positionMs >= SKIP_INTRO_WINDOW_MS) break
            kotlinx.coroutines.delay(500L)
        }
    }
    var manuallyDismissed by remember { mutableStateOf(false) }
    val started = positionMs > 0L
    LaunchedEffect(started) {
        if (started) {
            kotlinx.coroutines.delay(SKIP_INTRO_OFFER_MS)
            manuallyDismissed = true
        }
    }

    val visible = !suppressed &&
        !manuallyDismissed &&
        positionMs in 1L until SKIP_INTRO_WINDOW_MS
    val skipFocus = remember { FocusRequester() }
    var wasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            wasVisible = true
            kotlinx.coroutines.delay(300)
            runCatching { skipFocus.requestFocus() }
        } else if (wasVisible) {
            wasVisible = false
            if (!suppressed) onHidden()
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(240)),
        exit = fadeOut(tween(220)),
        modifier = modifier.padding(end = 48.dp, bottom = 110.dp),
    ) {
        AppButton(
            text = stringResource(R.string.player_skip_intro),
            icon = Icons.Filled.FastForward,
            tone = ButtonTone.OnMedia,
            onClick = {
                playerProvider()?.seekTo(SKIP_INTRO_WINDOW_MS)
                manuallyDismissed = true
            },
            modifier = Modifier.focusRequester(skipFocus),
        )
    }
}

private const val SKIP_INTRO_WINDOW_MS: Long = 90_000L
private const val SKIP_INTRO_OFFER_MS: Long = 12_000L

@Composable
private fun LoadingIndicator(reconnecting: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(
            modifier = Modifier.size(52.dp),
            color = Color.White,
            trackColor = Color.White.copy(alpha = 0.18f),
            strokeWidth = 4.dp,
        )
        if (reconnecting) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.player_reconnecting),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                modifier = Modifier
                    .background(IptvPalette.BackgroundDeep.copy(alpha = 0.8f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NextEpisodeOverlay(
    info: NextEpisodeInfo,
    onPlayNow: () -> Unit,
    onCancel: () -> Unit,
) {
    // Single focus target on the Play-now button. We request focus once when the overlay
    // mounts so pressing OK advances immediately without the user having to navigate.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(
        modifier = Modifier
            .padding(horizontal = 48.dp, vertical = 48.dp)
            .width(360.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(IptvPalette.BackgroundDeep.copy(alpha = 0.92f))
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.player_next_episode_title).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                color = IptvPalette.Accent,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
            ),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = info.nextName,
            style = MaterialTheme.typography.titleMedium.copy(
                color = IptvPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        val countdown = animateFloatAsState(
            targetValue = (info.secondsRemaining * 1000f / PlayerActivity.NEXT_EPISODE_WINDOW_MS).coerceIn(0f, 1f),
            animationSpec = tween(1_000, easing = LinearEasing),
            label = "next-episode",
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.2f))
                .drawBehind { drawRect(IptvPalette.Accent, size = size.copy(width = size.width * countdown.value)) },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.player_next_episode_in, info.secondsRemaining),
            style = MaterialTheme.typography.labelMedium.copy(
                color = IptvPalette.TextSecondary,
            ),
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(
                text = stringResource(R.string.player_next_episode_now),
                onClick = onPlayNow,
                tone = ButtonTone.Primary,
                modifier = Modifier.focusRequester(focus),
            )
            AppButton(text = stringResource(R.string.player_next_episode_cancel), onClick = onCancel)
        }
    }
}

@OptIn(UnstableApi::class)
private fun aspectResizeMode(mode: AspectMode): Int = when (mode) {
    AspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    AspectMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    AspectMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
}

@Composable
internal fun InfoBanner(banner: BannerInfo, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .padding(horizontal = 48.dp, vertical = 32.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(IptvPalette.BackgroundDeep.copy(alpha = 0.88f))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (banner.channel.logoUrl != null) {
            AsyncImage(
                model = banner.channel.logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(width = 84.dp, height = 56.dp),
            )
            Spacer(Modifier.width(16.dp))
        }
        Column(modifier = Modifier.width(380.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Numbers belong to channels; on a film "001" means nothing.
                banner.channelNumber?.takeIf { banner.channel.type == ContentType.TV }?.let { n ->
                    Text(
                        text = n.toString(),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = IptvPalette.AccentSoft,
                        modifier = Modifier.padding(end = 10.dp),
                    )
                }
                Text(
                    text = banner.channel.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = IptvPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val now = banner.now
            if (now != null) {
                Spacer(Modifier.height(4.dp))
                Row {
                    Text(
                        text = now.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = IptvPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "${formatTime(now.startMs)} – ${formatTime(now.stopMs)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = IptvPalette.TextSecondary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                val fraction = remember(now) {
                    val span = (now.stopMs - now.startMs).coerceAtLeast(1L)
                    ((System.currentTimeMillis() - now.startMs).toFloat() / span).coerceIn(0f, 1f)
                }
                ProgressLine(fraction)
            } else {
                banner.channel.groupTitle?.let(DisplayNames::category)?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelLarge,
                        color = IptvPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            banner.next?.let { next ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.player_banner_next_at, formatTime(next.startMs), next.title),
                    style = MaterialTheme.typography.labelLarge,
                    color = IptvPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Thin progress line, filled from the left on first show. */
@Composable
internal fun ProgressLine(fraction: Float, modifier: Modifier = Modifier) {
    val grow = remember { Animatable(0f) }
    LaunchedEffect(fraction) { grow.animateTo(fraction, tween(Motion.SLOW, easing = Motion.Enter)) }
    Box(
        modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.18f))
            .drawBehind { drawRect(IptvPalette.Accent, size = size.copy(width = size.width * grow.value)) },
    )
}

private fun formatTime(ms: Long): String =
    java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))

@Composable
private fun ClockOverlay() {
    val time = rememberClock()
    Box(
        modifier = Modifier
            .padding(horizontal = 48.dp, vertical = 32.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(IptvPalette.BackgroundDeep.copy(alpha = 0.7f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = time.value,
            style = MaterialTheme.typography.labelLarge.copy(
                color = IptvPalette.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
            ),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NumericOsd(input: String, unknown: Boolean) {
    Column(
        modifier = Modifier
            .padding(horizontal = 48.dp, vertical = 32.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(IptvPalette.BackgroundDeep.copy(alpha = 0.88f))
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.End,
    ) {
        Text(
            text = stringResource(R.string.player_ch_input, input),
            style = MaterialTheme.typography.titleLarge.copy(
                color = IptvPalette.TextPrimary,
                fontWeight = FontWeight.Black,
                letterSpacing = 4.sp,
            ),
        )
        Text(
            text = stringResource(if (unknown) R.string.player_ch_unknown else R.string.player_ch_input_hint),
            style = MaterialTheme.typography.labelSmall.copy(color = IptvPalette.TextTertiary),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StatsOverlay(snapshot: StatsSnapshot) {
    Column(
        modifier = Modifier
            .padding(horizontal = 48.dp, vertical = 32.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(IptvPalette.BackgroundDeep.copy(alpha = 0.82f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = stringResource(R.string.player_stats_title).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                color = IptvPalette.Accent,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
            ),
        )
        Spacer(Modifier.height(6.dp))
        StatsLine(stringResource(R.string.player_stats_resolution, snapshot.resolution))
        StatsLine(stringResource(R.string.player_stats_bitrate, snapshot.bitrate))
        StatsLine(stringResource(R.string.player_stats_codec, snapshot.codec))
        StatsLine(
            stringResource(
                R.string.player_stats_buffer,
                "${(snapshot.bufferMs / 1000).coerceAtLeast(0)}s",
            ),
        )
        StatsLine(stringResource(R.string.player_stats_dropped, snapshot.droppedFrames))
    }
}

@Composable
private fun StatsLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(color = IptvPalette.TextSecondary),
    )
}

@OptIn(UnstableApi::class, ExperimentalTvMaterial3Api::class)
@Composable
private fun TracksOverlay(
    snapshot: TracksSnapshot,
    aspectMode: AspectMode,
    subtitleDelayMs: Long,
    onSelectAudio: (trackIndex: Int, groupIndex: Int) -> Unit,
    onSelectSubtitle: (trackIndex: Int?, groupIndex: Int?) -> Unit,
    onSelectAspect: (AspectMode) -> Unit,
    onChangeSubtitleDelay: (Long) -> Unit,
    sleepRemainingMs: Long,
    sleepChoice: Int,
    isSeriesEpisode: Boolean,
    onSelectSleep: (Int) -> Unit,
    speed: Float?,
    onSelectSpeed: (Float) -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // Pull focus into the panel as soon as it appears; without this DPAD events
        // never reach the subtitle / audio rows — they fall through to the Activity.
        androidx.compose.runtime.withFrameNanos { }
        runCatching { firstFocus.requestFocus() }
    }
    val audioRows = remember(snapshot) {
        snapshot.audioGroups.flatMapIndexed { gi, group ->
            group.formats.mapIndexed { ti, fmt ->
                TrackRowData(
                    key = "a-$gi-$ti",
                    label = trackName(fmt.language, fmt.label),
                    sublabel = listOfNotNull(codecName(fmt.sampleMimeType), channelLayout(fmt.channelCount)).joinToString(" · "),
                    selected = group.selectedIndex == ti,
                    onClick = { onSelectAudio(ti, gi) },
                )
            }
        }
    }
    val subtitleRows = remember(snapshot) {
        snapshot.subtitleGroups.flatMapIndexed { gi, group ->
            group.formats.mapIndexed { ti, fmt ->
                TrackRowData(
                    key = "s-$gi-$ti",
                    label = trackName(fmt.language, fmt.label),
                    sublabel = fmt.label?.takeIf { fmt.language != null }.orEmpty(),
                    selected = group.selectedIndex == ti,
                    onClick = { onSelectSubtitle(ti, gi) },
                )
            }
        }
    }
    // One scrolling list: separate fixed-height lists pushed the delay slider off a 540dp screen.
    PivotColumn(
        modifier = Modifier
            .width(400.dp)
            .fillMaxHeight()
            .background(IptvPalette.BackgroundDeep.copy(alpha = 0.94f)),
        contentPadding = PaddingValues(start = 24.dp, end = 32.dp, top = 28.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(key = "h-sub") { PanelHeading(stringResource(R.string.player_subtitle_title), first = true) }
        item(key = "s-off") {
            TrackRow(
                TrackRowData(
                    key = "s-off",
                    label = stringResource(R.string.player_subtitle_off),
                    sublabel = if (subtitleRows.isEmpty()) stringResource(R.string.player_subtitle_empty) else "",
                    selected = !snapshot.subtitlesEnabled,
                    onClick = { onSelectSubtitle(null, null) },
                ),
                modifier = Modifier.focusRequester(firstFocus),
            )
        }
        items(subtitleRows, key = { it.key }) { TrackRow(it) }
        if (subtitleRows.isNotEmpty()) {
            item(key = "s-delay") { SubtitleDelaySlider(valueMs = subtitleDelayMs, onChange = onChangeSubtitleDelay) }
        }
        item(key = "h-audio") { PanelHeading(stringResource(R.string.player_audio_title)) }
        if (audioRows.isEmpty()) {
            item(key = "a-none") { EmptyTrackHint(stringResource(R.string.player_audio_empty)) }
        } else {
            items(audioRows, key = { it.key }) { TrackRow(it) }
        }
        item(key = "h-aspect") { PanelHeading(stringResource(R.string.player_aspect_title)) }
        item(key = "aspect") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    R.string.player_aspect_fit to AspectMode.FIT,
                    R.string.player_aspect_fill to AspectMode.FILL,
                    R.string.player_aspect_zoom to AspectMode.ZOOM,
                ).forEach { (label, mode) ->
                    PanelChip(stringResource(label), selected = mode == aspectMode) { onSelectAspect(mode) }
                }
            }
        }
        if (speed != null) {
            item(key = "h-speed") { PanelHeading(stringResource(R.string.player_speed_title)) }
            item(key = "speed") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SPEEDS.forEach { value ->
                        PanelChip("${value.toString().removeSuffix(".0").replace('.', ',')}×", selected = value == speed) { onSelectSpeed(value) }
                    }
                }
            }
        }
        item(key = "h-sleep") {
            val minutes = SleepTimer.minutesLeft(sleepRemainingMs)
            PanelHeading(
                if (sleepChoice == SleepTimer.AFTER_EPISODE) stringResource(R.string.player_sleep_after_episode_title)
                else if (minutes == 0) stringResource(R.string.player_sleep_title)
                else stringResource(R.string.player_sleep_remaining, stringResource(R.string.player_sleep_minutes, minutes)),
            )
        }
        item(key = "sleep") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SleepTimer.CHOICES_MINUTES.forEach { minutes ->
                        PanelChip(
                            text = if (minutes == 0) stringResource(R.string.player_sleep_off) else stringResource(R.string.player_sleep_minutes, minutes),
                            selected = minutes == sleepChoice,
                        ) { onSelectSleep(minutes) }
                    }
                }
                if (isSeriesEpisode) {
                    PanelChip(
                        text = stringResource(R.string.player_sleep_after_episode),
                        selected = sleepChoice == SleepTimer.AFTER_EPISODE,
                    ) { onSelectSleep(SleepTimer.AFTER_EPISODE) }
                }
            }
        }
    }
}

@Composable
private fun PanelHeading(text: String, first: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = IptvPalette.TextPrimary,
        modifier = Modifier.padding(top = if (first) 0.dp else 18.dp, bottom = 4.dp),
    )
}

/** "nld" → "Nederlands"; falls back to the stream's own label. */
private fun trackName(language: String?, label: String?): String {
    val code = language?.takeIf { it.isNotBlank() && it != "und" }
    val dutch = java.util.Locale("nl", "NL")
    val name = code?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(dutch) }?.takeIf { it.isNotBlank() && it != code }
    return (name ?: label?.takeIf { it.isNotBlank() } ?: code ?: "Standaard").replaceFirstChar { it.uppercase() }
}

private fun codecName(mime: String?): String? = when (mime) {
    null -> null
    "audio/mp4a-latm" -> "AAC"
    "audio/ac3" -> "Dolby Digital"
    "audio/eac3" -> "Dolby Digital Plus"
    "audio/eac3-joc" -> "Dolby Atmos"
    "audio/vnd.dts", "audio/vnd.dts.hd" -> "DTS"
    "audio/mpeg", "audio/mpeg-L2" -> "MPEG"
    else -> mime.substringAfter('/').uppercase()
}

private fun channelLayout(count: Int): String? = when (count) {
    1 -> "mono"
    2 -> "stereo"
    6 -> "5.1"
    8 -> "7.1"
    else -> null
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SubtitleDelaySlider(
    valueMs: Long,
    onChange: (Long) -> Unit,
    maxMs: Long = 10_000L,
    stepMs: Long = 100L,
) {
    var focused by remember { mutableStateOf(false) }
    val clamped = valueMs.coerceIn(0L, maxMs)
    val fraction = clamped.toFloat() / maxMs.toFloat()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .onKeyEvent { evt ->
                if (evt.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (evt.key) {
                    Key.DirectionLeft -> {
                        onChange((clamped - stepMs).coerceAtLeast(0L))
                        true
                    }
                    Key.DirectionRight -> {
                        onChange((clamped + stepMs).coerceAtMost(maxMs))
                        true
                    }
                    else -> false
                }
            }
            .tvFocus(focused, RoundedCornerShape(10.dp), 1f)
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) FocusStyle.Fill else IptvPalette.SurfaceElevated)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.player_subtitle_delay),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = IptvPalette.TextPrimary,
            )
            Text(
                text = formatDelayMs(clamped),
                style = MaterialTheme.typography.labelLarge.copy(
                    color = IptvPalette.Accent,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.2f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction)
                    .background(IptvPalette.Accent),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.player_subtitle_delay_hint),
            style = MaterialTheme.typography.labelSmall.copy(color = IptvPalette.TextSecondary),
        )
    }
}

private fun formatDelayMs(ms: Long): String {
    if (ms <= 0L) return "0,0 s"
    val seconds = ms / 1000.0
    return "+%.1f s".format(seconds).replace('.', ',')
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EmptyTrackHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(color = IptvPalette.TextTertiary),
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f)

private data class TrackRowData(
    val key: String,
    val label: String,
    val sublabel: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TrackRow(data: TrackRowData, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = data.onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (data.selected) IptvPalette.SurfaceElevated else Color.Transparent,
            contentColor = IptvPalette.TextPrimary,
            focusedContainerColor = FocusStyle.Fill,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, 1f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = data.label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (data.sublabel.isNotBlank()) {
                    Text(
                        text = data.sublabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = IptvPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (data.selected) {
                Icon(Icons.Filled.Check, stringResource(R.string.selected), Modifier.size(20.dp), tint = IptvPalette.Success)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PanelChip(text: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) IptvPalette.AccentStrong else IptvPalette.SurfaceElevated,
            contentColor = Color.White,
            focusedContainerColor = if (selected) IptvPalette.AccentStrong else FocusStyle.Fill,
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, FocusStyle.ChipScale),
    ) {
        Text(
            text = text,
            maxLines = 1,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ErrorOverlay(
    state: ErrorState,
    onAlternative: (Channel) -> Unit,
    onRetry: () -> Unit,
    onSkip: () -> Unit,
    onExit: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(state) { runCatching { firstFocus.requestFocus() } }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(
                        IptvPalette.SurfaceLift,
                        IptvPalette.BackgroundDeep,
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.player_error_title),
                style = MaterialTheme.typography.headlineSmall.copy(
                    color = IptvPalette.TextPrimary,
                    fontWeight = FontWeight.Black,
                ),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.channelName,
                style = MaterialTheme.typography.titleMedium.copy(color = IptvPalette.TextSecondary),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodyLarge,
                color = IptvPalette.TextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(620.dp),
            )
            state.detail?.let {
                Spacer(Modifier.height(6.dp))
                Text(text = it, style = MaterialTheme.typography.labelSmall, color = IptvPalette.TextTertiary)
            }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                state.alternative?.let {
                    AppButton(
                        text = stringResource(R.string.player_error_alternative, it.name),
                        icon = Icons.Filled.PlayArrow,
                        tone = ButtonTone.Primary,
                        onClick = { onAlternative(it) },
                        modifier = Modifier.focusRequester(firstFocus),
                    )
                }
                AppButton(
                    text = stringResource(R.string.player_error_retry),
                    icon = Icons.Filled.Refresh,
                    tone = if (state.alternative == null) ButtonTone.Primary else ButtonTone.Secondary,
                    onClick = onRetry,
                    modifier = if (state.alternative == null) Modifier.focusRequester(firstFocus) else Modifier,
                )
                if (state.canSkip) AppButton(text = stringResource(R.string.player_error_next), onClick = onSkip)
                AppButton(text = stringResource(R.string.player_error_exit), onClick = onExit)
            }
        }
    }
}

data class ChannelListUi(
    val groups: List<ChannelGroup>,
    val groupIndex: Int,
    val currentChannelId: String?,
    val nowByChannelId: Map<String, NowInfo>,
    val channelNumberOf: (String) -> Int?,
)
