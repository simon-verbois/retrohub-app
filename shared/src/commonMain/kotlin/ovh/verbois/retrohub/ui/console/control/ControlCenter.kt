package ovh.verbois.retrohub.ui.console.control

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.account.Account
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.api.ServerJob
import ovh.verbois.retrohub.library.DownloadState
import ovh.verbois.retrohub.library.Game
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.AutoFocus
import ovh.verbois.retrohub.ui.components.ConsoleDropdownMenu
import ovh.verbois.retrohub.ui.components.ConsoleMenuItem
import ovh.verbois.retrohub.ui.components.GameArt
import ovh.verbois.retrohub.ui.components.LocalReducedMotion
import ovh.verbois.retrohub.ui.components.LocalScreenActive
import ovh.verbois.retrohub.ui.components.ProfileAvatar
import ovh.verbois.retrohub.ui.components.ProgressLine
import ovh.verbois.retrohub.ui.components.controllerDialog
import ovh.verbois.retrohub.ui.components.focusRoom
import ovh.verbois.retrohub.ui.console.kit.BandMenu
import ovh.verbois.retrohub.ui.console.kit.BandScrim
import ovh.verbois.retrohub.ui.console.kit.ConsoleButton
import ovh.verbois.retrohub.ui.console.kit.ConsoleColors
import ovh.verbois.retrohub.ui.console.kit.FocusSurface
import ovh.verbois.retrohub.ui.console.kit.Hint
import ovh.verbois.retrohub.ui.console.kit.Pad
import ovh.verbois.retrohub.ui.console.kit.ProvideHints
import ovh.verbois.retrohub.ui.console.kit.RoundIcon
import ovh.verbois.retrohub.ui.console.kit.dim
import ovh.verbois.retrohub.ui.home.text
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.nav.SettingsPage
import ovh.verbois.retrohub.ui.shell.profileStatus
import ovh.verbois.retrohub.ui.theme.Palette

/** Icons of the control center, left to right. */
internal enum class ControlItem(private val labelRes: StringResource) {
    HOME(Res.string.console_control_home),
    ACCOUNT(Res.string.console_control_account),
    DOWNLOADS(Res.string.console_control_downloads),
    SETTINGS(Res.string.console_control_settings),
    QUIT(Res.string.console_control_quit),
    ;

    /** The label in the current language. */
    val label: String
        @Composable get() = stringResource(labelRes)
}

/**
 * The PS5-like control center: opened with the Guide button or the avatar, a band at the bottom of the
 * screen over the dimmed home. Cards above show what matters now; icons below lead to everything else.
 */
@Composable
fun ControlCenter(controller: UiController, account: Account) {
    val open = controller.menuOpen
    val reduced = LocalReducedMotion.current
    BandScrim(open) { controller.menuOpen = false }
    AnimatedVisibility(
        open,
        Modifier.fillMaxSize(),
        enter = fadeIn(tween(if (reduced) 0 else 160)) + slideInVertically(tween(if (reduced) 0 else 200)) { it / 6 },
        exit = fadeOut(tween(if (reduced) 0 else 120)) + slideOutVertically(tween(if (reduced) 0 else 140)) { it / 6 },
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalScreenActive provides open) {
            ControlBand(controller, account)
        }
    }
}

