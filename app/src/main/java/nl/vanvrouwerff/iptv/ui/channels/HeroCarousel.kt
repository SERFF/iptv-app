package nl.vanvrouwerff.iptv.ui.channels

import androidx.compose.material.icons.automirrored.filled.List
import nl.vanvrouwerff.iptv.data.DisplayNames
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.R
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.ui.components.ChannelLogo
import nl.vanvrouwerff.iptv.ui.components.AppIconButton
import nl.vanvrouwerff.iptv.ui.components.ButtonTone
import nl.vanvrouwerff.iptv.ui.components.Motion
import nl.vanvrouwerff.iptv.ui.components.POSTER_ART_DELAY_MS
import nl.vanvrouwerff.iptv.ui.components.PosterArt
import nl.vanvrouwerff.iptv.ui.components.clockTime
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.Durations
import nl.vanvrouwerff.iptv.data.tmdb.TitleInfo
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

/** How long each hero slot holds before the carousel rotates to the next one. */
private const val HERO_ROTATE_MS: Long = 9_000L

/** Full cycle for the Ken-Burns zoom — long enough to feel stately, not hypnotic. */
private const val KEN_BURNS_CYCLE_MS: Int = 12_000

/** Idle delay before a MOVIE hero swaps its backdrop for a muted YouTube trailer. */
private const val HERO_TRAILER_DELAY_MS: Long = 2_500L

/** Leaves the title of the first rail and the top of its cards visible on a 540dp screen. */
internal val HERO_HEIGHT = 340.dp

