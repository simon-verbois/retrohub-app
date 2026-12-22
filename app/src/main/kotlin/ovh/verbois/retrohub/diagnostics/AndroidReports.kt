package ovh.verbois.retrohub.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.opengl.GLES20
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.AtomicFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import ovh.verbois.retrohub.BuildConfig
import ovh.verbois.retrohub.api.ApiJson
import ovh.verbois.retrohub.game.LaunchPlan
import java.io.File
import java.util.Locale
import kotlin.uuid.Uuid

/**
 * Private, bounded local reports. No network, tokens, ROMs, save files or raw tombstones.
 *
 * A game's technical journal lives in three files, assembled by [composeReportLog] when a report is made:
 * `environment.txt` (phone, game, settings, GPU: written once), `metrics.log` (one line every ten seconds:
 * frame rate, frame pacing, audio underruns, heat, battery, memory) and `emulator.log` (the core's and the
 * system's messages, each stamped with the time since the game started).
 */
class AndroidReports(private val context: Context) : ReportCapture {
    private val directory = File(context.filesDir, "diagnostics")
    private val reportFile = AtomicFile(File(directory, "reports.json"))
    private val activeFile = AtomicFile(File(directory, "active.json"))
    private val logFile = File(directory, "emulator.log")
    private val environmentFile = File(directory, "environment.txt")
    private val metricsFile = File(directory, "metrics.log")
    private val state = MutableStateFlow<List<LocalReport>>(emptyList())
    override val reports = state.asStateFlow()
    private var active: ActiveGame? = null
    private var lastGame: LocalReport? = null
    private var logger: java.lang.Process? = null
    private var logThread: Thread? = null
    private var probe: (() -> GameTelemetry?)? = null
    private var sampler: Job? = null
    private var sessionStart = 0L
    private var lastFrames = -1L
    private var lastSampleAt = 0L
    private var lastPaused = false

