package ovh.verbois.retrohub.game

import okio.Buffer
import okio.Source
import okio.Timeout
import ovh.verbois.retrohub.emulation.StateSnapshot
import java.nio.ByteBuffer

private const val CHUNK = 256 * 1024

/** One captured state in native memory; closing it returns the buffer to the pool. */
internal class DirectSnapshot(private var buffer: ByteBuffer?, override val size: Long, override val captureMs: Long, private val pool: StatePool) :
    StateSnapshot {
    override fun source(): Source {
        val view = checkNotNull(buffer) { "State already released" }.duplicate().apply {
            position(0)
            limit(size.toInt())
        }
        return object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (!view.hasRemaining()) return -1
                val count = minOf(byteCount, view.remaining().toLong(), CHUNK.toLong()).toInt()
                val slice = view.duplicate().apply { limit(position() + count) }
                sink.write(slice)
                view.position(view.position() + count)
                return count.toLong()
            }

            override fun timeout() = Timeout.NONE

            override fun close() = Unit
        }
    }

    @Synchronized
    override fun close() {
        buffer?.let(pool::give)
        buffer = null
    }
}

/** Native buffers for states: one is kept warm, others are freed as soon as they are done. */
internal class StatePool {
    private val spare = ArrayDeque<ByteBuffer>()
    private var closed = false

    @Synchronized
    fun take(size: Long): ByteBuffer? {
        if (closed) return null
        val index = spare.indexOfFirst { it.capacity() >= size }
        if (index >= 0) return spare.removeAt(index)
        // A larger state replaces the warm buffer; a margin avoids reallocating when the size wobbles.
        spare.forEach { NativeState.free(it) }
        spare.clear()
        return NativeState.allocate(size + size / 8)
    }

    @Synchronized
    fun give(buffer: ByteBuffer) {
        if (!closed && spare.isEmpty()) spare.addLast(buffer) else NativeState.free(buffer)
    }

    @Synchronized
    fun close() {
        closed = true
        spare.forEach { NativeState.free(it) }
        spare.clear()
    }
}

/** Captures the loaded core's state into a pooled native buffer, or null when the core cannot be reached. */
internal fun captureDirect(corePath: String, pool: StatePool, begin: Long): StateSnapshot? = runCatching {
    val size = NativeState.serializeSize(corePath)
    if (size <= 0 || size > Int.MAX_VALUE) return null
    val buffer = pool.take(size) ?: return null
    if (NativeState.serialize(corePath, buffer, size)) {
        DirectSnapshot(buffer, size, (System.nanoTime() - begin) / 1_000_000, pool)
    } else {
        pool.give(buffer)
        null
    }
}.getOrNull()
