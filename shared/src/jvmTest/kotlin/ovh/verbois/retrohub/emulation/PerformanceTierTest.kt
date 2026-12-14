package ovh.verbois.retrohub.emulation

import ovh.verbois.retrohub.core.DeviceClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PerformanceTierTest {
    private fun tier(console: String, profile: PerformanceProfile, device: DeviceClass, step: Int = 0, core: String = "x") = PerformanceTiers.of(
        console,
        core,
        AppSettings(performance = profile, performanceSteps = mapOf(PerformanceTiers.stepKey(console, core) to step)),
        device,
    )

    @Test
    fun theProfileAndTheDeviceChooseTheLevel() {
        assertEquals(PerformanceTier.LOW, tier("psp", PerformanceProfile.BATTERY, DeviceClass.POWERFUL))
        assertEquals(PerformanceTier.LOW, tier("psp", PerformanceProfile.QUALITY, DeviceClass.MODEST))
        assertEquals(PerformanceTier.MEDIUM, tier("psp", PerformanceProfile.BALANCED, DeviceClass.CAPABLE))
        assertEquals(PerformanceTier.HIGH, tier("psp", PerformanceProfile.QUALITY, DeviceClass.POWERFUL))
        // The heavy emulators start one level lower on a mid-range phone.
        assertEquals(PerformanceTier.LOW, tier("gamecube", PerformanceProfile.BALANCED, DeviceClass.CAPABLE))
        assertEquals(PerformanceTier.MEDIUM, tier("gamecube", PerformanceProfile.QUALITY, DeviceClass.CAPABLE))
        assertEquals(PerformanceTier.MEDIUM, tier("gamecube", PerformanceProfile.BALANCED, DeviceClass.POWERFUL))
    }

    @Test
    fun aLearnedStepLowersTheLevelButNeverPastTheEnds() {
        assertEquals(PerformanceTier.MEDIUM, tier("gamecube", PerformanceProfile.QUALITY, DeviceClass.POWERFUL, step = -1))
        assertEquals(PerformanceTier.LOW, tier("gamecube", PerformanceProfile.QUALITY, DeviceClass.POWERFUL, step = -2))
        assertEquals(PerformanceTier.LOW, tier("gamecube", PerformanceProfile.BATTERY, DeviceClass.POWERFUL, step = -2))
        assertEquals(PerformanceTier.HIGH, tier("gamecube", PerformanceProfile.QUALITY, DeviceClass.POWERFUL, step = 5))
    }

    @Test
    fun theResolutionFollowsTheLevelUnlessThePlayerChoseOne() {
        val gc = Consoles["gamecube"]!!
        val settings = AppSettings(performance = PerformanceProfile.QUALITY, performanceSteps = mapOf("gamecube:dolphin" to -1))
        assertEquals(2, CoreOptions.resolution(gc, settings, DeviceClass.POWERFUL, "dolphin"))
        assertEquals(4, CoreOptions.resolution(gc, settings.withConsole("gamecube") { it.copy(resolution = 4) }, DeviceClass.POWERFUL, "dolphin"))
        val options = CoreOptions.build(gc, "dolphin", settings, DeviceClass.POWERFUL, false)
        assertEquals("2", options["dolphin_efb_scale"])
        assertEquals("1", options["dolphin_max_anisotropy"])
    }

    @Test
    fun everyHeavyCoreOptionIsSetOnEachLevel() {
        for (core in listOf("dolphin", "ppsspp", "flycast")) {
            val values = PerformanceTier.entries.map { PerformanceTiers.options(core, it) }
            assertTrue(values.all { it.isNotEmpty() }, core)
            assertEquals(values.first().keys, values.last().keys, core)
        }
    }

    private fun figures(p95: List<Double>, underruns: Int = 0, seconds: Int = 120, budget: Double = 16.7) = SessionFigures(p95, budget, underruns, seconds)

    @Test
    fun aSessionThatRanTooCloseToTheFrameTimeLowersTheLevel() {
        assertEquals(-1, PerformanceAdvisor.nextStep(0, figures(List(12) { 15.5 })))
        assertEquals(-2, PerformanceAdvisor.nextStep(-1, figures(List(12) { 15.5 })))
        assertEquals(-2, PerformanceAdvisor.nextStep(-2, figures(List(12) { 15.5 })))
    }

    @Test
    fun anAudioStutterLowersTheLevelEvenWithCpuToSpare() {
        assertEquals(-1, PerformanceAdvisor.nextStep(0, figures(List(12) { 6.0 }, underruns = 20)))
    }

    @Test
    fun aComfortableSessionBringsALoweredLevelBack() {
        assertEquals(0, PerformanceAdvisor.nextStep(-1, figures(List(12) { 4.0 })))
        // Not when the margin is thin: the higher level would cost more than what is left.
        assertEquals(-1, PerformanceAdvisor.nextStep(-1, figures(List(12) { 9.0 })))
        assertEquals(0, PerformanceAdvisor.nextStep(0, figures(List(12) { 4.0 })))
    }

    @Test
    fun aShortOrEmptySessionChangesNothing() {
        assertEquals(-1, PerformanceAdvisor.nextStep(-1, figures(List(3) { 20.0 }, seconds = 30)))
        assertEquals(0, PerformanceAdvisor.nextStep(0, null))
    }

    @Test
    fun theWatchSkipsTheWarmUpAndReadsTheFrontendLine() {
        val line = "frames=500 slow=3 hitches=0 budget_ms=16.7 | core_ms p50=8.1 p95=11.6 p99=13.6 worst=224.0 | " +
            "frame_ms p50=20.0 p95=38.1 p99=39.6 worst=224.1 | audio underruns=5 silent_ms=428"
        val parsed = FrameFigures.parse(line)
        assertNotNull(parsed)
        assertEquals(11.6, parsed.coreP95Ms)
        assertEquals(16.7, parsed.budgetMs)
        assertEquals(5, parsed.underruns)
        assertNull(FrameFigures.parse("frames=1"))

        val watch = SessionWatch(warmupSamples = 3)
        repeat(3) { watch.add(FrameFigures(40.0, 16.7, 5 + it), 10) }
        assertNull(watch.figures())
        repeat(10) { watch.add(FrameFigures(8.0, 16.7, 9), 10) }
        val result = watch.figures()!!
        assertEquals(100, result.seconds)
        assertEquals(0, result.underruns)
        assertTrue(result.coreP95Ms.all { it == 8.0 })
    }
}
