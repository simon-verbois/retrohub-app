package ovh.verbois.retrohub.ui.mobile.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.account.Account
import ovh.verbois.retrohub.core.formatPlayTime
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.AutoFocus
import ovh.verbois.retrohub.ui.components.GlassPanel
import ovh.verbois.retrohub.ui.components.GroupDivider
import ovh.verbois.retrohub.ui.components.NavigationRow
import ovh.verbois.retrohub.ui.components.PageHeader
import ovh.verbois.retrohub.ui.components.ProfileAvatar
import ovh.verbois.retrohub.ui.components.SectionLabel
import ovh.verbois.retrohub.ui.components.SettingRow
import ovh.verbois.retrohub.ui.components.SettingsGroup
import ovh.verbois.retrohub.ui.components.controllerDialog
import ovh.verbois.retrohub.ui.components.controllerVerticalScroll
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.nav.SettingsPage
import ovh.verbois.retrohub.ui.shell.profileStatus
import ovh.verbois.retrohub.ui.theme.Palette

private const val TOP_GAMES = 5
private const val SAVE_GAMES = 5

/** Portrait: the profile page that the avatar opens over the current screen. */
@Composable
fun ProfileOverlay(controller: UiController, account: Account) {
    val settings by controller.container.settings.settings.collectAsState()
    val reduced = settings.reduceMotion || controller.container.platform.reducedMotion
    AnimatedVisibility(
        controller.menuOpen,
        Modifier.fillMaxSize(),
        enter = fadeIn(tween(if (reduced) 0 else 160)) + slideInVertically(tween(if (reduced) 0 else 220)) { it / 10 },
        exit = fadeOut(tween(if (reduced) 0 else 120)) + slideOutVertically(tween(if (reduced) 0 else 160)) { it / 10 },
    ) {
        ProfilePage(controller, account)
    }
}

@Composable
private fun ProfilePage(controller: UiController, account: Account) {
    val first = remember { FocusRequester() }
    val close = { controller.menuOpen = false }
    val open = { page: SettingsPage, console: String? ->
        close()
        controller.nav.go(Route.Settings(page, console))
    }
    val games by controller.container.library.games.collectAsState()
    val sync by controller.container.sync.status.collectAsState()
    val online by controller.container.platform.online.collectAsState()
    val (_, tint, status) = profileStatus(sync, online)

    val played = remember(games) { games.filter { it.remote.playedSeconds > 0 }.sortedByDescending { it.remote.playedSeconds } }
    val totalSeconds = remember(played) { played.sumOf { it.remote.playedSeconds } }
    val withSaves = remember(games) {
        games.filter { game -> game.remote.saves.isNotEmpty() || game.remote.saveContexts.any { it.saves > 0 } }
            .sortedByDescending { it.lastPlayed }
    }

    Column(
        Modifier.fillMaxSize().testTag("profile-menu").background(Palette.Deep).windowInsetsPadding(WindowInsets.safeDrawing)
            // The page covers the screen: taps must not reach what is underneath.
            .pointerInput(Unit) { detectTapGestures { } }
            .focusGroup().controllerDialog(close, dismissOnStart = true),
    ) {
        PageHeader(stringResource(Res.string.nav_section_user), close, backModifier = Modifier.focusRequester(first).testTag("profile-back"))
        Column(
            Modifier.weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 860.dp).fillMaxWidth()
                .controllerVerticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 56.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassPanel(Modifier.fillMaxWidth().testTag("profile-account")) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box {
                        ProfileAvatar(account.username, account.server, account.avatar, Modifier.size(64.dp), showBackground = true)
                        Box(
                            Modifier.align(Alignment.BottomEnd).size(16.dp).clip(CircleShape).background(tint)
                                .border(2.dp, Palette.Deep, CircleShape).testTag("profile-status"),
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(account.username, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${account.deviceName} · ${account.server.removePrefix("https://")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.TextDim,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(status, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            SectionLabel(stringResource(Res.string.mobile_profile_playtime))
            SettingsGroup(Modifier.testTag("profile-playtime")) {
                SettingRow(
                    stringResource(Res.string.mobile_profile_total),
                    icon = Lucide.Clock,
                    value = if (totalSeconds > 0) formatPlayTime(totalSeconds) else stringResource(Res.string.mobile_profile_no_game),
                )
                if (played.isNotEmpty()) {
                    GroupDivider()
                    SettingRow(stringResource(Res.string.mobile_profile_games_played), icon = Lucide.Gamepad2, value = played.size.toString())
                }
                played.take(TOP_GAMES).forEach { game ->
                    GroupDivider()
                    NavigationRow(
                        game.title,
                        Lucide.Play,
                        {
                            close()
                            controller.showGame(game.id)
                        },
                        value = formatPlayTime(game.remote.playedSeconds),
                    )
                }
            }

            SectionLabel(stringResource(Res.string.mobile_profile_saves))
            SettingsGroup(Modifier.testTag("profile-saves")) {
                NavigationRow(
                    stringResource(Res.string.nav_settings_sync),
                    if (sync.upToDate) Lucide.CloudCheck else Lucide.Cloud,
                    { open(SettingsPage.SYNC, null) },
                    value = status,
                )
                if (sync.conflicts > 0) {
                    GroupDivider()
                    NavigationRow(
                        pluralStringResource(Res.plurals.mobile_profile_conflicts, sync.conflicts, sync.conflicts),
                        Lucide.TriangleAlert,
                        {
                            close()
                            controller.reviewSaveConflicts()
                        },
                    )
                }
                if (sync.pendingSaves > 0) {
                    GroupDivider()
                    SettingRow(stringResource(Res.string.mobile_profile_pending), icon = Lucide.Save, value = sync.pendingSaves.toString())
                }
                withSaves.take(SAVE_GAMES).forEach { game ->
                    GroupDivider()
                    NavigationRow(game.title, Lucide.Save, { open(SettingsPage.GAME, game.id) })
                }
            }

            SectionLabel(stringResource(Res.string.mobile_profile_account))
            SettingsGroup {
                NavigationRow(stringResource(Res.string.mobile_profile_my_account), Lucide.UserRound, { open(SettingsPage.ACCOUNT, null) })
                GroupDivider()
                NavigationRow(stringResource(Res.string.nav_settings_security), Lucide.Shield, { open(SettingsPage.SECURITY, null) })
                GroupDivider()
                NavigationRow(stringResource(Res.string.nav_settings_root), Lucide.Settings, { open(SettingsPage.ROOT, null) })
                GroupDivider()
                NavigationRow(stringResource(Res.string.nav_settings_consoles), Lucide.Layers, { open(SettingsPage.CONSOLES, null) })
                GroupDivider()
                NavigationRow(stringResource(Res.string.mobile_profile_storage), Lucide.HardDrive, { open(SettingsPage.STORAGE, null) })
            }
        }
    }
    AutoFocus(first)
}
