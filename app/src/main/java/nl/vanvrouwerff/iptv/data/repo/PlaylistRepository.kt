package nl.vanvrouwerff.iptv.data.repo

import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.epg.XmltvParser

data class PlaylistSnapshot(
    val channels: List<Channel>,
    /** EPG programmes, when the source provides them (Xtream's xmltv.php, or the guide an M3U refers to). Best-effort. */
    val programmes: List<nl.vanvrouwerff.iptv.data.db.ProgrammeEntity> = emptyList(),
    val etag: String? = null,
    val lastModified: String? = null,
    val notModified: Boolean = false,
    /**
     * Types whose download failed. Their rows stay in the database: a provider hiccup on the
     * films endpoint must not wipe every film (and with it the "Nieuw" dates).
     */
    val failedTypes: Map<ContentType, Throwable> = emptyMap(),
    /** False when the EPG feed broke off halfway; [programmes] is then merged, not replaced. */
    val programmesComplete: Boolean = true,
)

/** What a running import has done so far, for the first-run loading screen. */
data class ImportProgress(val stage: Stage, val count: Int) {
    enum class Stage { Downloading, Live, Movies, Series, Saving }
}

interface PlaylistRepository {
    suspend fun fetch(
        etag: String?,
        lastModified: String?,
        onProgress: (ImportProgress) -> Unit = {},
    ): PlaylistSnapshot

    /** Only the EPG, for channels whose key is in [epgKeys]; null when the source has none. */
    suspend fun fetchProgrammes(epgKeys: Set<String>): XmltvParser.Result? = null
}