@Composable
private fun ControlBand(controller: UiController, account: Account) {
    var detail by rememberSaveable { mutableStateOf<ControlItem?>(null) }
    val iconFocus = remember { ControlItem.entries.associateWith { FocusRequester() } }
    var lastIcon by rememberSaveable { mutableStateOf(ControlItem.HOME) }
    val firstCard = remember { FocusRequester() }
    val mode = LocalInputModeManager.current.inputMode
    val close = { controller.menuOpen = false }
    ProvideHints(
        Hint(Pad.A, stringResource(Res.string.components_choose)),
        Hint(Pad.B, stringResource(if (detail != null) Res.string.components_back else Res.string.components_close)) {
            if (detail != null) detail = null else close()
        },
    )
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (mode == InputMode.Keyboard) {
            // Always start on the first icon (Home), never on a card. The band slides in: ask again
            // for a few frames until the icon is placed and takes the focus.
            repeat(8) {
                if (runCatching { iconFocus.getValue(ControlItem.HOME).requestFocus() }.getOrDefault(false)) return@LaunchedEffect
                withFrameNanos { }
            }
        }
    }
    Box(
        Modifier.fillMaxSize().testTag("profile-menu").onPreviewKeyEvent { event ->
            when (event.key) {
                Key.ButtonB, Key.Escape -> {
                    if (event.type == KeyEventType.KeyUp) {
                        if (detail != null) {
                            detail = null
                            runCatching { iconFocus.getValue(lastIcon).requestFocus() }
                        } else {
                            close()
                        }
                    }
                    true
                }

                Key.ButtonStart, Key.ButtonY, Key.ButtonL1, Key.ButtonR1, Key.ButtonSelect -> {
                    if (event.type == KeyEventType.KeyUp && event.key == Key.ButtonStart) close()
                    true
                }

                else -> false
            }
        },
        contentAlignment = Alignment.BottomCenter,
    ) {
        BandMenu(
            ControlItem.entries,
            detail,
            iconFocus,
            top = { shown, anchor ->
                if (shown == null) {
                    ControlCards(
                        controller,
                        firstCard,
                        close,
                        // Down from the cards always starts the icon row on Home, as on a PS5.
                        Modifier.focusProperties { down = iconFocus.getValue(ControlItem.HOME) },
                    )
                } else {
                    ControlDetail(controller, account, shown, close, anchor)
                }
            },
            icon = { item, modifier ->
                ControlIcon(controller, account, item, modifier, open = detail == item, onFocus = { lastIcon = item }) {
                    lastIcon = item
                    when (item) {
                        ControlItem.HOME -> {
                            close()
                            controller.returnHome()
                        }

                        ControlItem.SETTINGS -> {
                            close()
                            controller.nav.go(Route.Settings())
                        }

                        ControlItem.QUIT -> {
                            close()
                            controller.exitRequested = true
                        }

                        else -> detail = item
                    }
                }
            },
        )
    }
}

@Composable
private fun ControlIcon(
    controller: UiController,
    account: Account,
    item: ControlItem,
    modifier: Modifier,
    open: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit,
) {
    val downloads by controller.container.downloads.states.collectAsState()
    val sync by controller.container.sync.status.collectAsState()
    val online by controller.container.platform.online.collectAsState()
    val badge: Pair<String?, Color>? = when (item) {
        // The synchronization status is the dot on the profile picture.
        ControlItem.ACCOUNT -> null to profileStatus(sync, online).second

        ControlItem.DOWNLOADS -> downloads.count {
            it.value is DownloadState.Running
        }.takeIf { it > 0 }?.let { it.toString() to ConsoleColors.Selected }

        else -> null
    }
    // Icons only; the focused one turns into a white disc with its label above, as on a PS5.
    RoundIcon(
        item.label,
        onClick,
        modifier.testTag("control-${item.name.lowercase()}"),
        size = 46.dp,
        labelAbove = true,
        highlighted = open,
        onFocus = { if (it) onFocus() },
        // On the rim of the disc, outside it: inside, its round clip would cut the badge.
        overlay = {
            if (badge != null) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = (-4).dp, y = 4.dp).clip(CircleShape).background(Palette.Ink)
                        .padding(2.dp).clip(CircleShape).background(badge.second)
                        .then(
                            if (badge.first ==
                                null
                            ) {
                                Modifier.size(10.dp)
                            } else {
                                Modifier.heightIn(min = 16.dp).widthIn(min = 16.dp).padding(horizontal = 4.dp)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    badge.first?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = ConsoleColors.OnSelected) }
                }
            }
        },
    ) {
        when (item) {
            ControlItem.ACCOUNT -> ProfileAvatar(account.username, account.server, account.avatar, Modifier.size(28.dp), showBackground = false)
            else -> Icon(item.icon(), null, Modifier.size(22.dp))
        }
    }
}

private fun ControlItem.icon(): ImageVector = when (this) {
    ControlItem.HOME -> Lucide.House
    ControlItem.ACCOUNT -> Lucide.UserRound
    ControlItem.DOWNLOADS -> Lucide.Download
    ControlItem.SETTINGS -> Lucide.Settings
    ControlItem.QUIT -> Lucide.Power
}

