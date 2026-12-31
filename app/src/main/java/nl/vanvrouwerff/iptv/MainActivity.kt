package nl.vanvrouwerff.iptv

import androidx.compose.runtime.saveable.rememberSaveable
import nl.vanvrouwerff.iptv.ui.components.ArtBackdrop
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.catchup.Catchup
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import nl.vanvrouwerff.iptv.data.xtream.XtreamUrls
import nl.vanvrouwerff.iptv.player.PlayerActivity
import nl.vanvrouwerff.iptv.ui.categories.CategoriesScreen
import nl.vanvrouwerff.iptv.ui.guide.GuideScreen
import nl.vanvrouwerff.iptv.ui.channels.ChannelsScreen
import nl.vanvrouwerff.iptv.ui.components.AmbientBackdrop
import nl.vanvrouwerff.iptv.ui.components.EnterTransition
import nl.vanvrouwerff.iptv.ui.components.ProvideWatchedIds
import nl.vanvrouwerff.iptv.ui.detail.MovieDetailScreen
import nl.vanvrouwerff.iptv.ui.parental.PinPrompt
import nl.vanvrouwerff.iptv.ui.seriesdetail.Episode
import nl.vanvrouwerff.iptv.ui.seriesdetail.SeriesDetailScreen
import nl.vanvrouwerff.iptv.ui.seriesdetail.SeriesRef
import nl.vanvrouwerff.iptv.ui.profilepicker.ProfilePickerScreen
import nl.vanvrouwerff.iptv.ui.profiles.ProfilesScreen
import nl.vanvrouwerff.iptv.ui.reminders.ReminderHost
import nl.vanvrouwerff.iptv.ui.settings.SettingsScreen
import nl.vanvrouwerff.iptv.ui.splash.SplashScreen
import nl.vanvrouwerff.iptv.ui.theme.IptvTheme
import nl.vanvrouwerff.iptv.ui.wizard.WelcomeScreen

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        goImmersive()
        // Every screen paints its own full background; drawing the window's as well costs a TV box
        // a noticeable part of each frame.
        window.setBackgroundDrawable(null)
        lifecycle.addObserver(SurfaceRecovery(this))
        setContent {
            IptvTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AppRoot(
                        onPlay = { channel, list, resumeMs -> openPlayer(channel, list, resumeMs) },
                        onPlayEpisode = ::openPlayerForEpisode,
                        onPlayDirect = ::onPlayDirect,
                        onStartOnChannel = ::openLiveChannel,
                        onExit = ::finish,
                    )
                    ReminderHost(onWatch = ::openLiveChannel)
                }
            }
        }
    }

    /**
     * Workaround for androidx.tv.foundation:1.0.0-alpha10 focus-search crash.
     *
     * Clicking an EpisodeRow fires startActivity() for PlayerActivity synchronously on the
     * main thread. That begins tearing down Compose nodes in the TvLazyColumn while the
     * D-pad DPAD_CENTER event is still dispatching. The focus traversal code then calls
     * `focusRect()` on a node whose LayoutCoordinates are already detached, throwing
     * `IllegalStateException: LayoutCoordinate operations are only valid when isAttached is true`
     * — which kills the process before the transition completes.
     *
     * Swallowing the exception here lets the activity transition finish cleanly; the user
     * sees PlayerActivity as intended. The proper fix is upgrading `tv-foundation` (the bug
     * is addressed in later alphas), but that needs a Compose BOM bump and broader testing.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = try {
        super.dispatchKeyEvent(event)
    } catch (e: IllegalStateException) {
        if (e.message?.contains("isAttached", ignoreCase = true) == true) {
            Log.w(TAG, "Suppressed Compose focus-search crash during key dispatch", e)
            true
        } else {
            throw e
        }
    }

    private fun openPlayer(channel: Channel, all: List<Channel>, resumeMs: Long) {
        val intent = Intent(this, PlayerActivity::class.java).apply {
            putExtra(PlayerActivity.EXTRA_CHANNEL_ID, channel.id)
            // Tens of thousands of ids blow the 1 MB binder limit; let the player query instead.
            if (all.size > PlayerActivity.MAX_INTENT_IDS) {
                putExtra(PlayerActivity.EXTRA_SCOPE_TYPE, channel.type.name)
            } else {
                putExtra(PlayerActivity.EXTRA_CHANNEL_IDS, all.map { it.id }.toTypedArray())
            }
            if (resumeMs > 0L) putExtra(PlayerActivity.EXTRA_RESUME_POSITION_MS, resumeMs)
        }
        startActivity(intent)
    }

    private fun openLiveChannel(channelId: String) {
        startActivity(
            Intent(this, PlayerActivity::class.java).apply {
                putExtra(PlayerActivity.EXTRA_CHANNEL_ID, channelId)
                putExtra(PlayerActivity.EXTRA_SCOPE_TYPE, ContentType.TV.name)
            },
        )
    }

    /** [all] is every episode in broadcast order, so a season finale rolls on into the next season. */
    private fun openPlayerForEpisode(episode: Episode, all: List<Episode>, series: SeriesRef, resumeMs: Long) {
        val index = all.indexOfFirst { it.id == episode.id }.coerceAtLeast(0)
        // A window: long-running soaps would otherwise blow the 1 MB binder limit.
        val orderedEpisodes = all.subList((index - QUEUE_BEFORE).coerceAtLeast(0), (index + QUEUE_AFTER).coerceAtMost(all.size))
        val intent = Intent(this, PlayerActivity::class.java).apply {
            putExtra(PlayerActivity.EXTRA_SERIES_CHANNEL_ID, series.channelId)
            putExtra(PlayerActivity.EXTRA_SERIES_NAME, series.name)
            putExtra(PlayerActivity.EXTRA_SERIES_COVER, series.cover)
            putExtra(PlayerActivity.EXTRA_SERIES_SEASONS, orderedEpisodes.map { it.seasonNumber }.toIntArray())
            putExtra(PlayerActivity.EXTRA_SERIES_EPISODE_NUMBERS, orderedEpisodes.map { it.episodeNumber }.toIntArray())
            putExtra(PlayerActivity.EXTRA_SERIES_EPISODE_COVERS, orderedEpisodes.map { it.coverUrl.orEmpty() }.toTypedArray())
            putExtra(PlayerActivity.EXTRA_SERIES_EPISODE_DURATIONS, orderedEpisodes.map { it.durationSecs }.toLongArray())
            putExtra(PlayerActivity.EXTRA_CHANNEL_ID, episode.id)
            putExtra(PlayerActivity.EXTRA_ADHOC_IDS, orderedEpisodes.map { it.id }.toTypedArray())
            putExtra(PlayerActivity.EXTRA_ADHOC_URLS, orderedEpisodes.map { it.streamUrl }.toTypedArray())
            putExtra(PlayerActivity.EXTRA_ADHOC_NAMES, orderedEpisodes.map { it.title }.toTypedArray())
            putExtra(PlayerActivity.EXTRA_ADHOC_TYPE, ContentType.SERIES.name)
            if (resumeMs > 0L) putExtra(PlayerActivity.EXTRA_RESUME_POSITION_MS, resumeMs)
        }
        startActivity(intent)
    }

    /**
     * "Continue watching" click: look up saved progress, then launch the player directly,
     * routing ad-hoc extras for episodes (not in Room) vs. normal extras for movies.
     */
    private fun onPlayDirect(channel: Channel) {
        lifecycleScope.launch {
            val app = IptvApp.get()
            val dao = app.database.channelDao()
            val profileId = app.activeProfileId.value
            val progress = dao.getProgress(profileId, channel.id)
            val finished = progress != null && progress.durationMs > 0L && progress.positionMs >= progress.durationMs * 0.95
            val resumeMs = progress?.positionMs?.takeIf { !finished } ?: 0L
            if (channel.id.startsWith(EPISODE_PREFIX) && openWatchedEpisode(profileId, channel, resumeMs)) return@launch
            val intent = Intent(this@MainActivity, PlayerActivity::class.java).apply {
                putExtra(PlayerActivity.EXTRA_CHANNEL_ID, channel.id)
                if (Catchup.isCatchupId(channel.id)) {
                    val url = channel.streamUrl ?: return@apply
                    putExtra(PlayerActivity.EXTRA_ADHOC_IDS, arrayOf(channel.id))
                    putExtra(PlayerActivity.EXTRA_ADHOC_URLS, arrayOf(url))
                    putExtra(PlayerActivity.EXTRA_ADHOC_NAMES, arrayOf(channel.name))
                    putExtra(PlayerActivity.EXTRA_ADHOC_TYPE, ContentType.MOVIE.name)
                } else if (channel.id.startsWith(EPISODE_PREFIX)) {
                    // Ad-hoc path — episode isn't in channels table.
                    val url = currentUrl(channel.streamUrl ?: return@apply)
                    putExtra(PlayerActivity.EXTRA_ADHOC_IDS, arrayOf(channel.id))
                    putExtra(PlayerActivity.EXTRA_ADHOC_URLS, arrayOf(url))
                    putExtra(PlayerActivity.EXTRA_ADHOC_NAMES, arrayOf(channel.name))
                    putExtra(PlayerActivity.EXTRA_ADHOC_TYPE, ContentType.SERIES.name)
                } else {
                    putExtra(PlayerActivity.EXTRA_CHANNEL_IDS, arrayOf(channel.id))
                }
                if (resumeMs > 0L) putExtra(PlayerActivity.EXTRA_RESUME_POSITION_MS, resumeMs)
            }
            startActivity(intent)
        }
    }

    /**
     * Opens a "Verder kijken" episode inside its series, so the next episode follows by itself.
     * Returns false when the episode list isn't available (quickly); the caller then plays just
     * the one episode.
     */
    private suspend fun openWatchedEpisode(profileId: String, channel: Channel, resumeMs: Long): Boolean {
        val app = IptvApp.get()
        val watched = app.database.channelDao().getWatchedEpisode(profileId, channel.id) ?: return false
        val source = app.settings.sourceConfig.first() as? SourceConfig.Xtream ?: return false
        val episodes = withTimeoutOrNull(SERIES_LOOKUP_TIMEOUT_MS) {
            withContext(Dispatchers.IO) {
                runCatching {
                    app.seriesRepository.load(watched.seriesChannelId.removePrefix("xt-series:"), source)
                        .seasons.flatMap { it.episodes }
                }.getOrNull()
            }
        } ?: return false
        val episode = episodes.firstOrNull { it.id == channel.id } ?: return false
        openPlayerForEpisode(episode, episodes, SeriesRef(watched.seriesChannelId, watched.seriesName, watched.coverUrl), resumeMs)
        return true
    }

    /** A remembered episode keeps the address of the day it was watched; use today's login. */
    private suspend fun currentUrl(stored: String): String {
        val source = IptvApp.get().settings.sourceConfig.first() as? SourceConfig.Xtream ?: return stored
        return XtreamUrls.rebase(stored, source.host, source.username, source.password)
    }

    private companion object {
        const val TAG = "MainActivity"
        const val EPISODE_PREFIX = "xt-episode:"
        const val QUEUE_BEFORE = 25
        const val QUEUE_AFTER = 100
        const val SERIES_LOOKUP_TIMEOUT_MS = 4_000L
    }
}

