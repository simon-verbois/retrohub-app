package ovh.verbois.retrohub.library

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.api.BiosInfo
import ovh.verbois.retrohub.core.AppClock
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.data.AppDatabase
import ovh.verbois.retrohub.data.AppPaths
import ovh.verbois.retrohub.data.LocalRomEntity
import ovh.verbois.retrohub.sync.CorruptedDownloadException
import ovh.verbois.retrohub.sync.FileDownloader
import ovh.verbois.retrohub.sync.RomChangedException
import ovh.verbois.retrohub.sync.unzip

sealed interface DownloadState {
    data class Running(val received: Long, val total: Long) : DownloadState {
        val fraction: Float get() = if (total > 0) (received.toFloat() / total).coerceIn(0f, 1f) else 0f
    }

    /**
     * A failed download. [failure] names the cause when the app knows it, so the interface can word it in the
     * player's language; [message] is the plain text otherwise (a reason given by the server or the platform).
     */
    data class Failed(val message: String, val retryable: Boolean = false, val failure: DownloadFailure? = null) : DownloadState
}

/** Why a download failed, for the causes the interface words itself. */
sealed interface DownloadFailure {
    data object ConnectionLost : DownloadFailure

    data object Generic : DownloadFailure

    data object NotOnServer : DownloadFailure

    data class NotEnoughSpace(val needed: Long) : DownloadFailure

    data object Corrupted : DownloadFailure

    data object RomChanged : DownloadFailure
}

/** A download that ended well, kept until the player clears the finished ones. */
data class FinishedDownload(val playGameId: String, val title: String, val at: kotlin.time.Instant)

data class StorageUsage(val roms: Long, val saves: Long, val system: Long, val free: Long) {
    val total: Long get() = roms + saves + system
}

