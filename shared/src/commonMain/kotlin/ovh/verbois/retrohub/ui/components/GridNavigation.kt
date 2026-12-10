package ovh.verbois.retrohub.ui.components

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** A shorter final row takes the closest available column instead of trapping focus above it. */
fun gridVerticalTarget(index: Int, count: Int, columns: Int, down: Boolean): Int? {
    if (count <= 0 || columns <= 0 || index !in 0 until count) return null
    val row = index / columns
    val targetRow = row + if (down) 1 else -1
    if (targetRow < 0 || targetRow * columns >= count) return null
    return (targetRow * columns + index % columns).coerceAtMost(count - 1)
}

/**
 * [offset] is the number of grid items before the first tile (headers, rows).
 *
 * With [stickyRow], Up and Down keep the selection on the same screen row, like a PS5 library: the games scroll under it. Near
 * the end of the grid, where it cannot scroll any further, the selection travels down (or up) instead.
 * Tiles of such a grid must not scroll themselves into view (`bringIntoView = false`).
 */
@Composable
fun gridNavigation(state: LazyGridState, count: Int, columns: Int, offset: Int = 0, stickyRow: Boolean = false): (Int) -> Modifier {
    val scope = rememberCoroutineScope()
    val requesters = remember(count, columns) { mutableMapOf<Int, FocusRequester>() }
    val sticky = remember { StickyRow() }
    return { index ->
        Modifier.focusRequester(requesters.getOrPut(index) { FocusRequester() }).onPreviewKeyEvent { event ->
            val down = when (event.key) {
                Key.DirectionDown -> true
                Key.DirectionUp -> false
                else -> return@onPreviewKeyEvent false
            }
            val next = gridVerticalTarget(index, count, columns, down) ?: return@onPreviewKeyEvent false
            if (event.type == KeyEventType.KeyDown && !stickyRow) {
                scope.launch {
                    if (state.layoutInfo.visibleItemsInfo.none { it.index == next + offset }) state.scrollToItem(next + offset)
                    snapshotFlow { state.layoutInfo.visibleItemsInfo.any { it.index == next + offset } }.first { it }
                    requesters[next]?.requestFocus()
                }
            } else if (event.type == KeyEventType.KeyDown) {
                // Holding a direction keeps the row chosen at the first press, whatever the scroll has reached.
                val now = TimeSource.Monotonic.markNow()
                if (sticky.at == null || sticky.at!!.elapsedNow() > 450.milliseconds) {
                    val info = state.layoutInfo
                    sticky.offset = info.visibleItemsInfo.firstOrNull { it.index == index + offset }?.let { it.offset.y - info.beforeContentPadding } ?: 0
                }
                sticky.at = now
                val rowStart = next - next % columns + offset
                sticky.scroll?.cancel()
                sticky.scroll = scope.launch { state.animateScrollToItem(rowStart, -sticky.offset) }
                scope.launch {
                    snapshotFlow { state.layoutInfo.visibleItemsInfo.any { it.index == next + offset } }.first { it }
                    requesters[next]?.requestFocus()
                }
            }
            true
        }
    }
}

private class StickyRow {
    var at: TimeMark? = null
    var offset = 0
    var scroll: Job? = null
}