/** Hides system bars on tablets and boxes that have them. A real TV has none, and asking there can trigger a system dialog. */
internal fun ComponentActivity.goImmersive() {
    if (packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) return
    WindowCompat.setDecorFitsSystemWindows(window, false)
    WindowInsetsControllerCompat(window, window.decorView).apply {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }
}

private sealed interface Route {
    data object Welcome : Route
    data object Channels : Route
    data object Settings : Route
    data object Profiles : Route
    data object ProfilePicker : Route
    data class MovieDetail(val channelId: String, val preview: Channel? = null) : Route
    data class SeriesDetail(val seriesId: String, val preview: Channel? = null) : Route
    data class Categories(val type: ContentType, val category: String?) : Route
    data object Guide : Route
    data class PinGate(val target: Route) : Route
}

/** Skip the cold-start profile picker if the user picked a profile within this window. */
private const val PROFILE_SESSION_WINDOW_MS: Long = 8L * 3600 * 1000

@Composable
private fun AppRoot(
    onPlay: (Channel, List<Channel>, Long) -> Unit,
    onPlayEpisode: (Episode, List<Episode>, SeriesRef, Long) -> Unit,
    onPlayDirect: (Channel) -> Unit,
    onStartOnChannel: (String) -> Unit,
    onExit: () -> Unit,
) {
    val app = IptvApp.get()
    // Sentinel wrapper for "first emit hasn't arrived yet" vs "emit arrived but null".
    // Without this the very first frame routes to Welcome even for users with a valid
    // source, producing a visible flash. `null` on the outer Optional = unresolved.
    val sourceSlot by app.settings.sourceConfig
        .collectAsState(initial = UNRESOLVED_SOURCE)
    val resolved = sourceSlot !== UNRESOLVED_SOURCE
    val source = if (resolved) sourceSlot as SourceConfig? else null

    // Keep a short minimum so the splash doesn't flash-and-vanish on warm starts where
    // DataStore resolves in <100ms, but don't steal visible time from the user every
    // launch. 180ms reads as a soft fade rather than a branding pause.
    var minSplashElapsed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(MIN_SPLASH_DURATION_MS)
        minSplashElapsed = true
    }

    // Cold-start profile-picker gate: only show the picker on a fresh launch when there
    // is more than one profile AND the user hasn't picked one within the session window.
    // null = unresolved (suspended query hasn't returned); the splash is held until then
    // so we don't flash Channels and then yank into the picker.
    val profilePickerNeeded: Boolean? by produceState<Boolean?>(initialValue = null, source) {
        if (source == null) {
            value = false
            return@produceState
        }
        value = runCatching {
            val count = app.database.profileDao().allProfiles().size
            val lastSession = app.settings.lastProfileSessionAt.first()
            count > 1 && (System.currentTimeMillis() - lastSession) > PROFILE_SESSION_WINDOW_MS
        }.getOrDefault(false)
    }

    val pinSet by app.settings.parentalPinSet.collectAsState(initial = false)

    val showSplash = !resolved || !minSplashElapsed || (source != null && profilePickerNeeded == null)

    // Simple back stack on top of the computed root route (Welcome / ProfilePicker /
    // Channels), so BACK from a related title returns to the previous detail screen.
    val backStack = remember { mutableStateListOf<Route>() }
    var pickerDismissed by remember { mutableStateOf(false) }
    var forward by remember { mutableStateOf(true) }

    // Single active route — detail screens REPLACE the ChannelsScreen in the composition
    // tree rather than overlaying on top of it. Overlaying kept ChannelsScreen focusable
    // underneath, which caused D-pad events inside a detail screen to leak through to the
    // series/movie cards beneath, randomly opening another detail view. ChannelsViewModel
    // is activity-scoped so its per-type cache survives this swap; only LazyListState
    // (scroll position) resets on back, which is a fair trade for correctness.
    val route: Route = backStack.lastOrNull()
        ?: when {
            source == null -> Route.Welcome
            profilePickerNeeded == true && !pickerDismissed -> Route.ProfilePicker
            else -> Route.Channels
        }

    // Once per start, and only after the profile is known: straight on to the last channel.
    var startChannelHandled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(route, showSplash) {
        if (startChannelHandled || showSplash || route != Route.Channels) return@LaunchedEffect
        startChannelHandled = true
        app.lastChannelToStartOn()?.let(onStartOnChannel)
    }

    // Crossfade between splash and the real app so the swap is a smooth dissolve rather
    // than a pop. `targetState = showSplash` keys on a Boolean so Compose only transitions
    // once per state flip, not on every recomposition.
    AnimatedContent(
        targetState = showSplash,
        transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(260)) },
        label = "splash-swap",
        modifier = Modifier.fillMaxSize(),
    ) { splash ->
        if (splash) {
            SplashScreen()
        } else {
            ProvideWatchedIds {
                AppRouteHost(
                    route = route,
                    forward = forward,
                    onExit = onExit,
                    onNavigate = { next ->
                        forward = true
                        when {
                            next == Route.Channels -> {
                                pickerDismissed = true
                                backStack.clear()
                            }
                            (next == Route.Settings || next == Route.Profiles) &&
                                app.kidsMode.value && pinSet ->
                                backStack.add(Route.PinGate(next))
                            else -> backStack.add(next)
                        }
                    },
                    onReplace = { next ->
                        if (backStack.isNotEmpty()) backStack[backStack.lastIndex] = next else backStack.add(next)
                    },
                    onBack = {
                        forward = false
                        if (backStack.isNotEmpty()) backStack.removeAt(backStack.lastIndex)
                    },
                    onPlay = onPlay,
                    onPlayEpisode = onPlayEpisode,
                    onPlayDirect = onPlayDirect,
                )
            }
        }
    }
}

