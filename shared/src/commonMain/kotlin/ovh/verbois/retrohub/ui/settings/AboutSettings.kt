package ovh.verbois.retrohub.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.core.UpdateLevel
import ovh.verbois.retrohub.core.updateLevel
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.action_cancel
import ovh.verbois.retrohub.resources.settings_about_changelog_description
import ovh.verbois.retrohub.resources.settings_about_emulators
import ovh.verbois.retrohub.resources.settings_about_licenses
import ovh.verbois.retrohub.resources.settings_about_licenses_description
import ovh.verbois.retrohub.resources.settings_about_report
import ovh.verbois.retrohub.resources.settings_about_report_description
import ovh.verbois.retrohub.resources.settings_about_saved_reports
import ovh.verbois.retrohub.resources.settings_about_saved_reports_description
import ovh.verbois.retrohub.resources.settings_about_update_required
import ovh.verbois.retrohub.resources.settings_about_version
import ovh.verbois.retrohub.resources.settings_about_version_available
import ovh.verbois.retrohub.resources.settings_about_version_current
import ovh.verbois.retrohub.resources.settings_changelog_added
import ovh.verbois.retrohub.resources.settings_changelog_changed
import ovh.verbois.retrohub.resources.settings_changelog_fixed
import ovh.verbois.retrohub.resources.settings_changelog_next
import ovh.verbois.retrohub.resources.settings_changelog_removed
import ovh.verbois.retrohub.resources.settings_download
import ovh.verbois.retrohub.resources.settings_download_install
import ovh.verbois.retrohub.resources.settings_install
import ovh.verbois.retrohub.resources.settings_none
import ovh.verbois.retrohub.resources.settings_page_changelog
import ovh.verbois.retrohub.resources.settings_retry
import ovh.verbois.retrohub.resources.settings_updates_at_launch
import ovh.verbois.retrohub.resources.settings_updates_check
import ovh.verbois.retrohub.resources.settings_updates_checking
import ovh.verbois.retrohub.resources.settings_updates_damaged
import ovh.verbois.retrohub.resources.settings_updates_download_failed
import ovh.verbois.retrohub.resources.settings_updates_downloaded
import ovh.verbois.retrohub.resources.settings_updates_install_failed
import ovh.verbois.retrohub.resources.settings_updates_permission
import ovh.verbois.retrohub.resources.settings_updates_unreachable
import ovh.verbois.retrohub.resources.settings_updates_up_to_date
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.GroupDivider
import ovh.verbois.retrohub.ui.components.MessageBanner
import ovh.verbois.retrohub.ui.components.MessageKind
import ovh.verbois.retrohub.ui.components.NavigationRow
import ovh.verbois.retrohub.ui.components.PrimaryButton
import ovh.verbois.retrohub.ui.components.ProgressLine
import ovh.verbois.retrohub.ui.components.SettingRow
import ovh.verbois.retrohub.ui.components.SettingsGroup
import ovh.verbois.retrohub.ui.components.SwitchRow
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.nav.SettingsPage
import ovh.verbois.retrohub.ui.theme.Palette
import ovh.verbois.retrohub.updates.UpdateProblem
import ovh.verbois.retrohub.updates.UpdateStage