/** What the cards row shows: running downloads and save conflicts. */
private sealed interface ControlCard {
    data class Downloading(val game: Game, val state: DownloadState.Running) : ControlCard
    data class Conflicts(val count: Int) : ControlCard
}

@Composable
private fun controlCards(controller: UiController): List<ControlCard> {
    val games by controller.container.library.games.collectAsState()
    val downloads by controller.container.downloads.states.collectAsState()
    val sync by controller.container.sync.status.collectAsState()
    val running = downloads.mapNotNull { (id, state) ->
        val game = games.firstOrNull { it.playGameId == id }
        if (state is DownloadState.Running && game != null) ControlCard.Downloading(game, state) else null
    }
    return running.take(2) +
        listOfNotNull(sync.conflicts.takeIf { it > 0 }?.let { ControlCard.Conflicts(it) })
}

@Composable
private fun ControlCards(controller: UiController, firstCard: FocusRequester, close: () -> Unit, modifier: Modifier) {
    val cards = controlCards(controller)
    Row(
        modifier.focusRoom(10.dp, 8.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        cards.forEachIndexed { index, card ->
            val modifier = Modifier.width(300.dp).height(108.dp).then(if (index == 0) Modifier.focusRequester(firstCard) else Modifier)
            when (card) {
                is ControlCard.Downloading -> CardFrame(
                    modifier,
                    stringResource(Res.string.console_control_download_kicker),
                    card.game.title,
                    onClick = {
                        close()
                        controller.showGame(card.game.id)
                    },
                    art = card.game,
                ) { ProgressLine(card.state.fraction, Modifier.fillMaxWidth()) }

                is ControlCard.Conflicts -> CardFrame(
                    modifier,
                    stringResource(Res.string.console_control_saves_kicker),
                    pluralStringResource(Res.plurals.console_control_conflicts, card.count, card.count),
                    onClick = {
                        close()
                        controller.reviewSaveConflicts()
                    },
                    icon = Lucide.TriangleAlert,
                )
            }
        }
    }
}

@Composable
private fun CardFrame(
    modifier: Modifier,
    kicker: String,
    title: String,
    onClick: () -> Unit,
    art: Game? = null,
    icon: ImageVector? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    FocusSurface(
        onClick,
        modifier.clip(RoundedCornerShape(18.dp)).background(Palette.Deep.copy(alpha = 0.9f)),
        shape = RoundedCornerShape(18.dp),
        focusScale = 1.04f,
    ) {
        Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (art != null) {
                GameArt(art.remote.coverUrl, art.console, art.title, Modifier.size(84.dp).clip(RoundedCornerShape(10.dp)), showTitleOnFallback = false)
            } else if (icon != null) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(LocalContentColor.current.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(24.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(kicker, style = MaterialTheme.typography.labelSmall, color = dim, maxLines = 1)
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                footer?.invoke()
            }
        }
    }
}

/** The card an icon opens above the row. */
@Composable
private fun ControlDetail(controller: UiController, account: Account, item: ControlItem, close: () -> Unit, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    val mode = LocalInputModeManager.current.inputMode
    LaunchedEffect(item) {
        withFrameNanos { }
        if (mode == InputMode.Keyboard) runCatching { focus.requestFocus() }
    }
    val openSettings = { page: SettingsPage ->
        close()
        controller.nav.go(Route.Settings(page))
    }
    Column(
        modifier.widthIn(max = 620.dp).clip(RoundedCornerShape(22.dp)).background(Palette.Deep.copy(alpha = 0.95f)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (item != ControlItem.DOWNLOADS) Text(item.label, style = MaterialTheme.typography.titleLarge)
        when (item) {
            ControlItem.ACCOUNT -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ProfileAvatar(account.username, account.server, account.avatar, Modifier.size(44.dp), showBackground = false)
                    Column {
                        Text(account.username, style = MaterialTheme.typography.titleMedium)
                        Text(account.deviceName, style = MaterialTheme.typography.bodySmall, color = dim)
                    }
                }
                ConsoleButton(
                    stringResource(Res.string.console_control_open_account),
                    { openSettings(SettingsPage.ACCOUNT) },
                    Modifier.focusRequester(focus),
                    icon = Lucide.UserRound,
                )
            }

            ControlItem.DOWNLOADS -> DownloadsPanel(controller, item.label, focus)

            else -> Unit
        }
    }
}

