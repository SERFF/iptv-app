package nl.vanvrouwerff.iptv.data.settings

import nl.vanvrouwerff.iptv.data.xtream.XtreamUrls
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Stream addresses without the login in them: `{host}/live/{user}/{pass}/1.ts`. That is how they
 * are stored; [open] fills in today's login at the moment of playing. It also means a new password
 * or server needs no change to anything stored.
 */
object StreamAddress {

    private const val HOST = "{host}"
    private const val USER = "{user}"
    private const val PASS = "{pass}"
    private val PLACEHOLDER = Regex("""\{(host|user|pass)\}""")

    /** Address of an Xtream stream; [path] is what follows the login, for instance `1.ts`. */
    fun xtream(kind: String, vararg path: String): String =
        path.joinToString("/", prefix = "$HOST/$kind/$USER/$PASS/") { encode(it) }

    /** [url] as it may be stored. An address the login can't be recognised in stays as it is. */
    fun hide(url: String, source: SourceConfig): String = when (source) {
        is SourceConfig.Xtream -> hideXtream(url)
        is SourceConfig.M3u -> hideM3u(url, source)
    }

    /** The playable address of [stored], also when it was stored whole by an earlier version. */
    fun open(stored: String, source: SourceConfig?): String = when (source) {
        null -> stored
        is SourceConfig.Xtream ->
            if (PLACEHOLDER.containsMatchIn(stored)) {
                fill(stored, source.host.trimEnd('/'), encode(source.username), encode(source.password))
            } else {
                XtreamUrls.rebase(stored, source.host, source.username, source.password)
            }
        is SourceConfig.M3u -> login(source)?.let { fill(stored, HOST, it.user, it.pass) } ?: stored
    }

    // In one go: a password may itself contain something that looks like a placeholder.
    private fun fill(stored: String, host: String, user: String, pass: String): String =
        PLACEHOLDER.replace(stored) {
            when (it.value) {
                HOST -> host
                USER -> user
                else -> pass
            }
        }

    private fun hideXtream(url: String): String {
        if (url.startsWith(HOST)) return url
        val segments = url.toHttpUrlOrNull()?.pathSegments ?: return url
        val kind = segments.getOrNull(segments.size - 4) ?: return url
        return if (kind in XtreamUrls.STREAM_KINDS) xtream(kind, segments.last()) else url
    }

    /** Providers put the login of the playlist address in every line, in the path or as parameters. */
    private fun hideM3u(url: String, source: SourceConfig.M3u): String {
        val login = login(source) ?: return url
        return url
            .replace("/${login.user}/${login.pass}/", "/$USER/$PASS/")
            .replace(Regex("""([?&]username=)${Regex.escape(login.user)}(?=[&|]|$)""")) { it.groupValues[1] + USER }
            .replace(Regex("""([?&]password=)${Regex.escape(login.pass)}(?=[&|]|$)""")) { it.groupValues[1] + PASS }
    }

    private class Login(val user: String, val pass: String)

    /** Name and password as they are written in the playlist address, so still encoded. */
    private fun login(source: SourceConfig.M3u): Login? {
        val parameters = source.url.substringBefore('|').substringAfter('?', "").substringBefore('#').split('&')
            .associate { it.substringBefore('=') to it.substringAfter('=', "") }
        val user = parameters["username"].orEmpty()
        val pass = parameters["password"].orEmpty()
        return if (user.isEmpty() || pass.isEmpty()) null else Login(user, pass)
    }

    private fun encode(segment: String): String =
        HttpUrl.Builder().scheme("http").host("x").addPathSegment(segment).build().encodedPath.drop(1)
}
