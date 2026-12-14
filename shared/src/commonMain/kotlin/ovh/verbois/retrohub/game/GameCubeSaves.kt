package ovh.verbois.retrohub.game

import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use
import ovh.verbois.retrohub.sync.unzip
import ovh.verbois.retrohub.sync.zipEntries
import ovh.verbois.retrohub.sync.zipFlat

/**
 * GameCube saves (docs/native-api.md, "Save format", gci_zip): Dolphin stores
 * each save in a .gci file of the "Card A" folder. Only this game's files (same game code)
 * are exchanged with the server, in a flat ZIP, without touching the other games.
 */
object GameCubeSaves {
    private val REGIONS = listOf("EUR", "USA", "JAP")

    /** 4-character game code ("GALE"), read from the disc or container header. */
    fun gameCode(fs: FileSystem, rom: Path): String? {
        val header = fs.source(rom).buffer().use { source -> ByteArray(0x8010).also { buffer -> readFully(source, buffer) } }
        val offset =
            when {
                header.startsWith("RVZ\u0001") || header.startsWith("WIA\u0001") -> 0x58
                header.startsWith("CISO") -> 0x8000
                else -> 0
            }
        val code = header.copyOfRange(offset, offset + 4).decodeToString()
        return code.takeIf { it.length == 4 && it.all { c -> c.isLetterOrDigit() } }
    }

    /** Region of Dolphin's memory card folder, from the 4th letter of the game code. */
    fun region(code: String): String = when (code.getOrNull(3)) {
        'E' -> "USA"
        'J' -> "JAP"
        else -> "EUR"
    }

    fun cardDir(userDir: Path, region: String): Path = userDir / "GC" / region / "Card A"

    /** Puts this game's .gci files (ZIP from the server or the device) back in the card folder. */
    fun install(fs: FileSystem, zip: Path, userDir: Path, code: String) {
        if (!fs.exists(zip)) return
        val card = cardDir(userDir, region(code))
        fs.createDirectories(card)
        mine(fs, userDir, code).forEach { fs.delete(it) }
        val staging = card / ".import"
        if (fs.exists(staging)) fs.deleteRecursively(staging)
        unzip(fs, zip, staging)
        fs.list(staging).filter { it.name.endsWith(".gci", ignoreCase = true) }.forEach { fs.atomicMove(it, card / it.name) }
        fs.deleteRecursively(staging)
    }

    /** ZIP of this game's .gci files, or false if there are none yet. */
    fun export(fs: FileSystem, userDir: Path, code: String, destination: Path): Boolean {
        val files = mine(fs, userDir, code)
        if (files.isEmpty()) return false
        val temporary = destination.parent!! / (destination.name + ".zip.tmp")
        zipFlat(fs, files, temporary)
        fs.atomicMove(temporary, destination)
        return true
    }

    fun entries(fs: FileSystem, zip: Path): List<String> = zipEntries(fs, zip)

    /** .gci files whose header carries this game's code (first 4 bytes). */
    private fun mine(fs: FileSystem, userDir: Path, code: String): List<Path> = REGIONS.map { cardDir(userDir, it) }.filter { fs.exists(it) }.flatMap { dir ->
        fs.list(dir).filter { it.name.endsWith(".gci", ignoreCase = true) }.filter { file ->
            fs.source(file).buffer().use { it.readUtf8(4) } == code
        }
    }

    private fun readFully(source: okio.BufferedSource, buffer: ByteArray) {
        var read = 0
        while (read < buffer.size) {
            val count = source.read(buffer, read, buffer.size - read)
            if (count == -1) break
            read += count
        }
    }

    private fun ByteArray.startsWith(prefix: String): Boolean = size >= prefix.length && prefix.indices.all { this[it] == prefix[it].code.toByte() }
}
