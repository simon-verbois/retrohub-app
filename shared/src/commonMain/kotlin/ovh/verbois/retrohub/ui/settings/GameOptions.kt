package ovh.verbois.retrohub.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.api.RemoteSave
import ovh.verbois.retrohub.core.formatDate
import ovh.verbois.retrohub.core.parseInstant
import ovh.verbois.retrohub.data.LocalSave
import ovh.verbois.retrohub.emulation.GameRotation
import ovh.verbois.retrohub.game.Cheat
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.nav_settings_game_settings
import ovh.verbois.retrohub.resources.settings_ask_code
import ovh.verbois.retrohub.resources.settings_cancel_download
import ovh.verbois.retrohub.resources.settings_cancel_download_description
import ovh.verbois.retrohub.resources.settings_cheat_add
import ovh.verbois.retrohub.resources.settings_cheat_add_description
import ovh.verbois.retrohub.resources.settings_cheat_code
import ovh.verbois.retrohub.resources.settings_cheat_default_name
import ovh.verbois.retrohub.resources.settings_cheat_delete_hint
import ovh.verbois.retrohub.resources.settings_cheat_delete_title
import ovh.verbois.retrohub.resources.settings_cheat_edit
import ovh.verbois.retrohub.resources.settings_cheat_edit_description
import ovh.verbois.retrohub.resources.settings_cheat_edit_title
import ovh.verbois.retrohub.resources.settings_cheat_enter_code
import ovh.verbois.retrohub.resources.settings_cheat_name
import ovh.verbois.retrohub.resources.settings_cheat_new
import ovh.verbois.retrohub.resources.settings_cheats
import ovh.verbois.retrohub.resources.settings_choose_save
import ovh.verbois.retrohub.resources.settings_delete
import ovh.verbois.retrohub.resources.settings_delete_from_phone
import ovh.verbois.retrohub.resources.settings_delete_from_phone_description
import ovh.verbois.retrohub.resources.settings_delete_from_phone_text
import ovh.verbois.retrohub.resources.settings_delete_from_phone_title
import ovh.verbois.retrohub.resources.settings_game_custom
import ovh.verbois.retrohub.resources.settings_game_mods_description
import ovh.verbois.retrohub.resources.settings_game_rotation
import ovh.verbois.retrohub.resources.settings_game_rotation_description
import ovh.verbois.retrohub.resources.settings_game_rotation_spoken
import ovh.verbois.retrohub.resources.settings_game_storage
import ovh.verbois.retrohub.resources.settings_history_offline
import ovh.verbois.retrohub.resources.settings_history_unavailable
import ovh.verbois.retrohub.resources.settings_like_console
import ovh.verbois.retrohub.resources.settings_new_game
import ovh.verbois.retrohub.resources.settings_new_game_description
import ovh.verbois.retrohub.resources.settings_new_game_text
import ovh.verbois.retrohub.resources.settings_new_game_title
import ovh.verbois.retrohub.resources.settings_page_mods
import ovh.verbois.retrohub.resources.settings_page_parental
import ovh.verbois.retrohub.resources.settings_play
import ovh.verbois.retrohub.resources.settings_protect_game
import ovh.verbois.retrohub.resources.settings_restore
import ovh.verbois.retrohub.resources.settings_restore_failed
import ovh.verbois.retrohub.resources.settings_restore_offline
import ovh.verbois.retrohub.resources.settings_restore_text
import ovh.verbois.retrohub.resources.settings_restore_title
import ovh.verbois.retrohub.resources.settings_restored
import ovh.verbois.retrohub.resources.settings_save
import ovh.verbois.retrohub.resources.settings_save_auto
import ovh.verbois.retrohub.resources.settings_save_game
import ovh.verbois.retrohub.resources.settings_save_last_played
import ovh.verbois.retrohub.resources.settings_save_slot
import ovh.verbois.retrohub.resources.settings_save_version
import ovh.verbois.retrohub.resources.settings_saves
import ovh.verbois.retrohub.resources.settings_saves_none
import ovh.verbois.retrohub.resources.settings_section_image
import ovh.verbois.retrohub.resources.settings_update_game
import ovh.verbois.retrohub.resources.settings_update_game_description
import ovh.verbois.retrohub.resources.settings_version
import ovh.verbois.retrohub.resources.settings_version_current
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.ChoiceRow
import ovh.verbois.retrohub.ui.components.ConfirmDialog
import ovh.verbois.retrohub.ui.components.DialogField
import ovh.verbois.retrohub.ui.components.FilterChip
import ovh.verbois.retrohub.ui.components.FormDialog
import ovh.verbois.retrohub.ui.components.GlassButton
import ovh.verbois.retrohub.ui.components.GroupDivider
import ovh.verbois.retrohub.ui.components.NavigationRow
import ovh.verbois.retrohub.ui.components.SectionLabel
import ovh.verbois.retrohub.ui.components.SettingRow
import ovh.verbois.retrohub.ui.components.SettingsGroup
import ovh.verbois.retrohub.ui.components.SwitchRow
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.theme.Palette

