package ovh.verbois.retrohub.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/**
 * Lets a page remember which of its rows had the focus (the one that opened a sub-page, say), so Back puts
 * the focus on that row again. A page provides it; the settings rows register themselves through it.
 */
fun interface RowFocus {
    /** The modifier that registers the row named [title]. */
    fun mark(title: String): Modifier
}

val LocalRowFocus = staticCompositionLocalOf<RowFocus?> { null }
