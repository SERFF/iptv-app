package nl.vanvrouwerff.iptv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import nl.vanvrouwerff.iptv.IptvApp

/** Titles the active profile has seen to the end; posters mark them with a check. */
val LocalWatchedIds = compositionLocalOf<Set<String>> { emptySet() }

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
fun ProvideWatchedIds(content: @Composable () -> Unit) {
    val flow = remember {
        val app = IptvApp.get()
        app.activeProfileId
            .flatMapLatest { app.database.channelDao().observeWatchedIds(it, FINISH_MARGIN_MS) }
            .map { it.toHashSet() as Set<String> }
            .distinctUntilChanged()
    }
    val ids by flow.collectAsState(initial = emptySet())
    CompositionLocalProvider(LocalWatchedIds provides ids, content = content)
}

private const val FINISH_MARGIN_MS = 30_000L
