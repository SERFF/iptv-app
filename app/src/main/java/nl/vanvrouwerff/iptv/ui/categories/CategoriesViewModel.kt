package nl.vanvrouwerff.iptv.ui.categories

import nl.vanvrouwerff.iptv.ui.channels.fraction
import nl.vanvrouwerff.iptv.ui.channels.NowPlaying
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.delay
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.db.toDomain
import nl.vanvrouwerff.iptv.ui.channels.ChannelsUiState

data class CategoryBrowseState(
    val categories: List<String> = emptyList(),
    val selected: String? = null,
    val items: List<Channel> = emptyList(),
    /** The category [items] belong to; briefly the previous one after a switch. */
    val itemsCategory: String? = null,
) {
    val itemsReady: Boolean get() = itemsCategory != null && itemsCategory == selected
}

@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesViewModel : ViewModel() {

    private val dao = IptvApp.get().database.channelDao()
    private val type = MutableStateFlow<ContentType?>(null)
    private val selected = MutableStateFlow<String?>(null)

    private val kids = IptvApp.get().kidsMode

    private val categories = combine(type, kids) { t, k -> t to k }.flatMapLatest { (t, k) ->
        if (t == null) kotlinx.coroutines.flow.flowOf(emptyList())
        else dao.observeGroupTitlesByType(t.name).map { titles ->
            titles.map { it ?: ChannelsUiState.UNCATEGORIZED }.distinct()
                .filterNot { k && nl.vanvrouwerff.iptv.data.AdultContent.isAdultCategory(it) }
        }
    }

    /** What is on now, by guide id. Ticks along every minute; empty for films and series. */
    val nowPlaying: StateFlow<Map<String, NowPlaying>> = type.flatMapLatest { t ->
        if (t != ContentType.TV) kotlinx.coroutines.flow.flowOf(emptyMap())
        else flow {
            while (true) {
                emit(System.currentTimeMillis())
                delay(60_000L)
            }
        }.flatMapLatest { now ->
            dao.observeNowPlaying(now).map { rows ->
                rows.associate { it.channelKey to NowPlaying(it.title, fraction(now - it.startMs, it.stopMs - it.startMs)) }
            }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val items = combine(type, selected) { t, c -> t to c }.flatMapLatest { (t, c) ->
        when {
            t == null || c == null -> kotlinx.coroutines.flow.flowOf(null)
            c == ChannelsUiState.UNCATEGORIZED ->
                combine(
                    dao.observeByTypeUncategorized(t.name),
                    dao.observeByTypeAndGroup(t.name, c),
                ) { a, b -> c to (a + b).map { it.toDomain() } }
            else -> dao.observeByTypeAndGroup(t.name, c).map { list -> c to list.map { it.toDomain() } }
        }
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<CategoryBrowseState> =
        combine(categories, selected, items) { cats, sel, list ->
            val effective = sel?.takeIf { it in cats } ?: cats.firstOrNull()
            if (effective != sel && effective != null) selected.value = effective
            CategoryBrowseState(
                categories = cats,
                selected = effective,
                items = list?.second.orEmpty(),
                itemsCategory = list?.first,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoryBrowseState())

    fun load(contentType: ContentType, initialCategory: String?) {
        if (type.value != contentType) {
            type.value = contentType
            selected.value = initialCategory
        } else if (initialCategory != null) {
            selected.value = initialCategory
        }
    }

    fun select(category: String) {
        selected.value = category
    }
}
