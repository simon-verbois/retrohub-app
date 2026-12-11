package ovh.verbois.retrohub.ui.sky

import kotlinx.datetime.TimeZone
import ovh.verbois.retrohub.emulation.SkyMode
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class SkyTest {
    private val paris = SkyPlaces.forZone("Europe/Paris", 1.0)
    private val sydney = SkyPlaces.forZone("Australia/Sydney", 11.0)
    private val reykjavik = SkyPlaces.forZone("Atlantic/Reykjavik", 0.0)

    /** Day numbers of 2026. */
    private val winterSolstice = 355
    private val summerSolstice = 172

    @Test
    fun parisSunsetsEarlyInWinterAndLateInSummer() {
        val winter = Solar.day(paris, winterSolstice, 1.0)
        assertHour(8 + 42 / 60.0, winter.sunrise, "winter sunrise")
        assertHour(16 + 56 / 60.0, winter.sunset, "winter sunset")
        val summer = Solar.day(paris, summerSolstice, 2.0)
        assertHour(5 + 47 / 60.0, summer.sunrise, "summer sunrise")
        assertHour(21 + 58 / 60.0, summer.sunset, "summer sunset")
    }

    @Test
    fun seasonsAreReversedInTheSouthernHemisphere() {
        val summer = Solar.day(sydney, winterSolstice, 11.0)
        assertHour(5 + 41 / 60.0, summer.sunrise, "Sydney sunrise in December", 12)
        assertHour(20 + 5 / 60.0, summer.sunset, "Sydney sunset in December", 12)
    }

    @Test
    fun theSunNeverGoesDeepUnderTheHorizonOnAnIcelandicSummerNight() {
        val day = Solar.day(reykjavik, summerSolstice, 0.0)
        assertTrue(day.sun(1.0).altitude > -6, "civil twilight all night: ${day.sun(1.0).altitude}")
    }

    @Test
    fun polarDaysAndNightsHaveNoSunriseOrSunset() {
        val tromso = Place(69.65, 18.96)
        val night = Solar.day(tromso, winterSolstice, 1.0)
        assertTrue(night.polarNight)
        assertNull(night.sunrise)
        val day = Solar.day(tromso, summerSolstice, 2.0)
        assertTrue(day.polarDay)
        assertNull(day.sunset)
    }

    @Test
    fun theSunIsHighestAtNoonAndMirroredAroundIt() {
        val day = Solar.day(paris, summerSolstice, 2.0)
        val noon = day.sun(day.noon)
        assertTrue(noon.altitude in 62.0..66.0, "Paris solstice noon: ${noon.altitude}")
        assertTrue(abs(noon.hourAngle) < 0.5)
        assertEquals(day.sun(day.noon - 3).altitude, day.sun(day.noon + 3).altitude, 0.01)
        assertTrue(day.sun(day.noon - 3).hourAngle < 0)
    }

    @Test
    fun moonPhaseMatchesKnownNewAndFullMoons() {
        val newMoon = Instant.parse("2024-01-11T11:57:00Z").toEpochMilliseconds()
        val fullMoon = Instant.parse("2024-01-25T17:54:00Z").toEpochMilliseconds()
        assertTrue(Solar.moonLit(Solar.moonAge(newMoon)) < 0.03, "new moon")
        assertTrue(Solar.moonLit(Solar.moonAge(fullMoon)) > 0.97, "full moon")
        val firstQuarter = Instant.parse("2024-01-18T03:53:00Z").toEpochMilliseconds()
        // The mean lunar month is off by a few hours at most: plenty for a painted moon.
        assertEquals(0.5, Solar.moonLit(Solar.moonAge(firstQuarter)), 0.1)
    }

    @Test
    fun theFullMoonRisesWhenTheSunSets() {
        val day = Solar.day(paris, winterSolstice, 1.0)
        val age = SYNODIC_MONTH / 2
        assertTrue(day.moon(day.noon + 12, age).altitude > 50, "full moon at midnight is high")
        assertTrue(day.moon(day.noon, age).altitude < 0, "full moon at noon is down")
        assertTrue(day.moon(day.noon, 0.0).altitude > 10, "new moon crosses with the sun")
    }

    @Test
    fun theSkyGoesFromDayToNightWithTheSunsHeight() {
        val day = SkyLook.forAltitude(40.0)
        assertTrue(day.from === SkyColors.Day && day.to === SkyColors.Day && day.night == 0f)
        val night = SkyLook.forAltitude(-20.0)
        assertTrue(night.from === SkyColors.Night && night.to === SkyColors.Night && night.night == 1f)
        val dusk = SkyLook.forAltitude(0.0)
        assertTrue(dusk.from === SkyColors.Dusk && dusk.warmth > 0.8f)
        var previous = -1f
        for (altitude in 10 downTo -12) {
            val night = SkyLook.forAltitude(altitude.toDouble()).night
            assertTrue(night >= previous, "night deepens as the sun sinks")
            previous = night
        }
    }

    @Test
    fun theDayIsAHorizonOfLightBlueAndTheNightIsDark() {
        fun luminance(color: Int): Double = 0.2126 * ((color shr 16) and 0xFF) + 0.7152 * ((color shr 8) and 0xFF) + 0.0722 * (color and 0xFF)
        val day = SkyLook.forAltitude(40.0)
        assertTrue(luminance(day.horizon) > luminance(day.band(0)) + 80, "the day sky is paler at the horizon")
        assertTrue(luminance(day.horizon) > 150)
        assertTrue(luminance(SkyLook.forAltitude(-30.0).horizon) < 30)
    }

    @Test
    fun anEveningInDecemberIsNightAndInJuneItIsDay() {
        val paris = TimeZone.of("Europe/Paris")
        val winter = skyFrameAt(SkyMode.AUTO, Instant.parse("2026-12-21T16:30:00Z"), paris)
        assertTrue(winter.look.night > 0.5f, "17:30 in December is night: ${winter.look.night}")
        val summer = skyFrameAt(SkyMode.AUTO, Instant.parse("2026-06-21T15:30:00Z"), paris)
        assertEquals(0f, summer.look.night)
        assertNotNull(summer.sun)
        assertNull(summer.moon, "no moon painted in daylight")
    }

    @Test
    fun theSunIsPaintedByDayTheMoonByNightAndFixedModesIgnoreTheClock() {
        val noon = skyFrameAt(SkyMode.AUTO, Instant.parse("2026-06-21T10:00:00Z"), TimeZone.of("Europe/Paris"))
        assertNotNull(noon.sun)
        val midnight = skyFrameAt(SkyMode.AUTO, Instant.parse("2026-12-21T23:00:00Z"), TimeZone.of("Europe/Paris"))
        assertNull(midnight.sun)
        val fixedNight = skyFrameAt(SkyMode.NIGHT, Instant.parse("2026-06-21T10:00:00Z"), TimeZone.of("Europe/Paris"))
        assertEquals(1f, fixedNight.look.night)
        assertNotNull(fixedNight.moon)
        val fixedDay = skyFrameAt(SkyMode.DAY, Instant.parse("2026-12-21T23:00:00Z"), TimeZone.of("Europe/Paris"))
        assertEquals(0f, fixedDay.look.night)
        assertNotNull(fixedDay.sun)
    }

    @Test
    fun placesComeFromTheTimeZoneOrFromItsOffset() {
        assertEquals(Place(48.85, 2.35), SkyPlaces.forZone("Europe/Paris", 1.0))
        for (zone in listOf("America/Toronto", "Asia/Tokyo", "Australia/Sydney", "Indian/Reunion", "America/Martinique", "Pacific/Noumea")) {
            assertTrue(SkyPlaces.knows(zone), "$zone must be known")
        }
        val unknown = SkyPlaces.forZone("Mars/Olympus", 3.0)
        assertEquals(45.0, unknown.latitude)
        assertEquals(45.0, unknown.longitude)
        assertTrue(SkyPlaces.forZone("Australia/Nowhere", 10.0).latitude < 0)
    }

    @Test
    fun theMoonIsMirroredInTheSouthernHemisphere() {
        val epoch = 1_800_000_000_000L
        val north = SkyFrame.at(SkyMode.NIGHT, paris, 1.0, winterSolstice, 22.0, epoch)
        val south = SkyFrame.at(SkyMode.NIGHT, sydney, 11.0, winterSolstice, 22.0, epoch)
        assertTrue(north.moonWaxing != south.moonWaxing)
    }

    private fun assertHour(expected: Double, actual: Double?, label: String, toleranceMinutes: Int = 8) {
        assertNotNull(actual, label)
        assertTrue(abs(expected - actual) * 60 <= toleranceMinutes, "$label: expected ${Solar.clock(expected)}, got ${Solar.clock(actual)}")
    }
}
