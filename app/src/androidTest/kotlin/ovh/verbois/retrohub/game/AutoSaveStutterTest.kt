package ovh.verbois.retrohub.game

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.swordfish.libretrodroid.GLRetroView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
import java.io.File
import java.util.Random
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Measures what a player feels around an automatic save: the longest gap between two rendered
 * frames, next to the time spent in each stage. Real PPSSPP runs upstream's public cube; the
 * `generic` mode labels the same core as a cartridge console so the non-native path is exercised
 * with the same heavy state.
 *
 * Arguments: autosave.label, autosave.mode (native|generic), autosave.rounds, autosave.seedMb,
 * autosave.touch (rewrite the native files before every save). Results are written to
 * `files/test-metrics/autosave-<label>.csv` and logged under the tag RetroHubStutter.
 */
@RunWith(AndroidJUnit4::class)
class AutoSaveStutterTest {
    private var expectedPlan: String? = null

    @Test
    fun measureAutoSaveStutter() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val arguments = InstrumentationRegistry.getArguments()
        val label = arguments.getString("autosave.label") ?: "run"
        val mode = arguments.getString("autosave.mode") ?: "native"
        val rounds = arguments.getString("autosave.rounds")?.toInt() ?: 8
        val seedMb = arguments.getString("autosave.seedMb")?.toInt() ?: 16
        val touch = arguments.getString("autosave.touch")?.toBoolean() ?: false
        val context = instrumentation.targetContext
        val platform = (context.applicationContext as RetroHubApp).platform
        val directory = File(context.filesDir, "autosave-stutter-$mode").apply { deleteRecursively() }.also { it.mkdirs() }
        val rom = File(directory, "cube.elf")
        instrumentation.context.assets.open("psp-cube.elf").use { input -> rom.outputStream().use { input.copyTo(it) } }
        val savedata = File(directory, "saves/PSP/SAVEDATA/CUBE00001/DATA.BIN")
        if (mode == "native") seed(savedata, seedMb)
        val spec = requireNotNull(Consoles["psp"])
        val settings = AppSettings()
        val plan = LaunchPlan(
            gameId = "autosave-$mode", playGameId = "autosave-$mode", title = "Autosave", console = if (mode == "native") "psp" else "nes",
            core = "ppsspp", coreBuild = platform.coreBuild("ppsspp"),
            romPath = rom.path, romSha = sha256(rom.readBytes()),
            systemDir = File(directory, "system").path, savesDir = File(directory, "saves").path.also { File(it).mkdirs() },
            sramPath = File(directory, "sram.bin").path, loadSram = false,
            options = CoreOptions.build(spec, "ppsspp", settings, DeviceClass.CAPABLE, false),
            shader = CoreOptions.shader(spec, settings),
            orientation = Orientation.LANDSCAPE,
        )
        expectedPlan = ApiJson.encodeToString(LaunchPlan.serializer(), plan)
        val intent = Intent(context, GameActivity::class.java).putExtra(GameActivity.EXTRA_PLAN, expectedPlan)
        val frames = ConcurrentLinkedQueue<Long>()
        val recorder = CoroutineScope(Dispatchers.Default)
        val rows = mutableListOf<String>()
        val excess = mutableListOf<Long>()
        ActivityScenario.launch<GameActivity>(intent).use { scenario ->
            waitFor("first frames") { (running()?.frames?.value ?: 0L) >= 120 && running()?.gameSession?.ui?.value?.started == true }
            val activity = running()!!
            val view = activity.gameView
            recorder.launch {
                view.getGLRetroEvents().collect { event ->
                    if (event is GLRetroView.GLRetroEvents.FrameRendered) frames.add(SystemClock.elapsedRealtimeNanos())
                }
            }
            SystemClock.sleep(2000)
            val session = activity.gameSession
            rows += "round,gap_ms,quiet_gap_ms,stalled_ms,capture_ms,native_ms,write_ms,total_ms,state_kib,blocked_caller_ms"
            repeat(rounds) { round ->
                if (touch && mode == "native") seed(savedata, seedMb, Random(round.toLong()))
                SystemClock.sleep(3000)
                val before = SystemClock.elapsedRealtimeNanos()
                runBlocking { session.autoSave() }
                val after = SystemClock.elapsedRealtimeNanos()
                SystemClock.sleep(600)
                val times = frames.toList()
                val window = times.zipWithNext().filter { (_, end) -> end in before..(after + 150_000_000L) }
                val gap = window.maxOfOrNull { (start, end) -> end - start } ?: 0L
                val quiet = times.zipWithNext().filter { (_, end) -> end in (before - 2_500_000_000L)..(before - 100_000_000L) }
                    .maxOfOrNull { (start, end) -> end - start } ?: 0L
                val report = session.lastAutoSave
                excess += (gap - quiet) / 1_000_000
                rows += "$round,${gap / 1_000_000},${quiet / 1_000_000},${report?.stalledMs},${report?.captureMs},${report?.nativeMs}," +
                    "${report?.writeMs},${report?.totalMs},${(report?.stateBytes ?: 0) / 1024},${(after - before) / 1_000_000}"
                Log.i("RetroHubStutter", "$label $mode round $round: " + rows.last())
            }
            // Before the fix the game stood still for about 600 ms on this state; a regression shows at once.
            val median = excess.sorted()[excess.size / 2]
            assertTrue("An automatic save adds at most 300 ms to the longest frame gap (median $median ms)", median < 300)
            // The captured state must still load into the real core, and the game must keep running.
            assertTrue("The automatic state loads into PPSSPP", runBlocking { session.loadState(0) })
            val resumed = activity.frames.value
            waitFor("frames after reload") { activity.frames.value > resumed + 20 }
        }
        recorder.cancel()
        val out = File(context.getExternalFilesDir(null), "test-metrics").apply { mkdirs() }
        File(out, "autosave-$label-$mode.csv").writeText(rows.joinToString("\n") + "\n")
        rows.forEach { Log.i("RetroHubStutter", "$label $mode $it") }
    }

    private fun seed(file: File, megabytes: Int, random: Random = Random(7)) {
        file.parentFile!!.mkdirs()
        val block = ByteArray(1024 * 1024)
        file.outputStream().buffered().use { output ->
            repeat(megabytes) { index ->
                random.nextBytes(block)
                // Memory cards are mostly empty: keep a realistic share of compressible content.
                if (index % 4 != 0) block.fill(0, 4096, block.size)
                output.write(block)
            }
        }
    }

    private fun running(): GameActivity? = GameActivity.current?.get()?.takeIf {
        !it.isDestroyed && it.intent.getStringExtra(GameActivity.EXTRA_PLAN) == expectedPlan
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 60_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            SystemClock.sleep(100)
        }
        assertTrue("Timed out waiting for $what", condition())
    }
}
