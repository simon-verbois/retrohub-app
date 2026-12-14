package ovh.verbois.retrohub.game

import android.content.Context
import ovh.verbois.retrohub.BuildConfig
import java.io.File

/**
 * Remembers when a core could not start with Vulkan on this phone, so "Auto" falls back to OpenGL by itself.
 *
 * A marker file is written before each Vulkan start and removed on the first frame. A marker that is still
 * there at the next launch means the process died while starting (a driver crash cannot be caught), and a
 * failure reported by the engine writes the same marker. Markers are tied to the app version: an update
 * tries Vulkan again.
 */
internal object VulkanHealth {
    private fun marker(context: Context, core: String) = File(context.filesDir, "vulkan-failed-$core-${BuildConfig.VERSION_NAME}")

    fun failed(context: Context, core: String): Boolean = marker(context, core).exists()

    /** Written before a Vulkan start. */
    fun starting(context: Context, core: String) {
        runCatching { marker(context, core).writeText("starting") }
    }

    /** The first frame was drawn: Vulkan works for this core. */
    fun worked(context: Context, core: String) {
        runCatching { marker(context, core).delete() }
    }

    /** The engine reported a failure before the first frame. */
    fun failure(context: Context, core: String) {
        runCatching { marker(context, core).writeText("failed") }
    }
}
