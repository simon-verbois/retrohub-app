package ovh.verbois.retrohub.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ovh.verbois.retrohub.ui.theme.Palette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val ORBIT_DOTS = 12
private val OrbitTail = floatArrayOf(1f, 0.7f, 0.45f, 0.28f, 0.16f)

/**
 * The loading mark: a ring of square pixels with a bright head and a fading tail that jumps from dot
 * to dot, like the orbit of the icon. Reduced motion freezes it. Replaces the circular spinner.
 */
@Composable
fun OrbitLoader(modifier: Modifier = Modifier.size(40.dp), color: Color = Palette.Accent) {
    val reduced = LocalReducedMotion.current
    val step by if (reduced) {
        androidx.compose.runtime.rememberUpdatedState(0f)
    } else {
        rememberInfiniteTransition(label = "orbit").animateFloat(
            0f,
            ORBIT_DOTS.toFloat(),
            infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
            label = "orbit-step",
        )
    }
    Canvas(modifier.clearAndSetSemantics { }) {
        val head = step.toInt() % ORBIT_DOTS
        val dot = (minOf(size.width, size.height) / 7f).roundToInt().coerceAtLeast(2).toFloat()
        val radius = (minOf(size.width, size.height) - dot) / 2f
        val centre = Offset(size.width / 2f, size.height / 2f)
        for (index in 0 until ORBIT_DOTS) {
            val behind = (head - index + ORBIT_DOTS) % ORBIT_DOTS
            val alpha = if (behind < OrbitTail.size) OrbitTail[behind] else 0.14f
            val angle = -PI / 2 + index * 2 * PI / ORBIT_DOTS
            val x = (centre.x + cos(angle).toFloat() * radius - dot / 2f).roundToInt().toFloat()
            val y = (centre.y + sin(angle).toFloat() * radius - dot / 2f).roundToInt().toFloat()
            drawRect(color.copy(alpha = alpha), Offset(x, y), Size(dot, dot))
        }
    }
}

/** A sprite drawn from rows of characters: [palette] gives a color to each, any other is empty. */
@Composable
fun PixelSprite(rows: List<String>, palette: Map<Char, Color>, modifier: Modifier = Modifier, pixel: Dp = 3.dp) {
    val columns = rows.maxOf { it.length }
    Canvas(modifier.size(pixel * columns, pixel * rows.size).clearAndSetSemantics { }) {
        val unit = pixel.toPx().roundToInt().coerceAtLeast(1).toFloat()
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, char ->
                palette[char]?.let { drawRect(it, Offset(x * unit, y * unit), Size(unit, unit)) }
            }
        }
    }
}

private val CartridgeRows =
    listOf(
        "############",
        "#..........#",
        "#.########.#",
        "#.#......#.#",
        "#.#.oooo.#.#",
        "#.#......#.#",
        "#.########.#",
        "#..........#",
        "############",
        "..#.#.#.#.#.",
    )

/** A game cartridge, the mark of every empty list. */
@Composable
fun EmptyCartridge(modifier: Modifier = Modifier, pixel: Dp = 4.dp, color: Color = Palette.Text) {
    PixelSprite(CartridgeRows, mapOf('#' to color, 'o' to Palette.Spark), modifier, pixel)
}

/** Nothing to show: the cartridge and one short sentence. */
@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier, color: Color = Palette.TextDim, style: TextStyle = MaterialTheme.typography.titleMedium) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        EmptyCartridge(color = color)
        Text(text, style = style, color = color, textAlign = TextAlign.Center)
    }
}

/** A progress bar made of whole blocks: 6 dp cells, 2 dp apart, filled from the left. */
@Composable
fun BlockProgress(fraction: Float, modifier: Modifier = Modifier, color: Color = Palette.Accent) {
    Canvas(modifier.height(8.dp).clip(PixelChip).clearAndSetSemantics { }) {
        drawBlocks(fraction.coerceIn(0f, 1f), color, Palette.Line)
    }
}

private fun DrawScope.drawBlocks(fraction: Float, color: Color, track: Color) {
    val cell = 6.dp.toPx().roundToInt().coerceAtLeast(2).toFloat()
    val gap = 2.dp.toPx().roundToInt().coerceAtLeast(1).toFloat()
    val count = ((size.width + gap) / (cell + gap)).toInt().coerceAtLeast(1)
    val used = count * (cell + gap) - gap
    val left = ((size.width - used) / 2f).roundToInt().toFloat()
    val lit = if (fraction <= 0f) 0 else (fraction * count).roundToInt().coerceIn(1, count)
    for (index in 0 until count) {
        drawRect(if (index < lit) color else track, Offset(left + index * (cell + gap), 0f), Size(cell, size.height))
    }
}