@Composable
internal fun AboutPage(controller: UiController) {
    val container = controller.container
    val platform = container.platform
    val status by container.serverStatus.collectAsState()
    val android = status?.apps?.android
    val level = updateLevel(platform.appVersion, android?.latestVersion, android?.minVersion)
    if (level != UpdateLevel.NONE) {
        MessageBanner(
            if (level == UpdateLevel.REQUIRED) {
                stringResource(Res.string.settings_about_update_required, android?.latestVersion ?: android?.minVersion.orEmpty())
            } else {
                stringResource(Res.string.settings_about_version_available, android?.latestVersion.orEmpty())
            },
            if (level == UpdateLevel.REQUIRED) MessageKind.WARNING else MessageKind.INFO,
        ) {
            // The GitHub build installs the update itself, in the group below.
            android?.downloadUrl?.takeIf { !container.updates.enabled }?.let { url ->
                PrimaryButton(stringResource(Res.string.settings_download), {
                    platform.openUrl(container.api.resolve(url))
                }, icon = Lucide.Download, height = 44.dp)
            }
        }
    }
    if (container.updates.enabled) UpdatesGroup(controller)
    SettingsGroup {
        NavigationRow(
            stringResource(Res.string.settings_page_changelog),
            Lucide.Sparkles,
            { controller.nav.go(Route.Settings(SettingsPage.CHANGELOG)) },
            stringResource(Res.string.settings_about_changelog_description),
        )
        GroupDivider()
        SettingRow(
            stringResource(Res.string.settings_about_report),
            subtitle = stringResource(Res.string.settings_about_report_description),
            icon = Lucide.Share2,
            onClick = {
                if (platform.reportCapture != null) {
                    container.openReport()
                } else {
                    platform.shareLogs("RetroHub ${platform.appVersion}")
                }
            },
        )
        if (platform.reportCapture != null) {
            GroupDivider()
            NavigationRow(
                stringResource(Res.string.settings_about_saved_reports),
                Lucide.FileText,
                { container.reportRequest.value = "history" },
                stringResource(Res.string.settings_about_saved_reports_description),
            )
        }
    }
    // What is only read, away from the options the controller moves through.
    SettingsGroup {
        SettingRow(
            "RetroHub",
            subtitle = stringResource(
                if (level == UpdateLevel.NONE &&
                    android?.latestVersion != null
                ) {
                    Res.string.settings_about_version_current
                } else {
                    Res.string.settings_about_version
                },
                platform.appVersion,
            ),
            icon = Lucide.Gamepad2,
        )
        GroupDivider()
        SettingRow(
            stringResource(Res.string.settings_about_licenses),
            subtitle = stringResource(Res.string.settings_about_licenses_description),
            icon = Lucide.FileText,
        )
        GroupDivider()
        SettingRow(
            stringResource(Res.string.settings_about_emulators),
            subtitle = platform.availableCores().sorted().joinToString(", ") { coreLabel(it) }.ifEmpty { stringResource(Res.string.settings_none) },
            icon = Lucide.Layers,
        )
    }
}

/** Updates of the GitHub build: check, verified download, then the system installer. */
@Composable
private fun UpdatesGroup(controller: UiController) {
    val updates = controller.container.updates
    val settings by controller.container.settings.settings.collectAsState()
    val state by updates.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { if (updates.state.value.stage == UpdateStage.IDLE) updates.check() }
    val release = state.release
    when (state.stage) {
        UpdateStage.AVAILABLE, UpdateStage.NEEDS_PERMISSION, UpdateStage.DOWNLOADING, UpdateStage.FAILED ->
            if (release != null) {
                MessageBanner(
                    when {
                        state.problem == UpdateProblem.VERIFY -> stringResource(Res.string.settings_updates_damaged)
                        state.problem == UpdateProblem.INSTALL -> stringResource(Res.string.settings_updates_install_failed)
                        state.problem == UpdateProblem.NETWORK -> stringResource(Res.string.settings_updates_download_failed)
                        state.stage == UpdateStage.NEEDS_PERMISSION -> stringResource(Res.string.settings_updates_permission)
                        state.downloaded -> stringResource(Res.string.settings_updates_downloaded, release.version)
                        else -> stringResource(Res.string.settings_about_version_available, release.version)
                    },
                    if (state.problem != null) MessageKind.ERROR else MessageKind.INFO,
                ) {
                    if (state.stage == UpdateStage.DOWNLOADING) {
                        PrimaryButton(stringResource(Res.string.action_cancel), { updates.cancel() }, icon = Lucide.X, height = 44.dp)
                    } else {
                        PrimaryButton(
                            when {
                                state.stage == UpdateStage.NEEDS_PERMISSION -> stringResource(Res.string.settings_retry)
                                state.downloaded -> stringResource(Res.string.settings_install)
                                else -> stringResource(Res.string.settings_download_install)
                            },
                            { updates.install() },
                            icon = Lucide.Download,
                            height = 44.dp,
                        )
                    }
                }
                state.progress?.takeIf { state.stage == UpdateStage.DOWNLOADING }?.let { ProgressLine(it, Modifier.fillMaxWidth()) }
                // The release notes are Markdown sections ("### Changed", "- item"), shown like the What's new page.
                val notes = remember(release) { if (release.notes.isBlank()) emptyList() else parseChangelog("## [${release.version}]\n${release.notes}") }
                if (notes.isNotEmpty()) ChangelogContent(notes)
            }

        else -> Unit
    }
    SettingsGroup {
        SettingRow(
            when (state.stage) {
                UpdateStage.CHECKING -> stringResource(Res.string.settings_updates_checking)
                UpdateStage.UP_TO_DATE -> stringResource(Res.string.settings_updates_up_to_date)
                else -> stringResource(Res.string.settings_updates_check)
            },
            subtitle = if (state.stage == UpdateStage.FAILED && state.release == null) stringResource(Res.string.settings_updates_unreachable) else null,
            icon = if (state.stage == UpdateStage.UP_TO_DATE) Lucide.CircleCheck else Lucide.RefreshCw,
            onClick = { scope.launch { updates.check() } },
        )
        GroupDivider()
        SwitchRow(
            stringResource(Res.string.settings_updates_at_launch),
            settings.updateCheckAtLaunch,
            { value -> controller.container.settings.update { it.copy(updateCheckAtLaunch = value) } },
            icon = Lucide.Download,
        )
    }
}

