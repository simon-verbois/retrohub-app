package ovh.verbois.retrohub.game

import java.nio.ByteBuffer

/** Direct access to a loaded core's libretro serialization, in native buffers that can be reused. */
internal object NativeState {
    init {
        System.loadLibrary("retrohub_display")
    }

    /** `retro_serialize_size` of the loaded core, or -1 when it cannot be reached. */
    external fun serializeSize(corePath: String): Long

    external fun allocate(capacity: Long): ByteBuffer?

    external fun free(buffer: ByteBuffer)

    external fun serialize(corePath: String, buffer: ByteBuffer, size: Long): Boolean
}