/** Sentinel distinguishing "no source configured" from "DataStore hasn't emitted yet". */
private val UNRESOLVED_SOURCE = Any()

private const val MIN_SPLASH_DURATION_MS: Long = 180L

@Composable
private fun AppRouteHost(
    route: Route,
    forward: Boolean,
    onExit: () -> Unit,
    onNavigate: (Route) -> Unit,
    onBack: () -> Unit,
    onReplace: (Route) -> Unit,
    onPlay: (Channel, List<Channel>, Long) -> Unit,
    onPlayEpisode: (Episode, List<Episode>, SeriesRef, Long) -> Unit,
    onPlayDirect: (Channel) -> Unit,
) {
    // Keyed on the route so two consecutive screens of the same kind (film → related film)
    // don't share remembered state such as the initial focus request.
    if (route == Route.Welcome || route == Route.ProfilePicker) ArtBackdrop() else AmbientBackdrop()
    key(route) { EnterTransition(modifier = Modifier.fillMaxSize(), offsetX = if (forward) 28.dp else (-28).dp) {
        when (route) {
            Route.Welcome -> WelcomeScreen(onConfigure = { onNavigate(Route.Settings) })
            Route.Settings -> SettingsScreen(
                onSaved = { onNavigate(Route.Channels) },
                onBack = onBack,
                onOpenProfiles = { onNavigate(Route.Profiles) },
            )
            Route.Profiles -> ProfilesScreen(
                onBack = onBack,
                onPicked = { onNavigate(Route.Channels) },
            )
            Route.ProfilePicker -> ProfilePickerScreen(
                onPicked = { onNavigate(Route.Channels) },
                onManageProfiles = { onNavigate(Route.Profiles) },
            )
            Route.Channels -> ChannelsScreen(
                onOpenSettings = { onNavigate(Route.Settings) },
                onOpenCategories = { type, category -> onNavigate(Route.Categories(type, category)) },
                onOpenGuide = { onNavigate(Route.Guide) },
                onOpenProfiles = { onNavigate(Route.Profiles) },
                onExit = onExit,
                onPlay = { channel, list ->
                    when (channel.type) {
                        ContentType.MOVIE -> onNavigate(Route.MovieDetail(channel.id, channel))
                        ContentType.SERIES -> {
                            val raw = channel.id.removePrefix("xt-series:")
                            onNavigate(Route.SeriesDetail(raw, channel))
                        }
                        ContentType.TV -> onPlay(channel, list, 0L)
                    }
                },
                onPlayDirect = onPlayDirect,
                onOpenDetail = { channel ->
                    when (channel.type) {
                        ContentType.MOVIE -> onNavigate(Route.MovieDetail(channel.id, channel))
                        ContentType.SERIES -> {
                            val raw = channel.id.removePrefix("xt-series:")
                            onNavigate(Route.SeriesDetail(raw, channel))
                        }
                        ContentType.TV -> Unit
                    }
                },
            )
            is Route.MovieDetail -> MovieDetailScreen(
                channelId = route.channelId,
                preview = route.preview,
                onBack = onBack,
                onPlay = { channel, resumeMs -> onPlay(channel, listOf(channel), resumeMs) },
                onPickRelated = { channel ->
                    when (channel.type) {
                        ContentType.MOVIE -> onNavigate(Route.MovieDetail(channel.id, channel))
                        ContentType.SERIES ->
                            onNavigate(Route.SeriesDetail(channel.id.removePrefix("xt-series:"), channel))
                        ContentType.TV -> Unit // no-op: TV isn't shown in VOD related rails
                    }
                },
            )
            is Route.PinGate -> PinPrompt(
                onUnlocked = { onReplace(route.target) },
                onCancel = onBack,
            )
            Route.Guide -> GuideScreen(
                onBack = onBack,
                onPlay = { channel, list -> onPlay(channel, list, 0L) },
                onPlayItem = onPlayDirect,
            )
            is Route.Categories -> CategoriesScreen(
                type = route.type,
                initialCategory = route.category,
                onBack = onBack,
                onOpen = { channel, list ->
                    when (channel.type) {
                        ContentType.MOVIE -> onNavigate(Route.MovieDetail(channel.id, channel))
                        ContentType.SERIES ->
                            onNavigate(Route.SeriesDetail(channel.id.removePrefix("xt-series:"), channel))
                        ContentType.TV -> onPlay(channel, list, 0L)
                    }
                },
            )
            is Route.SeriesDetail -> SeriesDetailScreen(
                seriesId = route.seriesId,
                preview = route.preview,
                onBack = onBack,
                onPlayEpisode = onPlayEpisode,
            )
        }
    } }
}
