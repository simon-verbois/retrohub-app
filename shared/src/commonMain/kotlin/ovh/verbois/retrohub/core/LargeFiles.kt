package ovh.verbois.retrohub.core

import okio.FileSystem
import okio.Path
import okio.use

/**
 * A whole file in one array. Okio's `readByteArray()` first copies the file into 8 KiB segments and then into the array,
 * so a large emulator state (Dolphin's is over a hundred megabytes) needs twice its size of heap; this reads straight into
 * the array.
 */
fun FileSystem.readBytes(path: Path): ByteArray = openReadOnly(path).use { handle ->
    val size = handle.size()
    check(size <= Int.MAX_VALUE) { "File too large for memory" }
    val bytes = ByteArray(size.toInt())
    var offset = 0
    while (offset < bytes.size) {
        val count = handle.read(offset.toLong(), bytes, offset, bytes.size - offset)
        check(count > 0) { "File ended early" }
        offset += count
    }
    bytes
}

/** Writes [data] as the whole content of [path], straight from the array: a buffered `write(data)` would copy it first. */
fun FileSystem.writeBytes(path: Path, data: ByteArray) {
    openReadWrite(path).use { handle ->
        handle.resize(data.size.toLong())
        handle.write(0, data, 0, data.size)
    }
}
