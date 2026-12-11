package ovh.verbois.retrohub.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * Room for a focused item that grows past its box. A scrolling container clips what leaves its bounds, so a
 * scaled item at the edge loses part of its white frame. This widens the container by [horizontal] and [vertical]
 * on every side while keeping its layout size, so the extra room overlaps the margin around it; put an equal
 * `padding` (or `contentPadding`) right after the scroll modifier so the content stays where it was.
 */
fun Modifier.focusRoom(horizontal: Dp, vertical: Dp = Dp.Hairline): Modifier = layout { measurable, constraints ->
    val x = horizontal.roundToPx()
    val y = vertical.roundToPx()
    fun grow(value: Int, by: Int) = if (value == Constraints.Infinity) value else value + by
    val placeable = measurable.measure(
        Constraints(
            minWidth = grow(constraints.minWidth, 2 * x),
            maxWidth = grow(constraints.maxWidth, 2 * x),
            minHeight = grow(constraints.minHeight, 2 * y),
            maxHeight = grow(constraints.maxHeight, 2 * y),
        ),
    )
    layout((placeable.width - 2 * x).coerceAtLeast(0), (placeable.height - 2 * y).coerceAtLeast(0)) { placeable.place(-x, -y) }
}
