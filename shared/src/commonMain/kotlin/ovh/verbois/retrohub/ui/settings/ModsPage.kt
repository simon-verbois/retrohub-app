package ovh.verbois.retrohub.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.core.formatBytes
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.action_cancel
import ovh.verbois.retrohub.resources.settings_close
import ovh.verbois.retrohub.resources.settings_mods_apply
import ovh.verbois.retrohub.resources.settings_mods_available
import ovh.verbois.retrohub.resources.settings_mods_disable_all
import ovh.verbois.retrohub.resources.settings_mods_disable_all_description
import ovh.verbois.retrohub.resources.settings_mods_downloading
import ovh.verbois.retrohub.resources.settings_mods_history
import ovh.verbois.retrohub.resources.settings_mods_incompatible
import ovh.verbois.retrohub.resources.settings_mods_install_server
import ovh.verbois.retrohub.resources.settings_mods_install_server_description
import ovh.verbois.retrohub.resources.settings_mods_installed
import ovh.verbois.retrohub.resources.settings_mods_keep_local
import ovh.verbois.retrohub.resources.settings_mods_loading
import ovh.verbois.retrohub.resources.settings_mods_none
import ovh.verbois.retrohub.resources.settings_mods_original_game
import ovh.verbois.retrohub.resources.settings_mods_preparing
import ovh.verbois.retrohub.resources.settings_mods_refresh
import ovh.verbois.retrohub.resources.settings_mods_refresh_description
import ovh.verbois.retrohub.resources.settings_mods_reinstall
import ovh.verbois.retrohub.resources.settings_mods_reinstall_description
import ovh.verbois.retrohub.resources.settings_mods_remove
import ovh.verbois.retrohub.resources.settings_mods_remove_description
import ovh.verbois.retrohub.resources.settings_mods_restore_description
import ovh.verbois.retrohub.resources.settings_mods_sync_profile
import ovh.verbois.retrohub.resources.settings_mods_sync_profile_description
import ovh.verbois.retrohub.resources.settings_mods_unavailable
import ovh.verbois.retrohub.resources.settings_offline_badge
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.*
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.theme.Palette

