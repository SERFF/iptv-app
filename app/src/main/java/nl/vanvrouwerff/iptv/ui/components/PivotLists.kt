package nl.vanvrouwerff.iptv.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Where the focused item stands, as a part of the list's length. */
const val DEFAULT_PIVOT = 0.3f

/**
 * A list for the remote control: the focused item keeps the same place on screen and the list
 * moves underneath it, except at the ends. Set here and not left to the system, which only does
 * this on devices that call themselves a television.
 */
@Composable
fun PivotColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    /** Read at the moment of scrolling, so it may depend on what has focus. */
    pivot: () -> Float = { DEFAULT_PIVOT },
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: LazyListScope.() -> Unit,
) = WithPivot(pivot) {
    LazyColumn(modifier, state, contentPadding, verticalArrangement = verticalArrangement, content = content)
}

/** The sideways [PivotColumn]. */
@Composable
fun PivotRow(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    content: LazyListScope.() -> Unit,
) = WithPivot({ DEFAULT_PIVOT }) {
    LazyRow(modifier, state, contentPadding, horizontalArrangement = horizontalArrangement, content = content)
}

/** The [PivotColumn] with several items next to each other. */
@Composable
fun PivotGrid(
    columns: GridCells,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: LazyGridScope.() -> Unit,
) = WithPivot({ DEFAULT_PIVOT }) {
    LazyVerticalGrid(
        columns = columns,
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WithPivot(pivot: () -> Float, content: @Composable () -> Unit) {
    val current by rememberUpdatedState(pivot)
    val spec = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                pivotScroll(offset, size, containerSize, current())
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** Other scrolling content moves only as far as needed, on every device. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WithPlainScrolling(content: @Composable () -> Unit) {
    val spec = remember { object : BringIntoViewSpec {} }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/**
 * How far to scroll to put an item that now starts at [offset] at [pivot]. An item that would
 * stick out at the end there goes against the end instead, if it fits at all.
 */
internal fun pivotScroll(offset: Float, size: Float, containerSize: Float, pivot: Float): Float {
    val length = abs(size)
    val wanted = pivot * containerSize
    val sticksOut = containerSize - wanted < length
    val target = if (sticksOut && length <= containerSize) containerSize - length else wanted
    return offset - target
}
