package ovh.verbois.retrohub.diagnostics

/** Characters kept for each part of the technical journal; the events take what is left of [MAX_LOG_CHARS]. */
const val ENVIRONMENT_BUDGET = 4_200
const val METRICS_BUDGET = 3_300

private const val ENVIRONMENT_TITLE = "== Environment =="
private const val METRICS_TITLE = "== Performance, one line every 10 s =="
private const val EVENTS_TITLE = "== Journal =="

/**
 * Builds the journal sent with a report, in three parts so that the noisy one can never push out the others:
 * the environment (device, game, settings, GPU: kept from its start), the periodic performance lines (the most
 * recent ones) and the journal itself (core and system messages, the most recent ones, with the rest of the room).
 * Every part is redacted ([sanitizeLog]). The result never exceeds [max] characters.
 */
fun composeReportLog(environment: String, metrics: String, events: String, max: Int = MAX_LOG_CHARS): String {
    val env = sanitizeLog(environment).take(ENVIRONMENT_BUDGET).trimEnd()
    val perf = sanitizeLog(metrics).takeLast(METRICS_BUDGET).trim()
    val titles = listOf(ENVIRONMENT_TITLE, METRICS_TITLE, EVENTS_TITLE)
    val fixed = (if (env.isEmpty()) 0 else titles[0].length + env.length + 2) +
        (if (perf.isEmpty()) 0 else titles[1].length + perf.length + 2) + titles[2].length + 2
    val journal = sanitizeLog(events).takeLast((max - fixed).coerceAtLeast(0)).trim()
    return buildString {
        if (env.isNotEmpty()) append(ENVIRONMENT_TITLE).append('\n').append(env).append('\n')
        if (perf.isNotEmpty()) append(METRICS_TITLE).append('\n').append(perf).append('\n')
        append(EVENTS_TITLE).append('\n').append(journal)
    }.takeLast(max)
}

/** The GPU a Vulkan game runs on, as the native frontend reports it: `name|api|driver|vendor`. */
data class GpuInfo(val name: String, val api: String, val driver: String, val vendor: String) {
    /** Labels for the server's strict diagnostic: the name, the Vulkan version and the driver build. */
    val driverLabel: String get() = diagnosticLabel("Vulkan $api driver 0x$driver")
    val contextLabel: String get() = diagnosticLabel("Vulkan $api")
    val gpuLabel: String get() = diagnosticLabel(name)

    /** For the environment part of the journal. */
    fun describe(): String = "gpu: $name, ${vendorName(vendor)}, Vulkan $api, driver 0x$driver"

    companion object {
        fun parse(text: String): GpuInfo? {
            val parts = text.split('|')
            if (parts.size < 4 || parts[0].isBlank()) return null
            return GpuInfo(parts[0], parts[1], parts[2], parts[3])
        }

        /** PCI vendor ids that Android phones report. */
        private fun vendorName(hex: String): String = when (hex.lowercase()) {
            "5143" -> "Qualcomm"
            "13b5" -> "ARM"
            "1010" -> "Imagination"
            "10de" -> "NVIDIA"
            "8086" -> "Intel"
            "1002" -> "AMD"
            else -> "vendor 0x$hex"
        }
    }
}

/**
 * The figures of the game at the moment of a sample. [frames] is the count of frames shown since the start,
 * [details] the engine's own line (frame pacing and audio for the Vulkan one).
 */
data class GameTelemetry(val frames: Long, val paused: Boolean, val details: String?)