/** Cheat codes, save history and protection of a game. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun GameOptionsPage(controller: UiController, gameId: String) {
    val container = controller.container
    val games by container.library.games.collectAsState()
    val settings by container.settings.settings.collectAsState()
    val game = games.firstOrNull { it.id == gameId } ?: return
    SettingsColumns(primary = {
        SettingsGroup {
            NavigationRow(
                stringResource(Res.string.nav_settings_game_settings),
                Lucide.SlidersHorizontal,
                { controller.nav.go(ovh.verbois.retrohub.ui.nav.Route.Settings(ovh.verbois.retrohub.ui.nav.SettingsPage.GAME_SETTINGS, game.id)) },
                value = stringResource(if (settings.gameSettings[game.id] != null) Res.string.settings_game_custom else Res.string.settings_like_console),
            )
        }
        if (game.console == "3ds") {
            SettingsGroup {
                SettingRow(
                    stringResource(Res.string.settings_page_mods),
                    subtitle = stringResource(Res.string.settings_game_mods_description),
                    icon = Lucide.Layers,
                    onClick = {
                        controller.nav.go(ovh.verbois.retrohub.ui.nav.Route.Settings(ovh.verbois.retrohub.ui.nav.SettingsPage.MODS, game.id))
                    },
                )
            }
        }
        SectionLabel(stringResource(Res.string.settings_section_image))
        SettingsGroup {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Lucide.RotateCw, null, Modifier.size(20.dp), tint = Palette.Text)
                    Text(stringResource(Res.string.settings_game_rotation), style = MaterialTheme.typography.titleMedium)
                }
                Text(stringResource(Res.string.settings_game_rotation_description), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                val current = settings.gameRotations[game.playGameId] ?: GameRotation.NORMAL
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GameRotation.entries.forEach { rotation ->
                        val spoken = stringResource(Res.string.settings_game_rotation_spoken, rotation.label)
                        FilterChip(
                            rotation.label,
                            rotation == current,
                            {
                                container.settings.update { it.copy(gameRotations = it.gameRotations + (game.playGameId to rotation)) }
                            },
                            Modifier.semantics {
                                selected = rotation == current
                                contentDescription = spoken
                            },
                        )
                    }
                }
            }
        }
        SectionLabel(stringResource(Res.string.settings_cheats))
        CheatList(controller, game.playGameId)
        if (settings.pinHash.isNotEmpty()) {
            SectionLabel(stringResource(Res.string.settings_page_parental))
            SettingsGroup {
                SwitchRow(stringResource(Res.string.settings_protect_game), game.playGameId in settings.lockedGames, { v ->
                    container.settings.update { it.copy(lockedGames = if (v) it.lockedGames + game.playGameId else it.lockedGames - game.playGameId) }
                }, stringResource(Res.string.settings_ask_code), Lucide.Lock)
            }
        }
    }, secondary = {
        SectionLabel(stringResource(Res.string.settings_saves))
        SaveHistory(controller, game.playGameId, game.console)
        GamePhoneActions(controller, game)
    })
}

/** The cheat codes of a game: a switch per code, edit, add. Shared by the game options and the console game page. */
@Composable
internal fun CheatList(controller: UiController, playGameId: String) {
    val container = controller.container
    val scope = rememberCoroutineScope()
    var cheats by remember { mutableStateOf<List<Cheat>>(emptyList()) }
    var editing by remember { mutableStateOf<Int?>(null) }
    val enterCode = stringResource(Res.string.settings_cheat_enter_code)
    LaunchedEffect(playGameId) { cheats = container.cheats.get(playGameId) }
    val save = { list: List<Cheat> ->
        cheats = list
        scope.launch { container.cheats.put(playGameId, list) }
    }
    SettingsGroup {
        cheats.forEachIndexed { index, cheat ->
            if (index > 0) GroupDivider()
            SwitchRow(cheat.name.ifBlank { stringResource(Res.string.settings_cheat_default_name, index + 1) }, cheat.enabled, { v ->
                save(cheats.mapIndexed { i, c -> if (i == index) c.copy(enabled = v) else c })
            }, cheat.code.lines().first() + if (cheat.code.lines().size > 1) " …" else "")
            SettingRow(
                stringResource(Res.string.settings_cheat_edit),
                subtitle = stringResource(Res.string.settings_cheat_edit_description),
                icon = Lucide.Pencil,
                onClick = { editing = index },
            )
        }
        if (cheats.isNotEmpty()) GroupDivider()
        SettingRow(
            stringResource(Res.string.settings_cheat_add),
            subtitle = stringResource(Res.string.settings_cheat_add_description),
            icon = Lucide.Plus,
            onClick = { editing = -1 },
        )
    }

    editing?.let { index ->
        val current = cheats.getOrNull(index)
        var deleting by remember { mutableStateOf(false) }
        if (deleting) {
            ConfirmDialog(stringResource(Res.string.settings_cheat_delete_title), current?.name ?: "", stringResource(Res.string.settings_delete), onConfirm = {
                save(cheats.filterIndexed { i, _ -> i != index })
                editing = null
            }, onDismiss = { deleting = false }, destructive = true)
        } else {
            FormDialog(
                stringResource(if (current == null) Res.string.settings_cheat_new else Res.string.settings_cheat_edit_title),
                if (current != null) stringResource(Res.string.settings_cheat_delete_hint) else null,
                listOf(
                    DialogField(stringResource(Res.string.settings_cheat_name), initial = current?.name.orEmpty()),
                    DialogField(stringResource(Res.string.settings_cheat_code), initial = current?.code.orEmpty(), singleLine = false),
                ),
                stringResource(Res.string.settings_save),
                onConfirm = { (name, code) ->
                    val clean = code.trim()
                    when {
                        clean.isEmpty() && current != null -> {
                            deleting = true
                            null
                        }

                        clean.isEmpty() -> enterCode

                        else -> {
                            val cheat = Cheat(name.trim(), clean, current?.enabled ?: true)
                            save(if (current == null) cheats + cheat else cheats.mapIndexed { i, c -> if (i == index) cheat else c })
                            editing = null
                            null
                        }
                    }
                },
                onDismiss = { editing = null },
            )
        }
    }
}