@Composable
internal fun ModsPage(controller: UiController, gameId: String) {
    val games by controller.container.library.games.collectAsState()
    val game = games.firstOrNull { it.id == gameId } ?: return
    val model = rememberModsModel(controller, game)
    val busy = model.busy

    Column(Modifier.fillMaxWidth().testTag("game-mods"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(game.title, style = MaterialTheme.typography.titleMedium)
        if (!model.online) Text(stringResource(Res.string.settings_offline_badge), color = Palette.TextDim, style = MaterialTheme.typography.labelLarge)
        if (model.loading) Text(stringResource(Res.string.settings_mods_loading), color = Palette.TextDim)
        if (!model.available && model.online) {
            SettingsGroup { SettingRow(stringResource(Res.string.settings_mods_unavailable), icon = Lucide.Info) }
        }
        model.error?.let { failure ->
            SettingsGroup {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(modFailureText(failure), color = Palette.Danger)
                    GlassButton(stringResource(Res.string.settings_close), { model.error = null }, icon = Lucide.X)
                }
            }
        }
        if (busy) {
            val fraction = model.fraction
            PrimaryButton(
                if (fraction == null) {
                    stringResource(Res.string.settings_mods_preparing)
                } else {
                    stringResource(Res.string.settings_mods_downloading, (fraction * 100).toInt())
                },
                {},
                loading = true,
                progress = fraction,
            )
            GlassButton(stringResource(Res.string.action_cancel), { model.cancel() }, icon = Lucide.X)
        }
        if (model.changed && !busy) {
            PrimaryButton(stringResource(Res.string.settings_mods_apply), { model.requestApply() }, Modifier.testTag("mods-apply"))
        }
        SettingsGroup {
            SettingRow(
                stringResource(Res.string.settings_mods_refresh),
                subtitle = stringResource(Res.string.settings_mods_refresh_description),
                icon = Lucide.RefreshCw,
                onClick = if (model.canRefresh) ({ model.refresh() }) else null,
            )
            if (model.hasActive) {
                GroupDivider()
                SettingRow(
                    stringResource(Res.string.settings_mods_reinstall),
                    subtitle = stringResource(Res.string.settings_mods_reinstall_description),
                    icon = Lucide.Download,
                    onClick = if (busy) null else ({ model.requestReinstall() }),
                )
                GroupDivider()
                SettingRow(
                    stringResource(Res.string.settings_mods_disable_all),
                    subtitle = stringResource(Res.string.settings_mods_disable_all_description),
                    icon = Lucide.Power,
                    onClick = if (busy) null else ({ model.requestDisableAll() }),
                )
            }
            if (model.showSyncProfile) {
                GroupDivider()
                SettingRow(
                    stringResource(if (model.state.profileConflict) Res.string.settings_mods_keep_local else Res.string.settings_mods_sync_profile),
                    subtitle = stringResource(Res.string.settings_mods_sync_profile_description),
                    icon = Lucide.RefreshCw,
                    onClick = if (model.canRefresh) ({ model.requestSyncProfile() }) else null,
                )
            }
            if (model.remoteSelections != null) {
                GroupDivider()
                SettingRow(
                    stringResource(Res.string.settings_mods_install_server),
                    subtitle = stringResource(Res.string.settings_mods_install_server_description),
                    icon = Lucide.Download,
                    onClick = if (busy) null else ({ model.requestServerProfile() }),
                )
            }
        }

        if (model.showEmpty) {
            SettingsGroup { SettingRow(stringResource(Res.string.settings_mods_none), icon = Lucide.Layers) }
        }
        for ((name, versions) in model.mods) {
            SectionLabel(name)
            SettingsGroup {
                versions.forEachIndexed { index, release ->
                    if (index > 0) GroupDivider()
                    val checked = model.isChecked(release)
                    val installed = model.isInstalled(release)
                    val size = model.sizeOf(release)
                    SettingRow(
                        model.label(release),
                        Modifier.testTag("mod-${release.selection.id}-${release.selection.variant}").semantics {
                            toggleableState = ToggleableState(checked)
                        },
                        icon = if (checked) Lucide.CircleCheck else Lucide.Circle,
                        role = Role.Checkbox,
                        value = when {
                            model.problem(release) != null -> stringResource(Res.string.settings_mods_incompatible)
                            installed -> stringResource(Res.string.settings_mods_installed)
                            size > 0 -> formatBytes(size)
                            else -> stringResource(Res.string.settings_mods_available)
                        },
                        onClick = if (busy) null else ({ model.toggle(release) }),
                    )
                    if (release.author.isNotBlank()) SettingRow(release.author, value = release.license.takeIf { it.isNotBlank() })
                    if (installed && !model.isEnabled(release)) {
                        SettingRow(
                            stringResource(Res.string.settings_mods_remove),
                            subtitle = stringResource(Res.string.settings_mods_remove_description),
                            icon = Lucide.Trash2,
                            onClick = if (busy) null else ({ model.requestRemove(release) }),
                        )
                    }
                }
            }
        }
        val history = model.history
        if (history.isNotEmpty()) {
            SectionLabel(stringResource(Res.string.settings_mods_history))
            SettingsGroup {
                val original = stringResource(Res.string.settings_mods_original_game)
                history.forEachIndexed { index, selections ->
                    if (index > 0) GroupDivider()
                    SettingRow(
                        model.describe(selections).ifEmpty { original },
                        subtitle = stringResource(Res.string.settings_mods_restore_description),
                        icon = Lucide.RotateCcw,
                        onClick = if (busy) null else ({ model.requestRestore(selections) }),
                    )
                }
            }
        }
    }
    ModsDialogs(model)
}
