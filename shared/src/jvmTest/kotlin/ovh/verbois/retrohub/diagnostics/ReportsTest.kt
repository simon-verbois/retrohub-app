package ovh.verbois.retrohub.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import ovh.verbois.retrohub.TestApi
import ovh.verbois.retrohub.json
import ovh.verbois.retrohub.status
import kotlin.test.*

class ReportsTest {
    private class Capture(report: LocalReport) : ReportCapture {
        override val reports = MutableStateFlow(listOf(report))
        override suspend fun createReport(owner: String?) = reports.value.single()
        override fun update(id: String, change: (LocalReport) -> LocalReport) {
            reports.value = reports.value.map { if (it.id == id) change(it) else it }
        }
        override fun remove(id: String) {
            reports.value = reports.value.filterNot { it.id == id }
        }
    }
    private val diagnostic = EmulatorDiagnostic("report", "nes", "fceumm", "a".repeat(64), "Phone", "x86_64", "15")
    private fun report() = LocalReport("report", 1, "2026.47.1", "game_crash", owner = "owner", diagnostic = diagnostic, logs = "private local log")

    @Test fun consentIsRequiredAndLegacyDiagnosticsNeverReceiveLogsOrDescription() = runTest {
        val api = TestApi()
        try {
            val capture = Capture(report())
            val sender = ReportSender(capture, api.api) { "owner" }
            assertFalse(sender.flush())
            assertEquals(0, api.server.requestCount)
            sender.approve("report", listOf(FEATURE_DIAGNOSTICS), "My description")
            api.enqueue(json("{\"id\":\"report\"}", 201))
            assertFalse(sender.flush())
            val request = api.take()
            assertEquals("/api/v1/native/diagnostics", request.url.encodedPath)
            val body = request.body!!.utf8()
            assertTrue("\"consent\":true" in body)
            assertFalse("private local log" in body)
            assertFalse("My description" in body)
            assertTrue(capture.reports.value.single().sent)
        } finally {
            api.close()
        }
    }

    @Test fun retryKeepsTheApprovedBodyAndNeverSendsToAnotherAccount() = runTest {
        val api = TestApi()
        try {
            var owner = "owner"
            val capture = Capture(report())
            val sender = ReportSender(capture, api.api) { owner }
            sender.approve("report", listOf(FEATURE_BUG_REPORTS), "Description")
            val frozen = capture.reports.value.single().approved!!.body
            capture.update("report") { it.copy(description = "Changed later", logs = "Changed later") }
            owner = "other"
            assertFalse(sender.flush())
            assertEquals(0, api.server.requestCount)
            owner = "owner"
            api.enqueue(status(429))
            assertTrue(sender.flush())
            assertEquals(frozen, api.take().body!!.utf8())
            api.enqueue(json("{\"id\":\"report\"}", 201))
            assertFalse(sender.flush())
            assertEquals(frozen, api.take().body!!.utf8())
        } finally {
            api.close()
        }
    }

    @Test fun unsupportedOrOtherAccountReportsCannotBeApproved() = runTest {
        val api = TestApi()
        try {
            val capture = Capture(report())
            assertFailsWith<IllegalArgumentException> { ReportSender(capture, api.api) { "other" }.approve("report", listOf(FEATURE_DIAGNOSTICS), "") }
            assertFailsWith<IllegalStateException> { ReportSender(capture, api.api) { "owner" }.approve("report", emptyList(), "") }
            assertNull(capture.reports.value.single().approved)
        } finally {
            api.close()
        }
    }

    @Test fun exportedLogsStripCredentialsAddressesAndPathsAndStayBounded() {
        val filtered =
            sanitizeLog(
                "Authorization: Bearer device-secret\nhttps://private.example/api user@example.com /data/user/0/private/save.bin 192.168.1.42\n" + "x".repeat(
                    20000,
                ),
            )
        assertFalse("device-secret" in filtered)
        assertFalse("private.example" in filtered)
        assertFalse("user@example.com" in filtered)
        assertFalse("/data/user" in filtered)
        assertFalse("192.168.1.42" in filtered)
        assertTrue(filtered.length <= MAX_LOG_CHARS)
    }

    @Test fun metricsComeFromTheLastLineAndAnOlderServerGetsNeitherThemNorTheRunningOutcome() = runTest {
        val line = "[+30.0s] fps=59.4 | frames=1800 slow=7 hitches=1 budget_ms=16.7 | core_ms p50=8.1 p95=11.2 p99=14.0 worst=20.0 | " +
            "frame_ms p50=16.6 p95=17.1 p99=18.0 worst=30.0 | audio underruns=2 silent_ms=40 dropped=0 | thermal=moderate, battery=80%"
        val metrics = reportMetrics(line)
        assertEquals(
            mapOf(
                "fps" to 59.4,
                "core_ms_p95" to 11.2,
                "frame_ms_p95" to 17.1,
                "slow_frames" to 7.0,
                "hitches" to 1.0,
                "audio_underruns" to 2.0,
                "audio_silent_ms" to 40.0,
                "thermal" to 2.0,
            ),
            metrics,
        )
        assertEquals(emptyMap(), reportMetrics("fps=n/a | paused"))
        assertEquals(mapOf("fps" to 30.0), reportMetrics("fps=30.0 | thermal=unknown"))
        val running = report().copy(diagnostic = diagnostic.copy(outcome = "running"), metrics = metrics)
        suspend fun sent(features: List<String>): String {
            val api = TestApi()
            try {
                val capture = Capture(running)
                ReportSender(capture, api.api) { "owner" }.approve("report", features, "")
                return capture.reports.value.single().approved!!.body
            } finally {
                api.close()
            }
        }
        val modern = sent(listOf(FEATURE_BUG_REPORTS, FEATURE_BUG_REPORT_METRICS))
        assertTrue("\"outcome\":\"running\"" in modern && "\"metrics\":{" in modern && "\"core_ms_p95\":11.2" in modern)
        val older = sent(listOf(FEATURE_BUG_REPORTS))
        assertTrue("\"outcome\":\"graceful_quit\"" in older && "metrics" !in older && "running" !in older)
    }
}