@Composable
internal fun SaveHistory(controller: UiController, playGameId: String, console: String) {
    val container = controller.container
    val scope = rememberCoroutineScope()
    var saves by remember { mutableStateOf<List<LocalSave>>(emptyList()) }
    val versions = remember { mutableStateMapOf<String, List<RemoteSave>>() }
    var restoring by remember { mutableStateOf<RemoteSave?>(null) }
    var refresh by remember { mutableStateOf(0) }
    val historyOffline = stringResource(Res.string.settings_history_offline)
    val historyUnavailable = stringResource(Res.string.settings_history_unavailable)
    val restoredMessage = stringResource(Res.string.settings_restored)
    val restoreOffline = stringResource(Res.string.settings_restore_offline)
    val restoreFailed = stringResource(Res.string.settings_restore_failed)
    LaunchedEffect(playGameId, refresh) { saves = container.saveStore.forGame(playGameId).sortedWith(compareBy({ it.kind }, { it.slot })) }
    if (saves.isEmpty()) {
        SettingsGroup { SettingRow(stringResource(Res.string.settings_saves_none), icon = Lucide.History) }
        return
    }
    SettingsGroup {
        saves.forEachIndexed { index, save ->
            if (index > 0) GroupDivider()
            val key = "${save.kind}-${save.slot}"
            val label =
                when {
                    save.kind == "sram" -> stringResource(Res.string.settings_save_game)
                    save.slot == 0 -> stringResource(Res.string.settings_save_auto)
                    else -> stringResource(Res.string.settings_save_slot, save.slot)
                }
            SettingRow(
                label,
                subtitle = parseInstant(save.localPlayedAt)?.let { stringResource(Res.string.settings_save_last_played, formatDate(it)) }
                    ?: stringResource(Res.string.settings_save_version, save.baseRevision),
                icon = Lucide.History,
                onClick = {
                    if (versions.containsKey(key)) {
                        versions.remove(key)
                    } else {
                        scope.launch {
                            try {
                                versions[key] = container.api.saveVersions(playGameId, save.kind, save.slot).sortedByDescending { it.revision }
                            } catch (error: ApiException.Offline) {
                                controller.show(historyOffline)
                            } catch (error: ApiException) {
                                controller.show(error.message ?: historyUnavailable)
                            }
                        }
                    }
                },
            ) { androidx.compose.material3.Icon(if (versions.containsKey(key)) Lucide.ChevronUp else Lucide.ChevronDown, null, tint = Palette.TextDim) }
            versions[key]?.forEach { version ->
                val current = version.revision == save.baseRevision
                SettingRow(
                    stringResource(if (current) Res.string.settings_version_current else Res.string.settings_version, version.revision),
                    subtitle =
                    listOfNotNull(
                        parseInstant(version.playedAt ?: version.createdAt)?.let { formatDate(it) },
                        version.device?.name,
                    ).joinToString(" · "),
                    onClick = if (current) null else ({ restoring = version }),
                ) { if (!current) Text(stringResource(Res.string.settings_restore), style = MaterialTheme.typography.labelMedium, color = Palette.Accent) }
            }
        }
    }
    restoring?.let { version ->
        ConfirmDialog(
            stringResource(Res.string.settings_restore_title, version.revision),
            stringResource(Res.string.settings_restore_text),
            stringResource(Res.string.settings_restore),
            onConfirm = {
                restoring = null
                scope.launch {
                    try {
                        container.saveSync.restore(playGameId, console, version, container.library.saveEpoch())
                        controller.show(restoredMessage)
                        versions.clear()
                        refresh++
                        container.sync.refreshCounts()
                    } catch (error: ApiException.Offline) {
                        controller.show(restoreOffline)
                    } catch (error: ApiException) {
                        controller.show(error.message ?: restoreFailed)
                    }
                }
            },
            onDismiss = { restoring = null },
        )
    }
}

