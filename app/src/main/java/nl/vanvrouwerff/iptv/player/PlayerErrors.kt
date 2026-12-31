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

/** What went wrong, in words for the viewer. */
internal fun Context.describePlaybackError(error: PlaybackException, httpStatus: Int?): String {
    if (httpStatus != null) {
        val m = NetErrors.forStatus(httpStatus)
        return if (m.arg != null) getString(m.res, m.arg) else getString(m.res)
    }
    return when (error.errorCode) {
        in 2000..2999 -> NetErrors.describe(this, error.cause ?: error)
        in 3000..3999 -> getString(R.string.player_err_format)
        in 4000..4999 -> getString(R.string.player_err_decoder)
        in 5000..5999 -> getString(R.string.player_err_audio)
        else -> getString(R.string.error_generic)
    }
}
