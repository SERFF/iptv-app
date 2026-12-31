package nl.vanvrouwerff.iptv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession

/**
 * Makes what is playing known to the system, so the assistant, the TV's own remote over HDMI and
 * a headset can pause it or go to the next channel. Lives as long as the player.
 */
@OptIn(UnstableApi::class)
class PlaybackSession(
    context: Context,
    player: ExoPlayer,
    /** Next or previous channel or episode; the queue is ours, the player only knows one item. */
    onStep: (Int) -> Unit,
    hasNext: () -> Boolean,
    hasPrevious: () -> Boolean,
) {
    private val session = MediaSession.Builder(context, QueuePlayer(player, onStep, hasNext, hasPrevious)).build()

    /** Before the player itself is released. */
    fun release() = session.release()

    private class QueuePlayer(
        player: Player,
        private val onStep: (Int) -> Unit,
        private val hasNext: () -> Boolean,
        private val hasPrevious: () -> Boolean,
    ) : ForwardingPlayer(player) {

        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
            // Another app must not be able to put something else on.
            .removeAll(COMMAND_SET_MEDIA_ITEM, COMMAND_CHANGE_MEDIA_ITEMS, COMMAND_SET_VIDEO_SURFACE)
            .removeAll(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .addAll(COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS)
            .build()

        override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

        override fun seekToNext() {
            if (hasNext()) onStep(+1)
        }

        override fun seekToPrevious() {
            if (hasPrevious()) onStep(-1)
        }
    }
}