/** Downloads of games and BIOS files, and removal of ROMs (the saves stay). */
class DownloadManager(
    private val downloader: FileDownloader,
    private val fs: FileSystem,
    private val paths: AppPaths,
    private val db: AppDatabase,
    private val library: LibraryRepository,
    private val scope: CoroutineScope,
    private val freeBytes: () -> Long,
    private val clock: AppClock = AppClock.System,
    /** Reason to wait before downloading (mobile data refused), or null. */
    private val blocked: () -> String? = { null },
) {
    private val state = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadState>> = state.asStateFlow()
    private val jobs = mutableMapOf<String, Job>()
    private val finished = MutableStateFlow<List<FinishedDownload>>(emptyList())

    /** Completed downloads, latest first. Failed ones stay in [states] until retried or cleared. */
    val completed: StateFlow<List<FinishedDownload>> = finished.asStateFlow()

    /** Forgets the completed and failed downloads; the running ones go on. */
    fun clearFinished() {
        finished.value = emptyList()
        state.update { states -> states.filterValues { it is DownloadState.Running } }
    }

    fun start(game: Game) {
        val key = game.playGameId
        if (jobs[key]?.isActive == true) return
        val reason = blocked()
        state.update {
            it +
                (key to (if (reason != null) DownloadState.Failed(reason, retryable = true) else DownloadState.Running(0, game.remote.rom?.size ?: 0)))
        }
        val background = backgroundLauncher
        if (background != null) {
            background(key, game.title)
        } else {
            jobs[key] = scope.launch { perform(key) }
        }
    }

    /** Runs the download in a platform background task (notification, app closed). */
    var backgroundLauncher: ((playGameId: String, title: String) -> Unit)? = null
    var backgroundCanceller: ((playGameId: String) -> Unit)? = null

    /** The download itself, called here or by the background task; true when it succeeded. */
    suspend fun perform(playGameId: String, onProgress: (Float) -> Unit = {}): Boolean = withContext(Dispatchers.IO) {
        val game = library.find(playGameId) ?: return@withContext false.also { state.update { it - playGameId } }
        state.update { it + (playGameId to DownloadState.Running(0, game.remote.rom?.size ?: 0)) }
        try {
            blocked()?.let { throw DownloadWaiting(it) }
            download(game) { fraction -> onProgress(fraction) }
            state.update { it - playGameId }
            finished.update { listOf(FinishedDownload(playGameId, game.title, clock.now())) + it.filter { done -> done.playGameId != playGameId }.take(20) }
            true
        } catch (error: kotlinx.coroutines.CancellationException) {
            state.update { it - playGameId }
            throw error
        } catch (error: Exception) {
            state.update {
                it +
                    (
                        playGameId to
                            failed(error)
                        )
            }
            false
        }
    }

    fun cancel(playGameId: String) {
        jobs.remove(playGameId)?.cancel()
        backgroundCanceller?.invoke(playGameId)
        state.update { it - playGameId }
    }

    /** Deletes the games not played for [days] days (their saves stay). */
    suspend fun cleanup(days: Int, games: List<Game>): Int {
        if (days <= 0) return 0
        val limit = clock.now() - kotlin.time.Duration.parse("${days}d")
        var removed = 0
        for (rom in db.roms().all()) {
            if (state.value.containsKey(rom.playGameId)) continue
            val game = games.firstOrNull { it.playGameId == rom.playGameId }
            val last = game?.lastPlayed ?: ovh.verbois.retrohub.core.parseInstant(rom.downloadedAt)
            if (last != null && last < limit) {
                delete(rom.playGameId)
                removed++
            }
        }
        return removed
    }

    /** Moves the downloaded games to the current folder (internal storage or SD card). */
    suspend fun moveAll() = withContext(Dispatchers.IO) {
        for (rom in db.roms().all()) {
            val from = rom.path.toPath()
            val target = paths.romDir(rom.playGameId) / from.name
            if (from == target || !fs.exists(from)) continue
            target.parent?.let { fs.createDirectories(it) }
            val temporary = target.parent!! / (target.name + ".moving")
            fs.copy(from, temporary)
            check(fs.sha256(temporary).equals(rom.sha256, true)) { "The copied ROM failed verification." }
            withContext(NonCancellable) {
                fs.atomicMove(temporary, target)
                db.roms().upsert(rom.copy(path = target.toString()))
                fs.delete(from)
                val extracted = from.parent!! / "content"
                if (fs.exists(extracted)) fs.deleteRecursively(extracted)
            }
        }
    }

    fun dismiss(playGameId: String) = state.update { it - playGameId }

    /** Downloads and verifies the ROM; reads the catalogue again once if it changed in the meantime. */
    suspend fun download(game: Game, onProgress: (Float) -> Unit = {}) = withContext(Dispatchers.IO) {
        var current = game
        repeat(2) { attempt ->
            val rom = current.remote.rom ?: throw GameNotOnServer()
            val partial = paths.romDir(current.playGameId) / (safeName(rom.filename, rom.extension) + ".part")
            val received = fs.metadataOrNull(partial)?.size ?: 0L
            val needed = (rom.size - received).coerceAtLeast(0)
            if (needed > freeBytes()) throw NotEnoughSpace(needed)
            try {
                val dir = paths.romDir(current.playGameId)
                val target = dir / safeName(rom.filename, rom.extension)
                var lastPublished: kotlin.time.Instant? = null
                downloader.downloadRom(rom, target) { received, total ->
                    blocked()?.let { throw DownloadWaiting(it) }
                    val now = clock.now()
                    if (lastPublished == null || (now - lastPublished!!).inWholeMilliseconds >= 200 || (total > 0 && received >= total)) {
                        lastPublished = now
                        state.update { it + (current.playGameId to DownloadState.Running(received, total)) }
                        if (total > 0) onProgress(received.toFloat() / total)
                    }
                }
                onProgress(1f)
                // An old version of the file, under another name, is no longer needed.
                fs.list(dir).filter { it != target && !it.name.endsWith(".part") }.forEach { fs.deleteRecursively(it) }
                db.roms().upsert(
                    LocalRomEntity(
                        playGameId = current.playGameId,
                        gameId = current.id,
                        console = current.console,
                        title = current.title,
                        path = target.toString(),
                        sha256 = rom.sha256,
                        size = rom.size,
                        downloadedAt = clock.now().toString(),
                        nativeTitleId = rom.nativeTitleId,
                    ),
                )
                current.remote.bios?.let { ensureBios(current.console, it) }
                return@withContext
            } catch (changed: RomChangedException) {
                if (attempt == 1) throw changed
                library.invalidate()
                library.refresh()
                current = library.find(current.id) ?: throw changed
            }
        }
    }

    /** Installs the console's BIOS in the system folder (once per version). */
    private val biosLock = Mutex()

    suspend fun ensureBios(console: String, bios: BiosInfo) = withContext(Dispatchers.IO) {
        biosLock.withLock {
            val marker = paths.system / ".bios-$console"
            if (fs.exists(marker) && fs.read(marker) { readUtf8() } == bios.sha256) return@withLock
            val archive = paths.system / ".download" / "$console-bios.zip"
            downloader.downloadBios(bios, archive)
            unzip(fs, archive, paths.system)
            fs.delete(archive)
            fs.write(marker) { writeUtf8(bios.sha256) }
        }
    }

    suspend fun biosInstalled(console: String, bios: BiosInfo): Boolean = withContext(Dispatchers.IO) {
        val marker = paths.system / ".bios-$console"
        fs.exists(marker) && fs.read(marker) { readUtf8() } == bios.sha256
    }

    /** Deletes the ROM from the device; its saves stay, here and on the server. */
    suspend fun delete(playGameId: String) = withContext(Dispatchers.IO) {
        cancel(playGameId)
        val rom = db.roms().find(playGameId)
        val dir = rom?.path?.toPath()?.parent ?: paths.romDir(playGameId)
        if (fs.exists(dir)) fs.deleteRecursively(dir)
        if (rom != null) db.roms().delete(rom)
    }

    suspend fun usage(): StorageUsage = withContext(Dispatchers.IO) {
        StorageUsage(
            size(paths.internalRoms) + (if (paths.roms != paths.internalRoms) size(paths.roms) else 0),
            size(paths.saves) + size(paths.coreSaves) + size(paths.root / "native-saves"),
            size(paths.system) + size(paths.covers),
            freeBytes(),
        )
    }

    private fun size(path: Path): Long = if (!fs.exists(path)) {
        0
    } else {
        fs.listRecursively(path).sumOf { runCatching { fs.metadata(it).size ?: 0L }.getOrDefault(0L) }
    }

    private fun safeName(filename: String, extension: String): String {
        val cleaned = filename.replace(Regex("[\\\\/:*?\"<>|\\u0000]"), "_").trim().trimStart('.')
        return cleaned.ifEmpty { "game.$extension" }
    }

    private fun failed(error: Exception): DownloadState.Failed {
        val retryable = error is ApiException.Offline || error is ApiException.Maintenance || error is DownloadWaiting
        return when (error) {
            is DownloadWaiting -> DownloadState.Failed(error.message.orEmpty(), retryable)

            is NotEnoughSpace -> DownloadState.Failed("Not enough free space.", retryable, DownloadFailure.NotEnoughSpace(error.needed))

            is GameNotOnServer -> DownloadState.Failed("The game is not on the server.", retryable, DownloadFailure.NotOnServer)

            is ApiException.Offline -> DownloadState.Failed("Connection lost.", retryable, DownloadFailure.ConnectionLost)

            is ApiException -> error.message?.let { DownloadState.Failed(it, retryable) }
                ?: DownloadState.Failed("The download failed.", retryable, DownloadFailure.Generic)

            is CorruptedDownloadException -> DownloadState.Failed("The download arrived damaged.", retryable, DownloadFailure.Corrupted)

            is RomChangedException -> DownloadState.Failed("The game changed on the server.", retryable, DownloadFailure.RomChanged)

            else -> DownloadState.Failed("The download failed.", retryable, DownloadFailure.Generic)
        }
    }
}

/** Not enough free space for a download; [needed] bytes are missing. */
class NotEnoughSpace(val needed: Long) : Exception("Not enough free space: $needed bytes needed.")

/** The game has no file on the server yet. */
private class GameNotOnServer : Exception("The game is not installed on the server yet.")

private class DownloadWaiting(message: String) : Exception(message)
