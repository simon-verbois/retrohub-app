package ovh.verbois.retrohub.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.account.AuthState
import ovh.verbois.retrohub.api.AccountSecurity
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.api.DeviceItem
import ovh.verbois.retrohub.api.FEATURE_ACCOUNT_AVATARS
import ovh.verbois.retrohub.api.PairingCode
import ovh.verbois.retrohub.api.PasswordChange
import ovh.verbois.retrohub.core.formatRelative
import ovh.verbois.retrohub.core.parseInstant
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.settings_account_device
import ovh.verbois.retrohub.resources.settings_account_device_name
import ovh.verbois.retrohub.resources.settings_account_device_rename
import ovh.verbois.retrohub.resources.settings_account_emulators
import ovh.verbois.retrohub.resources.settings_account_emulators_description
import ovh.verbois.retrohub.resources.settings_account_game_preferences
import ovh.verbois.retrohub.resources.settings_account_photo
import ovh.verbois.retrohub.resources.settings_account_photo_description
import ovh.verbois.retrohub.resources.settings_account_rename_confirm
import ovh.verbois.retrohub.resources.settings_account_rename_field
import ovh.verbois.retrohub.resources.settings_account_rename_invalid
import ovh.verbois.retrohub.resources.settings_account_rename_refused
import ovh.verbois.retrohub.resources.settings_account_rename_title
import ovh.verbois.retrohub.resources.settings_account_server
import ovh.verbois.retrohub.resources.settings_account_sign_out
import ovh.verbois.retrohub.resources.settings_account_sign_out_description
import ovh.verbois.retrohub.resources.settings_account_sign_out_text
import ovh.verbois.retrohub.resources.settings_account_sign_out_title
import ovh.verbois.retrohub.resources.settings_account_username
import ovh.verbois.retrohub.resources.settings_close
import ovh.verbois.retrohub.resources.settings_never
import ovh.verbois.retrohub.resources.settings_offline_action
import ovh.verbois.retrohub.resources.settings_pairing_text
import ovh.verbois.retrohub.resources.settings_pairing_title
import ovh.verbois.retrohub.resources.settings_pairing_valid_until
import ovh.verbois.retrohub.resources.settings_retry
import ovh.verbois.retrohub.resources.settings_security_browser
import ovh.verbois.retrohub.resources.settings_security_change
import ovh.verbois.retrohub.resources.settings_security_change_password
import ovh.verbois.retrohub.resources.settings_security_change_password_description
import ovh.verbois.retrohub.resources.settings_security_change_password_text
import ovh.verbois.retrohub.resources.settings_security_close
import ovh.verbois.retrohub.resources.settings_security_code_failed
import ovh.verbois.retrohub.resources.settings_security_confirm_password
import ovh.verbois.retrohub.resources.settings_security_current_password
import ovh.verbois.retrohub.resources.settings_security_device_current
import ovh.verbois.retrohub.resources.settings_security_devices
import ovh.verbois.retrohub.resources.settings_security_link_device
import ovh.verbois.retrohub.resources.settings_security_link_device_description
import ovh.verbois.retrohub.resources.settings_security_new_password
import ovh.verbois.retrohub.resources.settings_security_offline
import ovh.verbois.retrohub.resources.settings_security_opened
import ovh.verbois.retrohub.resources.settings_security_password_changed
import ovh.verbois.retrohub.resources.settings_security_password_mismatch
import ovh.verbois.retrohub.resources.settings_security_password_short
import ovh.verbois.retrohub.resources.settings_security_password_wrong
import ovh.verbois.retrohub.resources.settings_security_platform_ios
import ovh.verbois.retrohub.resources.settings_security_remove
import ovh.verbois.retrohub.resources.settings_security_remove_text
import ovh.verbois.retrohub.resources.settings_security_remove_title
import ovh.verbois.retrohub.resources.settings_security_seen
import ovh.verbois.retrohub.resources.settings_security_session_closed
import ovh.verbois.retrohub.resources.settings_security_session_current
import ovh.verbois.retrohub.resources.settings_security_sessions
import ovh.verbois.retrohub.resources.settings_security_unreachable
import ovh.verbois.retrohub.resources.settings_sync_auto
import ovh.verbois.retrohub.resources.settings_sync_auto_description
import ovh.verbois.retrohub.resources.settings_sync_automatic
import ovh.verbois.retrohub.resources.settings_sync_background
import ovh.verbois.retrohub.resources.settings_sync_background_description
import ovh.verbois.retrohub.resources.settings_sync_conflict_alerts
import ovh.verbois.retrohub.resources.settings_sync_conflict_alerts_description
import ovh.verbois.retrohub.resources.settings_sync_conflicts
import ovh.verbois.retrohub.resources.settings_sync_done
import ovh.verbois.retrohub.resources.settings_sync_every_hours
import ovh.verbois.retrohub.resources.settings_sync_history_note
import ovh.verbois.retrohub.resources.settings_sync_hourly
import ovh.verbois.retrohub.resources.settings_sync_last
import ovh.verbois.retrohub.resources.settings_sync_maintenance
import ovh.verbois.retrohub.resources.settings_sync_now
import ovh.verbois.retrohub.resources.settings_sync_now_description
import ovh.verbois.retrohub.resources.settings_sync_offline
import ovh.verbois.retrohub.resources.settings_sync_pending_saves
import ovh.verbois.retrohub.resources.settings_sync_pending_sessions
import ovh.verbois.retrohub.resources.settings_sync_status
import ovh.verbois.retrohub.resources.settings_sync_syncing
import ovh.verbois.retrohub.sync.SyncPhase
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.ChoiceRow
import ovh.verbois.retrohub.ui.components.ConfirmDialog
import ovh.verbois.retrohub.ui.components.DialogField
import ovh.verbois.retrohub.ui.components.FormDialog
import ovh.verbois.retrohub.ui.components.GlassButton
import ovh.verbois.retrohub.ui.components.GroupDivider
import ovh.verbois.retrohub.ui.components.MessageBanner
import ovh.verbois.retrohub.ui.components.NavigationRow
import ovh.verbois.retrohub.ui.components.ProfileAvatar
import ovh.verbois.retrohub.ui.components.SectionLabel
import ovh.verbois.retrohub.ui.components.SettingRow
import ovh.verbois.retrohub.ui.components.SettingsGroup
import ovh.verbois.retrohub.ui.components.SliderRow
import ovh.verbois.retrohub.ui.components.SwitchRow
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.nav.SettingsPage
import ovh.verbois.retrohub.ui.theme.Palette

