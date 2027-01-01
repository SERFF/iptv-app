package nl.vanvrouwerff.iptv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.data.remote.NetErrors

@OptIn(UnstableApi::class)
internal fun PlaybackException.httpStatus(): Int? = generateSequence<Throwable>(this) { it.cause }
    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
    .firstOrNull()?.responseCode

/** Silent-retry budgets before the error screen shows; pauses double from one second. */
internal const val MAX_LIVE_RETRY = 4
private const val MAX_VOD_RETRY = 2

/** How often to quietly try again before telling the viewer. */
@OptIn(UnstableApi::class)
internal fun retryBudget(@PlaybackException.ErrorCode code: Int, httpStatus: Int?, live: Boolean): Int = when {
    // The server said no; asking again rarely changes that.
    httpStatus != null && httpStatus in 400..499 -> 1
    code in PlaybackException.ERROR_CODE_IO_UNSPECIFIED..PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
        if (live) MAX_LIVE_RETRY else MAX_VOD_RETRY
    // Nothing came in for STUCK_LOADING_MS. The viewer has waited long enough for one more try.
    code == PlaybackException.ERROR_CODE_TIMEOUT -> 1
    // Broadcast streams carry the odd corrupt packet; a fresh start skips past it.
    live -> 1
    else -> 0
}

/** What went wrong, in words for the viewer. */
internal fun Context.describePlaybackError(error: PlaybackException, httpStatus: Int?): String {
    if (httpStatus != null) {
        val m = NetErrors.forStatus(httpStatus)
        return if (m.arg != null) getString(m.res, m.arg) else getString(m.res)
    }
    return when (error.errorCode) {
        PlaybackException.ERROR_CODE_TIMEOUT -> getString(R.string.player_err_stuck)
        in 2000..2999 -> NetErrors.describe(this, error.cause ?: error)
        in 3000..3999 -> getString(R.string.player_err_format)
        in 4000..4999 -> getString(R.string.player_err_decoder)
        in 5000..5999 -> getString(R.string.player_err_audio)
        else -> getString(R.string.error_generic)
    }
}
