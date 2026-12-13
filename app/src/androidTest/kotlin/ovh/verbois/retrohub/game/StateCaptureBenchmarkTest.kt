package ovh.verbois.retrohub.game

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Compares, on the emulation thread of a real PPSSPP, LibretroDroid's state capture (fresh native
 * buffer, then a Java array) with a capture into a native buffer that is reused.
 */
@RunWith(AndroidJUnit4::class)
class StateCaptureBenchmarkTest {
    private var expectedPlan: String? = null

    @Test
    fun compareCaptureCosts() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val platform = (context.applicationContext as RetroHubApp).platform
        val directory = File(context.filesDir, "capture-benchmark").apply { deleteRecursively() }.also { it.mkdirs() }
        val rom = File(directory, "cube.elf")
        instrumentation.context.assets.open("psp-cube.elf").use { input -> rom.outputStream().use { input.copyTo(it) } }
        val spec = requireNotNull(Consoles["psp"])
        val settings = AppSettings()
        val plan = LaunchPlan(
            gameId = "capture-benchmark", playGameId = "capture-benchmark", title = "Capture", console = "psp", core = "ppsspp",
            coreBuild = platform.coreBuild("ppsspp"), romPath = rom.path, romSha = sha256(rom.readBytes()),
            systemDir = File(directory, "system").path, savesDir = File(directory, "saves").path.also { File(it).mkdirs() },
            sramPath = File(directory, "sram.bin").path, loadSram = false,
            options = CoreOptions.build(spec, "ppsspp", settings, DeviceClass.CAPABLE, false),
            shader = CoreOptions.shader(spec, settings), orientation = Orientation.LANDSCAPE,
        )
        expectedPlan = ApiJson.encodeToString(LaunchPlan.serializer(), plan)
        val intent = Intent(context, GameActivity::class.java).putExtra(GameActivity.EXTRA_PLAN, expectedPlan)
        val rows = mutableListOf("round,libretrodroid_ms,direct_reused_ms,bytes")
        ActivityScenario.launch<GameActivity>(intent).use {
            val deadline = SystemClock.elapsedRealtime() + 60_000
            while (SystemClock.elapsedRealtime() < deadline && (running()?.frames?.value ?: 0L) < 120) SystemClock.sleep(100)
            val view = running()!!.gameView
            val corePath = (context.applicationContext as RetroHubApp).platform.corePath("ppsspp")
            var buffer: java.nio.ByteBuffer? = null
            repeat(10) { round ->
                SystemClock.sleep(1500)
                val done = CountDownLatch(1)
                var slow = 0L
                var fast = 0L
                var bytes = 0
                view.queueEvent {
                    val a = System.nanoTime()
                    val array = view.serializeState(false)
                    slow = System.nanoTime() - a
                    bytes = array.size
                    val b = System.nanoTime()
                    val size = NativeState.serializeSize(corePath)
                    if (buffer == null || buffer!!.capacity() < size) {
                        buffer?.let { NativeState.free(it) }
                        buffer = NativeState.allocate(size)
                    }
                    assertTrue(NativeState.serialize(corePath, buffer!!, size))
                    fast = System.nanoTime() - b
                    assertEquals(bytes.toLong(), size)
                    // Same instant, same core: both captures must be the very same bytes.
                    val again = view.serializeState(false)
                    val direct = buffer!!.duplicate()
                    var differ = 0
                    var againDiffer = 0
                    var first = -1
                    for (i in array.indices) {
                        if (array[i] != direct.get(i)) {
                            differ++
                            if (first < 0) first = i
                        }
                        if (array[i] != again[i]) againDiffer++
                    }
                    Log.i("RetroHubCapture", "round $round direct-vs-ld differ=$differ first=$first ld-vs-ld differ=$againDiffer")
                    // PPSSPP stamps host time into its state: two captures of the same instant already differ by a few hundred bytes.
                    assertTrue("Direct capture matches LibretroDroid's ($differ bytes differ)", differ < 4096)
                    done.countDown()
                }
                assertTrue(done.await(20, TimeUnit.SECONDS))
                rows += "$round,${slow / 1_000_000},${fast / 1_000_000},$bytes"
                Log.i("RetroHubCapture", rows.last())
            }
            buffer?.let { NativeState.free(it) }
        }
        val out = File(context.getExternalFilesDir(null), "test-metrics").apply { mkdirs() }
        File(out, "capture-benchmark.csv").writeText(rows.joinToString("\n") + "\n")
    }

    private fun running(): GameActivity? = GameActivity.current?.get()?.takeIf {
        !it.isDestroyed && it.intent.getStringExtra(GameActivity.EXTRA_PLAN) == expectedPlan
    }
}
