package ovh.verbois.retrohub.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.Font
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.departure_mono
import kotlin.math.roundToInt

/** Departure Mono is drawn on an 11 pixel em: one font pixel is `size / 11`. */
private const val EM_PIXELS = 11f

/** Bias towards the bigger size, so small text on a scaled console density never drops under 3 pixels. */
private const val ROUND_BIAS = 0.15f

/** The one font of the interface. It has a single weight: every weight maps to it, nothing is faked. */
@Composable
fun pixelFontFamily(): FontFamily {
    val regular = Font(Res.font.departure_mono, FontWeight.Normal)
    return FontFamily(
        Font(Res.font.departure_mono, FontWeight.Light),
        regular,
        Font(Res.font.departure_mono, FontWeight.Medium),
        Font(Res.font.departure_mono, FontWeight.SemiBold),
        Font(Res.font.departure_mono, FontWeight.Bold),
        Font(Res.font.departure_mono, FontWeight.ExtraBold),
    )
}

/**
 * Puts a text style on the font grid: the size becomes a whole number of screen pixels per font
 * pixel, and the line height and the letter spacing whole multiples of that pixel. Any other size
 * smears the stairs of the glyphs. Snapping an already snapped style changes nothing.
 */
fun TextStyle.pixelSnapped(density: Density): TextStyle {
    if (fontSize.type != TextUnitType.Sp) return this
    return with(density) {
        val unit = (fontSize.toPx() / EM_PIXELS + ROUND_BIAS).roundToInt().coerceAtLeast(2)

        fun TextUnit.onGrid(): TextUnit = if (type == TextUnitType.Sp) ((toPx() / unit).roundToInt() * unit).toFloat().toSp() else this
        copy(
            fontSize = (unit * EM_PIXELS).toSp(),
            lineHeight = lineHeight.onGrid(),
            letterSpacing = letterSpacing.onGrid(),
        )
    }
}

fun Typography.pixelSnapped(density: Density): Typography = copy(
    displayLarge = displayLarge.pixelSnapped(density),
    displayMedium = displayMedium.pixelSnapped(density),
    displaySmall = displaySmall.pixelSnapped(density),
    headlineLarge = headlineLarge.pixelSnapped(density),
    headlineMedium = headlineMedium.pixelSnapped(density),
    headlineSmall = headlineSmall.pixelSnapped(density),
    titleLarge = titleLarge.pixelSnapped(density),
    titleMedium = titleMedium.pixelSnapped(density),
    titleSmall = titleSmall.pixelSnapped(density),
    bodyLarge = bodyLarge.pixelSnapped(density),
    bodyMedium = bodyMedium.pixelSnapped(density),
    bodySmall = bodySmall.pixelSnapped(density),
    labelLarge = labelLarge.pixelSnapped(density),
    labelMedium = labelMedium.pixelSnapped(density),
    labelSmall = labelSmall.pixelSnapped(density),
)

/** A font size on the grid, for the few texts that set their own size. */
@Composable
fun pixelSp(size: Float): TextUnit = TextStyle(fontSize = size.sp).pixelSnapped(LocalDensity.current).fontSize

/** The text style used when no explicit weight is wanted: single weight, no synthetic bold or italic. */
internal val NoSynthesis = FontSynthesis.None
