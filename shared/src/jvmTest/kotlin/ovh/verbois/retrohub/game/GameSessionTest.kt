@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ovh.verbois.retrohub.game

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.ForwardingFileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import ovh.verbois.retrohub.MemorySaveStore
import ovh.verbois.retrohub.MemorySessionStore
import ovh.verbois.retrohub.TestApi
import ovh.verbois.retrohub.core.AppClock
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.data.LocalSave
import ovh.verbois.retrohub.sync.SaveSync
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class GameSessionTest {
    private val plan = LaunchPlan("game", "play", "Jeu", "nes", "fceumm", "/rom.nes", "local-rom", "/system", "/core", "/sram", false)

    @Test
    fun fatalErrorsPreserveTheLastCheckpointAndDisableFurtherEngineActions() = runTest {
        val saves = MemorySaveStore()
        val original = byteArrayOf(9, 8, 7)
        saves.write("play", "state", 0, original)
        val engine = FakeEngine()
        val api = TestApi()
        try {
            val session =
                GameSession(plan, engine, saves.fs, saves, SaveSync(api.api, saves), MemorySessionStore(), {
                }, backgroundScope, io = StandardTestDispatcher(testScheduler))
            session.onFirstFrame()
            val gate = CompletableDeferred<Unit>()
            engine.beforeSnapshot = { gate.await() }
            val snapshot = async { session.autoSave() }
            runCurrent()
            session.reportError("Erreur de jeu", fatal = true)
            gate.complete(Unit)
            snapshot.await()
            session.resume()
            session.reset()
            assertFalse(session.saveState(1))
            assertFalse(session.loadState(0))
            session.finish()
            assertTrue(session.ui.value.failed)
            assertTrue(session.ui.value.paused)
            assertEquals(0, engine.resets)
            assertEquals(0, engine.loaded)
            assertContentEquals(original, saves.read("play", "state", 0))
        } finally {
            api.close()
        }
    }

    @Test
    fun nativeStatesRequireTheExactConsoleCoreBuildAndRom() = runTest {
        val saves = MemorySaveStore()
        val engine = FakeEngine()
        val api = TestApi()
        try {
            val native = plan.copy(console = "3ds", core = "azahar", coreBuild = "build-a")
            saves.write("play", "state", 1, byteArrayOf(1))
            val save = LocalSave("play", "state", 1, "3ds", core = "azahar", romSha = native.romSha, coreBuild = "build-a")
            val session = GameSession(
                native, engine, saves.fs, saves, SaveSync(api.api, saves), MemorySessionStore(), {}, backgroundScope,
                io = StandardTestDispatcher(testScheduler),
            )
            for (incompatible in listOf(
                save.copy(console = "nds"),
                save.copy(core = "melonds"),
                save.copy(coreBuild = null),
                save.copy(coreBuild = "build-b"),
                save.copy(romSha = ""),
                save.copy(romSha = "other"),
                save.copy(modFingerprint = "other-mod-profile"),
            )) {
                saves.put(incompatible)
                assertFalse(session.loadState(1))
            }
            assertEquals(0, engine.loaded)
            saves.put(save)
            assertTrue(session.loadState(1))
            assertEquals(1, engine.loaded)
            saves.put(save.copy(coreBuild = "old-build", localSha = "old-hash"))
            assertTrue(session.saveState(1))
            val retained = saves.file("play", "state", 1).parent!! / "retained"
            assertTrue(saves.fs.list(retained).any { it.name.endsWith(".bin") })
        } finally {
            api.close()
        }
    }

    @Test
    fun resetWaitsForAnOngoingSnapshotBeforeResuming() = runTest {
        val saves = MemorySaveStore()
        val engine = FakeEngine()
        val api = TestApi()
        try {
            val session =
                GameSession(plan, engine, saves.fs, saves, SaveSync(api.api, saves), MemorySessionStore(), {
                }, backgroundScope, io = StandardTestDispatcher(testScheduler))
            session.onFirstFrame()
            session.pause()
            val gate = CompletableDeferred<Unit>()
            engine.beforeSnapshot = { gate.await() }
            val snapshot = async { session.autoSave() }
            runCurrent()
            val reset = async { session.reset() }
            runCurrent()
            assertEquals(0, engine.resets)
            assertTrue(session.ui.value.paused)
            gate.complete(Unit)
            snapshot.await()
            reset.await()
            assertEquals(1, engine.resets)
            assertFalse(session.ui.value.paused)
        } finally {
            api.close()
        }
    }

    @Test
    fun closingDuringRestoreCannotReplaceTheSavedGameWithTheBootState() = runTest {
        val saves = MemorySaveStore()
        val original = byteArrayOf(9, 8, 7)
        saves.write("play", "state", 0, original)
        val gate = CompletableDeferred<Unit>()
        val engine = FakeEngine().apply { beforeLoad = { gate.await() } }
        val api = TestApi()
        try {
            val session = GameSession(
                plan.copy(statePath = saves.file("play", "state", 0).toString()), engine, saves.fs, saves,
                SaveSync(api.api, saves), MemorySessionStore(), {}, backgroundScope, io = StandardTestDispatcher(testScheduler),
            )
            val restore = async { session.onFirstFrame() }
            runCurrent()
            val finish = async { session.finish() }
            runCurrent()
            assertFalse(finish.isCompleted)
            gate.complete(Unit)
            restore.await()
            finish.await()
            assertContentEquals(original, saves.read("play", "state", 0))
        } finally {
            gate.complete(Unit)
            api.close()
        }
    }

    @Test
    fun unchangedSnapshotsAreNeitherReadBackNorRecordedAgain() = runTest {
        val reads = mutableListOf<Path>()
        val fs = object : ForwardingFileSystem(FakeFileSystem()) {
            override fun source(file: Path): okio.Source {
                reads += file
                return super.source(file)
            }
        }
        val saves = MemorySaveStore(fs)
        val engine = FakeEngine().apply { snapshot = ByteArray(2 * 1024 * 1024) { (it % 251).toByte() } }
        val api = TestApi()
        try {
            val session = GameSession(
                plan, engine, fs, saves, SaveSync(api.api, saves), MemorySessionStore(), {}, backgroundScope,
                io = StandardTestDispatcher(testScheduler),
            )
            session.onFirstFrame()
            session.autoSave()
            val before = saves.find("play", "state", 0)
            reads.clear()
            session.autoSave()
            assertEquals(before, saves.find("play", "state", 0))
            assertEquals(sha256(engine.snapshot), before?.localSha)
            assertEquals("local-rom", before?.romSha)
            assertTrue(reads.isEmpty(), "Saving must not read the previous snapshot or hash the file again")
            assertContentEquals(engine.snapshot, saves.read("play", "state", 0))
        } finally {
            api.close()
        }
    }

    @Test
    fun manualLoadRejectsAnotherRomOrCoreWithoutTouchingTheEngine() = runTest {
        val saves = MemorySaveStore()
        val engine = FakeEngine()
        val api = TestApi()
        try {
            val session = GameSession(
                plan, engine, saves.fs, saves, SaveSync(api.api, saves), MemorySessionStore(), {}, backgroundScope,
                io = StandardTestDispatcher(testScheduler),
            )
            saves.write("play", "state", 1, byteArrayOf(1))
            val wrongRom = LocalSave("play", "state", 1, "nes", core = "fceumm", romSha = "other-rom")
            saves.put(wrongRom)
            assertFalse(session.loadState(1))
            saves.put(wrongRom.copy(core = "other-core", romSha = "local-rom"))
            assertFalse(session.loadState(1))
            assertEquals(0, engine.loaded)
            saves.put(wrongRom.copy(romSha = "local-rom"))
            assertTrue(session.loadState(1))
            assertEquals(1, engine.loaded)
        } finally {
            api.close()
        }
    }

    /** A save store whose first read of slot 0 waits, so a test can hold the background write of an automatic save. */
    private class HeldStore(fs: okio.FileSystem) : MemorySaveStore(fs) {
        var hold: CompletableDeferred<Unit>? = null
        var reached = CompletableDeferred<Unit>()

        override suspend fun find(gameId: String, kind: String, slot: Int): LocalSave? {
            if (kind == "state" && slot == 0) {
                hold?.let {
                    reached.complete(Unit)
                    it.await()
                }
            }
            return super.find(gameId, kind, slot)
        }
    }

    @Test
    fun automaticSaveOnlyBlocksTheGameForTheCaptureAndNeverPausesIt() = runTest {
        val saves = HeldStore(FakeFileSystem())
        val original = byteArrayOf(9, 8, 7)
        saves.write("play", "state", 0, original)
        val engine = FakeEngine().apply { snapshot = byteArrayOf(5, 5, 5) }
        val api = TestApi()
        try {
            val native = plan.copy(console = "psp", core = "ppsspp", coreBuild = "build", savesDir = "/runtime")
            val session = GameSession(
                native, engine, saves.fs, saves, SaveSync(api.api, saves), MemorySessionStore(), {}, backgroundScope,
                io = StandardTestDispatcher(testScheduler),
            )
            session.onFirstFrame()
            saves.hold = CompletableDeferred()
            val autoSave = async { session.autoSave() }
            runCurrent()
            saves.reached.await()
            // The state is captured; the write is still waiting. The game has not been paused, and the
            // session is free for the player: a reset (which needs the session lock) goes through.
            assertEquals(0, engine.pauses)
            session.reset()
            assertEquals(1, engine.resets)
            assertFalse(autoSave.isCompleted)
            assertContentEquals(original, saves.read("play", "state", 0))
            saves.hold!!.complete(Unit)
            autoSave.await()
            assertContentEquals(byteArrayOf(5, 5, 5), saves.read("play", "state", 0))
            assertEquals(0, engine.pauses)
            assertEquals(0, engine.resumes)
        } finally {
            api.close()
        }
    }

    @Test
    fun cancelledAutomaticSaveKeepsTheLastValidStateAndLeavesNoTemporaryFile() = runTest {
        val saves = HeldStore(FakeFileSystem())
        val original = byteArrayOf(9, 8, 7)
        saves.write("play", "state", 0, original)
        val engine = FakeEngine().apply { snapshot = byteArrayOf(5, 5, 5) }
        val api = TestApi()
        try {
            val session = GameSession(
                plan, engine, saves.fs, saves, SaveSync(api.api, saves), MemorySessionStore(), {}, backgroundScope,
                io = StandardTestDispatcher(testScheduler),
            )
            session.onFirstFrame()
            saves.hold = CompletableDeferred()
            val autoSave = async { session.autoSave() }
            runCurrent()
            saves.reached.await()
            autoSave.cancel()
            runCurrent()
            assertContentEquals(original, saves.read("play", "state", 0))
            assertTrue(saves.fs.list(saves.file("play", "state", 0).parent!!).none { it.name.endsWith(".tmp") })
            assertEquals(null, session.ui.value.lastSavedAt)
            // The next save is not blocked by the cancelled one.
            saves.hold = null
            session.autoSave()
            assertContentEquals(byteArrayOf(5, 5, 5), saves.read("play", "state", 0))
        } finally {
            api.close()
        }
    }

    @Test
    fun failedWriteKeepsTheLastValidStateAndTheNextAutomaticSaveRecovers() = runTest {
        val original = byteArrayOf(9, 8, 7)
        var full = true
        val fs = object : ForwardingFileSystem(FakeFileSystem()) {
            override fun sink(file: Path, mustCreate: Boolean): okio.Sink {
                if (full && file.name.endsWith(".tmp")) throw java.io.IOException("No space left on device")
                return super.sink(file, mustCreate)
            }
        }
        val store = MemorySaveStore(fs)
        store.write("play", "state", 0, original)
        val engine = FakeEngine().apply { snapshot = byteArrayOf(5, 5, 5) }
        val api = TestApi()
        try {
            val session = GameSession(
                plan, engine, fs, store, SaveSync(api.api, store), MemorySessionStore(), {}, backgroundScope,
                io = StandardTestDispatcher(testScheduler),
            )
            session.onFirstFrame()
            session.autoSave()
            assertContentEquals(original, store.read("play", "state", 0))
            assertTrue(session.ui.value.message!!.contains("n’a pas pu être copiée"))
            assertEquals(null, session.ui.value.lastSavedAt)
            full = false
            session.autoSave()
            assertContentEquals(byteArrayOf(5, 5, 5), store.read("play", "state", 0))
        } finally {
            api.close()
        }
    }

    @Test
    fun exitDuringAnAutomaticSaveStoresTheLatestStateExactlyOnce() = runTest {
        val saves = HeldStore(FakeFileSystem())
        saves.write("play", "state", 0, byteArrayOf(1))
        val engine = FakeEngine().apply { snapshot = byteArrayOf(2, 2) }
        val sessions = MemorySessionStore()
        val api = TestApi()
        try {
            val session = GameSession(
                plan, engine, saves.fs, saves, SaveSync(api.api, saves), sessions, {}, backgroundScope,
                io = StandardTestDispatcher(testScheduler),
            )
            session.onFirstFrame()
            saves.hold = CompletableDeferred()
            val running = async { session.autoSave() }
            runCurrent()
            saves.reached.await()
            // The player quits while that save is still being written, and the game has moved on.
            engine.snapshot = byteArrayOf(3, 3, 3)
            val finishing = async { session.finish() }
            runCurrent()
            assertFalse(finishing.isCompleted)
            saves.hold!!.complete(Unit)
            running.await()
            finishing.await()
            assertContentEquals(byteArrayOf(3, 3, 3), saves.read("play", "state", 0))
            assertEquals(sha256(byteArrayOf(3, 3, 3)), saves.find("play", "state", 0)?.localSha)
        } finally {
            api.close()
        }
    }

    @Test
    fun nativeFilesAreCopiedOnlyWhenTheyChangedAndNeverFromAnInconsistentCopy() = runTest {
        val fs = FakeFileSystem()
        val saves = MemorySaveStore(fs)
        val file = "/runtime/PSP/SAVEDATA/GAME00001/DATA.BIN".toPath()
        fs.createDirectories(file.parent!!)
        fs.write(file) { write(ByteArray(32) { 1 }) }
        var archives = 0
        var movingWhileCopying = false
        var growth = 0
        val watching = object : ForwardingFileSystem(fs) {
            override fun sink(file: Path, mustCreate: Boolean): okio.Sink {
                if (file.name.endsWith(".zip.tmp")) archives++
                return super.sink(file, mustCreate)
            }

            override fun copy(source: Path, target: Path) {
                super.copy(source, target)
                // Each copy finds the file one byte longer, whatever the clock resolution.
                if (movingWhileCopying) fs.write(source) { write(ByteArray(33 + growth++) { 2 }) }
            }
        }
        val engine = FakeEngine()
        val api = TestApi()
        try {
            val native = plan.copy(console = "psp", core = "ppsspp", coreBuild = "build", savesDir = "/runtime")
            val session = GameSession(
                native, engine, watching, saves, SaveSync(api.api, saves), MemorySessionStore(), {}, backgroundScope,
                io = StandardTestDispatcher(testScheduler),
            )
            session.onFirstFrame()
            // Paused: nothing can write any more, so the copy is trusted at once.
            session.pause()
            session.autoSave()
            assertEquals(1, archives)
            val first = saves.find("play", "sram", 0)!!.localSha
            session.autoSave()
            assertEquals(1, archives, "Unchanged files are not archived again")
            assertTrue(saves.fs.list(saves.file("play", "sram", 0).parent!!).none { it.name == "autosave-staging" })
            // The game writes its card while the copy is made: no archive is built from that copy.
            fs.write(file) { write(ByteArray(40) { 3 }) }
            movingWhileCopying = true
            session.autoSave()
            assertEquals(1, archives)
            assertEquals(first, saves.find("play", "sram", 0)!!.localSha)
            movingWhileCopying = false
            session.autoSave()
            assertEquals(2, archives)
            assertTrue(saves.find("play", "sram", 0)!!.localSha != first)
        } finally {
            api.close()
        }
    }

    @Test
    fun loadingTheAutomaticSlotWaitsForTheSaveInFlight() = runTest {
        val saves = HeldStore(FakeFileSystem())
        val engine = FakeEngine().apply { snapshot = byteArrayOf(4, 4) }
        val api = TestApi()
        try {
            val session = GameSession(
                plan, engine, saves.fs, saves, SaveSync(api.api, saves), MemorySessionStore(), {}, backgroundScope,
                io = StandardTestDispatcher(testScheduler),
            )
            session.onFirstFrame()
            session.autoSave()
            engine.snapshot = byteArrayOf(6, 6, 6)
            saves.hold = CompletableDeferred()
            val running = async { session.autoSave() }
            runCurrent()
            saves.reached.await()
            val loading = async { session.loadState(0) }
            runCurrent()
            assertFalse(loading.isCompleted)
            saves.hold!!.complete(Unit)
            running.await()
            assertTrue(loading.await())
            assertContentEquals(byteArrayOf(6, 6, 6), engine.snapshot)
        } finally {
            api.close()
        }
    }

    @Test
    fun concurrentFinishRecordsOneSessionAndExcludesPausedTime() = runTest {
        val saves = MemorySaveStore()
        val sessions = MemorySessionStore()
        val api = TestApi()
        var now = Instant.parse("2026-11-11T10:00:00Z")
        var syncs = 0
        try {
            val session = GameSession(
                plan, FakeEngine(), saves.fs, saves, SaveSync(api.api, saves), sessions, { syncs++ }, backgroundScope,
                AppClock { now }, StandardTestDispatcher(testScheduler),
            )
            session.onFirstFrame()
            now = Instant.parse("2026-11-11T10:00:12Z")
            session.pause()
            now = Instant.parse("2026-11-11T10:01:12Z")
            listOf(async { session.finish() }, async { session.finish() }).awaitAll()
            assertEquals(1, sessions.sessions.size)
            assertEquals(12L, sessions.sessions.single().playedSeconds)
            assertEquals(1, syncs)
        } finally {
            api.close()
        }
    }

    @Test
    fun leavingTheGameRequestsOneSyncOnlyWhenASaveChanged() = runTest {
        val saves = MemorySaveStore()
        val engine = FakeEngine()
        val api = TestApi()
        var syncs = 0
        try {
            val session = GameSession(
                plan, engine, saves.fs, saves, SaveSync(api.api, saves), MemorySessionStore(), { syncs++ }, backgroundScope,
                io = StandardTestDispatcher(testScheduler),
            )
            session.onFirstFrame()
            session.saveInBackground()
            assertEquals(1, syncs)
            // Nothing changed since: no new request.
            session.saveInBackground()
            session.saveInBackground()
            assertEquals(1, syncs)
            engine.snapshot = byteArrayOf(4, 5, 6)
            session.saveInBackground()
            assertEquals(2, syncs)
        } finally {
            api.close()
        }
    }
}
