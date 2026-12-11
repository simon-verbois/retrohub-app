package ovh.verbois.retrohub.ui.sky

import ovh.verbois.retrohub.emulation.SkyMode

/**
 * Everything the painter needs for one moment: the sky colours, where the sun and the moon are (null when they are
 * not in the sky) and the moon's phase.
 */
class SkyFrame(
    val look: SkyLook,
    val sun: SkyPosition?,
    val moon: SkyPosition?,
    /** Lit fraction of the moon (0 new, 1 full). */
    val moonLit: Float,
    /** The lit side is the right one while the moon waxes, the left one while it wanes. */
    val moonWaxing: Boolean,
) {
    companion object {
        /**
         * The sky at [hour] (local clock, 0..24) of the [dayOfYear] for a place. [epochMillis] only tells the
         * moon's phase. A fixed [mode] shows a day or a night that does not move, with the real phase of the moon.
         */
        fun at(mode: SkyMode, place: Place, utcOffsetHours: Double, dayOfYear: Int, hour: Double, epochMillis: Long): SkyFrame {
            val age = Solar.moonAge(epochMillis)
            val lit = Solar.moonLit(age).toFloat()
            // Seen from the southern hemisphere the lit side of the moon is mirrored.
            val waxing = (age < SYNODIC_MONTH / 2) == (place.latitude >= 0)
            return when (mode) {
                SkyMode.DAY -> SkyFrame(SkyLook.forAltitude(52.0), SkyPosition(52.0, 38.0), null, lit, waxing)

                SkyMode.NIGHT -> SkyFrame(SkyLook.forAltitude(-40.0), null, SkyPosition(48.0, 34.0), lit, waxing)

                SkyMode.AUTO -> {
                    val day = Solar.day(place, dayOfYear, utcOffsetHours)
                    val sun = day.sun(hour)
                    val look = SkyLook.forAltitude(sun.altitude)
                    val moon = day.moon(hour, age)
                    SkyFrame(
                        look,
                        sun.takeIf { it.altitude > -4 },
                        moon.takeIf { it.altitude > -2 && look.night > 0.2f },
                        lit,
                        waxing,
                    )
                }
            }
        }
    }
}
