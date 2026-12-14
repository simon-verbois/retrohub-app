package ovh.verbois.retrohub.game

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ovh.verbois.retrohub.RetroHubApp
import ovh.verbois.retrohub.api.ApiJson
import ovh.verbois.retrohub.core.DeviceClass
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.diagnostics.AndroidReports
import ovh.verbois.retrohub.emulation.AppSettings
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.emulation.CoreOptions
import ovh.verbois.retrohub.emulation.GraphicsApi
import ovh.verbois.retrohub.emulation.Orientation
import java.io.File

/**
 * A running game leaves a complete report: renderer, GPU, environment and figures. It runs on the OpenGL path
 * by default; the `graphics=vulkan` instrumentation argument runs the Vulkan frontend.
 */
@RunWith(AndroidJUnit4::class)
class GameReportTest {
    private var expectedPlan: String? = null

    @Test
    fun aRunningGameProducesACompleteReport() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val platform = (context.applicationContext as RetroHubApp).platform
        val directory = File(context.filesDir, "vulkan-report-test").apply { mkdirs() }
        val rom = File(directory, "cube.elf")
        instrumentation.context.assets.open("psp-cube.elf").use { input -> rom.outputStream().use { input.copyTo(it) } }
        // `-Pandroid.testInstrumentationRunnerArguments.graphics=vulkan` runs the Vulkan frontend instead.
        val vulkan = InstrumentationRegistry.getArguments().getString("graphics") == "vulkan"
        val graphics = if (vulkan) GraphicsApi.VULKAN else GraphicsApi.OPENGL
        val spec = requireNotNull(Consoles["psp"])
        val settings = AppSettings()
        val plan = LaunchPlan(
            gameId = "psp-cube", playGameId = "psp-cube", title = "PSP Cube", console = "psp", core = "ppsspp",
            coreBuild = platform.coreBuild("ppsspp"),
            romPath = rom.path, romSha = sha256(rom.readBytes()),
            systemDir = File(directory, "system").path, savesDir = File(directory, "saves").path,
            sramPath = File(directory, "sram.bin").path, loadSram = false,
            options = CoreOptions.build(spec, "ppsspp", settings, DeviceClass.CAPABLE, false),
            shader = CoreOptions.shader(spec, settings),
            graphics = graphics,
            orientation = Orientation.LANDSCAPE,
        )
        expectedPlan = ApiJson.encodeToString(LaunchPlan.serializer(), plan)
        val intent = Intent(context, GameActivity::class.java).putExtra(GameActivity.EXTRA_PLAN, expectedPlan)
        ActivityScenario.launch<GameActivity>(intent).use {
            waitForFrames(180)
            val report = runBlocking { (platform.reportCapture as AndroidReports).createReport(null) }
            val written = File(requireNotNull(context.getExternalFilesDir(null)), "test-screens").apply { mkdirs() }
            File(written, "game-report.txt").writeText(report.export())
            Log.i("GameReportTest", report.export())

            val diagnostic = requireNotNull(report.diagnostic)
            assertEquals(if (vulkan) "vulkan" else "opengles", diagnostic.renderer)
            // The device's own name, not a placeholder; a running game is no failure.
            assertNotEquals("unknown", diagnostic.gpu)
            assertNotEquals("startup_failure", diagnostic.outcome)
            assertTrue(report.logs.length <= 16_000)
            val expected = listOf(
                "== Environment ==", "device:", "audio:", "game: console=psp", "engine: ${if (vulkan) "vulkan" else "opengles"}", "gpu:",
                "== Performance", "thermal=", "== Journal ==",
            )
            for (part in expected) assertTrue("The report mentions \"$part\"", part in report.logs)
        }
    }

    private fun runningActivity(): GameActivity? = GameActivity.current?.get()?.takeIf {
        !it.isDestroyed && it.intent.getStringExtra(GameActivity.EXTRA_PLAN) == expectedPlan
    }

    private fun waitForFrames(count: Long) {
        val deadline = SystemClock.elapsedRealtime() + 60_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if ((runningActivity()?.frames?.value ?: 0L) >= count) return
            SystemClock.sleep(100)
        }
        assertTrue("Rendered $count frames", (runningActivity()?.frames?.value ?: 0L) >= count)
    }
}
