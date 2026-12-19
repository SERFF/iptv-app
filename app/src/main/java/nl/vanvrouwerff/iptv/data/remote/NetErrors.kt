package nl.vanvrouwerff.iptv.data.remote

import android.content.Context
import androidx.annotation.StringRes
import kotlinx.serialization.SerializationException
import nl.vanvrouwerff.iptv.R
import retrofit2.HttpException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** A failed HTTP status outside Retrofit (playlist download), so it maps like any other. */
class HttpStatusException(val code: Int) : java.io.IOException("HTTP $code")

/**
 * Turns network and parse failures into a sentence the viewer can act on. The technical text
 * stays in logcat; it never belongs on the TV.
 */
object NetErrors {

    data class Message(@StringRes val res: Int, val arg: Any? = null)

    fun classify(error: Throwable): Message = when (error) {
        is UnknownHostException -> Message(R.string.net_unknown_host)
        is SocketTimeoutException -> Message(R.string.net_timeout)
        is ConnectException, is NoRouteToHostException -> Message(R.string.net_unreachable)
        is SSLException -> Message(R.string.net_ssl)
        is HttpException -> forStatus(error.code())
        is HttpStatusException -> forStatus(error.code)
        is SerializationException -> Message(R.string.net_bad_data)
        is SocketException, is java.io.IOException -> Message(R.string.net_interrupted)
        else -> error.cause?.takeIf { it !== error }?.let(::classify) ?: Message(R.string.error_generic)
    }

    fun forStatus(code: Int): Message = when (code) {
        401, 403 -> Message(R.string.net_denied)
        404 -> Message(R.string.net_not_found)
        429 -> Message(R.string.net_too_many)
        in 500..599 -> Message(R.string.net_server_error, code)
        else -> Message(R.string.net_http_error, code)
    }

    fun describe(context: Context, error: Throwable): String {
        val m = classify(error)
        return if (m.arg != null) context.getString(m.res, m.arg) else context.getString(m.res)
    }
}
