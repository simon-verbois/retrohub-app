package ovh.verbois.retrohub.ui.sky

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/** Size of one sky pixel, in the 3 dp step of the pixel-rounded interface. */
private val PixelSize = 3.dp

/** Ordered dither: a pixel takes the next colour when its cell is under the gradient's fraction. */
private val Bayer = arrayOf(intArrayOf(0, 8, 2, 10), intArrayOf(12, 4, 14, 6), intArrayOf(3, 11, 1, 9), intArrayOf(15, 7, 13, 5))

private val Ink = 0x041653

/**
 * The pixel sky: dithered colour bands, blocky clouds, stars, a pixel sun and a moon with its phase,
 * and a city skyline whose windows light up with the night. Everything lives on one grid of [PixelSize] cells and
 * moves in whole cells, so it matches the pixel-rounded interface. [time] is read while drawing, which keeps the
 * animation out of composition.
 */
@Composable
fun PixelSky(frame: SkyFrame, dark: Boolean, time: () -> Float, modifier: Modifier = Modifier) {
    val bitmaps = remember { SkyBitmapCache() }
    Box(
        modifier.fillMaxSize().drawWithCache {
            val cell = max(1f, PixelSize.toPx().roundToInt().toFloat())
            val cols = ceil(size.width / cell).toInt().coerceAtLeast(1)
            val rows = ceil(size.height / cell).toInt().coerceAtLeast(1)
            val grid = Grid(cell, cols, rows, (size.height - rows * cell).roundToInt())
            val dim = if (dark) 0.8f else 1f
            val sky = bitmaps.get(frame.look, dim, cols, rows, this, layoutDirection)
            val scene = Scene.of(cols, rows)
            onDrawBehind { with(grid) { paint(sky, scene, frame, dim, time()) } }
        },
    )
}

/** Where the sky grid sits on the screen: whole pixels of [cell] px, anchored to the bottom edge. */
private class Grid(val cell: Float, val cols: Int, val rows: Int, val originY: Int) {
    fun DrawScope.fill(x: Int, y: Int, w: Int, h: Int, color: Color) {
        if (x >= cols || y >= rows || x + w <= 0 || y + h <= 0) return
        drawRect(color, Offset(x * cell, originY + y * cell), Size(w * cell, h * cell))
    }

    fun DrawScope.paint(sky: ImageBitmap, scene: Scene, frame: SkyFrame, dim: Float, time: Float) {
        val look = frame.look
        drawImage(
            sky,
            srcSize = IntSize(cols, rows),
            dstOffset = IntOffset(0, originY),
            dstSize = IntSize((cols * cell).roundToInt(), (rows * cell).roundToInt()),
            filterQuality = FilterQuality.None,
        )
        val night = look.night
        stars(scene, night, time)
        if (night > 0.6f) shootingStar(time, night)
        frame.sun?.let { sun(it, look) }
        frame.moon?.let { moon(it, night) }
        clouds(scene, look, dim, time)
        skyline(scene, look, dim, time)
    }

    // ——— Sun and moon ———

    /** Sky position to grid cell: the hour angle sweeps left to right, the height rises from the skyline. */
    private fun cellOf(position: SkyPosition): Pair<Int, Int> {
        val horizon = rows * 0.80
        val top = rows * 0.15
        val x = cols * (0.5 + (position.hourAngle / 90.0).coerceIn(-1.0, 1.0) * 0.4)
        val y = horizon - (position.altitude.coerceIn(-8.0, 70.0) / 70.0) * (horizon - top)
        return x.roundToInt() to y.roundToInt()
    }

