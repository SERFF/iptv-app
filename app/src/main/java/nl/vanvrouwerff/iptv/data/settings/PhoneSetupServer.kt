package nl.vanvrouwerff.iptv.data.settings

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Tiny LAN web server so the source can be typed on a phone instead of with the remote.
 * The TV shows a QR code to `http://<tv-ip>:<port>/<token>`; the phone gets a form, and
 * a submit lands in [submission] for the settings screen to pick up. The random token
 * keeps other devices on the network from stumbling onto the form; after [MAX_BAD_REQUESTS]
 * wrong addresses the server stops answering until the screen is opened again. Request size
 * and time are capped, so a stray device can't hang or exhaust the box. Runs only while a
 * screen that shows the QR is open (reference counted via [start]/[stop]).
 */
object PhoneSetupServer {

    data class Submission(
        val type: String,
        val m3uUrl: String,
        val host: String,
        val username: String,
        val password: String,
    )

    private val _submission = MutableStateFlow<Submission?>(null)
    /** Latest form sent from a phone; consume with [consume] once applied. */
    val submission: StateFlow<Submission?> = _submission.asStateFlow()

    private var socket: ServerSocket? = null
    private var thread: Thread? = null
    private var users = 0
    private var token: String = ""
    private val badRequests = AtomicInteger(0)

    /** Starts (or joins) the server; returns the URL to encode in the QR, or null offline. */
    @Synchronized
    fun start(): String? {
        users++
        val address = lanAddress() ?: return null
        if (socket == null) {
            token = newToken()
            badRequests.set(0)
            val server = runCatching { ServerSocket(0) }.getOrElse {
                Log.w(TAG, "could not open server socket", it)
                return null
            }
            socket = server
            thread = Thread({ acceptLoop(server) }, "phone-setup").apply {
                isDaemon = true
                start()
            }
        }
        return "http://$address:${socket!!.localPort}/$token"
    }