private const val HERO_FADE_MS = 600

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun HeroCarousel(
    heroes: List<Channel>,
    isAtTop: () -> Boolean,
    onFocusChange: (Boolean) -> Unit = {},
    focusController: RailFocusController? = null,
    hoverChannel: Channel? = null,
    trailersEnabled: Boolean = true,
    lastWatchedId: String?,
    nowPlaying: State<Map<String, NowPlaying>>,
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
    // Each title starts on its Play button; the sound button of the previous one may be gone.
    LaunchedEffect(manualStep) {
        if (manualStep > 0) runCatching { focusRequester.requestFocus() }
    }
    // Pause while the hero holds focus, or OK could start a title the user didn't see.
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
        val channel = heroes[index.coerceIn(0, heroes.lastIndex)]
        HeroBanner(
            channel = channel,
            isLastWatched = channel.id == lastWatchedId,
            nowPlaying = onAir(channel, nowPlaying),
            progressFraction = progressById[channel.id],
            focusRequester = focusRequester,
            hoverChannel = hoverChannel,
            trailersEnabled = trailersEnabled,
            onPrev = if (heroes.size > 1) ({ step(-1) }) else null,
            onNext = if (heroes.size > 1) ({ step(+1) }) else null,
            onPlay = { onPlay(channel) },
            onMoreInfo = { onMoreInfo(channel) },
        )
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

/**
 * One banner for all titles in turn. Only the picture and the text fade when the title changes:
 * fading two whole banners over each other made the Formuler draw every pixel many times.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroBanner(
    channel: Channel,
    isLastWatched: Boolean,
    nowPlaying: NowPlaying?,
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
    var info by remember(channel.id) { mutableStateOf<TitleInfo?>(null) }
    // Holds the poster back for a moment, or it flashes by before the landscape picture is there.
    var usePoster by remember(channel.id) { mutableStateOf(false) }
    LaunchedEffect(channel.id) {
        kotlinx.coroutines.delay(POSTER_ART_DELAY_MS)
        usePoster = true
    }
    LaunchedEffect(channel.id, trailersEnabled) {
        val found = IptvApp.get().titleInfo.of(channel)
        info = found
        if (found?.backdropUrl == null) usePoster = true
        if (!trailersEnabled) {
            trailerActive = false
            return@LaunchedEffect
        }
        val key = found?.trailerYoutubeKey ?: return@LaunchedEffect
        trailerKey = key
        kotlinx.coroutines.delay(HERO_TRAILER_DELAY_MS)
        trailerActive = true
    }

    // Focused rail card repaints the hero background (debounced upstream).
    var hoverBackdrop by remember { mutableStateOf<HeroArt?>(null) }
    LaunchedEffect(hoverChannel?.id) {
        val hover = hoverChannel
        hoverBackdrop = when {
            hover == null || hover.id == channel.id -> null
            hover.type == ContentType.TV -> null
            else -> heroArt(IptvApp.get().titleInfo.of(hover)?.backdropUrl, hover.logoUrl)
        }
    }
    val trailerAlpha = animateFloatAsState(
        targetValue = if (trailerActive && trailerKey != null && hoverBackdrop == null) 1f else 0f,
        animationSpec = tween(HERO_FADE_MS),
        label = "hero-trailer-alpha",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(HERO_HEIGHT)
            .padding(horizontal = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(IptvPalette.SurfaceLift),
    ) {
        val own = heroArt(info?.backdropUrl, channel.logoUrl.takeIf { usePoster })
        HeroPicture(
            art = hoverBackdrop ?: own ?: HeroArt.None.takeIf { channel.logoUrl.isNullOrBlank() },
            owner = channel.id,
        )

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

        Box(
            modifier = Modifier.fillMaxSize().drawWithCache {
                val side = Brush.horizontalGradient(
                    0f to IptvPalette.BackgroundDeep.copy(alpha = 0.95f),
                    0.55f to IptvPalette.BackgroundDeep.copy(alpha = 0.35f),
                    1f to Color.Transparent,
                )
                val top = size.height * 0.75f
                val bottom = Brush.verticalGradient(
                    listOf(Color.Transparent, IptvPalette.BackgroundDeep.copy(alpha = 0.6f)),
                    startY = top,
                    endY = size.height,
                )
                onDrawBehind {
                    drawRect(side)
                    drawRect(bottom, topLeft = Offset(0f, top), size = Size(size.width, size.height - top))
                }
            },
        )

        Column(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.55f)
                .padding(start = 48.dp, top = 28.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            // The text on its way out keeps its own facts.
            val texts = remember { mutableStateMapOf<String, HeroText>() }
            val current = HeroText(channel, isLastWatched, progressFraction, info)
            SideEffect { texts[channel.id] = current }
            AnimatedContent(
                targetState = channel.id,
                transitionSpec = {
                    EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished using null
                },
                contentAlignment = Alignment.BottomStart,
                label = "hero-text",
            ) { id ->
                val text = if (id == channel.id) current else texts[id] ?: return@AnimatedContent
                val alpha = transition.animateFloat({ tween(HERO_FADE_MS) }, label = "hero-text-alpha") {
                    if (it == EnterExitState.Visible) 1f else 0f
                }
                HeroTextColumn(text, Modifier.fillMaxWidth().fade(alpha))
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

private data class HeroText(
    val channel: Channel,
    val isLastWatched: Boolean,
    val progressFraction: Float?,
    val info: TitleInfo?,
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroTextColumn(text: HeroText, modifier: Modifier = Modifier) {
    Column(modifier) {
        // Status pills — show at most one so we don't stack too much chrome over the art.
        when {
            text.isLastWatched -> {
                AccentPill(text = stringResource(R.string.channels_last_watched))
                Spacer(Modifier.height(16.dp))
            }
            else -> Unit
        }
        text.channel.groupTitle?.takeIf { !text.channel.name.startsWith(it) }?.let {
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
        val (title, ownYear) = remember(text.channel.name) { DisplayNames.splitYear(text.channel.name) }
        Text(
            text = title,
            style = MaterialTheme.typography.displaySmall.copy(
                fontWeight = FontWeight.ExtraBold,
                color = IptvPalette.TextPrimary,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        HeroFacts(text.channel, ownYear, text.info)
        val progressFraction = text.progressFraction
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
    }
}

/** Fades without an off-screen copy: each shape is simply drawn see-through. */
private fun Modifier.fade(alpha: State<Float>): Modifier = graphicsLayer {
    this.alpha = alpha.value
    compositingStrategy = CompositingStrategy.ModulateAlpha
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

/** Year, rating, length and the first lines of the story, as far as they are known. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroFacts(channel: Channel, year: String?, info: TitleInfo?) {
    val seasons = info?.seasons?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.series_seasons, it, it) }
    val facts = listOfNotNull(
        year ?: info?.year,
        (DisplayNames.rating(channel.rating) ?: DisplayNames.rating(info?.rating ?: 0f))?.let { "\u2605 $it" },
        info?.runtimeMinutes?.let { Durations.label(it * 60_000L) },
        seasons,
    )
    if (facts.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = facts.joinToString("  \u00B7  "),
            style = MaterialTheme.typography.titleSmall,
            color = IptvPalette.TextPrimary,
            maxLines = 1,
        )
    }
    info?.overview?.let {
        Spacer(Modifier.height(6.dp))
        Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            color = IptvPalette.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private data class HeroArt(val url: String, val isPoster: Boolean) {
    companion object {
        /** The title has no picture at all. */
        val None = HeroArt("none", isPoster = false)
        /** Its picture is not known yet, or doesn't load. */
        val Plain = HeroArt("plain", isPoster = false)
    }
}

