package nl.vanvrouwerff.iptv.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.db.ChannelDao
import nl.vanvrouwerff.iptv.data.live.LiveChannelIndex

/**
 * Live TV: fixed channel numbering (favourites first, then the catalogue order) and the groups of
 * the in-player channel list. Only loaded when a live channel plays.
 */
class LiveLineup(
    private val context: Context,
    private val scope: CoroutineScope,
    private val dao: () -> ChannelDao,
) {
    var numbered: List<Channel> = emptyList()
        private set
    var numberById: Map<String, Int> = emptyMap()
        private set
    var groups by mutableStateOf<List<ChannelGroup>>(emptyList())
        private set
    var groupIndex by mutableStateOf(0)
        private set
    var nowByChannelId by mutableStateOf<Map<String, NowInfo>>(emptyMap())
        private set

    /** The numbering while it is being built. */
    var loading: Job? = null
        private set
    private var nowJob: Job? = null

    /**
     * Builds the fixed live numbering and the channel-list groups: favourites (in the
     * user's order) first, then every category in catalogue order.
     */
    fun load(onReady: () -> Unit) {
        if (loading?.isActive == true || numbered.isNotEmpty()) return
        loading = scope.launch {
            val index = withContext(Dispatchers.IO) {
                LiveChannelIndex.load(
                    dao = dao(),
                    profileId = IptvApp.get().activeProfileId.value,
                    favoritesLabel = context.getString(R.string.channel_list_favorites),
                    uncategorizedLabel = context.getString(R.string.channel_list_uncategorized),
                    filter = IptvApp.get().contentFilter.first(),
                )
            }
            numbered = index.numbered
            numberById = index.numberById
            groups = index.groups.map { ChannelGroup(it.title, it.channels) }
            onReady()
        }
    }

    /** Selects the group the viewer is zapping in: [current] out of a list of [listSize] channels. */
    fun selectGroupOf(current: Channel?, listSize: Int) {
        val byTitle = groups.indexOfFirst { g -> g.title == current?.groupTitle }
        val containing = groups.indexOfFirst { g -> g.channels.any { it.id == current?.id } }
        selectGroup(
            when {
                listSize == groups.firstOrNull()?.channels?.size &&
                    groups.firstOrNull()?.channels?.any { it.id == current?.id } == true -> 0
                byTitle >= 0 -> byTitle
                containing >= 0 -> containing
                else -> 0
            },
        )
    }

    fun selectGroup(index: Int) {
        groupIndex = index
        refreshNow()
    }

    private fun refreshNow() {
        val group = groups.getOrNull(groupIndex) ?: return
        nowJob?.cancel()
        nowJob = scope.launch {
            val now = System.currentTimeMillis()
            val keys = group.channels.mapNotNull { it.epgChannelId }.distinct()
            val programmes = withContext(Dispatchers.IO) {
                keys.chunked(500).flatMap { dao().nowPlayingForKeys(it, now) }
            }.associateBy { it.channelKey }
            nowByChannelId = group.channels.mapNotNull { ch ->
                val p = ch.epgChannelId?.let(programmes::get) ?: return@mapNotNull null
                val span = (p.stopMs - p.startMs).coerceAtLeast(1L)
                ch.id to NowInfo(p.title, (now - p.startMs).toFloat() / span)
            }.toMap()
        }
    }
}
