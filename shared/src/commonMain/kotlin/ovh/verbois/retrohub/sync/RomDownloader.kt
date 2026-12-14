package ovh.verbois.retrohub.sync

import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use
import org.jetbrains.compose.resources.getString
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.api.BiosInfo
import ovh.verbois.retrohub.api.RetroHubApi
import ovh.verbois.retrohub.api.RomInfo
import ovh.verbois.retrohub.api.copy
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.resources.*

/** The ROM changed on the server (409): read the catalogue again before starting over. */
class RomChangedException(message: String = "A new version of the game is available on the server.") : Exception(message)

/** The received file does not match the announced hash, even after a second attempt. */
class CorruptedDownloadException(message: String = "The download arrived damaged. Try again.") : Exception(message)

/**
 * Resumable download of ROMs and BIOS files: a ".part" file keeps the bytes received so far, the rest
 * is requested with Range; a full 200 response (S3 storage) starts over from the beginning.
 * The final file only appears once its SHA-256 is verified.
 */
class FileDownloader(private val api: RetroHubApi, private val fs: FileSystem) {
    suspend fun downloadVerified(url: String, sha256: String, size: Long, target: Path, onProgress: (Long, Long) -> Unit = { _, _ -> }): Path {
        require(size > 0 && Regex("[a-fA-F0-9]{64}").matches(sha256))
        return download(url, sha256, size, target, onProgress)
    }
    suspend fun downloadRom(rom: RomInfo, target: Path, onProgress: (received: Long, total: Long) -> Unit = { _, _ -> }): Path =
        download(rom.url, rom.sha256, rom.size, target, onProgress)

    suspend fun downloadBios(bios: BiosInfo, target: Path): Path = download(bios.url, bios.sha256, null, target) { _, _ -> }

    private suspend fun download(url: String, sha256: String, size: Long?, target: Path, onProgress: (Long, Long) -> Unit): Path {
        target.parent?.let { fs.createDirectories(it) }
        if (fs.exists(target) && fs.sha256(target).equals(sha256, ignoreCase = true)) return target
        val partial = target.parent!! / (target.name + ".part")
        repeat(2) {
            var have = if (fs.exists(partial)) fs.metadata(partial).size ?: 0L else 0L
            if (size != null && have > size) {
                fs.delete(partial)
                have = 0
            }
            if (size == null || have < size) fetch(url, partial, have, size ?: 0, onProgress)
            if (fs.exists(partial) && (size == null || fs.metadata(partial).size == size) && fs.sha256(partial).equals(sha256, ignoreCase = true)) {
                fs.atomicMove(partial, target)
                return target
            }
            // Inconsistent partial file: start over from zero once.
            fs.delete(partial, mustExist = false)
        }
        throw CorruptedDownloadException(getString(Res.string.sync_download_corrupted))
    }

    private suspend fun fetch(url: String, partial: Path, have: Long, size: Long, onProgress: (Long, Long) -> Unit) {
        val tooBig = getString(Res.string.sync_download_too_big)
        try {
            api.download(url, rangeStart = have) { status, contentRange, body ->
                // Only a 206 that resumes exactly at our bytes is appended; otherwise everything is rewritten.
                val append = status == 206 && have > 0 && contentRange?.startsWith("bytes $have-") == true
                if (status == 206) {
                    require(contentRange != null && Regex("bytes ${if (append) have else 0}-[0-9]+/[0-9]+").matches(contentRange))
                    require(size <= 0 || contentRange.substringAfterLast('/').toLongOrNull() == size)
                }
                val total = contentRange?.substringAfterLast('/')?.toLongOrNull() ?: size
                var received = if (append) have else 0L
                (if (append) fs.appendingSink(partial) else fs.sink(partial)).buffer().use { sink ->
                    copy(body) { buffer, count ->
                        received += count
                        if (size > 0 &&
                            received > size
                        ) {
                            throw ApiException.Http(422, tooBig)
                        }
                        sink.write(buffer, 0, count)
                        onProgress(received, total)
                    }
                }
            }
        } catch (error: ApiException.Http) {
            when (error.status) {
                409 -> throw RomChangedException(getString(Res.string.sync_rom_changed))

                // Range refused: the partial file no longer matches, start over.
                416 -> fs.delete(partial)

                else -> throw error
            }
        }
    }
}
