@file:OptIn(kotlin.time.ExperimentalTime::class)

package ovh.verbois.retrohub.ui

import androidx.compose.ui.input.key.Key
import ovh.verbois.retrohub.ui.components.NavigationRepeat
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class NavigationRepeatTest {
    @Test fun heldDirectionsAccelerateAndReleaseOrDirectionChangeRespondImmediately() {
        val clock = TestTimeSource()
        val repeat = NavigationRepeat(clock)
        assertTrue(repeat.accept(Key.DirectionDown, true))
        clock += 60.milliseconds
        assertFalse(repeat.accept(Key.DirectionDown, true))
        clock += 40.milliseconds
        assertTrue(repeat.accept(Key.DirectionDown, true))
        clock += 800.milliseconds
        assertTrue(repeat.accept(Key.DirectionDown, true))
        clock += 90.milliseconds
        assertTrue(repeat.accept(Key.DirectionDown, true))
        assertTrue(repeat.accept(Key.DirectionDown, false))
        assertTrue(repeat.accept(Key.DirectionDown, true))
        assertTrue(repeat.accept(Key.DirectionUp, true))
        clock += 1900.milliseconds
        assertTrue(repeat.accept(Key.DirectionUp, true))
        clock += 45.milliseconds
        assertTrue(repeat.accept(Key.DirectionUp, true))
    }

    @Test fun aVerticalKeyRightAfterASidewaysPressIsADiagonalAndIgnoredUntilReleased() {
        val clock = TestTimeSource()
        val repeat = NavigationRepeat(clock)
        assertTrue(repeat.accept(Key.DirectionLeft, true))
        clock += 5.milliseconds
        assertFalse(repeat.accept(Key.DirectionUp, true))
        // Its repeats while the diagonal stays held do not count either.
        clock += 600.milliseconds
        assertFalse(repeat.accept(Key.DirectionUp, true))
        assertTrue(repeat.accept(Key.DirectionLeft, true))
        assertTrue(repeat.accept(Key.DirectionUp, false))
        assertTrue(repeat.accept(Key.DirectionLeft, false))
        // A real vertical press later works at once, and so does a sideways press after it.
        clock += 300.milliseconds
        assertTrue(repeat.accept(Key.DirectionUp, true))
        assertTrue(repeat.accept(Key.DirectionUp, false))
        assertTrue(repeat.accept(Key.DirectionLeft, true))
    }

    @Test fun aSidewaysPressAfterAVerticalOneIsNeverLost() {
        val clock = TestTimeSource()
        val repeat = NavigationRepeat(clock)
        assertTrue(repeat.accept(Key.DirectionUp, true))
        clock += 5.milliseconds
        assertTrue(repeat.accept(Key.DirectionLeft, true))
    }
}
