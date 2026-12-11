package ovh.verbois.retrohub.ui.components

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
                // Holding a direction keeps the row chosen at the first press, whatever the scroll has reached. It is read
                // only once the grid has come to rest: a press during the previous scroll would take its half-way
                // position for the row.
                val now = TimeSource.Monotonic.markNow()
                val resting = sticky.at == null ||
                    (sticky.at!!.elapsedNow() > 450.milliseconds && !state.isScrollInProgress && sticky.scroll?.isActive != true)
                if (resting) {
                    sticky.offset = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index + offset }?.offset?.y ?: 0
                }
                sticky.at = now
                sticky.scroll?.cancel()
                sticky.scroll = scope.launch { state.placeRow(next + offset, sticky.offset) }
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

/**
 * Scrolls until the row of the item at [index] starts [offset] px under the padded top of the viewport (the offset of an
 * item is counted from there, not from the edge of the viewport). A row far from the viewport is first brought into view,
 * then the distance is read from the row itself and checked again once the scroll has settled. Another scroll (the one
 * that reveals the newly selected tile) can interrupt it at any moment: it starts again from where that left the grid.
 */
private suspend fun LazyGridState.placeRow(index: Int, offset: Int) {
    repeat(4) {
        try {
            if (layoutInfo.visibleItemsInfo.none { it.index == index }) {
                animateScrollToItem(index, -offset)
                // The layout of the new position is published with the next frame.
                withTimeoutOrNull(500) { snapshotFlow { layoutInfo.visibleItemsInfo.any { it.index == index } }.first { it } }
            }
            val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
            val delta = item.offset.y - offset
            if (delta == 0) return
            animateScrollBy(delta.toFloat())
            withFrameNanos { }
            withFrameNanos { }
        } catch (e: CancellationException) {
            // A scroll that took over interrupts this one without cancelling the job; a real cancellation stops here.
            currentCoroutineContext().ensureActive()
            withFrameNanos { }
        }
    }
}