/** Server feature that allows renaming a device (docs/server-requests.md). */
const val FEATURE_DEVICE_RENAME = "device_rename"

@Composable
internal fun AccountPage(controller: UiController) {
    val container = controller.container
    val auth by container.account.auth.collectAsState()
    val account = (auth as? AuthState.SignedIn)?.account
    val settings by container.settings.settings.collectAsState()
    val status by container.serverStatus.collectAsState()
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var choosingAvatar by remember(account?.server, account?.userId) { mutableStateOf(false) }
    val canRename = status?.features?.contains(FEATURE_DEVICE_RENAME) == true
    val canChooseAvatar = status?.features?.contains(FEATURE_ACCOUNT_AVATARS) == true
    val invalidName = stringResource(Res.string.settings_account_rename_invalid)
    val refusedName = stringResource(Res.string.settings_account_rename_refused)
    val offline = stringResource(Res.string.settings_offline_action)
    LaunchedEffect(canChooseAvatar, account?.server, account?.userId) {
        try {
            container.account.refreshAvatar(canChooseAvatar)
        } catch (_: ApiException) { /* Keep the cached avatar; editing can be retried. */ }
    }
    SettingsGroup {
        SettingRow(
            stringResource(Res.string.settings_account_server),
            subtitle = account?.let { "${it.serverName} ${it.serverVersion}".trim() + " · " + it.server.removePrefix("https://") },
            icon = Lucide.Server,
        )
        GroupDivider()
        SettingRow(stringResource(Res.string.settings_account_username), subtitle = account?.username, icon = Lucide.User)
    }
    SettingsGroup {
        if (canChooseAvatar && account != null) {
            SettingRow(
                stringResource(Res.string.settings_account_photo),
                subtitle = stringResource(Res.string.settings_account_photo_description),
                icon = Lucide.Image,
                onClick = { choosingAvatar = true },
            ) {
                ProfileAvatar(account.username, account.server, account.avatar, Modifier.size(40.dp))
            }
            GroupDivider()
        }
        SettingRow(
            stringResource(Res.string.settings_account_device),
            subtitle = stringResource(if (canRename) Res.string.settings_account_device_rename else Res.string.settings_account_device_name),
            value = account?.deviceName,
            icon = Lucide.Smartphone,
            onClick = if (canRename) ({ renaming = true }) else null,
        ) { if (canRename) androidx.compose.material3.Icon(Lucide.Pencil, null, tint = Palette.TextDim) }
        GroupDivider()
        SettingRow(
            stringResource(Res.string.settings_account_sign_out),
            subtitle = stringResource(Res.string.settings_account_sign_out_description),
            icon = Lucide.LogOut,
            onClick = { confirm = true },
        )
    }
    SectionLabel(stringResource(Res.string.settings_account_game_preferences))
    SettingsGroup {
        NavigationRow(
            stringResource(Res.string.settings_account_emulators),
            Lucide.Cpu,
            { controller.nav.go(Route.Settings(SettingsPage.CONSOLES)) },
            subtitle = stringResource(Res.string.settings_account_emulators_description),
        )
    }
    if (choosingAvatar && account != null) {
        AccountAvatarDialog(controller, account, onDismiss = { choosingAvatar = false })
    }
    if (renaming) {
        FormDialog(
            stringResource(Res.string.settings_account_rename_title),
            null,
            listOf(DialogField(stringResource(Res.string.settings_account_rename_field), initial = account?.deviceName.orEmpty())),
            stringResource(Res.string.settings_account_rename_confirm),
            onConfirm = { (name) ->
                val clean = name.trim()
                if (clean.isEmpty() || clean.length > 64) {
                    invalidName
                } else {
                    try {
                        container.api.renameDevice(account?.deviceId.orEmpty(), clean)
                        container.account.renamed(clean)
                        renaming = false
                        null
                    } catch (error: ApiException.Offline) {
                        offline
                    } catch (error: ApiException) {
                        error.message ?: refusedName
                    }
                }
            },
            onDismiss = { renaming = false },
        )
    }
    if (confirm) {
        ConfirmDialog(
            stringResource(Res.string.settings_account_sign_out_title),
            stringResource(Res.string.settings_account_sign_out_text),
            stringResource(Res.string.settings_account_sign_out),
            onConfirm = {
                confirm = false
                scope.launch { container.account.signOut() }
            },
            onDismiss = { confirm = false },
            destructive = true,
        )
    }
}

