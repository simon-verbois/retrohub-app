package ovh.verbois.retrohub.ui.sky

import ovh.verbois.retrohub.emulation.SkyMode

/**
 * Everything the painter needs for one moment: the sky colours, where the sun and the moon are (null when they are
 * not in the sky). The moon is always full: it sits where a full moon would, rising as the sun sets.
 */
class SkyFrame(val look: SkyLook, val sun: SkyPosition?, val moon: SkyPosition?) {
    companion object {
        /** The sky at [hour] (local clock, 0..24) of the [dayOfYear] for a place. A fixed [mode] shows a day or a night that does not move. */
        fun at(mode: SkyMode, place: Place, utcOffsetHours: Double, dayOfYear: Int, hour: Double): SkyFrame = when (mode) {
            SkyMode.DAY -> SkyFrame(SkyLook.forAltitude(52.0), SkyPosition(52.0, 38.0), null)

            SkyMode.NIGHT -> SkyFrame(SkyLook.forAltitude(-40.0), null, SkyPosition(48.0, 34.0))

            SkyMode.AUTO -> {
                val day = Solar.day(place, dayOfYear, utcOffsetHours)
                val sun = day.sun(hour)
                val look = SkyLook.forAltitude(sun.altitude)
                val moon = day.moon(hour)
                SkyFrame(look, sun.takeIf { it.altitude > -4 }, moon.takeIf { it.altitude > -2 && look.night > 0.2f })
            }
        }
    }
}
