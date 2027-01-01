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
import kotlinx.coroutines.launch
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
    val sort: CategorySort = CategorySort.PROVIDER,
    /** The active profile only shows ticked categories, and none of this kind. */
    val nothingAllowed: Boolean = false,
) {
    val itemsReady: Boolean get() = itemsCategory != null && itemsCategory == selected
}

@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesViewModel : ViewModel() {

    private val settings = IptvApp.get().settings
    private val dao = IptvApp.get().database.channelDao()
    private val type = MutableStateFlow<ContentType?>(null)
    private val selected = MutableStateFlow<String?>(null)

    private val filter = IptvApp.get().contentFilter

    private val categories = combine(type, filter) { t, f -> t to f }.flatMapLatest { (t, f) ->
        if (t == null) kotlinx.coroutines.flow.flowOf(emptyList())
        else dao.observeGroupTitlesByType(t.name).map { titles ->
            titles.filter { f.allows(t, it) }.map { it ?: ChannelsUiState.UNCATEGORIZED }.distinct()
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
                rows.associate { it.channelKey to NowPlaying(it.title, fraction(now - it.startMs, it.stopMs - it.startMs), it.startMs, it.stopMs) }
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

    private val sort = type.flatMapLatest { t ->
        if (t == null) kotlinx.coroutines.flow.flowOf(CategorySort.PROVIDER)
        else settings.categorySort(t.name).map { CategorySort.parse(it, t) }
    }

    private val sortedItems = combine(items, sort, filter) { list, order, f ->
        list?.let { (category, titles) -> category to order.sorted(f.filter(titles)) } to order
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<CategoryBrowseState> =
        combine(categories, selected, sortedItems, filter) { cats, sel, (list, order), f ->
            val effective = sel?.takeIf { it in cats } ?: cats.firstOrNull()
            if (effective != sel && effective != null) selected.value = effective
            CategoryBrowseState(
                categories = cats,
                selected = effective,
                items = list?.second.orEmpty(),
                itemsCategory = list?.first,
                sort = order,
                nothingAllowed = cats.isEmpty() && f.onlyTicked,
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

    fun cycleSort() {
        val t = type.value ?: return
        val next = CategorySort.next(state.value.sort, t)
        viewModelScope.launch { settings.setCategorySort(t.name, next.name) }
    }

    fun select(category: String) {
        selected.value = category
    }
}
