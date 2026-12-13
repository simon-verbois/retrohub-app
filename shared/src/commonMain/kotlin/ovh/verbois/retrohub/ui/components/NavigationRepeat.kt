package ovh.verbois.retrohub.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import kotlin.time.TimeSource

/** Repeated pad directions start deliberately, then accelerate while remaining interruptible. */
class NavigationRepeat(private val clock: TimeSource = TimeSource.Monotonic) {
    private companion object {
        const val DIAGONAL_MILLIS = 120
    }

    private var held: Key? = null
    private var ignored: Key? = null
    private var started = clock.markNow()
    private var last = started

    fun accept(key: Key, down: Boolean): Boolean {
        if (!down) {
            if (held == key) held = null
            if (ignored == key) ignored = null
            return true
        }
        val sideways = key == Key.DirectionLeft || key == Key.DirectionRight
        // A pad's cross often reports a diagonal when Left or Right is pressed: Android sends the horizontal
        // key first, then a vertical one a few milliseconds later, before the horizontal one is released.
        // That vertical key is not a press, and it stays ignored until released, whatever its repeats do.
        if (key == ignored) return false
        val heldSideways = held == Key.DirectionLeft || held == Key.DirectionRight
        if (!sideways && heldSideways && started.elapsedNow().inWholeMilliseconds < DIAGONAL_MILLIS) {
            ignored = key
            return false
        }
        if (held != key) {
            held = key
            started = clock.markNow()
            last = started
            return true
        }
        val interval = when {
            started.elapsedNow().inWholeMilliseconds < 600 -> 100
            started.elapsedNow().inWholeMilliseconds < 1200 -> 70
            else -> 45
        }
        if (last.elapsedNow().inWholeMilliseconds < interval) return false
        last = clock.markNow()
        return true
    }
}

@Composable
fun Modifier.progressiveNavigation(): Modifier {
    val repeat = remember { NavigationRepeat() }
    return onPreviewKeyEvent { event ->
        event.key in setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown) &&
            !repeat.accept(event.key, event.type == KeyEventType.KeyDown)
    }
}
