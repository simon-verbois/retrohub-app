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
import ovh.verbois.retrohub.core.UpdateLevel
import ovh.verbois.retrohub.core.updateLevel
import ovh.verbois.retrohub.resources.Res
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
                "Une mise à jour est nécessaire pour continuer à synchroniser avec ce serveur (version ${android?.latestVersion ?: android?.minVersion})."
            } else {
                "La version ${android?.latestVersion} est disponible."
            },
            if (level == UpdateLevel.REQUIRED) MessageKind.WARNING else MessageKind.INFO,
        ) {
            // The GitHub build installs the update itself, in the group below.
            android?.downloadUrl?.takeIf { !container.updates.enabled }?.let { url ->
                PrimaryButton("Télécharger", { platform.openUrl(container.api.resolve(url)) }, icon = Lucide.Download, height = 44.dp)
            }
        }
    }
    if (container.updates.enabled) UpdatesGroup(controller)
    SettingsGroup {
        NavigationRow("Nouveautés", Lucide.Sparkles, { controller.nav.go(Route.Settings(SettingsPage.CHANGELOG)) }, "Consulte les changements par version.")
        GroupDivider()
        SettingRow(
            "Signaler un problème",
            subtitle = "Prépare un rapport de diagnostic.",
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
            NavigationRow("Rapports enregistrés", Lucide.FileText, { container.reportRequest.value = "history" }, "Retrouve vos rapports sur cet appareil.")
        }
    }
    // What is only read, away from the options the controller moves through.
    SettingsGroup {
        SettingRow(
            "RetroHub",
            subtitle = "Version ${platform.appVersion}" + if (level == UpdateLevel.NONE && android?.latestVersion != null) " · à jour" else "",
            icon = Lucide.Gamepad2,
        )
        GroupDivider()
        SettingRow(
            "Licences",
            subtitle = "Moteur LibretroDroid et cœurs libretro (GPL et licences libres). Icônes Lucide (ISC), police Departure Mono (OFL).",
            icon = Lucide.FileText,
        )
        GroupDivider()
        SettingRow(
            "Émulateurs embarqués",
            subtitle = platform.availableCores().sorted().joinToString(", ") { coreLabel(it) }.ifEmpty { "aucun" },
            icon = Lucide.Layers,
        )
    }
}

/** Mises à jour de la version GitHub : recherche, téléchargement vérifié puis installateur du système. */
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
                        state.problem == UpdateProblem.VERIFY -> "Le fichier téléchargé est abîmé. Réessayez."
                        state.problem == UpdateProblem.INSTALL -> "L’installation n’a pas pu démarrer. Réessayez."
                        state.problem == UpdateProblem.NETWORK -> "Le téléchargement a échoué. Vérifiez la connexion."
                        state.stage == UpdateStage.NEEDS_PERMISSION -> "Autorisez RetroHub à installer des applications, puis revenez ici."
                        state.downloaded -> "La version ${release.version} est téléchargée."
                        else -> "La version ${release.version} est disponible."
                    },
                    if (state.problem != null) MessageKind.ERROR else MessageKind.INFO,
                ) {
                    if (state.stage == UpdateStage.DOWNLOADING) {
                        PrimaryButton("Annuler", { updates.cancel() }, icon = Lucide.X, height = 44.dp)
                    } else {
                        PrimaryButton(
                            when {
                                state.stage == UpdateStage.NEEDS_PERMISSION -> "Réessayer"
                                state.downloaded -> "Installer"
                                else -> "Télécharger et installer"
                            },
                            { updates.install() },
                            icon = Lucide.Download,
                            height = 44.dp,
                        )
                    }
                }
                state.progress?.takeIf { state.stage == UpdateStage.DOWNLOADING }?.let { ProgressLine(it, Modifier.fillMaxWidth()) }
                // The release notes are Markdown sections ("### Changed", "- item"), shown like the Nouveautés page.
                val notes = remember(release) { if (release.notes.isBlank()) emptyList() else parseChangelog("## [${release.version}]\n${release.notes}") }
                if (notes.isNotEmpty()) ChangelogContent(notes)
            }

        else -> Unit
    }
    SettingsGroup {
        SettingRow(
            when (state.stage) {
                UpdateStage.CHECKING -> "Recherche en cours…"
                UpdateStage.UP_TO_DATE -> "À jour"
                else -> "Rechercher une mise à jour"
            },
            subtitle = if (state.stage == UpdateStage.FAILED && state.release == null) "Impossible de joindre GitHub." else null,
            icon = if (state.stage == UpdateStage.UP_TO_DATE) Lucide.CircleCheck else Lucide.RefreshCw,
            onClick = { scope.launch { updates.check() } },
        )
        GroupDivider()
        SwitchRow(
            "Vérifier au lancement",
            settings.updateCheckAtLaunch,
            { value -> controller.container.settings.update { it.copy(updateCheckAtLaunch = value) } },
            icon = Lucide.Download,
        )
    }
}

/** Une version du CHANGELOG : titre et puces par section. */
data class ChangelogEntry(val version: String, val sections: List<Pair<String, List<String>>>)

/** Lecture du CHANGELOG.md (format Keep a Changelog, en français), sans les commentaires. */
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
        Text(if (entry.version == "Unreleased") "Prochaine version" else entry.version, style = MaterialTheme.typography.titleLarge)
        entry.sections.forEach { (title, items) ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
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
