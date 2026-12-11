package ovh.verbois.retrohub.ui.sky

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** A point on Earth, in degrees (north and east positive). */
data class Place(val latitude: Double, val longitude: Double)

/** Height of a body above the horizon and its angle from the meridian (negative before it), in degrees. */
data class SkyPosition(val altitude: Double, val hourAngle: Double)

/**
 * The sun for one day at one place: when it crosses the meridian, rises and sets, and where it stands at a given
 * hour. [sunrise] and [sunset] are null at the poles, where the sun does not cross the horizon that day.
 */
class SunDay internal constructor(
    private val place: Place,
    private val declination: Double,
    /** Local clock hour (0..24) of the solar noon. */
    val noon: Double,
    val sunrise: Double?,
    val sunset: Double?,
    val polarDay: Boolean,
    val polarNight: Boolean,
) {
    /** The sun at the local [hour] (0..24). */
    fun sun(hour: Double): SkyPosition = position(place, declination, 15.0 * (hour - noon))

    /**
     * The moon at the local [hour]. Its transit follows the solar noon by [moonAge] / the synodic month of a day
     * (a new moon crosses with the sun, a full one at midnight), and its declination swings opposite to the sun's
     * as it fills. Good to a few degrees, which is all a painted sky needs.
     */
    fun moon(hour: Double, moonAge: Double): SkyPosition {
        val phase = 2 * PI * moonAge / SYNODIC_MONTH
        return position(place, declination * cos(phase), 15.0 * (hour - noon - 24.0 * moonAge / SYNODIC_MONTH))
    }

    private fun position(place: Place, declination: Double, hourAngle: Double): SkyPosition {
        val latitude = place.latitude.rad
        val angle = hourAngle.rad
        val sine = sin(latitude) * sin(declination) + cos(latitude) * cos(declination) * cos(angle)
        return SkyPosition(asin(sine.coerceIn(-1.0, 1.0)).deg, ((hourAngle + 180.0).mod(360.0)) - 180.0)
    }
}

object Solar {
    /** Sun of the [dayOfYear] (1..366) at [place], for a clock that is [utcOffsetHours] from UTC that day. */
    fun day(place: Place, dayOfYear: Int, utcOffsetHours: Double): SunDay {
        val latitude = place.latitude.rad
        val declination = (23.44 * sin(2 * PI * (284 + dayOfYear) / 365.0)).rad
        val b = 2 * PI * (dayOfYear - 81) / 364.0
        val equationOfTime = 9.87 * sin(2 * b) - 7.53 * cos(b) - 1.5 * sin(b) // minutes
        val noon = 12.0 - place.longitude / 15.0 + utcOffsetHours - equationOfTime / 60.0
        // The sun rises and sets when its centre is 0.833° under the horizon (disc radius and refraction).
        val cosine = (sin((-0.833).rad) - sin(latitude) * sin(declination)) / (cos(latitude) * cos(declination))
        val half = if (cosine > 1 || cosine < -1) null else acos(cosine).deg / 15.0
        return SunDay(
            place,
            declination,
            noon,
            half?.let { noon - it },
            half?.let { noon + it },
            polarDay = cosine < -1,
            polarNight = cosine > 1,
        )
    }

    /** Days since the last new moon (0..29.53), from the Unix time in milliseconds. */
    fun moonAge(epochMillis: Long): Double {
        val julianDay = epochMillis / 86_400_000.0 + 2_440_587.5
        return (julianDay - NEW_MOON_2000).mod(SYNODIC_MONTH)
    }

    /** Fraction of the moon's disc that is lit (0 new, 1 full). */
    fun moonLit(age: Double): Double = (1 - cos(2 * PI * age / SYNODIC_MONTH)) / 2

    /** The hour as `HH:MM`, for tests and diagnostics. */
    fun clock(hour: Double): String {
        val wrapped = hour.mod(24.0)
        val minutes = floor(wrapped * 60 + 0.5).toInt() % (24 * 60)
        return "${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"
    }
}

