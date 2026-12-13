package ovh.verbois.retrohub.game

import android.content.Intent
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ovh.verbois.retrohub.RetroHubApp
import ovh.verbois.retrohub.api.ApiJson
import ovh.verbois.retrohub.core.DeviceClass
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.emulation.AppSettings
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.emulation.CoreOptions
import ovh.verbois.retrohub.emulation.Orientation
import ovh.verbois.retrohub.sync.zipEntries
import java.io.File

/**
 * Real PPSSPP: an automatic save, a manual save and the exit save (made while an automatic save is
 * still being written) all land as consistent files and records, queue for the sync, and the next
 * launch resumes from the automatic state.
 */
@RunWith(AndroidJUnit4::class)
class AutoSaveResumeTest {
    private var expectedPlan: String? = null

    @Test
    fun savesLandConsistentlyQueueForSyncAndResumeAfterRelaunch() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val app = context.applicationContext as RetroHubApp
        val directory = File(context.filesDir, "autosave-resume").apply { deleteRecursively() }.also { it.mkdirs() }
        val rom = File(directory, "cube.elf")
        instrumentation.context.assets.open("psp-cube.elf").use { input -> rom.outputStream().use { input.copyTo(it) } }
        val card = File(directory, "saves/PSP/SAVEDATA/CUBE00001/DATA.BIN").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(300_000) { (it % 251).toByte() })
        }
        val spec = requireNotNull(Consoles["psp"])
        val settings = AppSettings()
        val first = LaunchPlan(
            gameId = "autosave-resume", playGameId = "autosave-resume", title = "Resume", console = "psp", core = "ppsspp",
            coreBuild = app.platform.coreBuild("ppsspp"), romPath = rom.path, romSha = sha256(rom.readBytes()),
            systemDir = File(directory, "system").path, savesDir = File(directory, "saves").path,
            sramPath = File(directory, "sram.bin").path, loadSram = false,
            options = CoreOptions.build(spec, "ppsspp", settings, DeviceClass.CAPABLE, false),
            shader = CoreOptions.shader(spec, settings), orientation = Orientation.LANDSCAPE,
        )
        val store = app.container.saveStore.also { it.prepareGame("autosave-resume", "psp") }
        val fs = FileSystem.SYSTEM
        val state0 = store.file("autosave-resume", "state", 0)
        val state1 = store.file("autosave-resume", "state", 1)
        val sram0 = store.file("autosave-resume", "sram", 0)
        runBlocking { listOf(state0, state1, sram0).forEach { fs.delete(it, mustExist = false) } }

        launch(first) { activity, _ ->
            val session = activity.gameSession
            // The exit save happens while an automatic save is still in flight.
            val inFlight = runBlocking { async(Dispatchers.IO) { session.autoSave() } }
            assertTrue("The manual save works", runBlocking { session.saveState(1) })
            runBlocking { session.finish() }
            runBlocking { inFlight.await() }
        }

        // Files and records agree, and everything waits for the sync.
        assertTrue(fs.exists(state0) && fs.exists(state1) && fs.exists(sram0))
        runBlocking {
            for ((kind, slot, path) in listOf(Triple("state", 0, state0), Triple("state", 1, state1), Triple("sram", 0, sram0))) {
                val record = store.find("autosave-resume", kind, slot) ?: error("$kind-$slot has no record")
                assertEquals("$kind-$slot record matches its file", fs.sha256Of(path), record.localSha)
                assertTrue("$kind-$slot is queued for upload", record.pendingUpload)
                assertEquals("ppsspp", record.core)
            }
        }
        val entries = zipEntries(fs, sram0)
        assertTrue("The in-game save is archived: $entries", "PSP/SAVEDATA/CUBE00001/DATA.BIN" in entries && "manifest.json" in entries)
        assertTrue(fs.list(sram0.parent!!).none { it.name.endsWith(".tmp") || it.name == "autosave-staging" })

        // Relaunch from the automatic state: the core reloads it and the player is told.
        val second = first.copy(statePath = state0.toString())
        launch(second) { activity, seen ->
            assertTrue("The core reloaded the automatic state: $seen", "Reprise de votre dernière partie" in seen)
            val frames = activity.frames.value
            val until = SystemClock.elapsedRealtime() + 20_000
            while (SystemClock.elapsedRealtime() < until && activity.frames.value < frames + 30) SystemClock.sleep(100)
            assertTrue("The resumed game keeps running", activity.frames.value >= frames + 30)
        }
        assertEquals(card.length(), 300_000L)
    }

    /** There is no periodic save: nothing is written while playing, the Home button writes the state. */
    @Test
    fun goingHomeSavesTheGameAndPlayingAloneWritesNothing() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val app = context.applicationContext as RetroHubApp
        val directory = File(context.filesDir, "autosave-home").apply { deleteRecursively() }.also { it.mkdirs() }
        val rom = File(directory, "cube.elf")
        instrumentation.context.assets.open("psp-cube.elf").use { input -> rom.outputStream().use { input.copyTo(it) } }
        val spec = requireNotNull(Consoles["psp"])
        val settings = AppSettings()
        val plan = LaunchPlan(
            gameId = "autosave-home", playGameId = "autosave-home", title = "Home", console = "psp", core = "ppsspp",
            coreBuild = app.platform.coreBuild("ppsspp"), romPath = rom.path, romSha = sha256(rom.readBytes()),
            systemDir = File(directory, "system").path, savesDir = File(directory, "saves").path,
            sramPath = File(directory, "sram.bin").path, loadSram = false,
            options = CoreOptions.build(spec, "ppsspp", settings, DeviceClass.CAPABLE, false),
            shader = CoreOptions.shader(spec, settings), orientation = Orientation.LANDSCAPE,
        )
        val store = app.container.saveStore.also { it.prepareGame("autosave-home", "psp") }
        val fs = FileSystem.SYSTEM
        val state0 = store.file("autosave-home", "state", 0)
        runBlocking { fs.delete(state0, mustExist = false) }

        launch(plan) { activity, _ ->
            val frames = activity.frames.value
            val until = SystemClock.elapsedRealtime() + 20_000
            while (SystemClock.elapsedRealtime() < until && activity.frames.value < frames + 120) SystemClock.sleep(100)
            assertTrue("The game runs", activity.frames.value >= frames + 120)
            assertTrue("Playing alone writes nothing", !fs.exists(state0))
            // The Home button: the activity goes to the background.
            InstrumentationRegistry.getInstrumentation().runOnMainSync { activity.moveTaskToBack(true) }
            val deadline = SystemClock.elapsedRealtime() + 20_000
            while (SystemClock.elapsedRealtime() < deadline && activity.gameSession.lastAutoSave == null) SystemClock.sleep(100)
            assertTrue("Home saved the state", fs.exists(state0))
            val record = runBlocking { store.find("autosave-home", "state", 0) } ?: error("The state has no record")
            assertEquals(fs.sha256Of(state0), record.localSha)
        }
    }

    /** Runs [body] once the game plays, with the messages the player saw while it started. */
    private fun launch(plan: LaunchPlan, body: (GameActivity, Set<String>) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        expectedPlan = ApiJson.encodeToString(LaunchPlan.serializer(), plan)
        val intent = Intent(context, GameActivity::class.java).putExtra(GameActivity.EXTRA_PLAN, expectedPlan)
        ActivityScenario.launch<GameActivity>(intent).use {
            val seen = mutableSetOf<String>()
            val deadline = SystemClock.elapsedRealtime() + 60_000
            while (SystemClock.elapsedRealtime() < deadline) {
                val activity = running()
                // The session exists a little after the activity: ask until it does.
                val ui = runCatching { activity?.gameSession?.ui?.value }.getOrNull()
                ui?.message?.let { seen += it }
                if (activity != null && ui?.started == true && activity.frames.value >= 120) break
                SystemClock.sleep(20)
            }
            body(requireNotNull(running()) { "The game did not start" }, seen)
        }
    }

    private fun running(): GameActivity? = GameActivity.current?.get()?.takeIf {
        !it.isDestroyed && it.intent.getStringExtra(GameActivity.EXTRA_PLAN) == expectedPlan
    }

    private fun FileSystem.sha256Of(path: okio.Path): String = sha256(read(path) { readByteArray() })
}
