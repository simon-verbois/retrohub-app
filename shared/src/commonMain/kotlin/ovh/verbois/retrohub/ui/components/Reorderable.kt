package ovh.verbois.retrohub.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.compose.runtime.key as composeKey

/**
 * A column whose items the player reorders by dragging their handle. [item] receives the key and the modifier that
 * makes any element the drag handle; [onMove] is asked to put the key at its new position as the finger passes the
 * neighbours, so [keys] is always the order being shown. Items may have different heights.
 */
@Composable
fun <K : Any> ReorderableColumn(
    keys: List<K>,
    onMove: (key: K, to: Int) -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = Dp(0f),
    item: @Composable (key: K, handle: Modifier, dragging: Boolean) -> Unit,
) {
    val heights = remember { mutableStateMapOf<K, Int>() }
    var dragged by remember { mutableStateOf<K?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val current by rememberUpdatedState(keys)
    val move by rememberUpdatedState(onMove)
    val gap = with(LocalDensity.current) { spacing.toPx() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
        for (key in keys) {
            composeKey(key) {
                val isDragged = dragged == key
                val handle = Modifier.pointerInput(key) {
                    detectDragGestures(
                        onDragStart = {
                            dragged = key
                            offset = 0f
                        },
                        onDragEnd = {
                            dragged = null
                            offset = 0f
                        },
                        onDragCancel = {
                            dragged = null
                            offset = 0f
                        },
                    ) { change, amount ->
                        change.consume()
                        offset += amount.y
                        val index = current.indexOf(key)
                        val own = (heights[key] ?: 0).toFloat()
                        val next = current.getOrNull(index + 1)
                        val previous = current.getOrNull(index - 1)
                        if (next != null && offset > own / 2 + gap + (heights[next] ?: 0) / 2f) {
                            offset -= (heights[next] ?: 0) + gap
                            move(key, index + 1)
                        } else if (previous != null && offset < -(own / 2 + gap + (heights[previous] ?: 0) / 2f)) {
                            offset += (heights[previous] ?: 0) + gap
                            move(key, index - 1)
                        }
                    }
                }
                Box(
                    Modifier.onSizeChanged { heights[key] = it.height }
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer { translationY = if (isDragged) offset else 0f }
                        .alpha(if (isDragged) 0.92f else 1f),
                ) {
                    item(key, handle, isDragged)
                }
            }
        }
    }
}