    private var initialized = false
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        installCrashHandler()
    }

    override suspend fun initialize() = withContext(Dispatchers.IO) { ensureInitialized() }

    @Synchronized
    private fun ensureInitialized() {
        if (initialized) return
        directory.mkdirs()
        state.value = readReports()
        recover()
        initialized = true
    }

    @Serializable
    private data class ActiveGame(val pid: Int, val startedAt: Long, val report: LocalReport)

    private fun readReports(): List<LocalReport> = runCatching {
        val cutoff = System.currentTimeMillis() - RETENTION_MILLIS
        ApiJson.decodeFromString(ListSerializer(LocalReport.serializer()), reportFile.openRead().bufferedReader().use { it.readText() })
            .filter { it.createdAt >= cutoff }.takeLast(MAX_REPORTS)
    }.getOrDefault(emptyList())

    private fun write(file: AtomicFile, value: String) {
        val output = file.startWrite()
        try {
            output.write(value.toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
    }

    private fun publish(reports: List<LocalReport>) {
        val cutoff = System.currentTimeMillis() - RETENTION_MILLIS
        val retained = reports.filter { it.createdAt >= cutoff }.takeLast(MAX_REPORTS)
        write(reportFile, ApiJson.encodeToString(ListSerializer(LocalReport.serializer()), retained))
        state.value = retained
    }

    @Synchronized
    override fun update(id: String, change: (LocalReport) -> LocalReport) {
        publish(state.value.map { if (it.id == id) change(it) else it })
    }

    @Synchronized
    override fun remove(id: String) {
        publish(state.value.filterNot { it.id == id })
    }

    @Synchronized
    private fun add(report: LocalReport) {
        publish(state.value.filterNot { it.id == report.id } + report)
    }

    override suspend fun createReport(owner: String?): LocalReport = withContext(Dispatchers.IO) {
        ensureInitialized()
        // The figures of the very moment the player reports, taken before the lock (the probe reaches the engine).
        if (synchronized(this@AndroidReports) { active != null }) sample(force = true)
        synchronized(this@AndroidReports) {
            val running = active?.report
            val previous = running ?: lastGame
            val mine = previous?.takeIf { it.owner == owner }
            if (mine != null) appendLog("report requested while the game was ${if (running != null) "running" else "closed"}")
            val report = LocalReport(
                id = Uuid.random().toString(),
                createdAt = System.currentTimeMillis(),
                appVersion = BuildConfig.VERSION_NAME,
                kind = "manual",
                owner = owner,
                diagnostic = mine?.diagnostic?.let { reportable(it, mine.prompt).copy(id = Uuid.random().toString()) },
                logs = mine?.let { assembleLog() }.orEmpty(),
                metrics = mine?.let { reportMetrics(readText(metricsFile).lines().lastOrNull { it.isNotBlank() }) }.orEmpty(),
            ).let { it.copy(diagnostic = it.diagnostic?.copy(id = it.id)) }
            add(report)
            report
        }
    }

    /**
     * A game that reached its first frame and is still going is no failure: its outcome is "running". A server
     * that does not know it gets "graceful_quit" instead (see [forServer]). An outcome that [failure] or a crash
     * recorded is kept.
     */
    private fun reportable(diagnostic: EmulatorDiagnostic, failed: Boolean): EmulatorDiagnostic =
        if (!failed && diagnostic.outcome == "startup_failure" && diagnostic.lastStage in setOf("first_frame", "playing")) {
            diagnostic.copy(outcome = "running")
        } else {
            diagnostic
        }

    /** Persist before touching the native core, so SIGSEGV never depends on a JVM handler. */
    @Synchronized
    fun beginGame(plan: LaunchPlan, owner: String?, coreBuild: String?) {
        ensureInitialized()
        stopLogger()
        logFile.writeText("")
        metricsFile.writeText("")
        environmentFile.writeText(sanitizeLog(runCatching { ReportEnvironment.describe(context, plan, coreBuild) }.getOrDefault("")) + "\n")
        sessionStart = SystemClock.elapsedRealtime()
        lastFrames = -1
        lastPaused = false
        val id = Uuid.random().toString()
        val diagnostic = coreBuild?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }?.let {
            EmulatorDiagnostic(
                id,
                plan.console,
                plan.core,
                it,
                diagnosticLabel("${Build.MANUFACTURER} ${Build.MODEL}"),
                if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS.first() else Build.SUPPORTED_32_BIT_ABIS.first(),
                diagnosticLabel(Build.VERSION.RELEASE),
            )
        }
        active = ActiveGame(
            Process.myPid(),
            System.currentTimeMillis(),
            LocalReport(id, System.currentTimeMillis(), BuildConfig.VERSION_NAME, "game_failure", owner, diagnostic),
        )
        persistActive()
        appendLog("emulator created: console=${plan.console}, core=${plan.core}")
        startLogger()
        startSampler()
    }

    /** The engine in charge of the game: the report says which renderer and how it was chosen. */
    @Synchronized
    fun engine(renderer: String, choice: String, addedOptions: Map<String, String> = emptyMap()) {
        val game = active ?: return
        active = game.copy(report = game.report.copy(diagnostic = game.report.diagnostic?.copy(renderer = renderer)))
        persistActive()
        appendEnvironment("engine: $renderer ($choice)")
        // The core options the engine adds to the plan's, which "core options" above does not show.
        if (addedOptions.isNotEmpty()) {
            appendEnvironment("engine options: " + addedOptions.entries.sortedBy { it.key }.joinToString(", ") { "${it.key}=${it.value}" })
        }
    }

    /** Where the game's own figures come from (frames, engine details); null when no game runs. */
    @Synchronized
    fun setProbe(value: (() -> GameTelemetry?)?) {
        probe = value
    }

    @Synchronized
    fun stage(value: String) {
        val game = active ?: return
        active = game.copy(report = game.report.copy(diagnostic = game.report.diagnostic?.copy(lastStage = value)))
        persistActive()
        appendLog("stage=$value")
    }

    /**
     * Persist the first-frame observation away from the render loop. Without [gpu], [driver] and [apiContext] the GL strings are
     * read, which only works on a GL thread; a Vulkan game passes its own. [detail] is the GPU line of the journal.
     */
    fun firstFrame(gpu: String? = null, driver: String? = null, apiContext: String? = null, detail: String? = null) {
        val id = synchronized(this) { active?.report?.id } ?: return
        val renderer = if (gpu == null) GLES20.glGetString(GLES20.GL_RENDERER).orEmpty() else null
        val version = if (driver == null || apiContext == null) GLES20.glGetString(GLES20.GL_VERSION).orEmpty() else null
        val gpuLabel = diagnosticLabel(gpu ?: renderer.orEmpty())
        val driverLabel = diagnosticLabel(driver ?: version.orEmpty())
        val contextLabel = diagnosticLabel(apiContext ?: version.orEmpty())
        background.launch {
            synchronized(this@AndroidReports) {
                val game = active?.takeIf { it.report.id == id } ?: return@synchronized
                active =
                    game.copy(
                        report = game.report.copy(
                            diagnostic = game.report.diagnostic?.let { diagnostic ->
                                diagnostic.copy(
                                    gpu = gpuLabel,
                                    driver = driverLabel,
                                    context = contextLabel,
                                    lastStage = if (diagnostic.lastStage == "playing") "playing" else "first_frame",
                                )
                            },
                        ),
                    )
                persistActive()
                // The frame rate is measured from here: loading the game is not slowness.
                lastFrames = 0
                lastSampleAt = SystemClock.elapsedRealtime()
                lastPaused = false
                appendEnvironment(detail ?: "gpu: $gpuLabel, $driverLabel")
                appendLog("first frame rendered")
            }
        }
    }

    @Synchronized
    fun failure(outcome: String, code: String) {
        val game = active ?: return
        appendLog("failure=$outcome, code=$code")
        val report = game.report.copy(
            diagnostic = game.report.diagnostic?.copy(outcome = outcome),
            logs = assembleLog(),
            prompt = true,
        )
        add(report)
        active = game.copy(report = report)
        persistActive()
    }

    fun closeGame() {
        // A last line of figures: they say how the game ended. Outside the lock: the probe reaches the engine.
        if (synchronized(this) { active != null }) sample(force = true)
        closeActiveGame()
    }

    @Synchronized
    private fun closeActiveGame() {
        val report = active?.report ?: return
        if (state.value.none { it.id == report.id }) {
            lastGame = report.copy(diagnostic = report.diagnostic?.copy(lastStage = "closed", outcome = "graceful_quit"))
        } else {
            update(report.id) { it.copy(logs = assembleLog()) }
            lastGame = state.value.firstOrNull { it.id == report.id }
        }
        active = null
        probe = null
        activeFile.delete()
        stopLogger()
    }

    private fun persistActive() {
        active?.let { write(activeFile, ApiJson.encodeToString(ActiveGame.serializer(), it)) }
    }

    /** Confirm crashes by PID and time, never mistake force-stop/low memory/updates for a bug. */
    private fun recover() {
        val previous = runCatching {
            ApiJson.decodeFromString(ActiveGame.serializer(), activeFile.openRead().bufferedReader().use { it.readText() })
        }.getOrNull()
        if (previous != null && System.currentTimeMillis() - previous.startedAt < RETENTION_MILLIS && Build.VERSION.SDK_INT >= 30) {
            val exit = runCatching {
                context.getSystemService(ActivityManager::class.java)
                    .getHistoricalProcessExitReasons(context.packageName, previous.pid, 8)
                    .firstOrNull { it.timestamp >= previous.startedAt && it.processName == context.packageName }
            }.getOrNull()
            if (exit?.reason in setOf(ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR)) {
                if (state.value.none { it.id == previous.report.id }) {
                    add(
                        previous.report.copy(
                            kind = "game_crash",
                            prompt = true,
                            logs = assembleLog("Android exit reason=${exit?.reason}, signal=${exit?.status}, description=${exit?.description.orEmpty()}"),
                            diagnostic = previous.report.diagnostic?.copy(outcome = "process_death"),
                        ),
                    )
                }
            }
        }
        activeFile.delete()
        // Do not keep an orphaned log after expiry or a normal system termination.
        logFile.delete()
        environmentFile.delete()
        metricsFile.delete()
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                synchronized(this) {
                    // Exception messages may contain credentials. Only class and stack locations survive.
                    val trace = generateSequence(error) { it.cause }.take(5).joinToString("\n") { cause ->
                        cause.javaClass.name + "\n" + cause.stackTrace.take(40).joinToString("\n") { "at $it" }
                    }
                    // Written first: if the report below fails, the next launch still finds the trace in the journal.
                    if (active != null) appendLog(sanitizeLog("uncaught on ${thread.name}\n$trace"))
                    ensureInitialized()
                    val game = active?.report
                    val report = game ?: LocalReport(
                        Uuid.random().toString(),
                        System.currentTimeMillis(),
                        BuildConfig.VERSION_NAME,
                        "app_crash",
                    )
                    add(
                        report.copy(
                            kind = if (game == null) "app_crash" else "game_crash",
                            prompt = true,
                            diagnostic = report.diagnostic?.copy(outcome = "process_death"),
                            logs = assembleLog(trace),
                        ),
                    )
                }
            } catch (_: Exception) {
                // Reporting must never replace Android's normal crash handling.
            } finally {
                if (previous != null) {
                    previous.uncaughtException(thread, error)
                } else {
                    Process.killProcess(Process.myPid())
                    kotlin.system.exitProcess(10)
                }
            }
        }
    }

    private fun startLogger() {
        val process = runCatching {
            ProcessBuilder(
                "logcat", "-v", "brief", "-T", "1", "--pid=${Process.myPid()}",
                // The Vulkan frontend (RetroHubVk) and the cores it runs (RetroCore) log under their own tags;
                // the audio client reports the system's underruns and route changes.
                "RetroHubVk:I", "RetroHubVulkan:I", "RetroHubSave:I", "RetroCore:W", "LibretroDroid:V", "libretrodroid:V", "Dolphin:V",
                "AAudio:W", "AudioStreamInternal:W", "AudioStreamLegacy:W", "AudioTrack:W", "libc:F", "AndroidRuntime:E", "DEBUG:F", "*:S",
            ).redirectErrorStream(true).start()
        }.getOrNull() ?: return
        logger = process
        logThread = Thread({
            runCatching {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        // logcat's own separators and long dumps (the GL extension list) are no use in a report.
                        if (line.isBlank() || line.startsWith("---------")) return@forEach
                        synchronized(this) {
                            if (logger === process) appendLog(sanitizeLog(line.take(MAX_LOG_LINE_CHARS)))
                        }
                    }
                }
            }
        }, "retrohub-diagnostics").apply {
            isDaemon = true
            start()
        }
    }

    private fun stopLogger() {
        logger?.destroy()
        logger = null
        logThread?.interrupt()
        logThread = null
        sampler?.cancel()
        sampler = null
    }

    /** Appends one line, stamped with the time since the game started; the file is trimmed when it doubles. */
    private fun appendLog(line: String) {
        runCatching {
            logFile.appendText(stamp() + line + "\n")
            if (logFile.length() > 2 * LOG_TAIL_CHARS) logFile.writeText(logFile.readText().takeLast(LOG_TAIL_CHARS))
        }
    }

    private fun appendEnvironment(line: String) {
        runCatching { environmentFile.appendText(sanitizeLog(line) + "\n") }
    }

    private fun stamp(): String =
        if (sessionStart == 0L) "" else String.format(Locale.ROOT, "[+%.1fs] ", (SystemClock.elapsedRealtime() - sessionStart) / 1000.0)

    private fun readText(file: File): String = runCatching { file.readText() }.getOrDefault("")

    /** The journal of the last game, with [extra] (a stack trace, an exit reason) at its end. */
    private fun assembleLog(extra: String = ""): String =
        composeReportLog(readText(environmentFile), readText(metricsFile), readText(logFile).takeLast(LOG_TAIL_CHARS) + if (extra.isEmpty()) "" else "\n$extra")

    private fun startSampler() {
        sampler?.cancel()
        sampler = background.launch {
            while (isActive) {
                delay(SAMPLE_MILLIS)
                sample(force = false)
            }
        }
    }

    /**
     * One line of figures: frame rate since the last line, the engine's own details, and how the phone is doing.
     * While the game stays paused only the first line is written, so a long pause does not push out useful ones.
     */
    private fun sample(force: Boolean) {
        val telemetry = runCatching { probe?.invoke() }.getOrNull()
        val now = SystemClock.elapsedRealtime()
        synchronized(this) {
            if (active == null) return
            val paused = telemetry?.paused == true
            if (!force && paused && lastPaused) return
            // The rate needs a window of a couple of seconds: a report taken right after a line would be noise.
            val frames = telemetry?.frames
            val window = now - lastSampleAt
            val measured = frames != null && !paused && !lastPaused && lastFrames >= 0 && window >= MIN_FPS_WINDOW_MILLIS
            val fps = when {
                paused -> "paused"
                frames != null && measured -> String.format(Locale.ROOT, "fps=%.1f", (frames - lastFrames) * 1000.0 / window)
                else -> "fps=n/a"
            }
            if (frames != null && (measured || lastFrames < 0 || paused || lastPaused)) {
                lastFrames = frames
                lastSampleAt = now
            }
            lastPaused = paused
            val line = stamp() + listOfNotNull(fps, telemetry?.details, runCatching { ReportEnvironment.state(context) }.getOrNull()).joinToString(" | ")
            if (BuildConfig.DEBUG) android.util.Log.i("RetroHubPerf", line)
            runCatching {
                val kept = (readText(metricsFile).lines().filter { it.isNotBlank() } + line).takeLast(METRIC_LINES)
                metricsFile.writeText(kept.joinToString("\n") + "\n")
            }
        }
    }

    companion object {
        const val MAX_REPORTS = 20
        const val RETENTION_MILLIS = 30L * 24 * 60 * 60 * 1000
        private const val LOG_TAIL_CHARS = 12_000
        private const val METRIC_LINES = 16
        private const val MAX_LOG_LINE_CHARS = 400
        private const val SAMPLE_MILLIS = 10_000L
        private const val MIN_FPS_WINDOW_MILLIS = 2_000L
    }
}