    /** A round disc of [radius] cells with a stepped, dithered halo; low in the sky it warms to orange. */
    private fun DrawScope.sun(position: SkyPosition, look: SkyLook) {
        val (cx, cy) = cellOf(position)
        val radius = 5
        val warm = look.warmth
        val core = Color(0xFF000000.toInt() or mix(0xFFF6C8, 0xFFE0A0, warm))
        val ring = Color(0xFF000000.toInt() or mix(0xFFD23F, 0xFF8F3A, warm))
        val halo = Color(0xFF000000.toInt() or mix(0xFFFFFF, mix(0xFFD23F, 0xFF8F3A, warm), 0.55f))
        val reach = radius + 5
        for (dy in -reach..reach) {
            for (dx in -reach..reach) {
                val d2 = dx * dx + dy * dy
                val x = cx + dx
                val y = cy + dy
                when {
                    d2 <= radius * radius + radius -> fill(x, y, 1, 1, if (d2 > (radius - 1.5f) * (radius - 1.5f)) ring else core)
                    d2 <= (radius + 2) * (radius + 2) && (x + y) % 2 == 0 -> fill(x, y, 1, 1, halo.copy(alpha = 0.22f))
                    d2 <= (radius + 4.5f) * (radius + 4.5f) && x % 2 == 0 && y % 2 == 0 -> fill(x, y, 1, 1, halo.copy(alpha = 0.13f))
                }
            }
        }
    }

    /** The moon: a full pixel-art disc (outline, light body, shaded lower right, craters), whatever the date. */
    private fun DrawScope.moon(position: SkyPosition, night: Float) {
        val (cx, cy) = cellOf(position)
        val visible = (night * 1.4f).coerceIn(0f, 1f)
        val outline = Color(0xFF8FA8DC).copy(alpha = visible)
        val body = Color(0xFFF4F7FF).copy(alpha = visible)
        val shade = Color(0xFFD5E2F6).copy(alpha = visible)
        val crater = Color(0xFFB3C6E6).copy(alpha = visible)
        val glint = Color.White.copy(alpha = visible)
        val halo = Color(0xFFBFD9FF).copy(alpha = 0.11f * visible)
        val radius = MOON_RADIUS
        fun inside(dx: Int, dy: Int) = dx * dx + dy * dy <= radius * radius + radius
        val reach = radius + 4
        for (dy in -reach..reach) {
            for (dx in -reach..reach) {
                val x = cx + dx
                val y = cy + dy
                if (inside(dx, dy)) {
                    val edge = !inside(dx - 1, dy) || !inside(dx + 1, dy) || !inside(dx, dy - 1) || !inside(dx, dy + 1)
                    val color = when {
                        edge -> outline
                        (dx to dy) in MoonGlints -> glint
                        MoonCraters.any { (cxr, cyr) -> dx - cxr in 0..1 && dy - cyr in 0..1 } -> crater
                        dx + dy >= 4 -> shade
                        else -> body
                    }
                    fill(x, y, 1, 1, color)
                } else if (dx * dx + dy * dy <= (radius + 3) * (radius + 3) && (x + y) % 2 == 0) {
                    fill(x, y, 1, 1, halo)
                }
            }
        }
    }

    // ——— Stars, clouds ———

    private fun DrawScope.stars(scene: Scene, night: Float, time: Float) {
        val level = ((night - 0.15f) * 1.4f).coerceIn(0f, 1f)
        if (level <= 0.02f) return
        for (star in scene.stars) {
            val twinkle = if (floor(time * 0.8f + star.phase).toInt() % 3 == 0) 0.35f else 1f
            val alpha = (if (star.big) 0.95f else 0.6f) * twinkle * level
            val color = (if (star.big) Color(0xFF8AF4FF) else Color.White).copy(alpha = alpha)
            fill(star.x, star.y, 1, 1, color)
            if (star.big) {
                fill(star.x - 1, star.y, 1, 1, color)
                fill(star.x + 1, star.y, 1, 1, color)
                fill(star.x, star.y - 1, 1, 1, color)
                fill(star.x, star.y + 1, 1, 1, color)
            }
        }
    }

    private fun DrawScope.shootingStar(time: Float, night: Float) {
        val phase = time % 12f
        if (phase >= 1.2f) return
        val x = (cols * 0.85f - phase * cols * 0.35f).toInt()
        val y = (rows * 0.06f + phase * rows * 0.25f).toInt()
        for (k in 0 until 8) fill(x + k * 2, y - k, 2, 1, Color.White.copy(alpha = (1f - k / 8f) * night))
    }