@Composable
internal fun SecurityPage(controller: UiController) {
    val container = controller.container
    val scope = rememberCoroutineScope()
    var security by remember { mutableStateOf<AccountSecurity?>(null) }
    var devices by remember { mutableStateOf<List<DeviceItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var changingPassword by remember { mutableStateOf(false) }
    var pairing by remember { mutableStateOf<PairingCode?>(null) }
    var revokeDevice by remember { mutableStateOf<DeviceItem?>(null) }
    val offlineInfo = stringResource(Res.string.settings_security_offline)
    val unreachable = stringResource(Res.string.settings_security_unreachable)
    val offline = stringResource(Res.string.settings_offline_action)
    val passwordTooShort = stringResource(Res.string.settings_security_password_short)
    val passwordMismatch = stringResource(Res.string.settings_security_password_mismatch)
    val passwordWrong = stringResource(Res.string.settings_security_password_wrong)
    val passwordChanged = stringResource(Res.string.settings_security_password_changed)
    val sessionClosed = stringResource(Res.string.settings_security_session_closed)
    val codeFailed = stringResource(Res.string.settings_security_code_failed)
    LaunchedEffect(refresh) {
        error = null
        try {
            security = container.api.security()
            devices = container.api.devices()
        } catch (failure: ApiException.Offline) {
            error = offlineInfo
        } catch (failure: ApiException) {
            error = failure.message ?: unreachable
        }
    }
    error?.let { MessageBanner(it) { GlassButton(stringResource(Res.string.settings_retry), { refresh++ }, height = 40.dp) } }
    SettingsGroup {
        if (security?.localPassword != false) {
            SettingRow(
                stringResource(Res.string.settings_security_change_password),
                subtitle = stringResource(Res.string.settings_security_change_password_description),
                icon = Lucide.KeyRound,
                onClick = { changingPassword = true },
            )
            GroupDivider()
        }
        SettingRow(
            stringResource(Res.string.settings_security_link_device),
            subtitle = stringResource(Res.string.settings_security_link_device_description),
            icon = Lucide.Link,
            onClick = {
                scope.launch {
                    try {
                        pairing = container.api.createPairingCode()
                    } catch (failure: ApiException.Offline) {
                        controller.show(offline)
                    } catch (failure: ApiException) {
                        controller.show(failure.message ?: codeFailed)
                    }
                }
            },
        )
    }
    devices?.let { list ->
        SectionLabel(stringResource(Res.string.settings_security_devices))
        SettingsGroup {
            list.forEachIndexed { index, device ->
                if (index > 0) GroupDivider()
                val seen = parseInstant(device.lastSeenAt)?.let {
                    stringResource(Res.string.settings_security_seen, formatRelative(it).replaceFirstChar { c -> c.lowercase() })
                }
                SettingRow(
                    if (device.current) stringResource(Res.string.settings_security_device_current, device.name) else device.name,
                    subtitle = listOfNotNull(platformLabel(device.platform), seen).joinToString(" · "),
                    icon = if (device.platform == "android" || device.platform == "ios") Lucide.Smartphone else Lucide.Monitor,
                    onClick = if (device.current) null else ({ revokeDevice = device }),
                ) {
                    if (!device.current) {
                        Text(stringResource(Res.string.settings_security_remove), style = MaterialTheme.typography.labelMedium, color = Palette.Danger)
                    }
                }
            }
        }
    }
    security?.let { info ->
        if (info.sessions.isNotEmpty()) {
            SectionLabel(stringResource(Res.string.settings_security_sessions))
            SettingsGroup {
                info.sessions.forEachIndexed { index, session ->
                    if (index > 0) GroupDivider()
                    val browser = session.device.ifBlank { stringResource(Res.string.settings_security_browser) }
                    SettingRow(
                        if (session.current) stringResource(Res.string.settings_security_session_current, browser) else browser,
                        subtitle = parseInstant(session.createdAt)?.let {
                            stringResource(Res.string.settings_security_opened, formatRelative(it).replaceFirstChar { c -> c.lowercase() })
                        },
                        icon = Lucide.Globe,
                        onClick =
                        if (session.current) {
                            null
                        } else {
                            {
                                scope.launch {
                                    try {
                                        container.api.revokeSession(session.id)
                                        controller.show(sessionClosed)
                                        refresh++
                                    } catch (failure: ApiException) {
                                        controller.show(failure.message ?: offline)
                                    }
                                }
                            }
                        },
                    ) {
                        if (!session.current) {
                            Text(stringResource(Res.string.settings_security_close), style = MaterialTheme.typography.labelMedium, color = Palette.Danger)
                        }
                    }
                }
            }
        }
    }
    if (changingPassword) {
        FormDialog(
            stringResource(Res.string.settings_security_change_password),
            stringResource(Res.string.settings_security_change_password_text),
            listOf(
                DialogField(stringResource(Res.string.settings_security_current_password), secret = true),
                DialogField(stringResource(Res.string.settings_security_new_password), secret = true),
                DialogField(stringResource(Res.string.settings_security_confirm_password), secret = true),
            ),
            stringResource(Res.string.settings_security_change),
            onConfirm = { (current, new, again) ->
                when {
                    new.length < 8 -> passwordTooShort

                    new != again -> passwordMismatch

                    else ->
                        try {
                            container.api.changePassword(PasswordChange(current, new))
                            changingPassword = false
                            controller.show(passwordChanged)
                            refresh++
                            null
                        } catch (failure: ApiException.Offline) {
                            offline
                        } catch (failure: ApiException) {
                            failure.message ?: passwordWrong
                        }
                }
            },
            onDismiss = { changingPassword = false },
        )
    }
    pairing?.let { code -> PairingDialog(code) { pairing = null } }
    revokeDevice?.let { device ->
        ConfirmDialog(
            stringResource(Res.string.settings_security_remove_title, device.name),
            stringResource(Res.string.settings_security_remove_text),
            stringResource(Res.string.settings_security_remove),
            onConfirm = {
                revokeDevice = null
                scope.launch {
                    try {
                        container.api.revokeDevice(device.id)
                        refresh++
                    } catch (failure: ApiException) {
                        controller.show(failure.message ?: offline)
                    }
                }
            },
            onDismiss = { revokeDevice = null },
            destructive = true,
        )
    }
}

@Composable
private fun platformLabel(platform: String): String? = when (platform) {
    "android" -> "Android"
    "ios" -> stringResource(Res.string.settings_security_platform_ios)
    "web" -> stringResource(Res.string.settings_security_browser)
    "" -> null
    else -> platform
}

@Composable
private fun PairingDialog(code: PairingCode, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    ovh.verbois.retrohub.ui.components.ModalPanel(
        stringResource(Res.string.settings_pairing_title),
        onDismiss,
        initialFocus = first,
        footer = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                GlassButton(stringResource(Res.string.settings_close), onDismiss, Modifier.focusRequester(first))
            }
        },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(Res.string.settings_pairing_text),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextDim,
                textAlign = TextAlign.Center,
            )
            Text(
                code.code,
                Modifier.clip(RoundedCornerShape(16.dp)).background(Palette.Field).padding(horizontal = 24.dp, vertical = 12.dp),
                style = MaterialTheme.typography.displayMedium.copy(letterSpacing = 6.sp),
            )
            parseInstant(code.expiresAt)?.let {
                Text(
                    stringResource(Res.string.settings_pairing_valid_until, ovh.verbois.retrohub.core.formatDate(it)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
internal fun SyncPage(controller: UiController) {
    val container = controller.container
    val repo = container.settings
    val sync by container.sync.status.collectAsState()
    val online by container.platform.online.collectAsState()
    val settings by repo.settings.collectAsState()
    val state =
        when {
            sync.phase == SyncPhase.SYNCING -> stringResource(Res.string.settings_sync_syncing)

            !online -> stringResource(Res.string.settings_sync_offline)

            sync.phase == SyncPhase.MAINTENANCE -> stringResource(Res.string.settings_sync_maintenance)

            sync.conflicts > 0 -> pluralStringResource(Res.plurals.settings_sync_conflicts, sync.conflicts, sync.conflicts)

            sync.pendingSaves > 0 || sync.pendingSessions > 0 ->
                listOfNotNull(
                    sync.pendingSaves.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.settings_sync_pending_saves, it, it) },
                    sync.pendingSessions.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.settings_sync_pending_sessions, it, it) },
                ).joinToString(" · ")

            else -> stringResource(Res.string.settings_sync_done)
        }
    SettingsGroup {
        SettingRow(
            stringResource(Res.string.settings_sync_status),
            subtitle = state,
            icon = if (sync.upToDate) Lucide.CloudCheck else Lucide.Cloud,
        )
        sync.lastSuccess?.let {
            GroupDivider()
            SettingRow(stringResource(Res.string.settings_sync_last), subtitle = formatRelative(it), icon = Lucide.Clock)
        }
    }
    SettingsGroup {
        SettingRow(
            stringResource(Res.string.settings_sync_now),
            subtitle = stringResource(Res.string.settings_sync_now_description),
            icon = Lucide.RefreshCw,
            onClick = { controller.syncNow() },
        )
    }
    SectionLabel(stringResource(Res.string.settings_sync_automatic))
    SettingsGroup {
        SwitchRow(stringResource(Res.string.settings_sync_auto), settings.autoSync, { v ->
            repo.update { it.copy(autoSync = v) }
            container.applyPeriodicSync()
        }, stringResource(Res.string.settings_sync_auto_description), Lucide.Cloud)
        if (settings.autoSync) {
            GroupDivider()
            val never = stringResource(Res.string.settings_never)
            val hourly = stringResource(Res.string.settings_sync_hourly)
            val everyHours = listOf(3, 6, 12, 24).associateWith { stringResource(Res.string.settings_sync_every_hours, it) }
            ChoiceRow(
                stringResource(Res.string.settings_sync_background),
                listOf(0, 1, 3, 6, 12, 24),
                settings.periodicSyncHours,
                {
                    if (it == 0) {
                        never
                    } else if (it == 1) {
                        hourly
                    } else {
                        everyHours.getValue(it)
                    }
                },
                { v ->
                    repo.update { it.copy(periodicSyncHours = v) }
                    container.applyPeriodicSync()
                },
                stringResource(Res.string.settings_sync_background_description),
                Lucide.History,
                recommended = 6,
            )
        }
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_sync_conflict_alerts), settings.conflictNotifications, { v ->
            repo.update { it.copy(conflictNotifications = v) }
        }, stringResource(Res.string.settings_sync_conflict_alerts_description), Lucide.Bell)
    }
    Text(
        stringResource(Res.string.settings_sync_history_note),
        style = MaterialTheme.typography.bodyMedium,
        color = Palette.TextDim,
    )
}
