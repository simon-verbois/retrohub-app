package ovh.verbois.retrohub.emulation

import ovh.verbois.retrohub.core.DeviceClass

/** How much a console asks of the phone: three levels, from the cheapest settings to the richest. */
enum class PerformanceTier { LOW, MEDIUM, HIGH }

/**
 * The level of each console on this phone. It starts from the device class and the player's profile, then moves by
 * the **step** the app learned from the console's last sessions (see [PerformanceAdvisor]): a game that ran too close
 * to its frame time drops a level, a level that proved comfortable comes back.
 */
object PerformanceTiers {
    const val MIN_STEP = -2
    const val MAX_STEP = 0

    /** Consoles whose emulators are heavy enough that a mid-range phone starts one level lower. */
    private val heavy = setOf("gamecube", "3ds", "ps2")

    fun stepKey(console: String, core: String): String = "$console:$core"

    fun base(console: String, settings: AppSettings, device: DeviceClass): PerformanceTier {
        if (settings.performance == PerformanceProfile.BATTERY || device == DeviceClass.MODEST) return PerformanceTier.LOW
        val quality = settings.performance == PerformanceProfile.QUALITY
        return when (device) {
            DeviceClass.POWERFUL -> if (quality) PerformanceTier.HIGH else PerformanceTier.MEDIUM
            else -> if (console in heavy && !quality) PerformanceTier.LOW else PerformanceTier.MEDIUM
        }
    }

    fun of(console: String, core: String, settings: AppSettings, device: DeviceClass): PerformanceTier {
        val step = settings.performanceSteps[stepKey(console, core)] ?: 0
        val index = (base(console, settings, device).ordinal + step.coerceIn(MIN_STEP, MAX_STEP)).coerceIn(0, PerformanceTier.entries.lastIndex)
        return PerformanceTier.entries[index]
    }

    /** Internal resolution multipliers per level (a console missing here always renders at 1). */
    fun resolution(console: String, tier: PerformanceTier): Int = when (console) {
        "gamecube", "n64", "dreamcast", "psp" -> listOf(1, 2, 3)[tier.ordinal]
        "3ds" -> listOf(1, 2, 2)[tier.ordinal]
        else -> 1
    }

    /**
     * Options of the heavy cores that cost time and that the level changes. Each name and value was read from the
     * core's own option list on a phone; anything else stays at the core's default.
     */
    fun options(core: String, tier: PerformanceTier): Map<String, String> = when (core) {
        "dolphin" -> mapOf("dolphin_max_anisotropy" to listOf("0", "1", "2")[tier.ordinal], "dolphin_anti_aliasing" to "0")
        "ppsspp" -> mapOf("ppsspp_texture_anisotropic_filtering" to listOf("disabled", "4x", "16x")[tier.ordinal])
        "flycast" -> mapOf("reicast_anisotropic_filtering" to if (tier == PerformanceTier.LOW) "disabled" else "4")
        else -> emptyMap()
    }
}

/** What one play session showed about the time the emulator had to spare. */
data class SessionFigures(
    /** Core run time (p95, milliseconds) in each sample after the warm-up. */
    val coreP95Ms: List<Double>,
    /** The time one frame has: the core's own rate. */
    val budgetMs: Double,
    /** Audio gaps counted over the sampled time. */
    val underruns: Int,
    val seconds: Int,
)

/** The figures the Vulkan frontend writes in one line (see `NativeVulkan.stats`). */
data class FrameFigures(val coreP95Ms: Double, val budgetMs: Double, val underruns: Int) {
    companion object {
        fun parse(line: String?): FrameFigures? {
            if (line == null) return null
            fun number(name: String): Double? = Regex("$name=([0-9]+(?:\\.[0-9]+)?)").find(line)?.groupValues?.get(1)?.toDoubleOrNull()
            val p95 = number("core_ms p50=[0-9.]+ p95") ?: return null
            val budget = number("budget_ms") ?: return null
            return FrameFigures(p95, budget, number("underruns")?.toInt() ?: 0)
        }
    }
}

/** Collects the samples of one session. */
class SessionWatch(private val warmupSamples: Int = 3) {
    private val p95 = mutableListOf<Double>()
    private var budget = 0.0
    private var seen = 0
    private var firstUnderruns = -1
    private var lastUnderruns = 0
    private var sampleSeconds = 0

    fun add(figures: FrameFigures, sampleLengthSeconds: Int) {
        seen++
        budget = figures.budgetMs
        if (seen <= warmupSamples) return
        // Gaps while the game loads and compiles its shaders say nothing about the level: count from the first kept sample.
        if (firstUnderruns < 0) firstUnderruns = figures.underruns
        lastUnderruns = figures.underruns
        p95 += figures.coreP95Ms
        sampleSeconds += sampleLengthSeconds
    }

    fun figures(): SessionFigures? =
        if (p95.isEmpty() || budget <= 0.0) null else SessionFigures(p95.toList(), budget, (lastUnderruns - firstUnderruns).coerceAtLeast(0), sampleSeconds)
}

/** Decides from a session whether a console's level should move. Pure, so the rules are tested. */
object PerformanceAdvisor {
    /** Sessions shorter than this tell nothing: a menu, a quick look at a game. */
    const val MIN_SECONDS = 60
    private const val STRESSED = 0.85
    private const val COMFORTABLE = 0.35

    /** The new step for the console, or the same one when the session says nothing. */
    fun nextStep(current: Int, figures: SessionFigures?): Int {
        if (figures == null || figures.seconds < MIN_SECONDS) return current
        val limit = figures.budgetMs
        val stressed = figures.coreP95Ms.count { it > STRESSED * limit }.toDouble() / figures.coreP95Ms.size
        val gapsPerMinute = figures.underruns * 60.0 / figures.seconds
        return when {
            stressed >= 0.4 || gapsPerMinute > 6 -> (current - 1).coerceAtLeast(PerformanceTiers.MIN_STEP)
            current < PerformanceTiers.MAX_STEP && figures.coreP95Ms.all { it < COMFORTABLE * limit } && gapsPerMinute < 1 -> current + 1
            else -> current
        }
    }
}