private fun heroArt(backdropUrl: String?, posterUrl: String?): HeroArt? =
    backdropUrl?.let { HeroArt(it, isPoster = false) }
        ?: posterUrl?.takeIf { it.isNotBlank() }?.let { HeroArt(it, isPoster = true) }

/** A picture on its way in, or the one that is there. */
private class PictureLayer(val art: HeroArt) {
    val alpha = Animatable(0f)
    var ready by mutableStateOf(art == HeroArt.None || art == HeroArt.Plain)
    var failed by mutableStateOf(false)
}

/**
 * Lays each new [art] over the previous picture and fades it in once it is loaded; what is below
 * goes away when it is covered. While the art of a new [owner] is unknown the old picture stays
 * for a moment, so there is no dip to an empty banner between two titles.
 */
@Composable
private fun HeroPicture(art: HeroArt?, owner: String) {
    val layers = remember { mutableStateListOf<PictureLayer>() }
    LaunchedEffect(art, owner) {
        if (art == null) kotlinx.coroutines.delay(ART_WAIT_MS)
        val next = art ?: HeroArt.Plain
        if (layers.lastOrNull()?.art != next) layers.add(PictureLayer(next))
    }
    layers.forEach { layer ->
        key(layer) {
            LaunchedEffect(layer.ready) {
                if (!layer.ready) return@LaunchedEffect
                layer.alpha.animateTo(1f, tween(HERO_FADE_MS))
                val covered = layers.indexOf(layer)
                if (covered > 0) layers.removeRange(0, covered)
            }
            Box(Modifier.fillMaxSize().fade(layer.alpha.asState())) {
                when {
                    layer.art == HeroArt.Plain || layer.failed ->
                        Box(Modifier.fillMaxSize().background(IptvPalette.SurfaceLift))
                    layer.art == HeroArt.None ->
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(listOf(IptvPalette.AccentDeep, IptvPalette.SurfaceLift)),
                            ),
                        )
                    layer.art.isPoster -> Box(Modifier.fillMaxSize().background(IptvPalette.SurfaceLift)) {
                        PosterArt(
                            url = layer.art.url,
                            posterHeight = HERO_HEIGHT - 56.dp,
                            padding = PaddingValues(top = 28.dp, end = 48.dp),
                            onLoaded = { layer.ready = true },
                            onFailed = { layer.failed = true; layer.ready = true },
                        )
                    }
                    else -> AsyncImage(
                        model = layer.art.url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onSuccess = { layer.ready = true },
                        onError = { layer.failed = true; layer.ready = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

private const val ART_WAIT_MS = 250L

private const val RESTORE_FALLBACK_MS: Long = 800L

/**
 * Live-TV hero: a compact "last watched" card with Now/Next, so the favourites rail sits
 * directly underneath in view instead of below a 340dp banner of a channel logo.
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun CompactTvHero(
    channel: Channel,
    isLastWatched: Boolean,
    nowPlaying: NowPlaying?,
    focusRequester: FocusRequester,
    onPlay: () -> Unit,
) {
    var nextTitle by remember(channel.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(channel.epgChannelId, nowPlaying?.startMs) {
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
            if (nowPlaying != null) {
                Text(
                    text = stringResource(R.string.epg_now_prefix, nowPlaying.title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = IptvPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 4.dp),
                ) {
                    Box(Modifier.width(220.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.18f))) { CardProgressBar(nowPlaying.progress) }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "${clockTime(nowPlaying.startMs)} \u2013 ${clockTime(nowPlaying.stopMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = IptvPalette.TextSecondary,
                    )
                }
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
