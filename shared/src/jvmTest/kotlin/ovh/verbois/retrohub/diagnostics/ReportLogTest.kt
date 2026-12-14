package ovh.verbois.retrohub.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReportLogTest {
    private val environment = "app: 2026.51.3\ndevice: samsung SM-S938B, Android 17\ngame: console=gamecube, core=dolphin"
    private val metrics = "[+10.0s] fps=59.8 | frames=600 slow=1 hitches=0 | core_ms p50=7.2 p95=15.1\n[+20.0s] fps=57.1 | frames=1200 slow=9 hitches=1"

    @Test fun theThreePartsStayInOrderAndWithinTheServerLimit() {
        val noisy = (1..5_000).joinToString("\n") { "[+$it.0s] RetroCore: line $it of core noise" }
        val log = composeReportLog(environment, metrics, noisy)
        assertTrue(log.length <= MAX_LOG_CHARS, "length ${log.length}")
        val env = log.indexOf("== Environment ==")
        val perf = log.indexOf("== Performance")
        val journal = log.indexOf("== Journal ==")
        assertTrue(env in 0 until perf && perf < journal)
        // The noise never pushes the environment or the figures out; its oldest lines go first.
        assertTrue("device: samsung SM-S938B" in log)
        assertTrue("fps=57.1" in log)
        assertTrue("line 5000 of core noise" in log)
        assertFalse("line 1 of core noise" in log)
    }

    @Test fun emptyPartsAreLeftOut() {
        val log = composeReportLog("", "", "just a journal")
        assertEquals("== Journal ==\njust a journal", log)
    }

    @Test fun anOversizedEnvironmentOrMetricsPartCannotTakeTheWholeRoom() {
        val log = composeReportLog("e".repeat(30_000), "m".repeat(30_000), "the journal")
        assertTrue(log.length <= MAX_LOG_CHARS)
        assertTrue("the journal" in log)
    }

    @Test fun theFiguresLineSurvivesTheRedaction() {
        // The native frontend avoids "/" and URLs on purpose: a "/a/b" pair would be taken for a path.
        val line = "frames=5230 slow=12 hitches=1 | core_ms p50=7.2 p95=15.1 p99=22.0 worst=48.0 | frame_ms p50=16.7 p95=17.4 p99=33.0 worst=61.0 | " +
            "audio underruns=3 silent_ms=120 dropped=0 xruns=0 low_ms=12"
        assertEquals(line, sanitizeLog(line))
        val state = "thermal=none, battery=81%, charging=no, power_saver=no, free_ram_mb=2310, low_memory=no"
        assertEquals(state, sanitizeLog(state))
    }

    @Test fun credentialsAndAddressesAreRemovedFromEveryPart() {
        val log = composeReportLog(
            "token: abc\ngame: ok",
            "see https://private.example/x",
            "user@example.com /data/user/0/app/files 10.0.0.7",
        )
        assertFalse("abc" in log)
        assertFalse("private.example" in log)
        assertFalse("user@example.com" in log)
        assertFalse("/data/user" in log)
        assertFalse("10.0.0.7" in log)
    }

    @Test fun gpuInfoIsParsedAndLabelledForTheStrictDiagnostic() {
        val gpu = assertNotNull(GpuInfo.parse("Adreno (TM) 830|1.3.284|a1b2c3|5143"))
        assertEquals("Adreno (TM) 830", gpu.gpuLabel)
        assertEquals("Vulkan 1.3.284", gpu.contextLabel)
        assertEquals("Vulkan 1.3.284 driver 0xa1b2c3", gpu.driverLabel)
        assertTrue("Qualcomm" in gpu.describe())
        // The server accepts only these characters in a label.
        val label = Regex("^[A-Za-z0-9 ._()+,:@/-]+$")
        assertTrue(label.matches(gpu.gpuLabel) && label.matches(gpu.contextLabel) && label.matches(gpu.driverLabel))
        assertNull(GpuInfo.parse(""))
        assertNull(GpuInfo.parse("only|three|parts"))
    }
}
