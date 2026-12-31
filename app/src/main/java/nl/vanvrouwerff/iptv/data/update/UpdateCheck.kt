package nl.vanvrouwerff.iptv.data.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import nl.vanvrouwerff.iptv.BuildConfig
import nl.vanvrouwerff.iptv.data.remote.HttpClient
import okhttp3.Request
import java.io.IOException

/** The file at UPDATE_URL; see docs/bijwerken.md. */
@Serializable
data class LatestVersion(val versionCode: Int, val versionName: String, val notes: String = "")

/** Looks whether a newer version exists. It downloads and installs nothing; without UPDATE_URL it is off. */
object UpdateCheck {

    sealed interface Result {
        data object UpToDate : Result
        data class Newer(val version: LatestVersion) : Result
        data object Failed : Result
    }

    val isAvailable: Boolean get() = BuildConfig.UPDATE_URL.startsWith("https://")

    suspend fun run(): Result = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(BuildConfig.UPDATE_URL).cacheControl(HttpClient.NO_STORE).build()
            HttpClient.okHttp.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                read(response.peekBody(MAX_BYTES).string(), BuildConfig.VERSION_CODE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.Failed
        }
    }

    internal fun read(json: String, installed: Int): Result {
        val latest = runCatching { HttpClient.json.decodeFromString<LatestVersion>(json) }.getOrNull() ?: return Result.Failed
        return if (latest.versionCode > installed) Result.Newer(latest) else Result.UpToDate
    }

    private const val MAX_BYTES = 64L * 1024
}