/** What the game page used to offer: update, new game, conflict, deletion. */
@Composable
private fun GamePhoneActions(controller: UiController, game: ovh.verbois.retrohub.library.Game) {
    val container = controller.container
    val scope = rememberCoroutineScope()
    val downloads by container.downloads.states.collectAsState()
    val running = downloads[game.playGameId] is ovh.verbois.retrohub.library.DownloadState.Running
    var conflict by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmFresh by remember { mutableStateOf(false) }
    LaunchedEffect(game.playGameId) { conflict = container.saveStore.forGame(game.playGameId).any { it.inConflict } }
    if (!game.downloaded && !running && !conflict) return
    SectionLabel(stringResource(Res.string.settings_game_storage))
    SettingsGroup {
        var first = true
        val divider = @Composable {
            if (!first) GroupDivider()
            first = false
        }
        if (conflict) {
            divider()
            SettingRow(stringResource(Res.string.settings_choose_save), icon = Lucide.CloudAlert, onClick = {
                controller.nav.go(ovh.verbois.retrohub.ui.nav.Route.Conflict(game.playGameId))
            })
        }
        if (running) {
            divider()
            SettingRow(
                stringResource(
                    Res.string.settings_cancel_download,
                ),
                subtitle = stringResource(Res.string.settings_cancel_download_description),
                icon = Lucide.X,
                onClick = {
                    container.downloads.cancel(game.playGameId)
                },
            )
        } else if (game.updateAvailable) {
            divider()
            SettingRow(
                stringResource(
                    Res.string.settings_update_game,
                ),
                subtitle = stringResource(Res.string.settings_update_game_description),
                icon = Lucide.Download,
                onClick = {
                    controller.requestDownload(game)
                },
            )
        }
        if (game.downloaded) {
            divider()
            SettingRow(
                stringResource(Res.string.settings_new_game),
                subtitle = stringResource(Res.string.settings_new_game_description),
                icon = Lucide.RotateCcw,
                onClick = { confirmFresh = true },
            )
            divider()
            SettingRow(
                stringResource(Res.string.settings_delete_from_phone),
                subtitle = stringResource(Res.string.settings_delete_from_phone_description),
                icon = Lucide.Trash2,
                tint = Palette.Danger,
                onClick = { confirmDelete = true },
            )
        }
    }
    if (confirmFresh) {
        ConfirmDialog(
            stringResource(
                Res.string.settings_new_game_title,
            ),
            stringResource(Res.string.settings_new_game_text),
            stringResource(Res.string.settings_play),
            onConfirm = {
                confirmFresh = false
                controller.play(game, fresh = true)
            },
            onDismiss = { confirmFresh = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            stringResource(
                Res.string.settings_delete_from_phone_title,
            ),
            stringResource(Res.string.settings_delete_from_phone_text),
            stringResource(Res.string.settings_delete),
            onConfirm = {
                confirmDelete = false
                scope.launch {
                    container.downloads.delete(game.playGameId)
                    controller.nav.back()
                }
            },
            onDismiss = { confirmDelete = false },
            destructive = true,
        )
    }
}
