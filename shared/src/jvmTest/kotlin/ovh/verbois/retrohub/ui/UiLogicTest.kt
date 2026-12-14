package ovh.verbois.retrohub.ui

import androidx.compose.ui.geometry.Offset
import kotlinx.datetime.TimeZone
import ovh.verbois.retrohub.api.LibraryGame
import ovh.verbois.retrohub.core.formatBytes
import ovh.verbois.retrohub.core.formatDate
import ovh.verbois.retrohub.core.formatPlayTime
import ovh.verbois.retrohub.core.formatRelative
import ovh.verbois.retrohub.core.parseInstant
import ovh.verbois.retrohub.emulation.PadKey
import ovh.verbois.retrohub.emulation.PadLayout
import ovh.verbois.retrohub.library.Game
import ovh.verbois.retrohub.ui.home.homeOrder
import ovh.verbois.retrohub.ui.nav.Navigator
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.nav.Section
import ovh.verbois.retrohub.ui.onboarding.formatPairingCode
import ovh.verbois.retrohub.ui.play.dpadKeys
import ovh.verbois.retrohub.ui.play.padSpec
import ovh.verbois.retrohub.ui.shell.matches
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class UiLogicTest {
    private fun game(title: String, console: String = "nes", played: String? = null) =
        Game(LibraryGame(id = title, playGameId = title, title = title, console = console, lastPlayedAt = played), null)

    @Test
    fun searchFindsEveryAccentInsensitiveMatchInALargeCatalogue() {
        val games = (0 until 5000).map { game("Pokémon $it", "gb") }
        val results = ovh.verbois.retrohub.ui.shell.searchGames(games, "POKEMON game boy")
        assertEquals(5000, results.size)
        assertEquals(games, results)
    }

    @Test
    fun pairingCodeIsFormattedWhileTyping() {
        assertEquals("ABCD-EFGH", formatPairingCode("abcdefgh"))
        assertEquals("ABC", formatPairingCode("a b-c"))
        assertEquals("ABCD-EFGH", formatPairingCode("ABCD-EFGH-IJ"))
    }

    @Test
    fun searchIgnoresAccentsCaseAndMatchesConsoles() {
        assertTrue(matches(game("Pokémon Rouge", "gb"), "pokemon"))
        assertTrue(matches(game("Super Mario Bros.", "nes"), "mario nes"))
        assertFalse(matches(game("Zelda", "snes"), "mario"))
    }

    @Test
    fun homeShowsRecentGamesFirst() {
        val order =
            homeOrder(
                listOf(
                    game("Zelda"),
                    game("Mario", played = "2026-11-01T10:00:00"),
                    game("Alpha"),
                    game("Metroid", played = "2026-11-09T10:00:00"),
                ),
            )
        assertEquals(listOf("Metroid", "Mario", "Alpha", "Zelda"), order.map { it.title })
    }

    @Test
    fun dpadSupportsEightDirectionsWithADeadZone() {
        assertEquals(emptySet(), dpadKeys(Offset(0.1f, 0.1f)))
        assertEquals(setOf(PadKey.UP), dpadKeys(Offset(0f, -0.8f)))
        assertEquals(setOf(PadKey.RIGHT, PadKey.DOWN), dpadKeys(Offset(0.6f, 0.6f)))
        assertEquals(setOf(PadKey.LEFT), dpadKeys(Offset(-0.9f, 0.1f)))
    }

    @Test
    fun padsFollowTheOriginalControllers() {
        assertEquals(listOf("B", "A"), padSpec(PadLayout.NES).face.map { it.label })
        assertEquals(setOf("△", "○", "✕", "□"), padSpec(PadLayout.PLAYSTATION).face.map { it.label }.toSet())
        // Mega Drive : A, B, C sur RetroPad Y, B, A (genesis_plus_gx).
        assertEquals(listOf(PadKey.Y, PadKey.B, PadKey.A), padSpec(PadLayout.MEGA_DRIVE).face.map { it.key })
        // N64 : A = RetroPad B, B = RetroPad Y, Z = L2, boutons C sur le stick droit.
        val n64 = padSpec(PadLayout.NINTENDO_64)
        assertEquals(PadKey.B, n64.face.first { it.label == "A" }.key)
        assertEquals(PadKey.L2, n64.shoulders.first { it.label == "Z" }.key)
        assertEquals(4, n64.stickButtons.size)
        assertTrue(n64.leftStick && !n64.dpad)
        // Dreamcast : A = RetroPad B (flycast).
        assertEquals(PadKey.B, padSpec(PadLayout.DREAMCAST).face.first { it.label == "A" }.key)
    }

    @Test
    fun profileRetainsItsBackgroundRouteAndReturnsToIt() {
        val nav = Navigator()
        nav.go(Route.Library("nds"))
        nav.section(Section.USER)
        assertEquals(Route.User, nav.current)
        assertEquals(Route.Library("nds"), nav.contentRoute)
        nav.go(Route.Settings())
        assertEquals(Route.Settings(), nav.contentRoute)
        nav.back()
        assertEquals(Route.Library("nds"), nav.contentRoute)
        nav.back()
        assertEquals(Route.Library("nds"), nav.current)
    }

    @Test
    fun searchOverlaysTheCurrentPageWithoutAddingNestedOverlays() {
        val nav = Navigator()
        nav.go(Route.Library("nds"))
        nav.section(Section.SEARCH)
        assertEquals(Route.Search, nav.current)
        assertEquals(Route.Library("nds"), nav.contentRoute)
        nav.section(Section.USER)
        assertEquals(Route.User, nav.current)
        assertEquals(Route.Library("nds"), nav.contentRoute)
        nav.back()
        assertEquals(Route.Library("nds"), nav.current)
        nav.section(Section.SEARCH)
        nav.back()
        assertEquals(Route.Library("nds"), nav.current)
    }

    @Test
    fun shoulderNavigationFollowsVisibleSectionsWithoutWrapping() {
        val nav = Navigator()
        nav.cycleSection(-1)
        assertEquals(Route.Home, nav.current)
        for (route in listOf(Route.Favorites, Route.Downloads)) {
            nav.cycleSection(1)
            assertEquals(route, nav.current)
        }
        nav.cycleSection(1)
        assertEquals(Route.Downloads, nav.current)
        nav.go(Route.Settings())
        nav.cycleSection(-1)
        assertEquals(Route.Favorites, nav.current)
        nav.cycleSection(-1)
        assertEquals(Route.Home, nav.current)
        assertFalse(nav.back())
    }

    @Test
    fun libraryIsAChildOfHomeAndNeverAShoulderSection() {
        val nav = Navigator()
        nav.go(Route.Library("nes"))
        assertEquals(Section.HOME, Section.of(nav.current))
        nav.cycleSection(1)
        assertEquals(Route.Favorites, nav.current)
        nav.section(Section.HOME)
        nav.go(Route.Library())
        assertTrue(nav.back())
        assertEquals(Route.Home, nav.current)
    }

    @Test
    fun datesAndSizesReadNaturallyInFrench() {
        val now = Instant.parse("2026-11-10T20:00:00Z")
        val utc = TimeZone.UTC
        assertEquals("aujourd’hui à 18:30", formatDate(Instant.parse("2026-11-10T18:30:00Z"), now, utc, "fr"))
        assertEquals("hier à 21:14", formatDate(Instant.parse("2026-11-09T21:14:00Z"), now, utc, "fr"))
        assertEquals("8 nov. à 21:14", formatDate(Instant.parse("2026-11-08T21:14:00Z"), now, utc, "fr"))
        assertEquals("À l’instant", formatRelative(Instant.parse("2026-11-10T19:59:30Z"), now, utc, "fr"))
        assertEquals("il y a 3 h", formatRelative(Instant.parse("2026-11-10T17:00:00Z"), now, utc, "fr"))
        assertEquals("3 h 20 min", formatPlayTime(12_000, "fr"))
        assertEquals("24,0 Ko", formatBytes(24_592, "fr"))
        assertEquals(Instant.parse("2026-11-10T13:11:37Z"), parseInstant("2026-11-10T13:11:37"))
    }

    @Test
    fun datesAndSizesFollowTheRequestedLanguage() {
        val now = Instant.parse("2026-11-10T20:00:00Z")
        val utc = TimeZone.UTC
        val earlier = Instant.parse("2026-11-10T17:00:00Z")
        assertEquals("3 h 20 min", formatPlayTime(12_000, "en"))
        assertEquals("24.0 KB", formatBytes(24_592, "en"))
        assertEquals("24,0 KB", formatBytes(24_592, "de"))
        assertEquals("3 h ago", formatRelative(earlier, now, utc, "en"))
        assertEquals("vor 3 Std.", formatRelative(earlier, now, utc, "de"))
        assertEquals("hace 3 h", formatRelative(earlier, now, utc, "es"))
        // An unknown language falls back to English instead of failing.
        assertEquals("3 h ago", formatRelative(earlier, now, utc, "ja"))
    }
}
