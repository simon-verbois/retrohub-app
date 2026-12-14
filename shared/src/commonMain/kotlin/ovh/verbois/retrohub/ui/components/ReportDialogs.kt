package ovh.verbois.retrohub.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.AppContainer
import ovh.verbois.retrohub.diagnostics.FEATURE_BUG_REPORTS
import ovh.verbois.retrohub.diagnostics.FEATURE_DIAGNOSTICS
import ovh.verbois.retrohub.diagnostics.LocalReport
import ovh.verbois.retrohub.diagnostics.MAX_DESCRIPTION_CHARS
import ovh.verbois.retrohub.diagnostics.sanitizeLog
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.theme.Palette

/** Shared by Home and the game activity. Only the resumed window offers a crash report. */
@Composable
fun ReportDialogs(container: AppContainer) {
    val capture = container.platform.reportCapture ?: return
    val reports by capture.reports.collectAsState()
    val request by container.reportRequest.collectAsState()
    val auth by container.account.auth.collectAsState()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val status by container.serverStatus.collectAsState()
    val owner = remember(auth) { container.reportOwner() }
    if (lifecycle != Lifecycle.State.RESUMED || auth is ovh.verbois.retrohub.account.AuthState.Loading) return
    val visible = reports.filter { it.owner == null || it.owner == owner }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    // A crash right after launch can open this dialog before the first sync: load the server's capabilities.
    LaunchedEffect(status == null, auth) { if (status == null) container.refreshServerStatus() }
    if (request == "history") {
        val close = { container.reportRequest.value = null }
        ModalPanel(
            stringResource(Res.string.components_report_history_title),
            close,
            maxWidth = 560.dp,
            footer = { GlassButton(stringResource(Res.string.components_close), close) },
        ) {
            visible.reversed().forEach { report ->
                ConsoleMenuItem(
                    stringResource(Res.string.components_report_entry, reportLabel(report), reportStatus(report)),
                    { container.reportRequest.value = report.id },
                )
            }
            if (visible.isEmpty()) Text(stringResource(Res.string.components_report_none))
        }
        return
    }
    val report = visible.firstOrNull { it.id == request }
        ?: visible.firstOrNull { it.prompt && it.approved == null && !it.sent }
        ?: return
    val dismiss = {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { capture.update(report.id) { it.copy(prompt = false) } }
                container.reportRequest.value = null
            } catch (_: Exception) {
                message = getString(Res.string.components_report_choice_failed)
            }
        }
        Unit
    }
    ReportDialog(
        report,
        status?.features.orEmpty(),
        owner != null,
        message,
        onDismiss = dismiss,
        onShare = { description ->
            container.platform.shareLogs(report.copy(description = sanitizeLog(description.take(MAX_DESCRIPTION_CHARS))).export())
        },
        onDelete = {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { capture.remove(report.id) }
                    container.reportRequest.value = null
                } catch (_: Exception) {
                    message = getString(Res.string.components_report_delete_failed)
                }
            }
        },
        onSend = { description ->
            try {
                container.reportRequest.value = report.id
                withContext(Dispatchers.IO) {
                    container.reports?.approve(report.id, status?.features.orEmpty(), description)
                    container.platform.scheduleReports()
                }
                null
            } catch (_: IllegalArgumentException) {
                getString(Res.string.components_report_reconnect)
            } catch (error: IllegalStateException) {
                error.message
            } catch (_: Exception) {
                getString(Res.string.components_report_save_failed)
            }
        },
    )
}

@Composable
private fun reportLabel(report: LocalReport): String = stringResource(
    when (report.kind) {
        "game_crash" -> Res.string.components_report_kind_game_crash
        "game_failure" -> Res.string.components_report_kind_game_failure
        "app_crash" -> Res.string.components_report_kind_app_crash
        else -> Res.string.components_report_kind_other
    },
)

@Composable
private fun reportStatus(report: LocalReport): String = stringResource(
    when {
        report.sent -> Res.string.components_report_status_sent
        report.deliveryError -> Res.string.components_report_status_refused
        report.approved != null -> Res.string.components_report_status_waiting
        else -> Res.string.components_report_status_unsent
    },
)

