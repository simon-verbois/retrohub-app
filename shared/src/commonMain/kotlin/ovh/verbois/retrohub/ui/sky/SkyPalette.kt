package ovh.verbois.retrohub.ui.sky

import kotlin.math.abs
import kotlin.math.roundToInt

/** Ten colour bands from the top of the sky down to the horizon, as 0xRRGGBB. */
class SkyBands(val colors: IntArray) {
    init {
        require(colors.size == BANDS)
    }

    companion object {
        const val BANDS = 10

        /** Bands taken along a gradient given as (position 0..1, colour) stops. */
        fun gradient(vararg stops: Pair<Double, Int>): SkyBands = SkyBands(
            IntArray(BANDS) { band ->
                val position = band / (BANDS - 1.0)
                var index = 0
                while (index < stops.size - 2 && position > stops[index + 1].first) index++
                val (start, from) = stops[index]
                val (end, to) = stops[index + 1]
                mix(from, to, ((position - start) / (end - start)).coerceIn(0.0, 1.0).toFloat())
            },
        )
    }
}

/** The three skies the clock moves between. The day is a true day: azure above, pale at the horizon. */
object SkyColors {
    val Day = SkyBands.gradient(0.0 to 0x0B63E2, 0.6 to 0x1B7BEA, 1.0 to 0x8FD3FF)
    val Dusk = SkyBands.gradient(0.0 to 0x26338F, 0.55 to 0x6A3F9C, 1.0 to 0xC4566C)
    val Night = SkyBands.gradient(0.0 to 0x0B1A66, 1.0 to 0x030A30)
}

/**
 * The sky for a height of the sun: the two palettes it sits between and how far, how deep the night is (stars,
 * lit windows, the moon) and how warm the light is (low sun, tinted clouds).
 */
data class SkyLook(val from: SkyBands, val to: SkyBands, val mix: Float, val night: Float, val warmth: Float) {
    /** Colour of a band once the two palettes are mixed, 0xRRGGBB. */
    fun band(index: Int): Int = mix(from.colors[index], to.colors[index], mix)

    val horizon: Int get() = band(SkyBands.BANDS - 1)

    companion object {
        /**
         * Night below -9° of sun, dusk around the horizon, day above 10°. The mix moves in 1/24 steps, so the sky
         * is drawn again at most a few dozen times across a twilight.
         */
        fun forAltitude(altitude: Double): SkyLook {
            val (from, to, raw) = when {
                altitude <= -9 -> Triple(SkyColors.Night, SkyColors.Night, 0.0)
                altitude < -2 -> Triple(SkyColors.Night, SkyColors.Dusk, (altitude + 9) / 7)
                altitude < 10 -> Triple(SkyColors.Dusk, SkyColors.Day, (altitude + 2) / 12)
                else -> Triple(SkyColors.Day, SkyColors.Day, 0.0)
            }
            val mix = ((raw * 24).roundToInt() / 24.0).toFloat()
            val night = ((-altitude - 1) / 6).coerceIn(0.0, 1.0).toFloat()
            val warmth = (1 - abs(altitude - 1) / 9).coerceIn(0.0, 1.0).toFloat()
            return SkyLook(from, to, mix, night, warmth)
        }
    }
}

/** Linear mix of two 0xRRGGBB colours. */
fun mix(from: Int, to: Int, amount: Float): Int {
    fun channel(shift: Int): Int {
        val a = (from shr shift) and 0xFF
        val b = (to shr shift) and 0xFF
        return (a + (b - a) * amount).roundToInt().coerceIn(0, 255)
    }
    return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}
