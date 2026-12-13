package ovh.verbois.retrohub.game

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import ovh.verbois.retrohub.core.AppClock
import ovh.verbois.retrohub.core.readBytes
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.data.LocalSave
import ovh.verbois.retrohub.data.PlaySessionEntity
import ovh.verbois.retrohub.emulation.ByteArraySnapshot
import ovh.verbois.retrohub.emulation.DUALSHOCK
import ovh.verbois.retrohub.emulation.EmulatorEngine
import ovh.verbois.retrohub.emulation.StateSnapshot
import ovh.verbois.retrohub.sync.SaveStore
import ovh.verbois.retrohub.sync.SaveSync
import ovh.verbois.retrohub.sync.SessionStore
import ovh.verbois.retrohub.sync.file
import kotlin.time.Instant
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

data class SlotInfo(val slot: Int, val save: LocalSave?) {
    val empty: Boolean get() = save?.localSha == null
}

data class GameUiState(
    val paused: Boolean = false,
    val fastForward: Boolean = false,
    val started: Boolean = false,
    val message: String? = null,
    val startupError: String? = null,
    val failed: Boolean = false,
    val slots: List<SlotInfo> = emptyList(),
    val lastSavedAt: Instant? = null,
)

/** Durées (ms) d’une sauvegarde automatique, pour comparer les téléphones et les versions. */
data class AutoSaveReport(
    /** Temps pendant lequel le thread d’émulation n’a rien fait d’autre que capturer l’état. */
    val stalledMs: Long,
    /** De la demande de capture à son résultat (attente de la prochaine image comprise). */
    val captureMs: Long,
    /** Fichiers natifs : copie, ZIP et empreinte. */
    val nativeMs: Long,
    /** Empreinte et écriture de l’état. */
    val writeMs: Long,
    val totalMs: Long,
    val stateBytes: Int,
)

/**
 * Une partie en cours, indépendante de la plateforme : temps de jeu effectif, sauvegarde
 * automatique (SRAM et état 0, comme le web), états manuels 1 à 9, et fin de partie.
 */
