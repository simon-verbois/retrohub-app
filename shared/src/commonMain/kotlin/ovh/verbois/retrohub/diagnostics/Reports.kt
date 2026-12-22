package ovh.verbois.retrohub.diagnostics

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import ovh.verbois.retrohub.api.ApiJson
import ovh.verbois.retrohub.core.sha256

const val FEATURE_DIAGNOSTICS = "emulator_diagnostics"
const val FEATURE_BUG_REPORTS = "bug_reports_v1"

/** The server takes the `running` outcome and the `metrics` of a bug report. */
const val FEATURE_BUG_REPORT_METRICS = "bug_report_metrics_v1"
const val MAX_LOG_CHARS = 16_000
const val MAX_DESCRIPTION_CHARS = 2_000
private const val MAX_RAW_LOG_CHARS = 200_000

/** Exact v1 server schema. Unknown hardware stays explicit; no guessed GPU or driver. */
@Serializable
data class EmulatorDiagnostic(
    val id: String,
    val console: String,
    val core: String,
    @SerialName("core_build") val coreBuild: String,
    @SerialName("device_model") val deviceModel: String,
    val abi: String,
    @SerialName("android_version") val androidVersion: String,
    val gpu: String = "unknown",
    val driver: String = "unknown",
    val renderer: String = "opengles",
    val context: String = "unknown",
    @SerialName("last_stage") val lastStage: String = "created",
    val outcome: String = "startup_failure",
    val consent: Boolean = true,
)

/** Versioned contract gated by bug_reports_v1; never sent to the technical diagnostics route. */
@Serializable
data class BugReport(
    val id: String,
    @SerialName("app_version") val appVersion: String,
    val kind: String,
    val description: String,
    val logs: String,
    val diagnostic: EmulatorDiagnostic? = null,
    /** Numbers only, so that the administration can filter and compare reports; see [reportMetrics]. */
    val metrics: Map<String, Double>? = null,
    val consent: Boolean = true,
)

@Serializable
data class LocalReport(
    val id: String,
    val createdAt: Long,
    val appVersion: String,
    val kind: String,
    val owner: String? = null,
    val diagnostic: EmulatorDiagnostic? = null,
    val logs: String = "",
    /** The figures of the last line of the journal at the time of the report. */
    val metrics: Map<String, Double> = emptyMap(),
    val description: String = "",
    val prompt: Boolean = false,
    /** Frozen at consent time, including route and destination. Null means no permission. */
    val approved: ApprovedReport? = null,
    val sent: Boolean = false,
    val deliveryError: Boolean = false,
) {
    fun export(): String = buildString {
        appendLine("RetroHub $appVersion · $kind · $id")
        appendLine(description)
        diagnostic?.let { appendLine(ApiJson.encodeToString(EmulatorDiagnostic.serializer(), it.copy(consent = false))) }
        appendLine("--- Technical journal ---")
        append(logs)
    }
}

/**
 * The figures of one line of the journal (frame rate, frame times, slow frames, audio gaps, heat) as the numbers the
 * server's `metrics` take. A figure the line does not have is left out; `thermal` is the system's 0 to 6 status.
 */
fun reportMetrics(line: String?): Map<String, Double> {
    if (line == null) return emptyMap()
    fun number(pattern: String) = Regex(pattern).find(line)?.groupValues?.get(1)?.toDoubleOrNull()
    val thermal = Regex("thermal=([a-z]+)").find(line)?.groupValues?.get(1)?.let {
        listOf("none", "light", "moderate", "severe", "critical", "emergency", "shutdown").indexOf(it).takeIf { index -> index >= 0 }?.toDouble()
    }
    return listOf(
        "fps" to number("\\bfps=([0-9]+(?:\\.[0-9]+)?)"),
        "core_ms_p95" to number("core_ms p50=[0-9.]+ p95=([0-9]+(?:\\.[0-9]+)?)"),
        "frame_ms_p95" to number("frame_ms p50=[0-9.]+ p95=([0-9]+(?:\\.[0-9]+)?)"),
        "slow_frames" to number("\\bslow=([0-9]+)"),
        "hitches" to number("\\bhitches=([0-9]+)"),
        "audio_underruns" to number("\\bunderruns=([0-9]+)"),
        "audio_silent_ms" to number("\\bsilent_ms=([0-9]+)"),
        "thermal" to thermal,
    ).mapNotNull { (name, value) -> value?.let { name to it } }.toMap()
}

/** The diagnostic as an older server understands it: it has no `running` outcome. */
fun EmulatorDiagnostic.forServer(features: List<String>): EmulatorDiagnostic =
    if (outcome == "running" && FEATURE_BUG_REPORT_METRICS !in features) copy(outcome = "graceful_quit") else this

@Serializable
data class ApprovedReport(val owner: String, val route: String, val body: String)

fun reportOwner(server: String, userId: String, deviceId: String): String = sha256("$server\u0000$userId\u0000$deviceId".encodeToByteArray())

/** Implementations serialize access and durably publish every change before returning. */
interface ReportCapture {
    suspend fun initialize() = Unit
    val reports: StateFlow<List<LocalReport>>
    suspend fun createReport(owner: String?): LocalReport
    fun update(id: String, change: (LocalReport) -> LocalReport)
    fun remove(id: String)
}

private val credentials = Regex("(?i)authorization|cookie|password|passwd|secret|token|bearer|api[_-]?key")
private val logRedactions = listOf(
    Regex("(?i)https?://[^\\s]+") to "[address]",
    Regex("(?:/[A-Za-z0-9_.%+~@-]+){2,}[^\\s]*") to "[path]",
    Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}") to "[email]",
    Regex("\\b(?:[0-9]{1,3}\\.){3}[0-9]{1,3}\\b") to "[address]",
    Regex("[A-Za-z0-9_+/=-]{48,}") to "[opaque value]",
)

/** Bound raw lines before redaction (the most recent ones), and never retain a credential-bearing line. */
fun sanitizeLog(input: String): String = input.takeLast(MAX_RAW_LOG_CHARS).lines().takeLast(1_000).asSequence().map { line ->
    if (credentials.containsMatchIn(line)) {
        "[credential line removed]"
    } else {
        logRedactions.fold(line.take(2_000)) { text, (pattern, replacement) -> text.replace(pattern, replacement) }
    }
}.joinToString("\n").takeLast(MAX_LOG_CHARS)

fun diagnosticLabel(value: String): String = value.replace(Regex("[^A-Za-z0-9 ._()+,:@/-]"), "_").take(160).ifBlank { "unknown" }
