package nl.vanvrouwerff.iptv.data.m3u

import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.catchup.CatchupTemplate
import nl.vanvrouwerff.iptv.data.m3u.StreamHeaders.addHeader

/**
 * Minimal M3U/M3U8 extended-playlist parser.
 *
 * Supports the common shape:
 *   #EXTINF:-1 tvg-id="..." tvg-logo="..." group-title="...",Channel Name
 *   http://host/path
 *
 * Attributes are best-effort: unknown keys are ignored, missing keys become null.
 *
 * IDs are derived from content, not position, so inserting a channel upstream doesn't
 * shift every other channel's ID (which would orphan favourites and watch progress):
 *  - `tvg-id` when present; a repeated tvg-id (HD/SD variants) gets a `#2`, `#3` suffix
 *    so both rows survive the primary-key constraint.
 *  - otherwise `name#<hash of the stream URL>`.
 */
object M3uParser {

    private val attrRegex = Regex("""([a-zA-Z0-9_-]+)="([^"]*)"""")

    fun parse(content: String): List<Channel> = parse(content.lineSequence())

    /** @param headers for every stream that doesn't bring its own. */
    fun parse(lines: Sequence<String>, headers: Map<String, String> = emptyMap()): List<Channel> {
        val channels = mutableListOf<Channel>()
        val usedIds = HashMap<String, Int>()
        var pending: PendingEntry? = null
        var groupFromExtGrp: String? = null
        var listArchive = Archive()
        val ownHeaders = LinkedHashMap<String, String>()

        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.trimStart('\uFEFF').startsWith("#EXTM3U") -> listArchive = archiveOf(attributes(line))
                line.startsWith("#EXTINF") -> {
                    pending = parseExtInf(line)
                    ownHeaders.clear()
                    pending.attributes["user-agent"]?.let { ownHeaders.addHeader("User-Agent", it) }
                    groupFromExtGrp = null
                }
                line.startsWith("#EXTGRP:") -> groupFromExtGrp = line.substringAfter(':').trim().ifBlank { null }
                line.startsWith("#EXTVLCOPT:") -> {
                    val option = line.substringAfter(':')
                    if (option.trim().startsWith("http-")) ownHeaders.addHeader(option.substringBefore('='), option.substringAfter('=', "").trim('"'))
                }
                line.startsWith("#") -> continue
                else -> {
                    val entry = pending ?: continue
                    val withGroup = if (entry.group == null && groupFromExtGrp != null) {
                        entry.copy(group = groupFromExtGrp)
                    } else entry
                    channels += withGroup.toChannel(line, usedIds, headers, ownHeaders, listArchive)
                    pending = null
                    groupFromExtGrp = null
                }
            }
        }
        return channels
    }

    /** The guide (XMLTV) a playlist refers to in its first line, under one of the usual names. */
    fun guideUrl(header: String): String? {
        if (!header.trimStart('\uFEFF', ' ').startsWith("#EXTM3U")) return null
        val attrs = attrRegex.findAll(header).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
        return GUIDE_ATTRIBUTES.firstNotNullOfOrNull { attrs[it] }
            ?.split(',')
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
    }

    private val GUIDE_ATTRIBUTES = listOf("x-tvg-url", "url-tvg", "tvg-url")

    private fun parseExtInf(line: String): PendingEntry {
        val commaIdx = indexOfNameSeparator(line)
        val header = if (commaIdx >= 0) line.substring(0, commaIdx) else line
        val name = if (commaIdx >= 0) line.substring(commaIdx + 1).trim() else ""
        val attrs = attributes(header)
        return PendingEntry(
            attributes = attrs,
            name = name,
            tvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() },
            logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
            group = attrs["group-title"]?.takeIf { it.isNotBlank() },
        )
    }

    private fun attributes(line: String): Map<String, String> =
        attrRegex.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }

    /** What a line tells about the archive; the first line of the list may do so for all channels. */
    private class Archive(val kind: String? = null, val source: String? = null, val days: Int? = null)

    private fun archiveOf(attrs: Map<String, String>): Archive {
        fun text(vararg names: String) = names.firstNotNullOfOrNull { attrs[it]?.trim()?.ifEmpty { null } }
        val source = text("catchup-source")
        // "tvg-rec" and "timeshift" are the older way to say so, and always mean the same kind.
        val oldDays = text("tvg-rec", "timeshift")?.toIntOrNull()
        val kind = text("catchup", "catchup-type") ?: if (source != null) "default" else if ((oldDays ?: 0) > 0) "shift" else null
        return Archive(kind, source, text("catchup-days")?.toIntOrNull() ?: oldDays)
    }

    private const val DEFAULT_ARCHIVE_DAYS = 7

    /** First comma outside a quoted attribute value — `group-title="News, Sports"` is legal. */
    private fun indexOfNameSeparator(line: String): Int {
        var inQuotes = false
        line.forEachIndexed { i, c ->
            when {
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> return i
            }
        }
        return -1
    }

    /** Playlists carry no type: films and loose episodes are recognised by path or file extension. */
    internal fun typeFor(url: String): ContentType {
        val path = url.substringBefore('?').substringBefore('|').lowercase()
        val isFile = VIDEO_FILE_EXTENSIONS.any { path.endsWith(it) }
        return if ("/movie/" in path || "/series/" in path || isFile) ContentType.MOVIE else ContentType.TV
    }

    private val VIDEO_FILE_EXTENSIONS = listOf(".mp4", ".mkv", ".avi", ".mov", ".m4v", ".webm")

    private data class PendingEntry(
        val name: String,
        val tvgId: String?,
        val logo: String?,
        val group: String?,
        val attributes: Map<String, String>,
    ) {
        fun toChannel(
            url: String,
            usedIds: HashMap<String, Int>,
            listHeaders: Map<String, String>,
            ownHeaders: Map<String, String>,
            listArchive: Archive,
        ): Channel {
            val base = tvgId ?: "${name.lowercase()}#${Integer.toHexString(url.hashCode())}"
            val seen = usedIds.merge(base, 1, Int::plus) ?: 1
            val id = if (seen == 1) base else "$base#$seen"
            val address = StreamHeaders.split(url)
            val stream = StreamHeaders.join(address.url, listHeaders + ownHeaders + address.headers)
            val type = typeFor(url)
            val own = archiveOf(attributes)
            val days = own.days ?: listArchive.days ?: DEFAULT_ARCHIVE_DAYS
            val catchupUrl = (own.kind ?: listArchive.kind)
                ?.takeIf { type == ContentType.TV && days > 0 }
                ?.let { CatchupTemplate.of(it, stream, own.source ?: listArchive.source) }
            return Channel(
                id = id,
                name = name.ifBlank { "Kanaal ${usedIds.size}" },
                logoUrl = logo,
                groupTitle = group,
                streamUrl = stream,
                epgChannelId = tvgId,
                type = type,
                archiveDays = if (catchupUrl != null) days else 0,
                catchupUrl = catchupUrl,
            )
        }
    }
}