    @Synchronized
    fun stop() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        runCatching { socket?.close() }
        socket = null
        thread = null
    }

    fun consume() {
        _submission.value = null
    }

    val isRunning: Boolean get() = socket != null

    private fun acceptLoop(server: ServerSocket) {
        // A few workers, so one phone keeping its connection open doesn't block the next.
        val workers = Executors.newFixedThreadPool(WORKERS) { r -> Thread(r, "phone-setup-worker").apply { isDaemon = true } }
        while (!server.isClosed) {
            val client = runCatching { server.accept() }.getOrNull() ?: break
            workers.execute {
                runCatching { client.use { handle(it) } }
                    .onFailure { Log.w(TAG, "request failed", it) }
            }
        }
        workers.shutdownNow()
    }

    private fun handle(client: Socket) {
        if (badRequests.get() >= MAX_BAD_REQUESTS) return
        client.soTimeout = 5_000
        val input = CappedInputStream(client.getInputStream(), MAX_REQUEST_BYTES)
        val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
        val requestLine = reader.readLine() ?: return
        val parts = requestLine.split(" ")
        val method = parts.getOrNull(0).orEmpty()
        val path = parts.getOrNull(1).orEmpty().substringBefore('?').trim('/')
        var contentLength = 0
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
            }
        }
        val out = client.getOutputStream()
        fun respond(status: String, html: String) {
            val bytes = html.toByteArray(Charsets.UTF_8)
            out.write(
                ("HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\n" +
                    "Content-Length: ${bytes.size}\r\nConnection: close\r\n" +
                    "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n" +
                    "X-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\n" +
                    "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; " +
                    "form-action 'self'\r\n\r\n").toByteArray(),
            )
            out.write(bytes)
            out.flush()
        }
        if (!MessageDigest.isEqual(path.toByteArray(), token.toByteArray())) {
            badRequests.incrementAndGet()
            respond("404 Not Found", page("<p>Niet gevonden.</p>"))
            return
        }
        when (method) {
            "GET" -> respond("200 OK", page(FORM))
            "POST" -> {
                val body = CharArray(contentLength.coerceIn(0, MAX_REQUEST_BYTES))
                var read = 0
                while (read < body.size) {
                    val n = reader.read(body, read, body.size - read)
                    if (n < 0) break
                    read += n
                }
                val fields = parseForm(String(body, 0, read))
                _submission.value = Submission(
                    type = fields["type"].orEmpty().ifBlank { "xtream" },
                    m3uUrl = fields["m3u"].orEmpty().trim(),
                    host = fields["host"].orEmpty().trim(),
                    username = fields["username"].orEmpty().trim(),
                    password = fields["password"].orEmpty(),
                )
                respond("200 OK", page("<div class=\"ok\">✓</div><h1>Gelukt</h1><p>Kijk op je tv: de gegevens staan klaar. Kies daar Opslaan om te beginnen.</p>"))
            }
            else -> respond("405 Method Not Allowed", page("<p>Niet ondersteund.</p>"))
        }
    }

    internal fun parseForm(body: String): Map<String, String> = body.split('&')
        .mapNotNull { pair ->
            val key = pair.substringBefore('=', "")
            if (key.isEmpty()) null
            else URLDecoder.decode(key, "UTF-8") to URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
        }
        .toMap()

    private fun lanAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    private fun newToken(): String {
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val random = SecureRandom()
        return (1..TOKEN_LENGTH).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    private fun page(content: String) = """
        <!doctype html><html lang="nl"><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <title>IPTV Player instellen</title>
        <style>
          *{box-sizing:border-box}
          body{font-family:system-ui,sans-serif;background:#0A0A0C;color:#F4F4F6;margin:0 auto;padding:28px 22px;max-width:480px;line-height:1.5}
          h1{font-size:1.6rem;margin:0 0 6px} p{color:#B4B7C0;margin:0 0 18px}
          label.f{display:block;margin:16px 0 6px;color:#B4B7C0;font-size:.95rem}
          input[type=text],input[type=password],input[type=url]{width:100%;padding:14px;border-radius:12px;border:1px solid #3A3E4B;background:#1D1F26;color:#fff;font-size:1rem}
          input:focus{outline:2px solid #FF3B5C;border-color:transparent}
          .tabs{display:flex;background:#1D1F26;border-radius:999px;padding:4px}
          .tabs label{flex:1;text-align:center;padding:10px;border-radius:999px;font-weight:600;color:#B4B7C0}
          .pick{position:absolute;opacity:0} .m3u{display:none}
          #x:checked~.tabs label[for=x],#m:checked~.tabs label[for=m]{background:#D81F45;color:#fff}
          #x:focus-visible~.tabs label[for=x],#m:focus-visible~.tabs label[for=m]{outline:2px solid #fff}
          #m:checked~.m3u{display:block} #m:checked~.xt{display:none}
          button{margin-top:26px;width:100%;padding:16px;border:0;border-radius:12px;background:#D81F45;color:#fff;font-size:1.05rem;font-weight:700}
          .ok{width:64px;height:64px;border-radius:50%;background:#1F7A4D;display:grid;place-items:center;font-size:2rem;margin:24px 0}
        </style></head><body>$content</body></html>
    """.trimIndent()

    private val FORM = """
        <h1>Je bron instellen</h1>
        <p>Vul de gegevens van je provider in. Ze gaan rechtstreeks naar je tv.</p>
        <form method="post">
          <input class="pick" type="radio" id="x" name="type" value="xtream" checked>
          <input class="pick" type="radio" id="m" name="type" value="m3u">
          <div class="tabs"><label for="x">Xtream</label><label for="m">M3U-link</label></div>
          <div class="xt">
            <label class="f" for="host">Serveradres</label><input type="text" inputmode="url" id="host" name="host" placeholder="http://provider.tv:8080" autocapitalize="off" autocorrect="off" spellcheck="false">
            <label class="f" for="username">Gebruikersnaam</label><input type="text" id="username" name="username" autocapitalize="off" autocorrect="off" spellcheck="false">
            <label class="f" for="password">Wachtwoord</label><input type="password" id="password" name="password" autocomplete="off">
          </div>
          <div class="m3u">
            <label class="f" for="m3u">Link naar je playlist</label><input type="text" inputmode="url" id="m3u" name="m3u" placeholder="http://…/playlist.m3u" autocapitalize="off" autocorrect="off" spellcheck="false">
          </div>
          <button type="submit">Naar de tv sturen</button>
        </form>
    """.trimIndent()

    /** Reads at most [limit] bytes, then reports end of stream. */
    private class CappedInputStream(private val source: InputStream, private var limit: Int) : InputStream() {
        override fun read(): Int {
            if (limit <= 0) return -1
            return source.read().also { if (it >= 0) limit-- }
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (limit <= 0) return -1
            return source.read(b, off, minOf(len, limit)).also { if (it > 0) limit -= it }
        }
    }

    private const val TAG = "PhoneSetupServer"
    private const val TOKEN_LENGTH = 8
    private const val WORKERS = 3
    private const val MAX_BAD_REQUESTS = 50
    private const val MAX_REQUEST_BYTES = 16_384
}