internal const val SYNODIC_MONTH = 29.530588853

/** Julian day of the new moon of 6 January 2000, 18:14 UTC. */
private const val NEW_MOON_2000 = 2_451_550.26

private val Double.rad get() = this * PI / 180.0
private val Double.deg get() = this * 180.0 / PI

/**
 * Where the device is, as far as the time zone tells: a reference city of the zone, or for an unknown zone the
 * meridian of its UTC offset. No location permission, nothing leaves the device.
 */
object SkyPlaces {
    fun forZone(zoneId: String, utcOffsetHours: Double): Place {
        ZONES[zoneId]?.let { return Place(it.first, it.second) }
        // Unknown zone: the longitude of its offset and a mid latitude, south for the zones that live there.
        val south = zoneId.startsWith("Australia/") || zoneId.startsWith("Antarctica/")
        return Place(if (south) -33.0 else 45.0, (utcOffsetHours * 15.0).coerceIn(-180.0, 180.0))
    }

    /** True when the zone is in the table, which tests use to guard the common ones. */
    fun knows(zoneId: String): Boolean = zoneId in ZONES

    private val ZONES: Map<String, Pair<Double, Double>> = mapOf(
        // Europe
        "Europe/Paris" to (48.85 to 2.35), "Europe/London" to (51.51 to -0.13), "Europe/Dublin" to (53.35 to -6.26),
        "Europe/Lisbon" to (38.72 to -9.14), "Atlantic/Reykjavik" to (64.15 to -21.94), "Atlantic/Canary" to (28.12 to -15.43),
        "Atlantic/Azores" to (37.74 to -25.67), "Europe/Madrid" to (40.42 to -3.70), "Europe/Brussels" to (50.85 to 4.35),
        "Europe/Amsterdam" to (52.37 to 4.90), "Europe/Luxembourg" to (49.61 to 6.13), "Europe/Berlin" to (52.52 to 13.40),
        "Europe/Zurich" to (47.38 to 8.54), "Europe/Rome" to (41.90 to 12.50), "Europe/Vienna" to (48.21 to 16.37),
        "Europe/Prague" to (50.08 to 14.44), "Europe/Warsaw" to (52.23 to 21.01), "Europe/Budapest" to (47.50 to 19.04),
        "Europe/Copenhagen" to (55.68 to 12.57), "Europe/Oslo" to (59.91 to 10.75), "Europe/Stockholm" to (59.33 to 18.07),
        "Europe/Helsinki" to (60.17 to 24.94), "Europe/Athens" to (37.98 to 23.73), "Europe/Bucharest" to (44.43 to 26.10),
        "Europe/Sofia" to (42.70 to 23.32), "Europe/Belgrade" to (44.79 to 20.45), "Europe/Zagreb" to (45.81 to 15.98),
        "Europe/Kiev" to (50.45 to 30.52), "Europe/Kyiv" to (50.45 to 30.52), "Europe/Istanbul" to (41.01 to 28.98),
        "Europe/Moscow" to (55.75 to 37.62), "Europe/Monaco" to (43.74 to 7.42), "Europe/Malta" to (35.90 to 14.51),
        // Africa
        "Africa/Casablanca" to (33.57 to -7.59), "Africa/Algiers" to (36.75 to 3.06), "Africa/Tunis" to (36.81 to 10.18),
        "Africa/Cairo" to (30.04 to 31.24), "Africa/Lagos" to (6.52 to 3.38), "Africa/Dakar" to (14.72 to -17.47),
        "Africa/Abidjan" to (5.36 to -4.01), "Africa/Accra" to (5.60 to -0.19), "Africa/Kinshasa" to (-4.44 to 15.27),
        "Africa/Nairobi" to (-1.29 to 36.82), "Africa/Addis_Ababa" to (9.03 to 38.74), "Africa/Johannesburg" to (-26.20 to 28.05),
        "Indian/Reunion" to (-21.12 to 55.54), "Indian/Mayotte" to (-12.78 to 45.23), "Indian/Mauritius" to (-20.16 to 57.50),
        "Indian/Antananarivo" to (-18.88 to 47.51),
        // Americas
        "America/New_York" to (40.71 to -74.01), "America/Toronto" to (43.65 to -79.38), "America/Montreal" to (45.50 to -73.57),
        "America/Chicago" to (41.88 to -87.63), "America/Denver" to (39.74 to -104.99), "America/Phoenix" to (33.45 to -112.07),
        "America/Los_Angeles" to (34.05 to -118.24), "America/Vancouver" to (49.28 to -123.12), "America/Anchorage" to (61.22 to -149.90),
        "America/Halifax" to (44.65 to -63.57), "America/St_Johns" to (47.56 to -52.71), "America/Mexico_City" to (19.43 to -99.13),
        "America/Guatemala" to (14.63 to -90.51), "America/Havana" to (23.11 to -82.37), "America/Bogota" to (4.71 to -74.07),
        "America/Lima" to (-12.05 to -77.04), "America/Caracas" to (10.48 to -66.90), "America/Santiago" to (-33.45 to -70.67),
        "America/Argentina/Buenos_Aires" to (-34.60 to -58.38), "America/Sao_Paulo" to (-23.55 to -46.63),
        "America/Montevideo" to (-34.90 to -56.19), "America/Martinique" to (14.60 to -61.07),
        "America/Guadeloupe" to (16.24 to -61.53), "America/Cayenne" to (4.92 to -52.31), "America/Port-au-Prince" to (18.54 to -72.34),
        "Pacific/Honolulu" to (21.31 to -157.86),
        // Asia
        "Asia/Dubai" to (25.20 to 55.27), "Asia/Riyadh" to (24.71 to 46.68), "Asia/Jerusalem" to (31.77 to 35.22),
        "Asia/Beirut" to (33.89 to 35.50), "Asia/Baghdad" to (33.31 to 44.37), "Asia/Tehran" to (35.69 to 51.39),
        "Asia/Karachi" to (24.86 to 67.01), "Asia/Kolkata" to (22.57 to 88.36), "Asia/Calcutta" to (22.57 to 88.36),
        "Asia/Dhaka" to (23.81 to 90.41), "Asia/Bangkok" to (13.76 to 100.50), "Asia/Ho_Chi_Minh" to (10.82 to 106.63),
        "Asia/Jakarta" to (-6.21 to 106.85), "Asia/Singapore" to (1.35 to 103.82), "Asia/Kuala_Lumpur" to (3.14 to 101.69),
        "Asia/Manila" to (14.60 to 120.98), "Asia/Hong_Kong" to (22.32 to 114.17), "Asia/Shanghai" to (31.23 to 121.47),
        "Asia/Taipei" to (25.03 to 121.57), "Asia/Seoul" to (37.57 to 126.98), "Asia/Tokyo" to (35.68 to 139.69),
        "Asia/Novosibirsk" to (55.03 to 82.92), "Asia/Vladivostok" to (43.12 to 131.89),
        // Oceania
        "Australia/Perth" to (-31.95 to 115.86), "Australia/Adelaide" to (-34.93 to 138.60), "Australia/Brisbane" to (-27.47 to 153.03),
        "Australia/Sydney" to (-33.87 to 151.21), "Australia/Melbourne" to (-37.81 to 144.96), "Australia/Hobart" to (-42.88 to 147.33),
        "Pacific/Auckland" to (-36.85 to 174.76), "Pacific/Noumea" to (-22.27 to 166.46), "Pacific/Tahiti" to (-17.54 to -149.57),
        "Pacific/Fiji" to (-18.14 to 178.44),
    )
}