class GameSession(
    val plan: LaunchPlan,
    private val engine: EmulatorEngine,
    private val fs: FileSystem,
    private val saves: SaveStore,
    private val saveSync: SaveSync,
    private val sessions: SessionStore,
    private val scheduleSync: () -> Unit,
    private val scope: CoroutineScope,
    private val clock: AppClock = AppClock.System,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val onStarted: () -> Unit = {},
    private val onAutoSave: (AutoSaveReport) -> Unit = {},
) {
    init {
        saves.prepareGame(plan.playGameId, plan.console)
        saves.setGameActive(plan.playGameId, true)
    }

    private val state = MutableStateFlow(GameUiState())
    val ui: StateFlow<GameUiState> = state.asStateFlow()
    private val lock = Mutex()

    /** Writes of the automatic slot: one at a time, in capture order, never an older one over a newer one. */
    private val persistLock = Mutex()
    private var captureSequence = 0L
    private var persistedSequence = 0L
    private var publishedNative: String? = null
    private val finishLock = Mutex()
    private var startedAt: Instant? = null
    private var activeMillis = 0L
    private var resumedAt: Instant? = null
    private var finished = false

    @Volatile
    var lastAutoSave: AutoSaveReport? = null
        private set

    /** À la première image : on recharge la dernière partie. */
    suspend fun onFirstFrame() = lock.withLock {
        if (state.value.started || state.value.failed || finished) return@withLock
        onStarted()
        startedAt = clock.now()
        resumedAt = startedAt
        engine.prepareReset()
        if (plan.analog) {
            val ports = if (plan.multiplayer) 0..3 else 0..0
            ports.forEach { engine.setControllerType(it, DUALSHOCK) }
        }
        applyCheats(plan.cheats)
        plan.statePath?.let { path ->
            val file = path.toPath()
            val data = withContext(io) { if (fs.exists(file)) fs.readBytes(file) else null }
            if (data != null) {
                val loaded = engine.loadState(data)
                if (loaded && plan.notice == null) flash("Reprise de votre dernière partie")
            }
        }
        state.update { it.copy(started = true, message = it.message ?: plan.notice) }
        scope.launch { refreshSlots() }
    }

    fun pause() {
        if (state.value.paused) return
        resumedAt?.let { activeMillis += (clock.now() - it).inWholeMilliseconds }
        resumedAt = null
        engine.pause()
        state.update { it.copy(paused = true) }
        scope.launch { refreshSlots() }
    }

    fun resume() {
        if (state.value.failed) return
        if (!state.value.paused) return
        resumedAt = clock.now()
        engine.resume()
        state.update { it.copy(paused = false) }
    }

    fun toggleFastForward() {
        val enabled = !state.value.fastForward
        engine.setFastForward(if (enabled) plan.fastForwardSpeed else 1)
        if (plan.audio && plan.muteFastForward) engine.setAudio(!enabled)
        state.update { it.copy(fastForward = enabled) }
    }

    fun reportError(message: String, fatal: Boolean = false) {
        state.update { it.copy(message = message, startupError = if (it.started) null else message, failed = it.failed || fatal) }
        if (fatal) {
            pause()
        }
    }

    fun flash(message: String?) = state.update { it.copy(message = message) }

    /** A reset cannot overlap a snapshot or an initial restore, and never blocks the UI caller. */
    suspend fun reset() = lock.withLock {
        if (finished || state.value.failed) return@withLock
        try {
            engine.reset()
            resume()
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            flash("Le jeu n’a pas pu redémarrer. Quittez la partie puis relancez-la.")
        }
    }

    private var cheatCount = 0

    /** Codes de triche : chaque code actif est envoyé au cœur ; les anciens sont désactivés. */
    fun applyCheats(cheats: List<Cheat>) {
        val active = cheats.filter { it.enabled && it.code.isNotBlank() }
        active.forEachIndexed { index, cheat -> engine.setCheat(index, true, cheat.code.trim()) }
        for (index in active.size until cheatCount) engine.setCheat(index, false, "")
        cheatCount = active.size
    }

    suspend fun saveState(slot: Int): Boolean = withContext(io) {
        lock.withLock {
            if (state.value.failed) return@withLock false
            val snapshot = engine.captureState()
            if (snapshot == null) {
                flash("Cet émulateur ne peut pas sauvegarder à cet instant. Réessayez dans un moment.")
                return@withLock false
            }
            val written = snapshot.use { write("state", slot, it) }
            if (!written) return@withLock false
            if (slot > 0) flash("Partie sauvegardée dans l’emplacement $slot")
            refreshSlots()
            true
        }
    }

    suspend fun loadState(slot: Int): Boolean = withContext(io) {
        lock.withLock {
            if (state.value.failed) return@withLock false
            // The automatic slot loads what the last automatic save wrote, not the one before it.
            if (slot == 0) persistLock.withLock { }
            val file = saves.file(plan.playGameId, "state", slot)
            val save = saves.find(plan.playGameId, "state", slot)
            if (!fs.exists(file)) return@withLock false
            if (save?.modFingerprint != plan.modFingerprint) {
                flash("Rétablissez les mods de cette sauvegarde avant de la charger.")
                return@withLock false
            }
            if (save != null && save.core.isNotEmpty() && save.core != plan.core) {
                flash("Cette sauvegarde vient d’un autre émulateur (${save.core}) et ne peut pas être chargée ici.")
                return@withLock false
            }
            if (plan.console in NATIVE_CONSOLES && (
                    save?.coreBuild == null || save.coreBuild != plan.coreBuild || save.console != plan.console ||
                        save.core != plan.core || !save.romSha.equals(plan.romSha, true)
                    )
            ) {
                flash("Cette sauvegarde utilise une autre version de l’émulateur. Votre sauvegarde dans le jeu reste disponible.")
                return@withLock false
            }
            if (save != null && save.romSha.isNotEmpty() && !save.romSha.equals(plan.romSha, true)) {
                flash("Cette sauvegarde vient d’une autre version du jeu. Mettez le jeu à jour pour la retrouver.")
                return@withLock false
            }
            val ok = engine.loadState(fs.readBytes(file))
            flash(if (ok) "Emplacement $slot chargé" else "Cette sauvegarde ne se charge pas avec cette version du jeu.")
            ok
        }
    }

    /**
     * SRAM et état automatique (emplacement 0), seulement s’ils ont changé.
     *
     * Le jeu n’est arrêté que le temps de la capture de l’état, sur le thread d’émulation. La copie
     * des fichiers natifs, le ZIP, les empreintes, l’écriture et la file de synchro se font ensuite
     * en arrière-plan, sans pause ni coupure du son.
     */
    suspend fun autoSave() = withContext(io) {
        val capture = lock.withLock { capture() } ?: return@withContext
        persist(capture)
    }

    /**
     * Le jeu passe à l'arrière-plan (Accueil, autre application, écran verrouillé) : on le garde,
     * puis une seule synchro est demandée, et seulement si une sauvegarde a vraiment changé.
     */
    suspend fun saveInBackground() {
        val before = savedDigests()
        autoSave()
        if (savedDigests() != before) scheduleSync()
    }

    private suspend fun savedDigests() = saves.forGame(plan.playGameId).map { Triple(it.kind, it.slot, it.localSha) }.toSet()

    private class Capture(
        val sequence: Long,
        val begin: kotlin.time.TimeMark,
        val captureMs: Long,
        val sram: ByteArray?,
        val state: StateSnapshot?,
        val native: NativeGameSaves.Scan?,
        val nativeScanned: Instant,
        /** Le jeu était en pause : plus rien n’écrit dans les fichiers natifs. */
        val quiescent: Boolean,
    )

    private val nativeConsole get() = plan.console in NATIVE_CONSOLES

    /** Under [lock]: the only part of an automatic save during which the game cannot run. */
    private suspend fun capture(): Capture? {
        if (!state.value.started || state.value.failed || finished) return null
        val begin = TimeSource.Monotonic.markNow()
        val quiescent = state.value.paused
        val scanned = clock.now()
        // Listed before the capture: a file unchanged until it is copied belongs to the captured instant.
        val native = if (nativeConsole) {
            NativeGameSaves.scan(fs, plan.savesDir.toPath(), plan.console, plan.nativeTitleId)
        } else {
            null
        }
        val sram = if (!nativeConsole && !(plan.gameCode != null && plan.dolphinUserDir != null)) engine.saveSram() else null
        val mark = TimeSource.Monotonic.markNow()
        val snapshot = engine.captureState()
        return Capture(++captureSequence, begin, mark.elapsedNow().inWholeMilliseconds, sram, snapshot, native, scanned, quiescent)
    }

    /** Outside [lock], while the game runs. Cancelled or failed steps leave the last valid files untouched. */
    private suspend fun persist(capture: Capture) {
        try {
            persistCaptured(capture)
        } finally {
            capture.state?.close()
        }
    }

    private suspend fun persistCaptured(capture: Capture) {
        var failure: Exception? = null
        var nativeMs = 0L
        var writeMs = 0L
        var saved = false
        persistLock.withLock {
            // A newer capture has already been stored: an older one must never replace it.
            if (capture.sequence <= persistedSequence || state.value.failed) return
            var mark = TimeSource.Monotonic.markNow()
            try {
                currentCoroutineContext().ensureActive()
                // Un jeu sans pile renvoie une SRAM vide ou pleine de zéros : rien à garder.
                capture.sram?.takeIf { data -> data.any { it != 0.toByte() } }?.let { ByteArraySnapshot(it).use { sram -> write("sram", 0, sram) } }
                capture.state?.let { write("state", 0, it) }
                persistedSequence = capture.sequence
                saved = true
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                failure = error
            }
            writeMs = mark.elapsedNow().inWholeMilliseconds
            mark = TimeSource.Monotonic.markNow()
            try {
                currentCoroutineContext().ensureActive()
                if (!state.value.failed) exportNative(capture)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                failure = failure ?: error
            }
            nativeMs = mark.elapsedNow().inWholeMilliseconds
        }
        if (failure != null) {
            flash("La sauvegarde n’a pas pu être copiée. Vérifiez l’espace libre puis sauvegardez depuis le menu du jeu.")
        }
        if (saved) {
            state.update { it.copy(lastSavedAt = clock.now()) }
            report(
                AutoSaveReport(
                    capture.state?.captureMs?.takeIf {
                        it >= 0
                    } ?: capture.captureMs,
                    capture.captureMs,
                    nativeMs,
                    writeMs,
                    capture.begin.elapsedNow().inWholeMilliseconds,
                    (capture.state?.size ?: 0L).toInt(),
                ),
            )
        }
    }

    /** Native cards and title data: copied only when they changed, from a copy proven consistent. */
    private suspend fun exportNative(capture: Capture) {
        val code = plan.gameCode
        val userDir = plan.dolphinUserDir
        val target = saves.file(plan.playGameId, "sram", 0)
        if (!nativeConsole) {
            if (code != null && userDir != null) {
                // GameCube : la « SRAM » échangée est le ZIP des fichiers .gci de ce jeu.
                target.parent?.let { fs.createDirectories(it) }
                if (GameCubeSaves.export(fs, userDir.toPath(), code, target)) {
                    saveSync.recordLocal(plan.playGameId, plan.console, "sram", 0, plan.core, plan.romSha)
                }
            }
            return
        }
        var scan = capture.native ?: return
        // A file touched a few milliseconds before the listing may still change within the same timestamp.
        val settled = capture.quiescent || scan.newestModifiedMillis + RACY_MILLIS < capture.nativeScanned.toEpochMilliseconds()
        if (settled && scan.fingerprint == publishedNative) return
        val root = plan.savesDir.toPath()
        val staging = target.parent!! / "autosave-staging"
        var staged: Map<String, Path>? = null
        var attempts = if (capture.quiescent) STAGING_ATTEMPTS else 1
        while (staged == null && attempts-- > 0) {
            staged = NativeGameSaves.stage(fs, scan, staging) { NativeGameSaves.scan(fs, root, plan.console, plan.nativeTitleId) }
            if (staged == null && attempts > 0) {
                // The game is paused: its files only settle, so list them again and copy once more.
                delay(STAGING_RETRY_MILLIS)
                scan = NativeGameSaves.scan(fs, root, plan.console, plan.nativeTitleId) ?: return
            }
        }
        // Still moving under a running game: keep the previous archive, the next save tries again.
        if (staged == null) return
        try {
            currentCoroutineContext().ensureActive()
            preservePrevious("sram", 0)
            NativeGameSaves.archive(fs, staged, plan.console, plan.playGameId, plan.romSha, plan.nativeTitleId, target)
            // The archive is in place: its checkpoint and record follow even if the save is cancelled now.
            withContext(NonCancellable) {
                val digest = fs.sha256(target)
                NativeGameSaves.checkpoint(fs, root, plan.console, plan.playGameId, plan.romSha, plan.nativeTitleId, digest)
                saveSync.recordLocal(plan.playGameId, plan.console, "sram", 0, plan.core, plan.romSha, digest)
                if (settled) publishedNative = scan.fingerprint
            }
        } finally {
            withContext(NonCancellable) { fs.deleteRecursively(staging, mustExist = false) }
        }
    }

    private fun report(report: AutoSaveReport) {
        lastAutoSave = report
        onAutoSave(report)
    }

    private suspend fun write(kind: String, slot: Int, data: StateSnapshot): Boolean {
        if (state.value.failed) return false
        val target = saves.file(plan.playGameId, kind, slot)
        target.parent?.let { fs.createDirectories(it) }
        val digest = sha256(data)
        val previous = saves.find(plan.playGameId, kind, slot)
        if (fs.exists(target) && previous?.localSha == digest && previous.core == plan.core && previous.coreBuild == plan.coreBuild &&
            previous.romSha == plan.romSha && previous.modFingerprint == plan.modFingerprint
        ) {
            return true
        }
        currentCoroutineContext().ensureActive()
        preservePrevious(kind, slot)
        val temporary = target.parent!! / (target.name + ".tmp")
        try {
            fs.sink(temporary).buffer().use { sink -> data.source().use { sink.writeAll(it) } }
            if (state.value.failed) return false
            currentCoroutineContext().ensureActive()
            // File and record change together: a cancellation never leaves one without the other.
            withContext(NonCancellable) {
                fs.atomicMove(temporary, target)
                saveSync.recordLocal(
                    plan.playGameId, plan.console, kind, slot, plan.core, plan.romSha, digest, plan.coreBuild,
                    if (kind == "state") plan.modFingerprint else null,
                )
            }
        } finally {
            withContext(NonCancellable) { fs.delete(temporary, mustExist = false) }
        }
        return true
    }

    /** Keep an incompatible local checkpoint before a new core/ROM writes its first snapshot. */
    private suspend fun preservePrevious(kind: String, slot: Int) {
        if (plan.console !in NATIVE_CONSOLES) return
        val previous = saves.find(plan.playGameId, kind, slot) ?: return
        if (previous.romSha == plan.romSha &&
            (kind != "state" || (previous.coreBuild == plan.coreBuild && previous.modFingerprint == plan.modFingerprint))
        ) {
            return
        }
        val source = saves.file(previous)
        if (!fs.exists(source)) return
        val identity = sha256("${previous.romSha}/${previous.coreBuild}/${previous.modFingerprint}/${previous.localSha}".encodeToByteArray())
        val retained = source.parent!! / "retained" / "$identity-${source.name}"
        if (!fs.exists(retained)) {
            fs.createDirectories(retained.parent!!)
            fs.copy(source, retained)
            fs.write(retained.parent!! / (retained.name + ".metadata")) {
                writeUtf8(ovh.verbois.retrohub.api.ApiJson.encodeToString(LocalSave.serializer(), previous))
            }
        }
    }

    private suspend fun refreshSlots() {
        val existing = saves.forGame(plan.playGameId).filter { it.kind == "state" }.associateBy { it.slot }
        state.update { it.copy(slots = (0..9).map { slot -> SlotInfo(slot, existing[slot]) }) }
    }

    /** Fin de partie : dernière sauvegarde, session notée pour le serveur, synchro demandée. */
    suspend fun finish() = withContext(NonCancellable) {
        finishLock.withLock {
            if (finished) return@withLock
            lock.withLock { /* Wait for any initial restore before taking the final snapshot. */ }
            resumedAt?.let { activeMillis += (clock.now() - it).inWholeMilliseconds }
            resumedAt = null
            if (state.value.started) autoSave()
            val start = startedAt
            val seconds = activeMillis / 1000
            if (start != null && seconds >= MIN_SESSION_SECONDS) {
                sessions.add(
                    PlaySessionEntity(
                        clientId = Uuid.random().toString(),
                        gameId = plan.playGameId,
                        startedAt = start.toString(),
                        endedAt = clock.now().toString(),
                        playedSeconds = seconds,
                    ),
                )
            }
            scheduleSync()
            lock.withLock { finished = true }
            saves.setGameActive(plan.playGameId, false)
        }
    }

    private companion object {
        const val MIN_SESSION_SECONDS = 10
        val NATIVE_CONSOLES = setOf("3ds", "ps2", "psp")
        const val RACY_MILLIS = 100L
        const val STAGING_ATTEMPTS = 3
        const val STAGING_RETRY_MILLIS = 100L
    }
}
