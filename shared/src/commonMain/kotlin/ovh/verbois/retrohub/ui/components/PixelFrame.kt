package ovh.verbois.retrohub.ui.components

import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ovh.verbois.retrohub.ui.theme.Palette
import kotlin.math.roundToInt

/**
 * The shared pixel-rounded shape: a rectangle whose corners are cut in stairs of whole pixels, like the
 * icon's rounded squircle drawn on a grid. [corner] picks the size of the stair: [Corner.Small] is one
 * pixel, [Corner.Medium] two steps (2 then 1), [Corner.Large] three (3, 1, 1). [pixel] is the size of
 * one step (2 dp by default), rounded to whole device pixels so the edges stay crisp.
 */
class PixelShape(private val corner: Corner = Corner.Medium, private val pixel: Dp = 2.dp) : Shape {
    enum class Corner(internal val insets: List<Int>) {
        Small(listOf(1)),
        Medium(listOf(2, 1)),
        Large(listOf(3, 1, 1)),
    }

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val unit = with(density) { pixel.toPx() }.roundToInt().coerceAtLeast(1).toFloat()
        // A small element never gets corners wider than a third of its short side.
        val limit = (minOf(size.width, size.height) / 3f / unit).toInt().coerceAtLeast(0)
        val insets = corner.insets.let { if (it.size > limit) it.takeLast(limit) else it }
        if (insets.isEmpty()) return Outline.Rectangle(Rect(Offset0, size))
        val rows = insets.size
        // Top-left corner, clockwise from the left edge to the top edge.
        val topLeft = buildList {
            add(0f to rows * unit)
            for (k in rows - 1 downTo 0) {
                add(insets[k] * unit to (k + 1) * unit)
                add(insets[k] * unit to k * unit)
            }
        }
        val w = size.width
        val h = size.height
        val points = buildList {
            addAll(topLeft)
            topLeft.asReversed().forEach { (x, y) -> add(w - x to y) }
            topLeft.forEach { (x, y) -> add(w - x to h - y) }
            topLeft.asReversed().forEach { (x, y) -> add(x to h - y) }
        }
        val path = Path().apply {
            moveTo(points.first().first, points.first().second)
            points.drop(1).forEach { (x, y) -> lineTo(x, y) }
            close()
        }
        return Outline.Generic(path)
    }

    private companion object {
        val Offset0 = androidx.compose.ui.geometry.Offset.Zero
    }
}

/** Covers, panels and dialogs. */
val PixelCard = PixelShape(PixelShape.Corner.Large)

/** Buttons, rows, tiles. */
val PixelControl = PixelShape(PixelShape.Corner.Medium)

/** Chips, badges and key caps. */
val PixelChip = PixelShape(PixelShape.Corner.Small)

/** The hard drop shadow of the identity: the shape itself, moved down, flat, no blur. */
fun Modifier.pixelShadow(shape: Shape, offset: Dp = 3.dp, color: Color? = null): Modifier = if (offset <= 0.dp) {
    this
} else {
    drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val shade = color ?: Palette.Shadow.copy(alpha = 0.42f)
        val dy = offset.toPx()
        onDrawBehind { translate(0f, dy) { drawOutline(outline, shade) } }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOutline(outline: Outline, color: Color) {
    when (outline) {
        is Outline.Generic -> drawPath(outline.path, color)
        is Outline.Rectangle -> drawRect(color, outline.rect.topLeft, outline.rect.size)
        is Outline.Rounded -> drawPath(Path().apply { addRoundRect(outline.roundRect) }, color)
    }
}

/**
 * The identity frame of a key shape: a hard offset shadow, a contour of [outline] ([width] thick) and a
 * clip to [shape]. Put the background after it. [outline] null keeps the shadow and the clip only,
 * for shapes that already sit on a dark area.
 */
fun Modifier.pixelFrame(
    shape: Shape = PixelControl,
    outline: Color? = Palette.Ink,
    width: Dp = 2.dp,
    shadow: Dp = 3.dp,
    shadowColor: Color? = null,
): Modifier = pixelShadow(shape, shadow, shadowColor)
    .clip(shape)
    .then(if (outline != null) Modifier.border(width, outline, shape) else Modifier)