/**
 * Downloads the server is running, then, under a separator, the ones of this phone: running, failed and
 * finished. The button on the right clears the finished ones.
 */
@Composable
private fun DownloadsPanel(controller: UiController, title: String, focus: FocusRequester) {
    val container = controller.container
    val downloads by container.downloads.states.collectAsState()
    val completed by container.downloads.completed.collectAsState()
    val games by container.library.games.collectAsState()
    val online by container.platform.online.collectAsState()
    var server by remember { mutableStateOf<List<ServerJob>>(emptyList()) }
    var menu by remember { mutableStateOf(false) }
    val menuFocus = remember { FocusRequester() }
    LaunchedEffect(online) {
        if (!online) {
            server = emptyList()
            return@LaunchedEffect
        }
        while (true) {
            try {
                server = container.api.activeServerDownloads()
            } catch (_: ApiException) {
            }
            delay(3000)
        }
    }
    val running = downloads.mapNotNull { (id, state) ->
        (state as? DownloadState.Running)?.let { s -> games.firstOrNull { it.playGameId == id }?.let { it to s } }
    }
    val failed = downloads.mapNotNull { (id, state) ->
        (state as? DownloadState.Failed)?.let { s -> games.firstOrNull { it.playGameId == id }?.let { it to s } }
    }
    val hasFinished = failed.isNotEmpty() || completed.isNotEmpty()
    val onPhone = running.isNotEmpty() || hasFinished

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (hasFinished) {
            Box {
                RoundIcon(
                    stringResource(Res.string.console_control_options),
                    { menu = true },
                    Modifier.focusRequester(focus).testTag("downloads-menu"),
                    size = 40.dp,
                ) {
                    Icon(Lucide.Ellipsis, null, Modifier.size(22.dp))
                }
                ConsoleDropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    modifier = Modifier.focusRequester(menuFocus).focusGroup().controllerDialog({ menu = false }, dismissOnStart = true),
                ) {
                    ConsoleMenuItem(
                        stringResource(Res.string.console_control_clear_finished),
                        icon = Lucide.Trash2,
                        modifier = Modifier.testTag("downloads-clear"),
                        onClick = {
                            menu = false
                            container.downloads.clearFinished()
                        },
                    )
                    if (menu) AutoFocus(menuFocus)
                }
            }
        }
    }
    if (server.isEmpty() && !onPhone) {
        Text(stringResource(Res.string.console_control_no_downloads), style = MaterialTheme.typography.bodyMedium, color = dim)
        return
    }
    Column(
        Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (server.isNotEmpty()) {
            Text(stringResource(Res.string.console_control_server), style = MaterialTheme.typography.labelMedium, color = dim)
            val fallback = stringResource(Res.string.console_control_download_kicker)
            server.forEach { job -> DownloadRow(job.label.ifBlank { fallback }) { ProgressLine(job.progress / 100f, Modifier.width(140.dp)) } }
        }
        if (server.isNotEmpty() && onPhone) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
        if (onPhone) {
            Text(stringResource(Res.string.console_control_phone), style = MaterialTheme.typography.labelMedium, color = dim)
            running.forEach { (game, state) -> DownloadRow(game.title) { ProgressLine(state.fraction, Modifier.width(140.dp)) } }
            failed.forEach { (game, state) ->
                DownloadRow(game.title, Modifier.testTag("download-failed"), Lucide.TriangleAlert, Palette.Danger) {
                    Text(
                        state.text(),
                        Modifier.widthIn(max = 220.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.Danger,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            completed.forEach { done ->
                DownloadRow(done.title, Modifier.testTag("download-completed"), Lucide.Check, Palette.Success) {
                    Text(stringResource(Res.string.console_control_done), style = MaterialTheme.typography.bodySmall, color = dim)
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color = Palette.Text,
    trailing: @Composable () -> Unit,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = tint)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
    }
}