/** The status as a sentence of its own, capitalized by the translation. */
@Composable
private fun reportSentence(report: LocalReport): String = stringResource(
    when {
        report.sent -> Res.string.components_report_sentence_sent
        report.deliveryError -> Res.string.components_report_sentence_refused
        report.approved != null -> Res.string.components_report_sentence_waiting
        else -> Res.string.components_report_sentence_unsent
    },
)

@Composable
private fun ReportDialog(
    report: LocalReport,
    features: List<String>,
    signedIn: Boolean,
    message: String?,
    onDismiss: () -> Unit,
    onShare: (String) -> Unit,
    onDelete: () -> Unit,
    onSend: suspend (String) -> String?,
) {
    var description by remember(report.id) { mutableStateOf(report.description) }
    var preview by remember(report.id) { mutableStateOf(false) }
    var busy by remember(report.id) { mutableStateOf(false) }
    var error by remember(report.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    val sendFocus = remember { FocusRequester() }
    val full = FEATURE_BUG_REPORTS in features
    val canSend = signedIn && (full || (FEATURE_DIAGNOSTICS in features && report.diagnostic != null))
    val send: () -> Unit = {
        if (!busy) {
            scope.launch {
                busy = true
                try {
                    error = onSend(description)
                } finally {
                    busy = false
                }
            }
        }
    }
    val dismissLabel = stringResource(if (report.prompt) Res.string.components_report_ignore else Res.string.components_close)
    val sendAction = !report.sent && report.approved == null && canSend
    // The server's capabilities may arrive after the dialog opened: sending is then the default choice.
    LaunchedEffect(sendAction) {
        if (sendAction) {
            kotlinx.coroutines.delay(150)
            runCatching { sendFocus.requestFocus() }
        }
    }
    ModalPanel(
        reportLabel(report),
        onDismiss,
        Modifier.testTag("report-dialog"),
        maxWidth = 600.dp,
        initialFocus = if (sendAction) sendFocus else first,
        footer = {
            if (sendAction) {
                ActionButtons(
                    stringResource(if (full) Res.string.components_report_send_report else Res.string.components_report_send_diagnostic),
                    send,
                    secondary = dismissLabel,
                    onSecondary = { if (!busy) onDismiss() },
                    loading = busy,
                    primaryModifier = Modifier.focusRequester(sendFocus),
                )
            } else {
                GlassButton(dismissLabel, onDismiss, enabled = !busy)
            }
        },
    ) {
        Text(
            if (report.prompt) {
                stringResource(if (sendAction) Res.string.components_report_crash_ask else Res.string.components_report_crash)
            } else {
                reportSentence(report)
            },
            style = MaterialTheme.typography.bodyLarge,
        )
        if (!report.sent && report.approved == null) {
            Text(
                when {
                    !canSend ->
                        stringResource(if (signedIn) Res.string.components_report_server_unsupported else Res.string.components_report_sign_in)

                    full -> stringResource(Res.string.components_report_info_full)

                    else -> stringResource(Res.string.components_report_info_diagnostic)
                },
                color = Palette.TextDim,
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedTextField(
                description,
                { description = it.take(MAX_DESCRIPTION_CHARS) },
                Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.components_report_description)) },
                minLines = 2,
                maxLines = 4,
            )
        }
        ConsoleMenuItem(
            stringResource(if (preview) Res.string.components_report_hide else Res.string.components_report_show),
            { preview = !preview },
            Modifier.focusRequester(first),
        )
        if (preview) {
            SelectionContainer {
                Text(report.copy(description = sanitizeLog(description)).export(), style = MaterialTheme.typography.bodySmall)
            }
        }
        (error ?: message)?.let { Text(it, color = Palette.Danger, style = MaterialTheme.typography.bodyMedium) }
        if (report.approved != null) {
            Text(
                when {
                    report.sent -> stringResource(Res.string.components_report_received)
                    report.deliveryError -> stringResource(Res.string.components_report_refused)
                    else -> stringResource(Res.string.components_report_approved)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextDim,
            )
        }
        ConsoleMenuItem(
            stringResource(Res.string.components_report_share),
            { if (!busy) onShare(description) },
            icon = ovh.verbois.retrohub.ui.icons.Lucide.Share2,
            enabled = !busy,
        )
        ConsoleMenuItem(stringResource(Res.string.components_report_delete), {
            if (!busy) onDelete()
        }, icon = ovh.verbois.retrohub.ui.icons.Lucide.Trash2, tint = Palette.Danger, enabled = !busy)
    }
}
