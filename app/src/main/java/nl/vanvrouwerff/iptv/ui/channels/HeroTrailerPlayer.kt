package nl.vanvrouwerff.iptv.ui.channels

import android.util.Log
import android.view.LayoutInflater
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import nl.vanvrouwerff.iptv.R

/**
 * Renders a muted YouTube trailer inline as a Compose background using the IFrame Player
 * inside a WebView. Used by the hero carousel: after a short idle window we crossfade from
 * the backdrop to this player.
 *
 * [onPlaying] tells when there is something to see; until then the player is an empty black box.
 *
 * Failures (no network, blocked WebView, invalid key) call [onError] so the carousel can
 * fall back to its static backdrop without crashing.
 *
 * The player is released when it leaves the screen, when the key changes and when the app goes
 * out of sight, so neither audio nor a WebView is left behind between rotations.
 */
@Composable
fun HeroTrailerPlayer(
    youtubeKey: String,
    modifier: Modifier = Modifier,
    muted: Boolean = true,
    onPlaying: (Boolean) -> Unit = {},
    onError: () -> Unit = {},
) {
    var ytPlayer by remember(youtubeKey) { mutableStateOf<YouTubePlayer?>(null) }
    LaunchedEffect(muted, ytPlayer) {
        val p = ytPlayer ?: return@LaunchedEffect
        runCatching {
            if (muted) {
                p.setVolume(0)
                p.mute()
            } else {
                p.unMute()
                p.setVolume(100)
            }
        }
    }
    val currentOnPlaying by rememberUpdatedState(onPlaying)
    val currentOnError by rememberUpdatedState(onError)

    key(youtubeKey) {
        val slot = remember {
            TrailerSlot<YouTubePlayerView>(
                release = { it.release() },
                onError = {
                    Log.w("HeroTrailer", "No trailer player: ${it.javaClass.simpleName}")
                    currentOnError()
                },
            )
        }
        AndroidView(
            factory = { ctx ->
                slot.open(
                    create = { LayoutInflater.from(ctx).inflate(R.layout.hero_trailer, null) as YouTubePlayerView },
                    start = { view ->
                        val options = IFramePlayerOptions.Builder()
                            // YouTube refuses a player that doesn't say which app it is in.
                            .origin("https://${ctx.packageName}")
                            .controls(0)
                            .rel(0)
                            .ivLoadPolicy(3)
                            .ccLoadPolicy(0)
                            .build()
                        val listener = object : AbstractYouTubePlayerListener() {
                            override fun onReady(player: YouTubePlayer) {
                                if (!slot.isActive) return
                                runCatching {
                                    player.setVolume(0)
                                    player.loadVideo(youtubeKey, 0f)
                                }.onFailure { currentOnError() }
                                ytPlayer = player
                            }

                            override fun onStateChange(
                                youTubePlayer: YouTubePlayer,
                                state: PlayerConstants.PlayerState,
                            ) {
                                if (slot.isActive) trailerVisible(state)?.let(currentOnPlaying)
                            }

                            override fun onError(
                                youTubePlayer: YouTubePlayer,
                                error: PlayerConstants.PlayerError,
                            ) {
                                if (!slot.isActive) return
                                Log.i("HeroTrailer", "Trailer does not play: $error")
                                currentOnError()
                            }
                        }
                        // Without network events the player registers nothing with Android.
                        view.initialize(listener, false, options)
                    },
                ) ?: View(ctx)
            },
            modifier = modifier,
            onRelease = { slot.close() },
        )

        // Out of sight the player goes at once, without waiting for the screen to redraw.
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
            slot.close()
            currentOnError()
        }
    }
}

/** Whether the trailer has a picture in this state; null when that stays as it was. */
internal fun trailerVisible(state: PlayerConstants.PlayerState): Boolean? = when (state) {
    PlayerConstants.PlayerState.PLAYING -> true
    PlayerConstants.PlayerState.ENDED, PlayerConstants.PlayerState.UNSTARTED -> false
    else -> null
}