    /** White by day, tinted warm at dusk, dim blue by night; the base row of each cloud is shaded. */
    private fun DrawScope.clouds(scene: Scene, look: SkyLook, dim: Float, time: Float) {
        val night = look.night
        val base = mix(mix(0xFFFFFF, 0xFFCDA8, look.warmth * 0.85f), 0x7F93E0, night)
        val shade = mix(base, mix(0x5F7FE0, 0x4A5EB0, night), 0.45f)
        for (cloud in scene.clouds) {
            val shape = cloud.shape
            val span = cols + shape.width * 2
            val x = floorMod(cloud.x - (time * cloud.speed).toInt(), span) - shape.width
            val alpha = (if (cloud.near) 0.82f else 0.5f) * (1f - night * 0.62f)
            val bodyColor = Color(0xFF000000.toInt() or dimmed(base, dim)).copy(alpha = alpha)
            val shadeColor = Color(0xFF000000.toInt() or dimmed(shade, dim)).copy(alpha = alpha)
            shape.rows.forEachIndexed { row, line ->
                var start = -1
                for (column in 0..line.length) {
                    val filled = column < line.length && line[column] != '.'
                    if (filled && start < 0) start = column
                    if (!filled && start >= 0) {
                        fill(x + start, cloud.y + row, column - start, 1, if (line[start] == '=') shadeColor else bodyColor)
                        start = -1
                    }
                }
            }
        }
    }

    // ——— City ———

    private fun DrawScope.skyline(scene: Scene, look: SkyLook, dim: Float, time: Float) {
        val horizon = look.horizon
        val far = Color(0xFF000000.toInt() or dimmed(mix(horizon, Ink, 0.30f), dim))
        val near = Color(0xFF000000.toInt() or dimmed(mix(horizon, Ink, 0.62f), dim))
        for (building in scene.buildings) {
            val color = if (building.near) near else far
            fill(building.x, building.top, building.width, rows - building.top, color)
            if (building.roofBox) fill(building.x + building.width / 2 - 1, building.top - 1, 3, 1, color)
            if (building.antenna > 0) fill(building.x + building.width / 2, building.top - building.antenna, 1, building.antenna, color)
        }
        // Windows: the more night, the more lit; a few flicker.
        val density = 0.02f + 0.58f * look.night.coerceIn(0f, 1f)
        val lit = Color(0xFFFFE08C).copy(alpha = 0.9f)
        for (window in scene.windows) {
            val on = window.q < density || (window.q < density + 0.04f && (floor(time * 0.5f).toInt() + window.x) % 3 > 0)
            if (on) fill(window.x, window.y, 1, 2, lit)
        }
    }

    private fun dimmed(color: Int, dim: Float): Int {
        val r = (((color shr 16) and 0xFF) * dim).roundToInt()
        val g = (((color shr 8) and 0xFF) * dim).roundToInt()
        val b = ((color and 0xFF) * dim).roundToInt()
        return (r shl 16) or (g shl 8) or b
    }

    private fun floorMod(value: Int, by: Int): Int = ((value % by) + by) % by
}

// ——— Layout of the scene, drawn once per size from a fixed seed so it never jumps ———

private class Star(val x: Int, val y: Int, val phase: Float, val big: Boolean)

private class CloudShape(val rows: List<String>) {
    val width = rows.maxOf { it.length }
}

private class Cloud(val shape: CloudShape, val x: Int, val y: Int, val near: Boolean, val speed: Float)

private class Building(val x: Int, val width: Int, val top: Int, val near: Boolean, val roofBox: Boolean, val antenna: Int)

private class Window(val x: Int, val y: Int, val q: Float)

