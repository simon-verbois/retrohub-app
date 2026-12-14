package ovh.verbois.retrohub.game

import android.view.Surface

/**
 * Native libretro host for cores that render with Vulkan (`vk_host.cpp`). One game at a time. Every
 * call that touches the core (start, runFrame, serialization, options, reset) comes from the single
 * emulation thread; the surface, the inputs and the option setters may come from any thread.
 */
internal object NativeVulkan {
    init {
        System.loadLibrary("retrohub_vk")
    }

    const val OK = 0
    const val ERROR_LOAD_LIBRARY = 1
    const val ERROR_LOAD_GAME = 2
    const val ERROR_VULKAN = 3

    const val RUN_IDLE = 1
    const val RUN_SHUTDOWN = 2
    const val RUN_FAILED = 3

    /** Whether the phone has a Vulkan 1.1 driver that can present on a surface. */
    external fun supported(): Boolean

    /** Loads the core and initializes it. [options] are key, value pairs. Returns 0 on failure. */
    external fun create(
        corePath: String,
        gamePath: String,
        systemDir: String,
        saveDir: String,
        options: Array<String>,
        language: Int,
        lowLatencyAudio: Boolean,
    ): Long

    /** Loads the game, builds the Vulkan context negotiated with the core and starts the audio. */
    external fun start(handle: Long, surface: Surface): Int

    external fun setSurface(handle: Long, surface: Surface?)

    /** Runs [speed] frames, presents the last one and waits for the audio clock. */
    external fun runFrame(handle: Long, speed: Int): Int

    external fun frames(handle: Long): Long

    /** One line of frame pacing and audio figures for the reports. Only while the game runs. */
    external fun stats(handle: Long): String

    /** `name|api|driver|vendor` of the GPU in use (api as major.minor.patch, the others in hexadecimal). */
    external fun gpuInfo(handle: Long): String

    external fun rumble(handle: Long): Float

    external fun setAudio(handle: Long, enabled: Boolean)

    external fun key(handle: Long, port: Int, id: Int, pressed: Boolean)

    external fun stick(handle: Long, port: Int, index: Int, x: Float, y: Float)

    external fun touch(handle: Long, x: Float, y: Float, down: Boolean)

    external fun setViewport(handle: Long, left: Float, top: Float, width: Float, height: Float)

    external fun setAspect(handle: Long, aspect: Float)

    external fun setOptions(handle: Long, options: Array<String>)

    /** Triples: key, value, "Label; value1|value2". */
    external fun variables(handle: Long): Array<String>

    external fun setControllerType(handle: Long, port: Int, type: Int)

    external fun setCheat(handle: Long, index: Int, enabled: Boolean, code: String)

    external fun reset(handle: Long)

    external fun serialize(handle: Long): ByteArray?

    external fun unserialize(handle: Long, data: ByteArray): Boolean

    external fun sram(handle: Long): ByteArray?

    external fun setSram(handle: Long, data: ByteArray): Boolean

    external fun destroy(handle: Long)
}