/** One CHANGELOG version: title and bullets per section. */
data class ChangelogEntry(val version: String, val sections: List<Pair<String, List<String>>>)

/** Reads CHANGELOG.md (Keep a Changelog format), without the comments. */
fun parseChangelog(markdown: String): List<ChangelogEntry> {
    val text = markdown.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
    val entries = mutableListOf<ChangelogEntry>()
    var version: String? = null
    var sections = mutableListOf<Pair<String, MutableList<String>>>()
    fun flush() {
        version?.let { v -> entries += ChangelogEntry(v, sections.filter { it.second.isNotEmpty() && it.first != "Internal" }) }
    }
    for (line in text.lines()) {
        when {
            line.startsWith("## ") -> {
                flush()
                version = line.removePrefix("## ").trim().replace("] - ", " · ").replace("[", "").replace("]", "")
                sections = mutableListOf()
            }

            line.startsWith("### ") -> sections += line.removePrefix("### ").trim() to mutableListOf()

            line.startsWith("- ") && sections.isNotEmpty() -> sections.last().second += line.removePrefix("- ").trim()

            line.startsWith("  ") && line.isNotBlank() && sections.isNotEmpty() && sections.last().second.isNotEmpty() -> {
                val items = sections.last().second
                items[items.lastIndex] = items.last() + " " + line.trim()
            }
        }
    }
    flush()
    return entries.filter { it.sections.isNotEmpty() }
}

suspend fun loadChangelog(): List<ChangelogEntry> = runCatching {
    parseChangelog(Res.readBytes("files/CHANGELOG.md").decodeToString())
}.getOrDefault(emptyList())

@Composable
internal fun ChangelogPage() {
    val entries by produceState<List<ChangelogEntry>?>(null) { value = loadChangelog() }
    entries?.let { ChangelogContent(it) }
}

@Composable
fun ChangelogContent(entries: List<ChangelogEntry>, limit: Int = Int.MAX_VALUE) {
    val shown = remember(entries, limit) { entries.take(limit) }
    shown.forEach { entry ->
        Text(
            if (entry.version == "Unreleased") stringResource(Res.string.settings_changelog_next) else entry.version,
            style = MaterialTheme.typography.titleLarge,
        )
        entry.sections.forEach { (title, items) ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(changelogSectionTitle(title), style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                items.forEach { item ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", style = MaterialTheme.typography.bodyMedium)
                        Text(item, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** The Keep a Changelog section names, in the interface language; any other name is shown as written. */
@Composable
private fun changelogSectionTitle(title: String): String = when (title) {
    "Added" -> stringResource(Res.string.settings_changelog_added)
    "Changed" -> stringResource(Res.string.settings_changelog_changed)
    "Fixed" -> stringResource(Res.string.settings_changelog_fixed)
    "Removed" -> stringResource(Res.string.settings_changelog_removed)
    else -> title
}