private class Scene(val stars: List<Star>, val clouds: List<Cloud>, val buildings: List<Building>, val windows: List<Window>) {
    companion object {
        /** '#' is the body of a cloud and '=' its shaded base; '.' is empty. */
        private val SmallClouds = listOf(
            CloudShape(listOf("..####..", ".######.", "########", "========")),
            CloudShape(listOf("...###....", ".########.", "##########", "==========")),
        )
        private val LargeClouds = listOf(
            CloudShape(listOf("....######....", "..##########..", ".############.", "##############", "==============")),
            CloudShape(listOf("......####......", "...##########...", ".##############.", "################", "================")),
            CloudShape(listOf("..####.........", ".######..####..", "###############", "###############", "===============")),
        )

        fun of(cols: Int, rows: Int): Scene {
            val random = Random(7)
            val stars = List(max(24, cols * rows / 760)) {
                Star(random.nextInt(cols), random.nextInt((rows * 0.78f).toInt().coerceAtLeast(1)), random.nextFloat() * 6f, random.nextFloat() > 0.86f)
            }
            val farCount = max(4, cols / 28)
            val nearCount = max(3, cols / 45)
            val clouds = List(farCount) {
                Cloud(SmallClouds[random.nextInt(SmallClouds.size)], random.nextInt(cols), (rows * (0.07f + random.nextFloat() * 0.42f)).toInt(), false, 0.9f)
            } + List(nearCount) {
                Cloud(LargeClouds[random.nextInt(LargeClouds.size)], random.nextInt(cols), (rows * (0.18f + random.nextFloat() * 0.42f)).toInt(), true, 2.4f)
            }
            val buildings = ArrayList<Building>()
            val windows = ArrayList<Window>()
            for (near in listOf(false, true)) {
                var x = if (near) -3 else 0
                val tallest = if (near) 0.19f else 0.27f
                val shortest = if (near) 0.07f else 0.13f
                val widths = if (near) 6..10 else 8..14
                while (x < cols) {
                    val width = widths.first + random.nextInt(widths.last - widths.first + 1)
                    val height = (rows * (shortest + random.nextFloat() * (tallest - shortest))).toInt() / 2 * 2
                    val top = rows - height
                    buildings += Building(x, width, top, near, random.nextFloat() > 0.6f, if (random.nextFloat() > 0.82f) 3 + random.nextInt(3) else 0)
                    if (near) {
                        var wy = top + 3
                        while (wy < rows - 3) {
                            var wx = x + 1
                            while (wx < x + width - 1) {
                                windows += Window(wx, wy, random.nextFloat())
                                wx += 2
                            }
                            wy += 4
                        }
                    }
                    x += width + 1
                }
            }
            return Scene(stars, clouds, buildings, windows)
        }
    }
}

// ——— The sky colours, baked into a bitmap ———

/** Keeps the last sky bitmap: it is drawn again only when the colours, the size or the dimming change. */
private class SkyBitmapCache {
    private var key: List<Any>? = null
    private var image: ImageBitmap? = null

    fun get(look: SkyLook, dim: Float, cols: Int, rows: Int, density: Density, direction: LayoutDirection): ImageBitmap {
        val next = listOf(look.from, look.to, look.mix, dim, cols, rows)
        image?.takeIf { next == key }?.let { return it }
        return bake(look, dim, cols, rows, density, direction).also {
            key = next
            image = it
        }
    }

    /**
     * One row of the dither is only four pixels wide (the pattern repeats), so the sky is baked as a 4 × rows tile
     * and spread over the width by a repeating shader, instead of painting tens of thousands of single pixels.
     */
    private fun bake(look: SkyLook, dim: Float, cols: Int, rows: Int, density: Density, direction: LayoutDirection): ImageBitmap {
        fun color(band: Int): Color {
            val value = look.band(band)
            val r = (((value shr 16) and 0xFF) * dim).roundToInt()
            val g = (((value shr 8) and 0xFF) * dim).roundToInt()
            val b = ((value and 0xFF) * dim).roundToInt()
            return Color(r, g, b)
        }
        val tile = ImageBitmap(4, rows)
        CanvasDrawScope().draw(density, direction, Canvas(tile), Size(4f, rows.toFloat())) {
            for (y in 0 until rows) {
                val v = y / (rows - 1).coerceAtLeast(1).toDouble() * (SkyBands.BANDS - 1)
                val band = floor(v).toInt().coerceAtMost(SkyBands.BANDS - 2)
                val fraction = v - band
                for (x in 0 until 4) {
                    val next = fraction > (Bayer[y and 3][x] + 0.5) / 16
                    drawRect(color(if (next) band + 1 else band), Offset(x.toFloat(), y.toFloat()), Size(1f, 1f))
                }
            }
        }
        val sky = ImageBitmap(cols, rows)
        CanvasDrawScope().draw(density, direction, Canvas(sky), Size(cols.toFloat(), rows.toFloat())) {
            drawRect(ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Clamp)), Offset.Zero, Size(cols.toFloat(), rows.toFloat()))
        }
        return sky
    }
}

private const val MOON_RADIUS = 6

/** Top-left cells (relative to the centre) of the 2×2 craters. */
private val MoonCraters = listOf(2 to -3, -3 to 1, 1 to 3)

private val MoonGlints = setOf(-3 to -3, -2 to -4, -4 to -2)
