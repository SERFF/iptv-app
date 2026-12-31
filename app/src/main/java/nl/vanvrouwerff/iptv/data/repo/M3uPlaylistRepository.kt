package nl.vanvrouwerff.iptv.data.repo

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.vanvrouwerff.iptv.data.epg.XmltvParser
import nl.vanvrouwerff.iptv.data.m3u.M3uParser
import nl.vanvrouwerff.iptv.data.m3u.StreamHeaders
import nl.vanvrouwerff.iptv.data.remote.HttpClient
import nl.vanvrouwerff.iptv.data.remote.HttpStatusException
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream
import java.util.zip.GZIPInputStream

class M3uPlaylistRepository(
    private val url: String,
    private val httpClient: OkHttpClient,
) : PlaylistRepository {

    override suspend fun fetch(
        etag: String?,
        lastModified: String?,
        onProgress: (ImportProgress) -> Unit,
    ): PlaylistSnapshot =
        withContext(Dispatchers.IO) {
            onProgress(ImportProgress(ImportProgress.Stage.Downloading, 0))
            val request = request(url)
                .apply {
                    if (etag != null) header("If-None-Match", etag)
                    if (lastModified != null) header("If-Modified-Since", lastModified)
                }
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.code == 304) {
                    return@withContext PlaylistSnapshot(channels = emptyList(), notModified = true)
                }
                if (!response.isSuccessful) {
                    throw HttpStatusException(response.code)
                }
                val body = response.body ?: error("Lege playlist")
                var guideUrl: String? = null
                val channels = body.charStream().buffered().useLines { lines ->
                    M3uParser.parse(
                        lines.onEachIndexed { i, line -> if (i == 0) guideUrl = M3uParser.guideUrl(line) },
                        // A provider that asks for these on the list asks for them on the streams.
                        headers = StreamHeaders.split(url).headers,
                    )
                }
                onProgress(ImportProgress(ImportProgress.Stage.Live, channels.size))
                val keys = channels.mapNotNullTo(HashSet()) { it.epgChannelId }
                val guide = guideUrl?.let { url ->
                    runCatching { downloadGuide(url, keys) }
                        .onFailure { Log.w(TAG, "EPG fetch/parse failed", it) }
                        .getOrNull()
                }
                PlaylistSnapshot(
                    channels = channels,
                    programmes = guide?.programmes.orEmpty(),
                    programmesComplete = guide?.complete ?: false,
                    etag = response.header("ETag"),
                    lastModified = response.header("Last-Modified"),
                )
            }
        }

    override suspend fun fetchProgrammes(epgKeys: Set<String>): XmltvParser.Result? =
        withContext(Dispatchers.IO) {
            val header = httpClient.newCall(request(url).build()).execute().use { response ->
                if (!response.isSuccessful) throw HttpStatusException(response.code)
                response.body?.charStream()?.buffered()?.readLine().orEmpty()
            }
            M3uParser.guideUrl(header)?.let { downloadGuide(it, epgKeys) }
        }

    private fun downloadGuide(guideUrl: String, keys: Set<String>): XmltvParser.Result =
        httpClient.newCall(request(guideUrl).build()).execute().use { response ->
            if (!response.isSuccessful) throw HttpStatusException(response.code)
            val body = response.body ?: error("Lege gids")
            body.byteStream().unzipped().use { stream -> XmltvParser.parse(stream) { it in keys } }
        }

    companion object {
        private const val TAG = "M3uRepo"

        /** A request for [address], which may have headers behind it. */
        internal fun request(address: String): Request.Builder {
            val (url, headers) = StreamHeaders.split(address)
            return Request.Builder().url(url).cacheControl(HttpClient.NO_STORE).apply { headers.forEach { (name, value) -> header(name, value) } }
        }
    }
}

/** Guides are often offered as a plain .gz file, which OkHttp doesn't unpack by itself. */
internal fun InputStream.unzipped(): InputStream {
    val buffered = buffered()
    buffered.mark(2)
    val isGzip = buffered.read() == 0x1f && buffered.read() == 0x8b
    buffered.reset()
    return if (isGzip) GZIPInputStream(buffered) else buffered
}
