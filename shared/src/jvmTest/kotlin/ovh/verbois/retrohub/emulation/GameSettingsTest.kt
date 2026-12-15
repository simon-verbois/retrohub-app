package ovh.verbois.retrohub.emulation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GameSettingsTest {
    private val base = AppSettings(
        touchPreset = TouchPreset.COMFORT,
        consoles = mapOf("3ds" to ConsoleSettings(dsLayoutLandscape = DsLayout.SIDE_BY_SIDE, fastForwardSpeed = 4, turbo = setOf("A"))),
    )

    @Test
    fun aGameWithoutOwnSettingsRunsWithItsConsole() {
        assertEquals(base.console("3ds"), base.consoleFor("3ds", "oot"))
        assertEquals(base, base.forGame("3ds", "oot"))
    }

    @Test
    fun aGameChangesOnlyWhatItSetsAndInheritsTheRest() {
        val settings = base.withGameChange("3ds", "oot") { it.copy(dsLayoutLandscape = DsLayout.TOP_ONLY) }
        val effective = settings.consoleFor("3ds", "oot")
        assertEquals(DsLayout.TOP_ONLY, effective.dsLayoutLandscape)
        assertEquals(4, effective.fastForwardSpeed)
        assertEquals(setOf("A"), effective.turbo)
        // The console and the other games are untouched.
        assertEquals(DsLayout.SIDE_BY_SIDE, settings.console("3ds").dsLayoutLandscape)
        assertEquals(DsLayout.SIDE_BY_SIDE, settings.consoleFor("3ds", "other").dsLayoutLandscape)
        assertEquals(ConsoleSettings(dsLayoutLandscape = DsLayout.TOP_ONLY), settings.gameSettings["oot"])
    }

    @Test
    fun theConsoleKeepsDrivingWhatTheGameDoesNotOverride() {
        val settings = base.withGameChange("3ds", "oot") { it.copy(dsLayoutLandscape = DsLayout.TOP_ONLY) }
            .withConsole("3ds") { it.copy(fastForwardSpeed = 6) }
        val effective = settings.forGame("3ds", "oot").console("3ds")
        assertEquals(6, effective.fastForwardSpeed)
        assertEquals(DsLayout.TOP_ONLY, effective.dsLayoutLandscape)
    }

    @Test
    fun puttingAValueBackToTheConsolesOneEndsTheOverride() {
        val once = base.withGameChange("3ds", "oot") { it.copy(dsLayoutLandscape = DsLayout.TOP_ONLY) }
        val back = once.withGameChange("3ds", "oot") { it.copy(dsLayoutLandscape = DsLayout.SIDE_BY_SIDE) }
        assertNull(back.gameSettings["oot"])
    }

    @Test
    fun aGameListReplacesTheConsolesListAndAnEmptyOneFollowsTheConsole() {
        val own = base.withGameChange("3ds", "oot") { it.copy(turbo = setOf("B", "X")) }
        assertEquals(setOf("B", "X"), own.consoleFor("3ds", "oot").turbo)
        val cleared = own.withGameChange("3ds", "oot") { it.copy(turbo = emptySet()) }
        assertEquals(setOf("A"), cleared.consoleFor("3ds", "oot").turbo)
    }

    @Test
    fun aChangeWhilePlayingGoesWhereTheValueComesFrom() {
        val own = base.withGameChange("3ds", "oot") { it.copy(dsLayoutLandscape = DsLayout.TOP_ONLY) }
        val played = own.withPlayChange("3ds", "oot") { it.copy(dsLayoutLandscape = DsLayout.STACKED, fastForwardSpeed = 2) }
        // The layout was the game's, the speed the console's.
        assertEquals(DsLayout.STACKED, played.gameSettings.getValue("oot").dsLayoutLandscape)
        assertNull(played.gameSettings.getValue("oot").fastForwardSpeed)
        assertEquals(2, played.console("3ds").fastForwardSpeed)
        assertEquals(DsLayout.SIDE_BY_SIDE, played.console("3ds").dsLayoutLandscape)
    }

    @Test
    fun aChangeWhilePlayingWithoutGameSettingsStaysOnTheConsole() {
        val played = base.withPlayChange("3ds", "oot") { it.copy(touchPreset = TouchPreset.entries.last()) }
        assertTrue(played.gameSettings.isEmpty())
        assertEquals(TouchPreset.entries.last(), played.console("3ds").touchPreset)
    }

    @Test
    fun everyConsoleValueIsOverridableExceptTheLegacyOnes() {
        val everything = ConsoleSettings(
            core = "c", shader = Shader.SHARP, dsLayoutPortrait = DsLayout.STACKED, dsLayoutLandscape = DsLayout.STACKED, dsSwapScreens = true,
            resolution = 2, widescreen = true, fastForwardSpeed = 2, integerScale = true, aspect = AspectChoice.PIXELS, boot = BootMode.entries.first(),
            frameSkip = FrameSkip.ON, analog = true, orientation = Orientation.entries.first(), turbo = setOf("A"), remap = mapOf("A" to 1),
            touchLayout = mapOf("left" to ControlPlacement()), touchPreset = TouchPreset.entries.first(), options = mapOf("a" to "b"),
            optionsByCore = mapOf("c" to mapOf("a" to "b")), renderPreset = RenderPreset.ORIGINAL, advancedVideo = mapOf("c" to AdvancedVideoSettings()),
        )
        assertEquals(everything, ConsoleSettings().overlay(everything))
        assertEquals(everything, ConsoleSettings().diff(everything))
    }
}
