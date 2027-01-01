package nl.vanvrouwerff.iptv.player

import nl.vanvrouwerff.iptv.data.DisplayNames
import nl.vanvrouwerff.iptv.data.catchup.Catchup
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.SurfaceRecovery
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.db.ChannelDao
import nl.vanvrouwerff.iptv.data.db.WatchProgressEntity
import nl.vanvrouwerff.iptv.data.db.WatchedEpisodeEntity
import nl.vanvrouwerff.iptv.data.live.QualityVariants
import nl.vanvrouwerff.iptv.data.m3u.StreamHeaders
import nl.vanvrouwerff.iptv.data.remote.HttpClient
import nl.vanvrouwerff.iptv.data.settings.SourceConfig
import nl.vanvrouwerff.iptv.data.settings.StreamAddress
import nl.vanvrouwerff.iptv.goImmersive
import nl.vanvrouwerff.iptv.data.db.toDomain
import nl.vanvrouwerff.iptv.ui.theme.IptvTheme

@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private var player: ExoPlayer? = null
    private var session: PlaybackSession? = null
    /**
     * Live ref to the embedded PlayerView. Stored so onKeyDown can forward D-pad events to
     * the built-in controller (seek, pause, subtitle button) that the user can't otherwise
     * reach — the AndroidView inside a Compose tree never gets traversed by D-pad focus.
     */
    private var playerViewRef: PlayerView? = null

    private var channels: List<Channel> = emptyList()
    private var currentIndex: Int = 0
    private var previousChannel: Channel? = null
    private var liveReturn: Pair<List<Channel>, Int>? = null
    private var liveProgramme by mutableStateOf<nl.vanvrouwerff.iptv.data.db.ProgrammeEntity?>(null)
    private var liveNext by mutableStateOf<nl.vanvrouwerff.iptv.data.db.ProgrammeEntity?>(null)
    private var liveProgrammeJob: kotlinx.coroutines.Job? = null
    private var favoriteIds by mutableStateOf<Set<String>>(emptySet())
    private var playingChannel: Channel? = null
    private var progressJob: Job? = null
    private var statsJob: Job? = null

    // Overlay state wired into the Compose layer. Mutated from onKeyDown / Player.Listener
    // so the UI updates without us having to push through a StateFlow for every tick.
    private var bannerChannel by mutableStateOf<Channel?>(null)
    /** Compose-observable ContentType of the currently playing item; drives Skip Intro. */
    private var currentChannelType by mutableStateOf<ContentType?>(null)
    private var bannerNow by mutableStateOf<nl.vanvrouwerff.iptv.data.db.ProgrammeEntity?>(null)
    private var bannerNext by mutableStateOf<nl.vanvrouwerff.iptv.data.db.ProgrammeEntity?>(null)
    private var buffering by mutableStateOf(false)
    private var reconnecting by mutableStateOf(false)
    private val extractors = DefaultExtractorsFactory()
    /** OkHttp follows http→https and load-balancer redirects that Media3's own client refuses. */
    private val http = OkHttpDataSource.Factory(HttpClient.streaming)
    private val splitPictures = mutableSetOf<String>()
    /** Failed since something last played well; not to be offered as the way out again. */
    private val brokenChannels = mutableSetOf<String>()
    private var pictureJob: Job? = null
    private val stereo = StereoFallback()
    private var soundJob: Job? = null
    private var stableJob: Job? = null
    private var bannerChannelNumber by mutableStateOf<Int?>(null)
    private var numericInput by mutableStateOf("")
    /** A number that was typed but that no channel has; shown briefly. */
    private var unknownNumber by mutableStateOf<Int?>(null)
    private var unknownNumberJob: Job? = null
    /** Channel the viewer is passing while zapping; it only starts once they pause. */
    private var pendingZap: Int? = null
    private var zapJob: Job? = null
    private val seek = SeekGesture()
    /** Whose login goes into the stream addresses. */
    private var source: SourceConfig? = null
    private var seekJob: Job? = null
    private var startJob: Job? = null
    private var errorOverlay by mutableStateOf<ErrorState?>(null)
    private var tracksOverlayVisible by mutableStateOf(false)
    private var controlsVisible by mutableStateOf(false)
    private var controlsFocusToken by mutableStateOf(0)
    private var controlsHideJob: Job? = null
    private var statsOverlayVisible by mutableStateOf(false)
    private var statsSnapshot by mutableStateOf<StatsSnapshot?>(null)

    private var recentJob: Job? = null
    private var nextUpFor: String? = null

    private var bannerJob: Job? = null
    private var numericJob: Job? = null
    private var autoRetryJob: Job? = null
    private var nextEpisodeJob: Job? = null

    private var nextEpisodeInfo by mutableStateOf<NextEpisodeInfo?>(null)

    /**
     * Set when the user dismisses the "Volgende aflevering"-overlay for the current
     * episode. Suppresses the overlay AND the auto-advance for the remainder of this
     * episode; resets on every channel change.
     */
    private var nextEpisodeCancelled = false

    /**
     * Transient-error retry counter. IPTV streams routinely hiccup (SSL handshake stalls,
     * ghost DNS failures, upstream blips); a silent retry after a beat recovers most of
     * them without the user ever seeing the error overlay. Reset on channel change and after
     * [STABLE_PLAYBACK_MS] of uninterrupted playback — not on the first frame, because a
     * stream that dies right after starting would then be retried forever.
     */
    private var autoRetryCount = 0

    private var channelsLoaded = false
    private var pendingResumeMs = 0L
    private var loadJob: Job? = null
    private var droppedFrames = 0
    private var seriesMeta: SeriesMeta? = null

    /** Compose-observable id of the playing item; keys per-item overlay state (Skip Intro). */
    private var currentItemId by mutableStateOf<String?>(null)

    private var channelListVisible by mutableStateOf(false)
    private var openListWhenReady = false

    private val livePause by lazy { LivePause(cacheDir.resolve("livepause")) }
    private var pauseLimitJob: Job? = null
    private val lineup = LiveLineup(this, lifecycleScope) { dao }
    private val settings = TrackSettings({ player }, { playingChannel }, { seriesMeta?.seriesChannelId })
    private val frameRate = DisplayFrameRate(this, lifecycleScope) { player }
    private val subtitles = SubtitleDelay(
        scope = lifecycleScope,
        positionMs = { player?.currentPosition },
        currentCues = { player?.currentCues?.cues.orEmpty() },
    )
    private val sleep = SleepControl(
        scope = lifecycleScope,
        setVolume = { player?.volume = it },
        onDone = {
            player?.pause()
            finish()
        },
    )

    /** Series context for ad-hoc episode queues, so auto-advanced episodes land in "Verder kijken". */
    private class SeriesMeta(
        val seriesChannelId: String,
        val seriesName: String,
        val seasonNumbers: IntArray?,
        val episodeNumbers: IntArray?,
        val coverUrls: Array<String>?,
        val durationsSecs: LongArray?,
        val fallbackCover: String?,
    )

    private val dao: ChannelDao get() = IptvApp.get().database.channelDao()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(SurfaceRecovery(this))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        goImmersive()

        if (intent.getStringExtra(EXTRA_CHANNEL_ID) == null) { finish(); return }

        setContent {
            IptvTheme {
                androidx.compose.foundation.layout.Box(modifier = androidx.compose.ui.Modifier.fillMaxSize()) {
                    PlayerScreen(
                        playerProvider = { player },
                        aspectMode = settings.aspect,
                        banner = bannerChannel?.let {
                            BannerInfo(
                                channel = it,
                                now = bannerNow,
                                next = bannerNext,
                                channelNumber = bannerChannelNumber,
                            )
                        },
                        numericInput = numericInput,
                        unknownNumber = unknownNumber,
                        buffering = buffering && errorOverlay == null,
                        reconnecting = reconnecting,
                        errorState = errorOverlay,
                        tracksOverlayVisible = tracksOverlayVisible,
                        tracksSnapshot = settings.tracks,
                        controllerVisible = controlsVisible,
                        controls = controlsUi(),
                        onPlayPause = ::togglePlayPause,
                        onSeekBy = ::seekBy,
                        onOpenTracks = {
                            hideControls()
                            tracksOverlayVisible = true
                        },
                        onFromStart = {
                            player?.seekTo(0L)
                            bumpControlsTimer()
                        },
                        onNextEpisode = {
                            hideControls()
                            channelStep(+1)
                        },
                        onPreviousChannel = {
                            hideControls()
                            flipLastChannel()
                        },
                        behindLiveMs = { livePause.behindMs },
                        onGoLive = {
                            hideControls()
                            retryCurrent()
                        },
                        onStartOver = {
                            hideControls()
                            startOver()
                        },
                        onOpenChannelList = {
                            hideControls()
                            openChannelList()
                        },
                        onToggleFavorite = ::toggleFavorite,
                        onControlsInteraction = ::bumpControlsTimer,
                        subtitleDelayMs = subtitles.delayMs,
                        displayedCues = subtitles.displayed,
                        statsOverlayVisible = statsOverlayVisible,
                        statsSnapshot = statsSnapshot,
                        nextEpisode = nextEpisodeInfo,
                        isSeriesEpisode = currentChannelType == ContentType.SERIES,
                        currentItemId = currentItemId,
                        channelList = if (channelListVisible && lineup.groups.isNotEmpty()) {
                            ChannelListUi(
                                groups = lineup.groups,
                                groupIndex = lineup.groupIndex.coerceIn(0, lineup.groups.lastIndex),
                                currentChannelId = currentItemId,
                                nowByChannelId = lineup.nowByChannelId,
                                channelNumberOf = { lineup.numberById[it] },
                            )
                        } else null,
                        onSelectChannelGroup = lineup::selectGroup,
                        onZapFromList = ::zapFromList,
                        onPlayerViewReady = { view -> playerViewRef = view },
                        onSelectAspect = settings::selectAspect,
                        onSelectAudio = settings::selectAudio,
                        onSelectSubtitle = settings::selectSubtitle,
                        onChangeSubtitleDelay = subtitles::set,
                        sleepRemainingMs = sleep.remainingMs,
                        sleepChoice = sleep.choice,
                        onSelectSleep = sleep::set,
                        speed = settings.speed.takeIf { currentChannelType != null && currentChannelType != ContentType.TV },
                        onSelectSpeed = settings::changeSpeed,
                        onRetryStream = {
                            autoRetryCount = 0
                            retryCurrent()
                            playingChannel?.let(::watchForSound)
                        },
                        onAlternative = {
                            errorOverlay = null
                            zapToChannelId(it.id)
                        },
                        onSkipError = {
                            errorOverlay = null
                            channelStep(+1, settle = false)
                        },
                        onExitOnError = {
                            errorOverlay = null
                            finish()
                        },
                        onPlayNextEpisodeNow = {
                            nextEpisodeInfo = null
                            nextEpisodeCancelled = false
                            channelStep(+1)
                        },
                        onCancelNextEpisode = {
                            nextEpisodeInfo = null
                            nextEpisodeCancelled = true
                        },
                    )
                    nl.vanvrouwerff.iptv.ui.reminders.ReminderHost(onWatch = ::zapToChannelId)
                }
            }
        }

        lifecycleScope.launch {
            dao.observeFavoriteIds(IptvApp.get().activeProfileId.value).collect { favoriteIds = it.toHashSet() }
        }
        loadFromIntent(intent)
    }

    private fun toggleFavorite() {
        bumpControlsTimer()
        val channel = channels.getOrNull(currentIndex)?.takeIf { it.type == ContentType.TV } ?: return
        val profileId = IptvApp.get().activeProfileId.value
        val remove = channel.id in favoriteIds
        lifecycleScope.launch {
            if (remove) dao.removeFavorite(profileId, channel.id) else dao.addFavorite(profileId, channel.id)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        saveCurrentProgress()
        stopPlayback()
        loadFromIntent(intent)
    }

    private fun loadFromIntent(intent: Intent) {
        val startId = intent.getStringExtra(EXTRA_CHANNEL_ID) ?: run { finish(); return }
        val ids = intent.getStringArrayExtra(EXTRA_CHANNEL_IDS)?.toList().orEmpty()
        val scopeType = intent.getStringExtra(EXTRA_SCOPE_TYPE)
        val resumeMs = intent.getLongExtra(EXTRA_RESUME_POSITION_MS, 0L).coerceAtLeast(0L)

        val adhocIds = intent.getStringArrayExtra(EXTRA_ADHOC_IDS)
        val adhocUrls = intent.getStringArrayExtra(EXTRA_ADHOC_URLS)
        val adhocNames = intent.getStringArrayExtra(EXTRA_ADHOC_NAMES)
        val adhocType = intent.getStringExtra(EXTRA_ADHOC_TYPE)

        seriesMeta = intent.getStringExtra(EXTRA_SERIES_CHANNEL_ID)?.let { seriesId ->
            SeriesMeta(
                seriesChannelId = seriesId,
                seriesName = intent.getStringExtra(EXTRA_SERIES_NAME).orEmpty(),
                seasonNumbers = intent.getIntArrayExtra(EXTRA_SERIES_SEASONS),
                episodeNumbers = intent.getIntArrayExtra(EXTRA_SERIES_EPISODE_NUMBERS),
                coverUrls = intent.getStringArrayExtra(EXTRA_SERIES_EPISODE_COVERS),
                durationsSecs = intent.getLongArrayExtra(EXTRA_SERIES_EPISODE_DURATIONS),
                fallbackCover = intent.getStringExtra(EXTRA_SERIES_COVER),
            )
        }

        channelsLoaded = false
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            val loaded = when {
                adhocIds != null && adhocUrls != null && adhocIds.size == adhocUrls.size -> {
                    val type = adhocType
                        ?.let { runCatching { ContentType.valueOf(it) }.getOrNull() }
                        ?: ContentType.SERIES
                    adhocIds.indices.map { i ->
                        Channel(
                            id = adhocIds[i],
                            name = adhocNames?.getOrNull(i) ?: adhocIds[i],
                            logoUrl = null,
                            groupTitle = null,
                            streamUrl = adhocUrls[i],
                            epgChannelId = null,
                            type = type,
                        )
                    }
                }
                else -> withContext(Dispatchers.IO) { loadChannels(ids, scopeType) }
            }
            if (loaded.isEmpty()) { finish(); return@launch }
            channels = loaded
            currentIndex = loaded.indexOfFirst { it.id == startId }.coerceAtLeast(0)
            previousChannel = null
            playingChannel = null
            pendingResumeMs = resumeMs
            channelsLoaded = true
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) startPlayback()
            if (loaded.getOrNull(currentIndex)?.type == ContentType.TV) loadLiveIndex()
        }
    }

    private suspend fun loadChannels(ids: List<String>, scopeType: String?): List<Channel> {
        val rows = when {
            ids.isNotEmpty() -> {
                val byId = ids.chunked(ID_QUERY_CHUNK)
                    .flatMap { dao.getChannelsByIds(it) }
                    .associateBy { it.id }
                ids.mapNotNull(byId::get)
            }
            scopeType != null -> dao.playableByType(scopeType)
            else -> emptyList()
        }
        return IptvApp.get().contentFilter.first().filter(rows.map { it.toDomain() }.filter { it.streamUrl != null })
    }

    override fun onStart() {
        super.onStart()
        if (channelsLoaded && player == null) startPlayback()
    }

    private fun startPlayback() {
        channels.getOrNull(currentIndex)?.let { showBanner(it) }
        startJob?.cancel()
        startJob = lifecycleScope.launch {
            // Before prepare(): applied later they'd switch track or tunneling on a running stream.
            settings.load()
            val general = IptvApp.get().settings
            frameRate.enabled = general.frameRateMatching.first()
            source = general.sourceConfig.first()
            rememberedRefusal()?.let { stereo.startFrom(it.channels) }
            val resume = pendingResumeMs
            pendingResumeMs = 0L
            initPlayer(resume)
        }
    }

    private fun initPlayer(initialResumeMs: Long) {
        logAudioCapabilities(this)
        val p = buildPlayer(this, extractors, livePause.factory(DefaultDataSource.Factory(this, http)), stereo.processor)
        stereo.onNewPlayer()
        p.volume = 1f
        p.setVideoFrameMetadataListener { presentationTimeUs, _, _, _ -> frameRate.onFrame(presentationTimeUs) }
        p.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
            ) {
                Log.i(TAG, "Video format ${format.width}x${format.height} @ ${format.frameRate} fps (${format.sampleMimeType})")
                frameRate.onFormat(format.frameRate)
            }

            override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, config: AudioSink.AudioTrackConfig) {
                stereo.onOutputOpened()
                stereo.provenRefusal()?.let(::rememberRefusal)
            }

            override fun onAudioTrackReleased(eventTime: AnalyticsListener.EventTime, config: AudioSink.AudioTrackConfig) {
                stereo.onOutputClosed()
            }

            override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
                Log.w(TAG, "sound output: ${audioSinkError.message}")
            }

            override fun onDroppedVideoFrames(
                eventTime: AnalyticsListener.EventTime,
                droppedFrames: Int,
                elapsedMs: Long,
            ) {
                this@PlayerActivity.droppedFrames += droppedFrames
            }
        })
        p.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                pauseLimitJob?.cancel()
                if (playWhenReady) {
                    livePause.resume()
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    return
                }
                livePause.pause()
                pauseLimitJob = lifecycleScope.launch {
                    // The screensaver ends playback, and with it the broadcast that is being kept.
                    if (livePause.isKeeping) delay(LIVE_PAUSE_MAX_MS)
                    livePause.stopKeeping()
                    // Paused: let the screensaver take over, so a still frame can't burn in.
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            override fun onRenderedFirstFrame() {
                pictureJob?.cancel()
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state != Player.STATE_READY) stableJob?.cancel()
                when (state) {
                    Player.STATE_READY -> {
                        reconnecting = false
                        frameRate.measure()
                        stableJob?.cancel()
                        stableJob = lifecycleScope.launch {
                            delay(STABLE_PLAYBACK_MS)
                            autoRetryCount = 0
                            brokenChannels.clear()
                        }
                    }
                    Player.STATE_ENDED -> {
                        val channel = channels.getOrNull(currentIndex) ?: return
                        when (channel.type) {
                            ContentType.SERIES -> {
                                // If the user dismissed the "Volgende aflevering"-overlay
                                // they're done with the queue — respect that instead of
                                // auto-advancing anyway.
                                val done = nextEpisodeCancelled || sleep.choice == SleepTimer.AFTER_EPISODE
                                if (!done && currentIndex < channels.size - 1) channelStep(+1) else finish()
                            }
                            ContentType.MOVIE -> if (liveReturn != null) returnToLive() else finish()
                            // Live never really ends: the provider closed the connection.
                            ContentType.TV -> if (!scheduleRetry(channel, MAX_LIVE_RETRY)) {
                                showError(channel, getString(R.string.player_err_live_ended), null)
                            }
                        }
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val channel = channels.getOrNull(currentIndex)
                val code = error.errorCode
                if (code == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player?.run {
                        seekToDefaultPosition()
                        prepare()
                    }
                    return
                }
                if (isSoundOutputError(code) && retryInStereo()) return
                val httpStatus = error.httpStatus()
                val budget = retryBudget(code, httpStatus, live = channel?.type == ContentType.TV)
                Log.i(TAG, "playback error ${error.errorCodeName} http=$httpStatus attempt=$autoRetryCount/$budget")
                if (channel != null && scheduleRetry(channel, budget)) return
                // Fall through: pop a full-screen overlay rather than a Toast — on TV a
                // 2-line toast in the corner is easy to miss, and the user then sits
                // staring at a black screen wondering whether to touch anything.
                showError(channel, describePlaybackError(error, httpStatus), error.errorCodeName.removePrefix("ERROR_CODE_"))
            }

            override fun onCues(cueGroup: CueGroup) = subtitles.onCues(cueGroup.cues)

            override fun onTracksChanged(tracks: Tracks) {
                settings.onTracksChanged(tracks)
                logAudioTracks(tracks)
            }
        })
        player = p
        playerViewRef?.player = p
        session = PlaybackSession(
            context = this,
            player = p,
            onStep = { channelStep(it) },
            hasNext = { stepIndex(currentIndex, +1, channels.size, wraps = isLive()) != null },
            hasPrevious = { stepIndex(currentIndex, -1, channels.size, wraps = isLive()) != null },
        )
        playChannel(currentIndex, initialResumeMs)
        p.playWhenReady = true
        startProgressLoop()
        startStatsLoop()
        startNextEpisodeLoop()
    }

    /**
     * Polls the current playback position every 500 ms; when a SERIES episode is in its
     * last [NEXT_EPISODE_WINDOW_MS] and has a queued next item, surfaces the countdown
     * overlay. The overlay auto-hides once the player rolls onto the next episode
     * (channelStep fires from onPlaybackStateChanged), and stays suppressed for the rest
     * of the current episode if the user dismisses it.
     */
    private fun startNextEpisodeLoop() {
        nextEpisodeJob?.cancel()
        nextEpisodeJob = lifecycleScope.launch {
            while (isActive) {
                delay(500L)
                val p = player ?: continue
                val channel = channels.getOrNull(currentIndex) ?: continue
                if (channel.type != ContentType.SERIES || nextEpisodeCancelled || sleep.choice == SleepTimer.AFTER_EPISODE) {
                    if (nextEpisodeInfo != null) nextEpisodeInfo = null
                    continue
                }
                val hasNext = currentIndex < channels.size - 1
                if (!hasNext) {
                    if (nextEpisodeInfo != null) nextEpisodeInfo = null
                    continue
                }
                val pos = p.currentPosition
                val dur = p.duration
                if (dur <= 0 || pos <= 0) {
                    if (nextEpisodeInfo != null) nextEpisodeInfo = null
                    continue
                }
                val remainingMs = dur - pos
                if (remainingMs in 0L..NEXT_EPISODE_WINDOW_MS) {
                    val secs = ((remainingMs + 999) / 1000).toInt().coerceAtLeast(0)
                    val nextName = channels.getOrNull(currentIndex + 1)?.name.orEmpty()
                    val prev = nextEpisodeInfo
                    if (prev?.secondsRemaining != secs || prev.nextName != nextName) {
                        nextEpisodeInfo = NextEpisodeInfo(nextName, secs)
                    }
                } else if (nextEpisodeInfo != null) {
                    nextEpisodeInfo = null
                }
            }
        }
    }

    private fun playChannel(index: Int, resumeMs: Long = 0L) {
        val channel = channels.getOrNull(index) ?: return
        val url = channel.streamUrl ?: return
        cancelZap()
        cancelSeek()
        saveCurrentProgress()
        playingChannel?.let { if (it.id != channel.id && !Catchup.isCatchupId(it.id)) previousChannel = it }
        playingChannel = channel
        if (!Catchup.isCatchupId(channel.id)) liveReturn = null
        currentIndex = index
        currentChannelType = channel.type
        currentItemId = channel.id
        droppedFrames = 0
        errorOverlay = null
        // Channel change resets the auto-retry budget: a dead stream on the previous
        // channel must not consume the budget for this new stream.
        autoRetryCount = 0
        autoRetryJob?.cancel()
        stableJob?.cancel()
        reconnecting = false
        // Reset the next-episode overlay state so a fresh episode starts the countdown
        // from scratch — without this, a user who dismissed the overlay on episode 3
        // would never see it on episode 4 (same activity instance, cancelled flag sticks).
        nextEpisodeInfo = null
        nextEpisodeCancelled = false
        subtitles.clear()
        frameRate.reset()
        loadLiveProgramme(channel)
        rememberRecent(channel)
        // Still starting: the player picks up this item, from this position, when it is ready.
        val p = player ?: run { pendingResumeMs = resumeMs; return }
        p.setPlaybackSpeed(if (channel.type == ContentType.TV) 1f else settings.speed)
        settings.applyTo(p, channel)
        applyTsFlags(channel)
        watchForPicture(channel)
        watchForSound(channel)
        if (resumeMs > 0L) {
            p.setMediaItem(mediaItem(channel, url), resumeMs)
        } else {
            p.setMediaItem(mediaItem(channel, url))
        }
        p.prepare()
        // Paused on the previous channel: zapping starts the next one.
        p.playWhenReady = true
        val app = IptvApp.get()
        val profileId = app.activeProfileId.value
        if (Catchup.isCatchupId(channel.id)) return
        app.appScope.launch {
            app.settings.setLastWatched(profileId, channel.id)
            seriesMeta?.takeIf { channel.type == ContentType.SERIES }?.let { meta ->
                dao.rememberEpisode(
                    WatchedEpisodeEntity(
                        profileId = profileId,
                        episodeId = channel.id,
                        seriesChannelId = meta.seriesChannelId,
                        seriesName = meta.seriesName,
                        seasonNumber = meta.seasonNumbers?.getOrNull(index) ?: 0,
                        episodeNumber = meta.episodeNumbers?.getOrNull(index) ?: 0,
                        episodeTitle = channel.name,
                        streamUrl = url,
                        coverUrl = meta.coverUrls?.getOrNull(index)?.takeIf { it.isNotBlank() }
                            ?: meta.fallbackCover,
                        durationSecs = meta.durationsSecs?.getOrNull(index) ?: 0L,
                        firstWatchedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    /**
     * Stored addresses have no login in them; it is filled in here and nowhere else. Headers the
     * playlist asks for go along with every request of this item, so also for its segments.
     */
    private fun mediaItem(channel: Channel, stored: String): MediaItem {
        val (url, headers) = StreamHeaders.split(StreamAddress.open(stored, source))
        http.setDefaultRequestProperties(headers)
        livePause.reset()
        livePause.live = channel.type == ContentType.TV
        // Only names here: this part is shown to the system and to other apps.
        val about = MediaMetadata.Builder()
            .setTitle(channel.name)
            .setArtist(seriesMeta?.seriesName?.takeIf { channel.type == ContentType.SERIES && it.isNotBlank() })
            .build()
        return MediaItem.Builder().setUri(url).setMediaMetadata(about).build()
    }

    /** Only channels that stay on for a while; zapping past one doesn't count as watching. */
    private fun rememberRecent(channel: Channel) {
        recentJob?.cancel()
        if (channel.type != ContentType.TV || Catchup.isCatchupId(channel.id)) return
        val app = IptvApp.get()
        val profileId = app.activeProfileId.value
        recentJob = lifecycleScope.launch {
            delay(RECENT_AFTER_MS)
            while (player?.isPlaying != true) delay(1_000)
            app.settings.pushRecentChannel(profileId, channel.id)
        }
    }

    private fun applyTsFlags(channel: Channel) {
        val base = DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
            DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS
        extractors.setTsExtractorFlags(
            if (channel.id in splitPictures) base or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS else base,
        )
    }

    /**
     * Some H.264 broadcasts leave out the markers between pictures; the player then knows there
     * is video but never gets a frame. Those need DETECT_ACCESS_UNITS. It can't be on for
     * everyone: on a normal broadcast it cuts every picture in two, which freezes or stutters
     * some decoders. So start without, and switch over when no picture comes.
     */
    private fun watchForPicture(channel: Channel) {
        pictureJob?.cancel()
        if (channel.id in splitPictures) return
        pictureJob = lifecycleScope.launch {
            var waiting = 0
            while (waiting < NO_PICTURE_CHECKS) {
                delay(NO_PICTURE_STEP_MS)
                val p = player ?: return@launch
                val hasH264 = p.currentTracks.groups.any { g ->
                    (0 until g.length).any { g.isTrackSelected(it) && g.getTrackFormat(it).sampleMimeType == MimeTypes.VIDEO_H264 }
                }
                waiting = if (hasH264 && p.playbackState == Player.STATE_BUFFERING) waiting + 1 else 0
            }
            if (playingChannel?.id != channel.id) return@launch
            Log.i(TAG, "no picture yet, retrying with access unit detection")
            splitPictures += channel.id
            player?.stop()
            retryCurrent()
        }
    }

    /** Without a sound output the player waits forever and reports nothing; try stereo, then say so. */
    private fun watchForSound(channel: Channel) {
        soundJob?.cancel()
        soundJob = lifecycleScope.launch {
            var waiting = 0
            while (waiting < NO_SOUND_CHECKS) {
                delay(NO_PICTURE_STEP_MS)
                val p = player ?: return@launch
                val silent = p.playbackState == Player.STATE_BUFFERING &&
                    waitsForSound(p.audioFormat != null, stereo.hasOutput, p.totalBufferedDuration)
                waiting = if (silent) waiting + 1 else 0
                if (waiting == STEREO_CHECKS && retryInStereo()) waiting = 0
            }
            if (playingChannel?.id != channel.id) return@launch
            Log.w(TAG, "no sound output opened for ${stereo.decodedChannels} channels")
            player?.stop()
            // Loaded but silent: that is not the provider, so don't say it is.
            showError(channel, getString(R.string.player_err_audio), "NO_AUDIO_OUTPUT")
        }
    }

    private suspend fun rememberedRefusal(): SoundRefusal? {
        val refusal = SoundRefusal.decode(IptvApp.get().settings.soundRefusal.first()) ?: return null
        return refusal.takeIf { it.holds(soundOutputId(this) ?: return null, System.currentTimeMillis()) }
    }

    private fun rememberRefusal(channels: Int) {
        val output = soundOutputId(this) ?: return
        Log.i(TAG, "from now on stereo at once for $channels channels")
        // Outlives this screen: the viewer may leave right after the sound starts.
        IptvApp.get().appScope.launch {
            IptvApp.get().settings.setSoundRefusal(SoundRefusal(channels, output, System.currentTimeMillis()).encode())
        }
    }

    private fun retryInStereo(): Boolean {
        if (!stereo.tryStereo()) return false
        Log.w(TAG, "no sound output for ${stereo.decodedChannels} channels, retrying in stereo")
        player?.stop()
        retryCurrent()
        return true
    }

    private fun loadLiveProgramme(channel: Channel) {
        liveProgrammeJob?.cancel()
        liveProgramme = null
        liveNext = null
        val key = channel.epgChannelId
        if (channel.type != ContentType.TV || key.isNullOrBlank()) return
        liveProgrammeJob = lifecycleScope.launch {
            while (playingChannel?.id == channel.id) {
                val now = System.currentTimeMillis()
                liveProgramme = withContext(Dispatchers.IO) { dao.getNowPlayingFor(key, now) }
                liveNext = withContext(Dispatchers.IO) { dao.getNextProgrammeFor(key, now) }
                // Look again when the next programme starts, or later if the guide has no answer yet.
                val changesAt = liveProgramme?.stopMs ?: liveNext?.startMs ?: 0L
                delay((changesAt - now).coerceAtLeast(PROGRAMME_RECHECK_MS))
            }
        }
    }

    /** Replays the programme that is on now from its start, via the channel's archive. */
    private fun startOver() {
        val live = channels.getOrNull(currentIndex)?.takeIf { it.type == ContentType.TV } ?: return
        val programme = liveProgramme ?: return
        lifecycleScope.launch {
            val item = Catchup.item(live, programme.title, programme.startMs, programme.stopMs) ?: return@launch
            if (playingChannel?.id != live.id) return@launch
            liveReturn = channels to currentIndex
            channels = listOf(item)
            playChannel(0)
        }
    }

    private fun returnToLive() {
        val (list, index) = liveReturn ?: return
        liveReturn = null
        channels = list
        playChannel(index)
        channels.getOrNull(index)?.let { showBanner(it) }
    }

    private fun retryCurrent() {
        errorOverlay = null
        val p = player ?: return
        val channel = channels.getOrNull(currentIndex)
        channel?.let(::applyTsFlags)
        // Live joins the broadcast afresh (also after it "ended"); films resume where they were.
        if (channel?.type == ContentType.TV) channel.streamUrl?.let { p.setMediaItem(mediaItem(channel, it)) }
        p.prepare()
        p.playWhenReady = true
    }

    /** Quietly tries again with growing pauses. Returns false when [budget] is used up. */
    private fun scheduleRetry(channel: Channel, budget: Int): Boolean {
        if (autoRetryCount >= budget) {
            reconnecting = false
            return false
        }
        val wait = AUTO_RETRY_DELAY_MS shl autoRetryCount.coerceAtMost(3)
        autoRetryCount++
        reconnecting = true
        autoRetryJob?.cancel()
        autoRetryJob = lifecycleScope.launch {
            delay(wait)
            // The viewer may have zapped during the wait; the new channel is already loading.
            if (playingChannel?.id == channel.id) retryCurrent()
        }
        return true
    }

    private fun showError(channel: Channel?, message: String, detail: String?) {
        hideControls()
        channelListVisible = false
        tracksOverlayVisible = false
        errorOverlay = ErrorState(
            channelName = channel?.name.orEmpty(),
            message = message,
            detail = detail,
            canSkip = channels.size > 1,
            alternative = channel?.takeIf { it.type == ContentType.TV }?.let {
                brokenChannels += it.id
                QualityVariants.of(it, lineup.numbered).firstOrNull { other -> other.id !in brokenChannels }
            },
        )
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = lifecycleScope.launch {
            while (isActive) {
                delay(PROGRESS_SAVE_INTERVAL_MS)
                saveCurrentProgress()
            }
        }
    }

    private fun startStatsLoop() {
        statsJob?.cancel()
        statsJob = lifecycleScope.launch {
            while (isActive) {
                delay(STATS_INTERVAL_MS)
                if (statsOverlayVisible) statsSnapshot = snapshotStats()
            }
        }
    }

    private fun snapshotStats(): StatsSnapshot? {
        val p = player ?: return null
        val videoFormat = p.videoFormat
        val audioFormat = p.audioFormat
        val resolution = videoFormat?.let { "${it.width}×${it.height}" } ?: "—"
        val bitrate = videoFormat?.bitrate?.takeIf { it > 0 }?.let { "${it / 1000} kbps" } ?: "—"
        val codec = listOfNotNull(videoFormat?.codecs, audioFormat?.codecs)
            .joinToString(", ").ifBlank { "—" }
        val buffered = p.totalBufferedDuration
        return StatsSnapshot(
            resolution = resolution,
            bitrate = bitrate,
            codec = codec,
            bufferMs = buffered,
            droppedFrames = droppedFrames,
        )
    }

    private fun saveCurrentProgress() {
        // What the player holds, not what the list points at: those differ while switching.
        val channel = playingChannel ?: return
        if (channel.type == ContentType.TV) return
        val p = player ?: return
        val pos = p.currentPosition
        if (pos <= 0 || p.duration <= 0) return
        // A programme that is still on only plays up to "now", which is not its end.
        val dur = Catchup.parseId(channel.id)?.let { maxOf(it.lengthMs, p.duration) } ?: p.duration
        val remaining = dur - pos
        val profileId = IptvApp.get().activeProfileId.value
        // App scope: this also runs from onStop right before the activity (and its
        // lifecycleScope) is destroyed, and the final position must not be dropped.
        IptvApp.get().appScope.launch {
            val savePos = if (remaining < FINISH_THRESHOLD_MS) dur else pos
            dao.saveProgress(
                WatchProgressEntity(
                    profileId = profileId,
                    channelId = channel.id,
                    positionMs = savePos,
                    durationMs = dur,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            if (savePos == dur && channel.type == ContentType.SERIES && nextUpFor != channel.id) {
                nextUpFor = channel.id
                runCatching { IptvApp.get().nextUp.offerAfter(profileId, channel.id) }
            }
        }
    }

    /**
     * To the next or previous item. While zapping live TV the banner follows every press, but the
     * stream waits until the viewer pauses ([settle]): starting each one they pass is slow and
     * can hit the provider's connection limit.
     */
    private fun channelStep(delta: Int, settle: Boolean = true) {
        val isLive = isLive()
        val next = stepIndex(pendingZap ?: currentIndex, delta, channels.size, wraps = isLive) ?: return
        if (isLive && settle) {
            pendingZap = next
            zapJob?.cancel()
            zapJob = lifecycleScope.launch {
                delay(ZAP_SETTLE_MS)
                commitZap()
            }
        } else {
            playChannel(next)
        }
        showBanner(channels[next], next)
    }

    private fun isLive() = channels.getOrNull(currentIndex)?.type == ContentType.TV

    private fun commitZap() {
        val index = pendingZap ?: return
        // Passing by and ending where they were: that channel is still playing.
        if (channels.getOrNull(index)?.id == playingChannel?.id && errorOverlay == null) {
            cancelZap()
            currentIndex = index
        } else {
            playChannel(index)
        }
    }

    private fun cancelZap() {
        pendingZap = null
        zapJob?.cancel()
        zapJob = null
    }

    private fun zapToChannelId(id: String) {
        val inList = channels.indexOfFirst { it.id == id }
        if (inList >= 0) {
            playChannel(inList)
            showBanner(channels[inList])
            return
        }
        val numbered = lineup.numbered.indexOfFirst { it.id == id }
        if (numbered >= 0) {
            channels = lineup.numbered
            playChannel(numbered)
            showBanner(channels[numbered])
            return
        }
        lifecycleScope.launch {
            val ch = withContext(Dispatchers.IO) { dao.getChannelsByIds(listOf(id)) }.firstOrNull()?.toDomain() ?: return@launch
            if (!IptvApp.get().contentFilter.first().allows(ch)) return@launch
            channels = listOf(ch)
            playChannel(0)
            showBanner(ch)
            loadLiveIndex()
        }
    }

    private fun flipLastChannel() {
        val prev = previousChannel ?: return
        var index = channels.indexOfFirst { it.id == prev.id }
        if (index < 0) {
            val numbered = lineup.numbered.indexOfFirst { it.id == prev.id }
            if (numbered < 0) return
            channels = lineup.numbered
            index = numbered
        }
        playChannel(index)
        showBanner(channels[index])
    }

    private fun jumpToChannelNumber(n: Int) {
        val indexJob = lineup.loading
        if (indexJob?.isActive == true) {
            // The numbering is still being built; until then a number means something else.
            lifecycleScope.launch {
                indexJob.join()
                jumpToChannelNumber(n)
            }
            return
        }
        // Live TV has a fixed numbering independent of the rail the user started from:
        // switch the zap list to it so ▲▼ continue from the chosen number.
        if (lineup.numbered.isNotEmpty() && channels.getOrNull(currentIndex)?.type == ContentType.TV) {
            val index = indexOfNumber(n, lineup.numbered.size) ?: return showUnknownNumber(n)
            val target = lineup.numbered[index]
            if (channels !== lineup.numbered) {
                val currentId = channels.getOrNull(currentIndex)?.id
                channels = lineup.numbered
                currentIndex = lineup.numbered.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
            }
            playChannel(index)
            showBanner(target)
            return
        }
        val index = indexOfNumber(n, channels.size) ?: return showUnknownNumber(n)
        playChannel(index)
        showBanner(channels[index])
    }

    private fun showUnknownNumber(n: Int) {
        unknownNumber = n
        unknownNumberJob?.cancel()
        unknownNumberJob = lifecycleScope.launch {
            delay(UNKNOWN_NUMBER_MS)
            unknownNumber = null
        }
    }

    private fun loadLiveIndex() = lineup.load {
        bannerChannel?.let { shown -> bannerChannelNumber = lineup.numberById[shown.id] ?: bannerChannelNumber }
        if (openListWhenReady) {
            openListWhenReady = false
            openChannelList()
        }
    }

    private fun openChannelList() {
        if (lineup.groups.isEmpty()) {
            openListWhenReady = true
            loadLiveIndex()
            return
        }
        controlsVisible = false
        tracksOverlayVisible = false
        statsOverlayVisible = false
        bannerChannel = null
        channelListVisible = true
        lineup.selectGroupOf(channels.getOrNull(currentIndex), channels.size)
    }

    private fun zapFromList(group: ChannelGroup, channel: Channel) {
        val index = group.channels.indexOfFirst { it.id == channel.id }
        if (index < 0) return
        if (channels != group.channels) {
            channels = group.channels
            currentIndex = -1
        }
        playChannel(index)
    }

    /** Show the info banner for `ch` and auto-hide after BANNER_MS. */
    private fun showBanner(ch: Channel, index: Int = currentIndex) {
        bannerChannel = ch
        bannerChannelNumber = lineup.numberById[ch.id] ?: (index + 1)
        // Start empty so the banner pops immediately; the EPG lookup populates async and
        // the UI updates in-place. A single Room hit per zap is negligible next to the
        // player prepare() cost and gives the user a real "Nu:" line instead of stale.
        bannerNow = null
        bannerNext = null
        bannerJob?.cancel()
        val epgKey = ch.epgChannelId
        bannerJob = lifecycleScope.launch {
            if (!epgKey.isNullOrBlank()) {
                val now = System.currentTimeMillis()
                val nowProgramme = withContext(Dispatchers.IO) { dao.getNowPlayingFor(epgKey, now) }
                val nextProgramme = withContext(Dispatchers.IO) { dao.getNextProgrammeFor(epgKey, now) }
                // Only push the update if the banner is still showing the same channel —
                // otherwise a rapid CH+/CH- could stamp stale data on the new channel.
                if (bannerChannel?.id == ch.id) {
                    bannerNow = nowProgramme
                    bannerNext = nextProgramme
                }
            }
            delay(BANNER_MS)
            bannerChannel = null
        }
    }

    private fun appendNumeric(digit: Int) {
        val current = numericInput
        // Don't let the user compose absurdly long numbers — 4 digits is plenty for an
        // IPTV playlist (even 5000 zenders fits in 4).
        if (current.length >= 4) return
        unknownNumber = null
        numericInput = current + digit
        numericJob?.cancel()
        numericJob = lifecycleScope.launch {
            delay(NUMERIC_COMMIT_MS)
            commitNumeric()
        }
    }

    private fun commitNumeric() {
        val n = numericInput.toIntOrNull()
        numericInput = ""
        numericJob?.cancel()
        if (n != null) jumpToChannelNumber(n)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isOk = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER
        if (isOk && sleep.isAboutToEnd) {
            if (event.action == KeyEvent.ACTION_UP) sleep.set(0)
            return true
        }
        // Here and not in onKeyDown: a button of the error screen would take the OK.
        if (isOk && numericInput.isNotEmpty()) {
            if (event.action == KeyEvent.ACTION_UP) commitNumeric()
            return true
        }
        if (event.action == KeyEvent.ACTION_UP && event.keyCode in SEEK_KEYS) commitSeek()
        // Any other key is about the channel on the banner, so stop waiting for more presses.
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode !in ZAP_KEYS) commitZap()
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (IptvApp.get().reminders.due.value != null) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_BACK,
                -> return super.onKeyDown(keyCode, event)
            }
        }
        val digit = when (keyCode) {
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> keyCode - KeyEvent.KEYCODE_0
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> keyCode - KeyEvent.KEYCODE_NUMPAD_0
            else -> -1
        }
        // Only live TV has channel numbers; during a series a stray digit would jump episodes.
        if (digit >= 0 && channels.getOrNull(currentIndex)?.type != ContentType.TV) return true
        if (digit >= 0) {
            channelListVisible = false
            tracksOverlayVisible = false
            statsOverlayVisible = false
            appendNumeric(digit)
            return true
        }
        // Error / next-episode overlays own the D-pad: their buttons have focus, and any key
        // Compose didn't consume must not zap to another channel underneath them.
        if (errorOverlay != null || nextEpisodeInfo != null) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_CHANNEL_UP,
                KeyEvent.KEYCODE_CHANNEL_DOWN,
                -> return true
            }
        }
        if (channelListVisible) {
            when (keyCode) {
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                    channelListVisible = false
                    playerViewRef?.requestFocus()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                -> return super.onKeyDown(keyCode, event)
            }
        }
        // While a Compose overlay panel is up, let D-pad / OK fall through to the focused
        // Surface inside it instead of zapping channels or waking the PlayerView controller.
        if (tracksOverlayVisible) {
            when (keyCode) {
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                    tracksOverlayVisible = false
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                -> return super.onKeyDown(keyCode, event)
            }
        }
        if (statsOverlayVisible) {
            when (keyCode) {
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                    statsOverlayVisible = false
                    return true
                }
            }
        }
        val channelType = channels.getOrNull(currentIndex)?.type
        val isLive = channelType == ContentType.TV

        // Controls visible: the focused Compose button/timebar owns D-pad and OK.
        if (controlsVisible) {
            bumpControlsTimer()
            when (keyCode) {
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                    hideControls()
                    return true
                }
                KeyEvent.KEYCODE_PROG_YELLOW -> {
                    hideControls()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                -> return super.onKeyDown(keyCode, event)
            }
        }

        return when (keyCode) {
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                if (liveReturn != null) {
                    returnToLive()
                    true
                } else {
                    super.onKeyDown(keyCode, event)
                }
            }
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                when (keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY -> player?.play()
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> player?.pause()
                    else -> togglePlayPause()
                }
                showControls()
                true
            }
            KeyEvent.KEYCODE_CHANNEL_UP -> { channelStep(+1); true }
            KeyEvent.KEYCODE_CHANNEL_DOWN -> { channelStep(-1); true }
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (isLive) channelStep(-1) else {
                    tracksOverlayVisible = true
                    statsOverlayVisible = false
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (isLive) channelStep(+1) else showControls()
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                // Spoelen: seek straight away and show the timebar so the jump is visible.
                if (!isLive) {
                    val back = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_MEDIA_REWIND
                    val step = seekStepMs(event?.repeatCount ?: 0)
                    seekBy(if (back) -step else step)
                }
                showControls()
                true
            }
            KeyEvent.KEYCODE_LAST_CHANNEL, KeyEvent.KEYCODE_PROG_RED -> {
                flipLastChannel(); true
            }
            KeyEvent.KEYCODE_INFO -> {
                channels.getOrNull(currentIndex)?.let { showBanner(it) }
                true
            }
            KeyEvent.KEYCODE_PROG_GREEN,
            KeyEvent.KEYCODE_CAPTIONS,
            KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_SETTINGS,
            -> {
                tracksOverlayVisible = !tracksOverlayVisible
                channelListVisible = false
                statsOverlayVisible = false
                true
            }
            KeyEvent.KEYCODE_PROG_BLUE -> {
                statsOverlayVisible = !statsOverlayVisible
                if (statsOverlayVisible) statsSnapshot = snapshotStats()
                tracksOverlayVisible = false
                true
            }
            KeyEvent.KEYCODE_PROG_YELLOW -> {
                // Live TV: OK opens the channel list, so the controls get their own key.
                showControls()
                true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (isLive) openChannelList() else showControls()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    private fun showControls() {
        // They would take the focus away from the buttons of the error.
        if (errorOverlay != null) return
        channelListVisible = false
        controlsFocusToken++
        controlsVisible = true
        bumpControlsTimer()
    }

    private fun hideControls() {
        controlsVisible = false
        controlsHideJob?.cancel()
        playerViewRef?.requestFocus()
    }

    /** Auto-hide after a few idle seconds, but never while paused. */
    private fun bumpControlsTimer() {
        controlsHideJob?.cancel()
        controlsHideJob = lifecycleScope.launch {
            delay(CONTROLS_TIMEOUT_MS)
            while (player?.playWhenReady == false) delay(CONTROLS_TIMEOUT_MS)
            hideControls()
        }
    }

    private fun togglePlayPause() {
        val p = player ?: return
        // playWhenReady, not isPlaying: while buffering, OK must still be able to pause.
        if (p.playWhenReady && p.playbackState != Player.STATE_ENDED) p.pause() else p.play()
    }

    private fun seekBy(deltaMs: Long) {
        val p = player ?: return
        seek.add(deltaMs, p.currentPosition, p.duration)
        // The key's release normally ends it; this catches a release that never arrives.
        seekJob?.cancel()
        seekJob = lifecycleScope.launch {
            delay(SEEK_RELEASE_TIMEOUT_MS)
            commitSeek()
        }
    }

    private fun commitSeek() {
        seekJob?.cancel()
        // Jump first: the timebar falls back to the player's own position after that.
        seek.targetMs?.let { player?.seekTo(it) }
        seek.release()
    }

    private fun cancelSeek() {
        seekJob?.cancel()
        seek.release()
    }

    private fun controlsUi(): ControlsUi? {
        if (!controlsVisible) return null
        // Read the observable id so the controls recompose with the new title after a zap.
        val currentId = currentItemId
        val current = channels.getOrNull(currentIndex)?.takeIf { it.id == currentId } ?: return null
        val meta = seriesMeta
        val isSeries = current.type == ContentType.SERIES
        val episodeNumber = meta?.episodeNumbers?.getOrNull(currentIndex)
        val seasonNumber = meta?.seasonNumbers?.getOrNull(currentIndex)
        val title = if (isSeries && meta != null && meta.seriesName.isNotBlank()) meta.seriesName else current.name
        val subtitle = when {
            isSeries && seasonNumber != null && episodeNumber != null ->
                "S$seasonNumber:A$episodeNumber \u00B7 ${current.name}"
            isSeries -> current.name
            else -> current.groupTitle?.let(DisplayNames::category)
        }
        return ControlsUi(
            title = title,
            subtitle = subtitle,
            isLive = current.type == ContentType.TV,
            hasNextEpisode = isSeries && currentIndex < channels.lastIndex,
            hasPreviousChannel = current.type == ContentType.TV && previousChannel != null,
            canStartOver = current.type == ContentType.TV && current.archiveDays > 0 && liveProgramme != null,
            isFavorite = current.id in favoriteIds,
            live = if (current.type != ContentType.TV) null
            else BannerInfo(current, liveProgramme, liveNext, lineup.numberById[current.id] ?: (currentIndex + 1)),
            seekTargetMs = seek.targetMs,
            focusToken = controlsFocusToken,
        )
    }

    override fun onStop() {
        super.onStop()
        frameRate.restoreDisplay()
        commitSeek()
        val p = player
        val current = channels.getOrNull(currentIndex)
        if (p != null && current != null && current.type != ContentType.TV) {
            pendingResumeMs = p.currentPosition.coerceAtLeast(0L)
        }
        saveCurrentProgress()
        stopPlayback()
    }

    private fun stopPlayback() {
        startJob?.cancel()
        cancelZap()
        cancelSeek()
        unknownNumberJob?.cancel()
        unknownNumber = null
        progressJob?.cancel()
        progressJob = null
        statsJob?.cancel()
        statsJob = null
        subtitles.stop()
        bannerJob?.cancel()
        bannerJob = null
        numericJob?.cancel()
        numericJob = null
        autoRetryJob?.cancel()
        autoRetryJob = null
        stableJob?.cancel()
        stableJob = null
        soundJob?.cancel()
        pictureJob?.cancel()
        recentJob?.cancel()
        pauseLimitJob?.cancel()
        livePause.reset()
        sleep.set(0)
        buffering = false
        reconnecting = false
        nextEpisodeJob?.cancel()
        nextEpisodeJob = null
        nextEpisodeInfo = null
        playerViewRef?.player = null
        session?.release()
        session = null
        player?.release()
        player = null
    }

    companion object {
        const val EXTRA_CHANNEL_ID = "channel_id"
        const val EXTRA_CHANNEL_IDS = "channel_ids"
        const val EXTRA_RESUME_POSITION_MS = "resume_position_ms"

        /** Parallel arrays describing an ad-hoc playlist (e.g. series episodes) not in Room. */
        const val EXTRA_ADHOC_IDS = "adhoc_ids"
        const val EXTRA_ADHOC_URLS = "adhoc_urls"
        const val EXTRA_ADHOC_NAMES = "adhoc_names"
        const val EXTRA_ADHOC_TYPE = "adhoc_type"

        /** Content type whose full playable list is the zap list; used instead of huge id arrays. */
        const val EXTRA_SCOPE_TYPE = "scope_type"

        const val EXTRA_SERIES_CHANNEL_ID = "series_channel_id"
        const val EXTRA_SERIES_NAME = "series_name"
        const val EXTRA_SERIES_COVER = "series_cover"
        const val EXTRA_SERIES_SEASONS = "series_seasons"
        const val EXTRA_SERIES_EPISODE_NUMBERS = "series_episode_numbers"
        const val EXTRA_SERIES_EPISODE_COVERS = "series_episode_covers"
        const val EXTRA_SERIES_EPISODE_DURATIONS = "series_episode_durations"

        /** Above this many ids the caller passes [EXTRA_SCOPE_TYPE] instead (binder size limit). */
        const val MAX_INTENT_IDS = 1_000
        private const val ID_QUERY_CHUNK = 900

        private const val PROGRESS_SAVE_INTERVAL_MS = 15_000L
        private const val STATS_INTERVAL_MS = 1_000L
        private const val FINISH_THRESHOLD_MS = 30_000L
        private const val CONTROLS_TIMEOUT_MS = 5_000L
        /** How long the channel-info banner stays on screen after a zap. */
        private const val BANNER_MS = 4_500L
        private const val PROGRAMME_RECHECK_MS = 30_000L
        /** Idle time before a partially-typed channel number auto-commits. */
        private const val NUMERIC_COMMIT_MS = 1_500L
        /** How long the viewer must pause while zapping before the stream starts. */
        private const val ZAP_SETTLE_MS = 300L
        private const val UNKNOWN_NUMBER_MS = 2_500L
        /** Longer than the pause before a held key starts repeating (about half a second). */
        private const val SEEK_RELEASE_TIMEOUT_MS = 900L
        private val SEEK_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_REWIND,
        )
        /** Keys that don't end the wait while zapping: more zapping, or leaving. */
        private val ZAP_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_CHANNEL_UP,
            KeyEvent.KEYCODE_CHANNEL_DOWN,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_ESCAPE,
        )
        private const val AUTO_RETRY_DELAY_MS = 1_000L
        /** How long a paused broadcast is kept; a still picture shouldn't stay on for longer either. */
        private const val LIVE_PAUSE_MAX_MS = 30L * 60_000L
        private const val NO_PICTURE_STEP_MS = 1_000L
        private const val NO_PICTURE_CHECKS = 6
        /** Before the picture check gives up, which would start the item again in vain. */
        private const val STEREO_CHECKS = 3
        private const val NO_SOUND_CHECKS = 10
        private const val RECENT_AFTER_MS = 15_000L
        private const val STABLE_PLAYBACK_MS = 10_000L
        /** Remaining-playback threshold that triggers the "Volgende aflevering"-overlay. */
        const val NEXT_EPISODE_WINDOW_MS: Long = 15_000L
        private const val TAG = "PlayerActivity"
    }
}
