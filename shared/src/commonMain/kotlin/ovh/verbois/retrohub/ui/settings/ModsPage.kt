package ovh.verbois.retrohub.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.api.FEATURE_GAME_MODS
import ovh.verbois.retrohub.api.ModSelection
import ovh.verbois.retrohub.core.formatBytes
import ovh.verbois.retrohub.mods.ModLocalState
import ovh.verbois.retrohub.mods.ModPlanner
import ovh.verbois.retrohub.mods.ModProblem
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.action_cancel
import ovh.verbois.retrohub.resources.settings_close
import ovh.verbois.retrohub.resources.settings_delete
import ovh.verbois.retrohub.resources.settings_enabled
import ovh.verbois.retrohub.resources.settings_mods_apply
import ovh.verbois.retrohub.resources.settings_mods_available
import ovh.verbois.retrohub.resources.settings_mods_confirm_default
import ovh.verbois.retrohub.resources.settings_mods_confirm_gameplay
import ovh.verbois.retrohub.resources.settings_mods_confirm_local
import ovh.verbois.retrohub.resources.settings_mods_confirm_original
import ovh.verbois.retrohub.resources.settings_mods_confirm_profile
import ovh.verbois.retrohub.resources.settings_mods_disable_all
import ovh.verbois.retrohub.resources.settings_mods_disable_all_description
import ovh.verbois.retrohub.resources.settings_mods_disable_version_description
import ovh.verbois.retrohub.resources.settings_mods_downloading
import ovh.verbois.retrohub.resources.settings_mods_enable_version_description
import ovh.verbois.retrohub.resources.settings_mods_error_install
import ovh.verbois.retrohub.resources.settings_mods_error_maintenance
import ovh.verbois.retrohub.resources.settings_mods_error_offline
import ovh.verbois.retrohub.resources.settings_mods_error_profile_changed
import ovh.verbois.retrohub.resources.settings_mods_error_server
import ovh.verbois.retrohub.resources.settings_mods_history
import ovh.verbois.retrohub.resources.settings_mods_incompatible
import ovh.verbois.retrohub.resources.settings_mods_incompatible_description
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
import ovh.verbois.retrohub.resources.settings_mods_remove_text
import ovh.verbois.retrohub.resources.settings_mods_remove_title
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
    val container = controller.container
    val games by container.library.games.collectAsState()
    val game = games.firstOrNull { it.id == gameId } ?: return
    val repository = container.mods
    val online by container.platform.online.collectAsState()
    val status by container.serverStatus.collectAsState()
    val available = status?.features?.contains(FEATURE_GAME_MODS) == true
    val changes by repository.changes.collectAsState()
    val transfers by repository.progress.collectAsState()
    val scope = rememberCoroutineScope()
    var state by remember(gameId) { mutableStateOf(ModLocalState()) }
    var error by remember(gameId) { mutableStateOf<Exception?>(null) }
    var loading by remember(gameId) { mutableStateOf(true) }
    var work by remember(gameId) { mutableStateOf<Job?>(null) }
    var confirm by remember(gameId) { mutableStateOf<Pair<List<ModSelection>, Boolean>?>(null) }
    var removing by remember(gameId) { mutableStateOf<ModSelection?>(null) }
    val busy = work?.isActive == true

    fun run(action: suspend () -> Unit) {
        if (work?.isActive == true || controller.launching != null) return
        work = scope.launch {
            error = null
            try {
                action()
                state = repository.state(game)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                error = failure
            } finally {
                work = null
            }
        }
    }

    LaunchedEffect(gameId, changes) {
        try {
            state = repository.state(game)
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            error = failure
        }
    }
    LaunchedEffect(gameId, online, available) {
        loading = true
        try {
            state = repository.refresh(game, online && available)
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            error = failure
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxWidth().testTag("game-mods"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(game.title, style = MaterialTheme.typography.titleMedium)
        if (!online) Text(stringResource(Res.string.settings_offline_badge), color = Palette.TextDim, style = MaterialTheme.typography.labelLarge)
        if (loading) Text(stringResource(Res.string.settings_mods_loading), color = Palette.TextDim)
        if (!available && online) {
            SettingsGroup { SettingRow(stringResource(Res.string.settings_mods_unavailable), icon = Lucide.Info) }
        }
        error?.let { failure ->
            SettingsGroup {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(failureText(failure), color = Palette.Danger)
                    GlassButton(stringResource(Res.string.settings_close), { error = null }, icon = Lucide.X)
                }
            }
        }
        if (busy) {
            val transfer = transfers[game.id]
            val fraction = transfer?.takeIf { it.total > 0 }?.let { it.received.toFloat() / it.total }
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
            GlassButton(stringResource(Res.string.action_cancel), { work?.cancel() }, icon = Lucide.X)
        }
        SettingsGroup {
            SettingRow(
                stringResource(Res.string.settings_mods_refresh),
                subtitle = stringResource(Res.string.settings_mods_refresh_description),
                icon = Lucide.RefreshCw,
                onClick = if (busy || !online || !available) {
                    null
                } else {
                    (
                        {
                            run { state = repository.refresh(game, true) }
                        }
                        )
                },
            )
            if (state.active?.releases?.isNotEmpty() == true) {
                GroupDivider()
                SettingRow(
                    stringResource(Res.string.settings_mods_reinstall),
                    subtitle = stringResource(Res.string.settings_mods_reinstall_description),
                    icon = Lucide.Download,
                    onClick = if (busy) {
                        null
                    } else {
                        (
                            {
                                confirm = state.active!!.releases.map { it.selection } to false
                            }
                            )
                    },
                )
                GroupDivider()
                SettingRow(
                    stringResource(Res.string.settings_mods_disable_all),
                    subtitle = stringResource(Res.string.settings_mods_disable_all_description),
                    icon = Lucide.Power,
                    onClick = if (busy) {
                        null
                    } else {
                        (
                            {
                                confirm =
                                    emptyList<ModSelection>() to false
                            }
                            )
                    },
                )
            }
            if (state.pending) {
                GroupDivider()
                SettingRow(
                    stringResource(if (state.profileConflict) Res.string.settings_mods_keep_local else Res.string.settings_mods_sync_profile),
                    subtitle = stringResource(Res.string.settings_mods_sync_profile_description),
                    icon = Lucide.RefreshCw,
                    onClick = if (busy || !online || !available) {
                        null
                    } else {
                        (
                            {
                                confirm = state.active?.releases.orEmpty().map { it.selection } to false
                            }
                            )
                    },
                )
            }
            val remote = state.catalogue?.profile
            if (remote != null && (state.profileConflict || state.recoveryRequired || remote.selections != state.active?.profile?.selections.orEmpty())) {
                GroupDivider()
                SettingRow(
                    stringResource(Res.string.settings_mods_install_server),
                    subtitle = stringResource(Res.string.settings_mods_install_server_description),
                    icon = Lucide.Download,
                    onClick = if (busy) {
                        null
                    } else {
                        (
                            {
                                confirm =
                                    remote.selections to false
                            }
                            )
                    },
                )
            }
        }

        val releases = (state.catalogue?.releases.orEmpty() + state.installed).distinctBy { it.selection }
        if (!loading && releases.isEmpty() && (available || !online)) {
            SettingsGroup { SettingRow(stringResource(Res.string.settings_mods_none), icon = Lucide.Layers) }
        }
        for ((_, versions) in releases.groupBy { it.selection.id }) {
            SectionLabel(versions.first().name)
            SettingsGroup {
                versions.forEachIndexed { index, release ->
                    if (index > 0) GroupDivider()
                    val enabled = state.active?.releases?.any { it.selection == release.selection } == true
                    val installed = state.installed.any { it.selection == release.selection }
                    val reason = repository.compatibility(game, release)
                    val size = release.components.mapNotNull { it.artifact }.sumOf { it.size }
                    val variant = release.variantLabel.ifEmpty { release.selection.variant.takeUnless { it == "default" }.orEmpty() }
                    val label = listOf(release.selection.version, variant).filter { it.isNotBlank() }.joinToString(" · ")
                    SettingRow(
                        label,
                        Modifier.testTag("mod-${release.selection.id}-${release.selection.variant}"),
                        subtitle = stringResource(
                            when {
                                reason != null -> Res.string.settings_mods_incompatible_description
                                enabled -> Res.string.settings_mods_disable_version_description
                                else -> Res.string.settings_mods_enable_version_description
                            },
                        ),
                        icon = if (enabled) Lucide.Check else Lucide.Layers,
                        value = when {
                            reason != null -> stringResource(Res.string.settings_mods_incompatible)
                            enabled -> stringResource(Res.string.settings_enabled)
                            installed -> stringResource(Res.string.settings_mods_installed)
                            size > 0 -> formatBytes(size)
                            else -> stringResource(Res.string.settings_mods_available)
                        },
                        onClick = if (busy) {
                            null
                        } else {
                            (
                                {
                                    if (reason != null) {
                                        error = reason
                                    } else {
                                        try {
                                            val localVariant = !enabled && state.active?.releases?.any {
                                                it.selection.id == release.selection.id && it.selection.version == release.selection.version
                                            } == true
                                            confirm = repository.selecting(state, release.selection, !enabled) to localVariant
                                        } catch (failure: Exception) {
                                            error = failure
                                        }
                                    }
                                }
                                )
                        },
                    )
                    if (release.author.isNotBlank()) SettingRow(release.author, value = release.license.takeIf { it.isNotBlank() })
                    if (installed && !enabled) {
                        SettingRow(
                            stringResource(Res.string.settings_mods_remove),
                            subtitle = stringResource(Res.string.settings_mods_remove_description),
                            icon = Lucide.Trash2,
                            onClick = if (busy) {
                                null
                            } else {
                                (
                                    {
                                        removing =
                                            release.selection
                                    }
                                    )
                            },
                        )
                    }
                }
            }
        }
        val history = (
            state.history.map { it.releases.map { r -> r.selection } } +
                state.catalogue?.profileHistory.orEmpty().sortedByDescending { it.revision }.map { it.selections }
            )
            .distinctBy { it.toSet() }.take(20)
        if (history.isNotEmpty()) {
            SectionLabel(stringResource(Res.string.settings_mods_history))
            SettingsGroup {
                history.forEachIndexed { index, selections ->
                    if (index > 0) GroupDivider()
                    val original = stringResource(Res.string.settings_mods_original_game)
                    SettingRow(
                        selections.joinToString(" + ") { selection ->
                            val release = releasesFor(state).firstOrNull { it.selection == selection }
                            "${release?.name ?: selection.id} ${selection.version} ${release?.variantLabel.orEmpty()}".trim()
                        }.ifEmpty { original },
                        subtitle = stringResource(Res.string.settings_mods_restore_description),
                        icon = Lucide.RotateCcw,
                        onClick = if (busy) null else ({ confirm = selections to false }),
                    )
                }
            }
        }
    }
    confirm?.let { (selections, localVariant) ->
        val gameplay = selections.mapNotNull { selection -> releasesFor(state).firstOrNull { it.selection == selection } }
            .any { r -> r.components.any { it.installer != ModPlanner.TEXTURES } }
        val explanation = stringResource(
            when {
                localVariant -> Res.string.settings_mods_confirm_local
                gameplay -> Res.string.settings_mods_confirm_gameplay
                else -> Res.string.settings_mods_confirm_default
            },
        )
        ConfirmDialog(
            stringResource(if (selections.isEmpty()) Res.string.settings_mods_confirm_original else Res.string.settings_mods_confirm_profile),
            explanation,
            stringResource(Res.string.settings_mods_apply),
            onConfirm = {
                confirm = null
                run { repository.apply(game, selections, online, localVariant) }
            },
            onDismiss = { confirm = null },
        )
    }
    removing?.let { selection ->
        ConfirmDialog(
            stringResource(Res.string.settings_mods_remove_title),
            stringResource(Res.string.settings_mods_remove_text),
            stringResource(Res.string.settings_delete),
            onConfirm = {
                removing = null
                run { repository.uninstall(game, selection) }
            },
            onDismiss = { removing = null },
            destructive = true,
        )
    }
}

private fun releasesFor(state: ModLocalState) = state.catalogue?.releases.orEmpty() + state.installed + state.history.flatMap { it.releases }

/** The explanation of a failed mod operation: a [ModProblem] carries its own, the others map to a general message. */
@Composable
private fun failureText(failure: Exception): String = when (failure) {
    is ModProblem -> if (failure.argument == null) stringResource(failure.reason.text) else stringResource(failure.reason.text, failure.argument)

    is ApiException.Offline -> stringResource(Res.string.settings_mods_error_offline)

    is ApiException.Maintenance -> stringResource(Res.string.settings_mods_error_maintenance)

    is ApiException.SaveConflict -> stringResource(Res.string.settings_mods_error_profile_changed)

    is ApiException.Http ->
        stringResource(if (failure.status == 409) Res.string.settings_mods_error_profile_changed else Res.string.settings_mods_error_server)

    else -> stringResource(Res.string.settings_mods_error_install)
}
