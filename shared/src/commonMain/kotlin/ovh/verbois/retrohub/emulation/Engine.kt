package ovh.verbois.retrohub.emulation

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import okio.Buffer
import okio.Source
import okio.Timeout

/** Buttons of the libretro controller (RetroPad), named by their position. */
enum class PadKey {
    UP,
    DOWN,
    LEFT,
    RIGHT,
    A,
    B,
    X,
    Y,
    L,
    R,
    L2,
    R2,
    L3,
    R3,
    START,
    SELECT,
}

enum class Stick { LEFT, RIGHT }

/** Normalized (0..1) area of the screen where the game is drawn. */
data class NormRect(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height

    companion object {
        val Full = NormRect(0f, 0f, 1f, 1f)
    }
}

/**
 * A platform's emulation engine (LibretroDroid on Android, a native libretro frontend on iOS).
 * Everything else about a game (menus, touch controls, saves) is shared.
 */
interface EmulatorEngine {
    /** Number of frames rendered since launch (also used by the end-to-end tests). */
    val frames: StateFlow<Long>

    /** Fatal core errors, as a displayable message. */
    val errors: Flow<String>

    fun pause()

    fun resume()

    /** Capture any core-specific restart checkpoint before restoring the player's save. */
    suspend fun prepareReset() = Unit

    suspend fun saveState(): ByteArray?

    /**
     * The machine state, captured on the emulation thread as quickly as the core allows. The bytes
     * stay valid until [StateSnapshot.close], so hashing, writing and uploading can follow on
     * another thread while the game runs.
     */
    suspend fun captureState(): StateSnapshot? = saveState()?.takeIf { it.isNotEmpty() }?.let { ByteArraySnapshot(it) }

    suspend fun loadState(data: ByteArray): Boolean

    suspend fun saveSram(): ByteArray?

    suspend fun reset()

    fun setFastForward(speed: Int)

    fun setAudio(enabled: Boolean)

    fun key(key: PadKey, pressed: Boolean, port: Int = 0)

    fun stick(stick: Stick, x: Float, y: Float, port: Int = 0)

    /** Touch on the game image (the DS touch screen), in view pixels; null = released. */
    fun touch(x: Float?, y: Float?)

    fun setViewport(rect: NormRect)

    fun setRotation(rotation: GameRotation, aspect: Float) = Unit

    fun setOptions(options: Map<String, String>)

    /** Options declared by the running core (key, value, label and possible values). */
    fun variables(): List<CoreVariable>

    fun setCheat(index: Int, enabled: Boolean, code: String)

    /** Controller type of a (libretro) port, for example the PlayStation DualShock. */
    fun setControllerType(port: Int, type: Int)

    /** Vibrations requested by the game (0 to 1). */
    val rumble: Flow<Float>
}

/** A captured machine state. [close] hands its memory back to the engine; it is safe to call twice. */
interface StateSnapshot : AutoCloseable {
    val size: Long

    /** Milliseconds the emulation thread spent capturing it, or -1 when the engine cannot tell. */
    val captureMs: Long get() = -1

    /** A new stream over the whole state, in order. */
    fun source(): Source
}

class ByteArraySnapshot(private val bytes: ByteArray, override val captureMs: Long = -1) : StateSnapshot {
    override val size: Long get() = bytes.size.toLong()

    override fun source(): Source = object : Source {
        private var offset = 0

        override fun read(sink: Buffer, byteCount: Long): Long {
            if (offset >= bytes.size) return -1
            val count = minOf(byteCount, (bytes.size - offset).toLong(), CHUNK.toLong()).toInt()
            sink.write(bytes, offset, count)
            offset += count
            return count.toLong()
        }

        override fun timeout() = Timeout.NONE

        override fun close() = Unit
    }

    override fun close() = Unit

    private companion object {
        const val CHUNK = 64 * 1024
    }
}

/** An option of a libretro core, read from the running core. */
data class CoreVariable(val key: String, val value: String, val label: String, val values: List<String>) {
    companion object {
        /** Libretro format: "Label; value1|value2|value3". */
        fun parse(key: String, value: String, description: String?): CoreVariable {
            val label = description?.substringBefore(';')?.trim().orEmpty().ifEmpty { key }
            val values = description?.substringAfter(';', "")?.split('|')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            return CoreVariable(key, value, label, values)
        }
    }
}

/** Manette analogique DualShock (RETRO_DEVICE_SUBCLASS(RETRO_DEVICE_ANALOG, 1)). */
const val DUALSHOCK = (2 shl 8) or 5
