package ovh.verbois.retrohub.ui.console.mods

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.api.ModRelease
import ovh.verbois.retrohub.core.formatBytes
import ovh.verbois.retrohub.library.Game
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.action_cancel
import ovh.verbois.retrohub.resources.components_back
import ovh.verbois.retrohub.resources.components_choose
import ovh.verbois.retrohub.resources.console_hint_drop
import ovh.verbois.retrohub.resources.console_hint_move
import ovh.verbois.retrohub.resources.console_hint_options
import ovh.verbois.retrohub.resources.console_mods_enabled
import ovh.verbois.retrohub.resources.nav_settings_mods
import ovh.verbois.retrohub.resources.settings_close
import ovh.verbois.retrohub.resources.settings_mods_apply
import ovh.verbois.retrohub.resources.settings_mods_disable_all
import ovh.verbois.retrohub.resources.settings_mods_downloading
import ovh.verbois.retrohub.resources.settings_mods_history
import ovh.verbois.retrohub.resources.settings_mods_incompatible
import ovh.verbois.retrohub.resources.settings_mods_install_server
import ovh.verbois.retrohub.resources.settings_mods_installed
import ovh.verbois.retrohub.resources.settings_mods_keep_local
import ovh.verbois.retrohub.resources.settings_mods_loading
import ovh.verbois.retrohub.resources.settings_mods_none
import ovh.verbois.retrohub.resources.settings_mods_original_game
import ovh.verbois.retrohub.resources.settings_mods_overridden
import ovh.verbois.retrohub.resources.settings_mods_overrides
import ovh.verbois.retrohub.resources.settings_mods_preparing
import ovh.verbois.retrohub.resources.settings_mods_refresh
import ovh.verbois.retrohub.resources.settings_mods_reinstall
import ovh.verbois.retrohub.resources.settings_mods_remove
import ovh.verbois.retrohub.resources.settings_mods_reorder
import ovh.verbois.retrohub.resources.settings_mods_sync_profile
import ovh.verbois.retrohub.resources.settings_mods_unavailable
import ovh.verbois.retrohub.resources.settings_offline_badge
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.BlockProgress
import ovh.verbois.retrohub.ui.components.EmptyState
import ovh.verbois.retrohub.ui.components.GameArt
import ovh.verbois.retrohub.ui.components.LocalScreenActive
import ovh.verbois.retrohub.ui.components.OrbitLoader
import ovh.verbois.retrohub.ui.components.PixelCard
import ovh.verbois.retrohub.ui.components.ReorderableColumn
import ovh.verbois.retrohub.ui.components.controllerVerticalScroll
import ovh.verbois.retrohub.ui.components.pixelFrame
import ovh.verbois.retrohub.ui.console.kit.ConsoleButton
import ovh.verbois.retrohub.ui.console.kit.ConsoleColors
import ovh.verbois.retrohub.ui.console.kit.ConsolePage
import ovh.verbois.retrohub.ui.console.kit.ConsoleSideSheet
import ovh.verbois.retrohub.ui.console.kit.ConsoleTag
import ovh.verbois.retrohub.ui.console.kit.FocusSurface
import ovh.verbois.retrohub.ui.console.kit.Hint
import ovh.verbois.retrohub.ui.console.kit.LocalHintInset
import ovh.verbois.retrohub.ui.console.kit.OptionHeading
import ovh.verbois.retrohub.ui.console.kit.OptionRow
import ovh.verbois.retrohub.ui.console.kit.Pad
import ovh.verbois.retrohub.ui.console.kit.PageInset
import ovh.verbois.retrohub.ui.console.kit.ProvideHints
import ovh.verbois.retrohub.ui.console.kit.RestoreFocus
import ovh.verbois.retrohub.ui.console.kit.SelectionMark
import ovh.verbois.retrohub.ui.console.kit.Tone
import ovh.verbois.retrohub.ui.console.kit.dim
import ovh.verbois.retrohub.ui.console.kit.rememberFocusMemory
import ovh.verbois.retrohub.ui.console.kit.remembered
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.settings.ModsDialogs
import ovh.verbois.retrohub.ui.settings.ModsModel
import ovh.verbois.retrohub.ui.settings.modFailureText
import ovh.verbois.retrohub.ui.settings.rememberModsModel
import ovh.verbois.retrohub.ui.theme.Palette

/**
 * The mods of a game, as one landscape screen: the load order on the left (one line per mod: handle, rank, name, tick),
 * and on the right what the focused mod offers (its versions, whose files it replaces) with Apply. The occasional
 * actions (previous combinations, refresh, reinstall, turn everything off…) open from Options (Y), so nothing needs a
 * page scroll.
 */
@Composable
fun ConsoleModsScreen(controller: UiController, gameId: String) {
    val games by controller.container.library.games.collectAsState()
    val game = games.firstOrNull { it.id == gameId }
    if (game == null) {
        ProvideHints(Hint(Pad.B, stringResource(Res.string.components_back)) { controller.back() })
        return
    }
    ConsoleMods(controller, game)
}

@Composable
private fun ConsoleMods(controller: UiController, game: Game) {
    val model = rememberModsModel(controller, game)
    val memory = rememberFocusMemory()
    var options by remember { mutableStateOf(false) }
    var previous by remember { mutableStateOf(false) }
    // The release under the focus, for the hint that removes it from the device.
    var focused by remember { mutableStateOf<ModRelease?>(null) }
    // The mod whose place is being changed with the D-pad, and the one whose handle has the focus.
    var grabbed by remember { mutableStateOf<String?>(null) }
    var handled by remember { mutableStateOf<String?>(null) }
    // The mod the right-hand panel describes: the last one the list focused, so the panel keeps it while it holds the focus.
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    val removable = focused?.takeIf { model.isInstalled(it) && !model.isEnabled(it) && !model.busy }

    ProvideHints(
        *buildList {
            if (grabbed != null) {
                add(Hint(Pad.DPAD, stringResource(Res.string.console_hint_move)))
                add(Hint(Pad.A, stringResource(Res.string.console_hint_drop)) { grabbed = null })
            } else {
                add(Hint(Pad.A, stringResource(if (handled != null) Res.string.console_hint_move else Res.string.components_choose)))
                if (model.changed && !model.busy) add(Hint(Pad.X, stringResource(Res.string.settings_mods_apply)) { model.requestApply() })
                if (removable != null) add(Hint(Pad.START, stringResource(Res.string.settings_mods_remove)) { model.requestRemove(removable) })
                add(Hint(Pad.Y, stringResource(Res.string.console_hint_options)) { options = true })
            }
            add(Hint(Pad.B, stringResource(Res.string.components_back)) { controller.back() })
        }.toTypedArray(),
    )
    val active = LocalScreenActive.current
    CompositionLocalProvider(LocalScreenActive provides (active && !options && !previous)) {
        ConsolePage(
            stringResource(Res.string.nav_settings_mods),
            Modifier.testTag("console-mods").onPreviewKeyEvent { event ->
                val id = grabbed
                if (id != null && (event.key == Key.DirectionUp || event.key == Key.DirectionDown)) {
                    if (event.type == KeyEventType.KeyDown) model.move(id, model.order.indexOf(id) + if (event.key == Key.DirectionDown) 1 else -1)
                    return@onPreviewKeyEvent true
                }
                when (event.key) {
                    Key.ButtonX -> {
                        if (event.type == KeyEventType.KeyUp) model.requestApply()
                        true
                    }

                    Key.ButtonY -> {
                        if (event.type == KeyEventType.KeyUp) options = true
                        true
                    }

                    Key.ButtonStart -> {
                        if (event.type == KeyEventType.KeyUp) removable?.let { model.requestRemove(it) }
                        true
                    }

                    else -> false
                }
            },
            subtitle = game.title,
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = PageInset).padding(top = 8.dp, bottom = LocalHintInset.current + 8.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                val mods = model.mods
                ModList(
                    model,
                    memory,
                    grabbed,
                    shown ?: mods.firstOrNull()?.first,
                    Modifier.weight(1f).fillMaxHeight(),
                    onShow = { shown = it },
                    onGrab = { grabbed = if (grabbed == it) null else it },
                    onHandle = { handled = it },
                    onFocus = { focused = it },
                )
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Notices(model)
                    val mod = mods.firstOrNull { it.first == shown } ?: mods.firstOrNull()
                    ModDetail(model, game, mod, Modifier.weight(1f).fillMaxWidth()) { focused = it }
                }
            }
        }
    }
    OptionsSheet(model, options, { options = false }) {
        options = false
        previous = true
    }
    PreviousSheet(model, previous) { previous = false }
    ModsDialogs(model)
}

/** Apply, or the progress and Cancel while the profile is being installed. */
@Composable
private fun ModActions(model: ModsModel, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (model.busy) {
            val fraction = model.fraction
            BlockProgress(fraction ?: 0f, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ConsoleButton(
                    if (fraction == null) {
                        stringResource(Res.string.settings_mods_preparing)
                    } else {
                        stringResource(Res.string.settings_mods_downloading, (fraction * 100).toInt())
                    },
                    {},
                    Modifier.weight(1f),
                    loading = true,
                    height = 44.dp,
                )
                ConsoleButton(stringResource(Res.string.action_cancel), { model.cancel() }, Modifier.weight(1f), icon = Lucide.X, height = 44.dp)
            }
        } else {
            ConsoleButton(
                stringResource(Res.string.settings_mods_apply),
                { model.requestApply() },
                Modifier.fillMaxWidth().testTag("mods-apply"),
                icon = Lucide.Check,
                tone = Tone.PRIMARY,
                enabled = model.changed,
                height = 44.dp,
            )
        }
    }
}

/** What the player has to know before touching the list: loading, no mods on this server, a failure. */
@Composable
private fun Notices(model: ModsModel) {
    if (model.loading) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OrbitLoader(Modifier.size(18.dp), color = Color.White)
            Text(stringResource(Res.string.settings_mods_loading), style = MaterialTheme.typography.bodyMedium, color = dim)
        }
    }
    if (!model.available && model.online && !model.loading) {
        Notice(stringResource(Res.string.settings_mods_unavailable), Lucide.Info, Palette.TextDim)
    }
    model.error?.let { failure ->
        Notice(modFailureText(failure), Lucide.CircleAlert, Palette.Danger) {
            ConsoleButton(stringResource(Res.string.settings_close), { model.error = null }, icon = Lucide.X, height = 36.dp)
        }
    }
}

@Composable
private fun Notice(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, action: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().pixelFrame(PixelCard, color, width = 3.dp, shadow = 4.dp).background(Palette.Ink.copy(alpha = 0.92f))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = color)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
        action?.invoke()
    }
}

/** The load order: one line per mod, enabled ones numbered; the focused line decides what the right-hand panel shows. */
@Composable
private fun ModList(
    model: ModsModel,
    memory: ovh.verbois.retrohub.ui.console.kit.FocusMemory,
    grabbed: String?,
    showing: String?,
    modifier: Modifier,
    onShow: (String) -> Unit,
    onGrab: (String) -> Unit,
    onHandle: (String?) -> Unit,
    onFocus: (ModRelease?) -> Unit,
) {
    val mods = model.mods
    val enabled = mods.filter { (_, _, versions) -> versions.any { model.isChecked(it) } }.map { it.first }
    Column(modifier.listCard().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val count = model.activeSelections.size
            Text(
                if (count == 0) {
                    stringResource(Res.string.settings_mods_original_game)
                } else {
                    pluralStringResource(Res.plurals.console_mods_enabled, count, count)
                },
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = dim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!model.online) ConsoleTag(stringResource(Res.string.settings_offline_badge), color = Palette.TextDim)
        }
        if (model.showEmpty) {
            Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                EmptyState(stringResource(Res.string.settings_mods_none))
            }
            return@Column
        }
        Column(Modifier.weight(1f).fillMaxWidth().controllerVerticalScroll(rememberScrollState()).focusGroup()) {
            ReorderableColumn(mods.map { it.first }, { id, to -> model.move(id, to) }, Modifier.fillMaxWidth(), spacing = 2.dp) { id, handle, dragging ->
                val (_, name, versions) = mods.first { it.first == id }
                ModLine(
                    model,
                    name,
                    versions,
                    rank = enabled.indexOf(id).takeIf { it >= 0 }?.plus(1),
                    handle = handle,
                    moving = grabbed == id || dragging,
                    showing = showing == id,
                    modifier = Modifier.remembered(memory, id),
                    onGrab = { onGrab(id) },
                    onHandle = { onHandle(if (it) id else null) },
                    onFocus = {
                        onShow(id)
                        onFocus(null)
                    },
                )
            }
        }
    }
    mods.firstOrNull()?.let { RestoreFocus(memory, it.first) }
}

/** A mod in the load order: the handle that moves it, its name (right beside the handle), its rank when it is on, and the tick. */
@Composable
private fun ModLine(
    model: ModsModel,
    name: String,
    versions: List<ModRelease>,
    rank: Int?,
    handle: Modifier,
    moving: Boolean,
    showing: Boolean,
    modifier: Modifier,
    onGrab: () -> Unit,
    onHandle: (Boolean) -> Unit,
    onFocus: () -> Unit,
) {
    val reorder = stringResource(Res.string.settings_mods_reorder)
    val checked = rank != null
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        FocusSurface(
            onGrab,
            handle.size(40.dp).semantics { contentDescription = reorder },
            tone = if (moving) Tone.PRIMARY else Tone.QUIET,
            focusScale = 1.04f,
            onFocus = onHandle,
        ) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(Lucide.GripVertical, null, Modifier.size(20.dp))
            }
        }
        FocusSurface(
            if (model.busy) null else ({ model.toggleMod(versions) }),
            modifier.weight(1f).height(40.dp).testTag("mod-line-${versions.first().selection.id}").semantics { toggleableState = ToggleableState(checked) },
            tone = if (showing) Tone.GLASS else Tone.QUIET,
            role = Role.Checkbox,
            focusScale = 1.015f,
            onFocus = { if (it) onFocus() },
        ) {
            Row(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (versions.all { model.problem(it) != null }) Icon(Lucide.CircleAlert, null, Modifier.size(18.dp), tint = ConsoleColors.Danger)
                Box(
                    Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).then(if (rank != null) Modifier.background(ConsoleColors.Selected) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    if (rank != null) Text(rank.toString(), style = MaterialTheme.typography.labelSmall, color = ConsoleColors.OnSelected, maxLines = 1)
                }
                SelectionMark(checked)
            }
        }
    }
}

/** Ticks the mod's version that is on, or turns on the first version this phone can run. */
private fun ModsModel.toggleMod(versions: List<ModRelease>) {
    toggle(versions.firstOrNull { isChecked(it) } ?: versions.firstOrNull { problem(it) == null } ?: versions.first())
}

/** What the focused mod offers: its versions, how its place in the order changes the files, and the two actions. */
@Composable
private fun ModDetail(model: ModsModel, game: Game, mod: Triple<String, String, List<ModRelease>>?, modifier: Modifier, onFocus: (ModRelease?) -> Unit) {
    Column(modifier.listCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GameArt(game.remote.coverUrl, game.console, game.title, Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)), showTitleOnFallback = false)
            Text(mod?.second.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().controllerVerticalScroll(rememberScrollState()).focusGroup(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            mod?.third?.forEach { release -> ModRow(model, release, Modifier, onFocus) }
            if (mod != null) Overrides(model, mod.first)
        }
        ModActions(model)
    }
}

/** What the order does for this mod: whose files it replaces, and who replaces its files. */
@Composable
private fun Overrides(model: ModsModel, id: String) {
    val names = model.mods.associate { it.first to it.second }
    val all = model.overrides
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (over in all.filter { it.winner == id }) {
            val other = names[over.loser] ?: over.loser
            Text(pluralStringResource(Res.plurals.settings_mods_overrides, over.files, over.files, other), style = MaterialTheme.typography.bodyMedium)
        }
        for (over in all.filter { it.loser == id }) {
            val other = names[over.winner] ?: over.winner
            Text(
                pluralStringResource(Res.plurals.settings_mods_overridden, over.files, over.files, other),
                style = MaterialTheme.typography.bodyMedium,
                color = dim,
            )
        }
    }
}

/** The dark card the panels sit on, so the rows read against the animated background. */
private fun Modifier.listCard(): Modifier = pixelFrame(PixelCard, Palette.Ink, width = 3.dp, shadow = 4.dp).background(Palette.Ink.copy(alpha = 0.88f))

@Composable
private fun ModRow(model: ModsModel, release: ModRelease, modifier: Modifier, onFocus: (ModRelease?) -> Unit) {
    val checked = model.isChecked(release)
    val size = model.sizeOf(release)
    val problem = model.problem(release)
    val installed = model.isInstalled(release)
    val details = listOf(release.author, release.license).filter { it.isNotBlank() }.joinToString(" · ")
    FocusSurface(
        if (model.busy) null else ({ model.toggle(release) }),
        modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("mod-${release.selection.id}-${release.selection.variant}").semantics {
            toggleableState = ToggleableState(checked)
        },
        tone = Tone.QUIET,
        role = Role.Checkbox,
        focusScale = 1.015f,
        onFocus = { if (it) onFocus(release) },
        onLongClick = if (installed && !model.isEnabled(release) && !model.busy) ({ model.requestRemove(release) }) else null,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(model.label(release), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (details.isNotEmpty()) {
                    Text(details, style = MaterialTheme.typography.bodySmall, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            when {
                problem != null -> ConsoleTag(stringResource(Res.string.settings_mods_incompatible), color = ConsoleColors.Danger)
                installed -> ConsoleTag(stringResource(Res.string.settings_mods_installed))
                size > 0 -> Text(formatBytes(size), style = MaterialTheme.typography.bodyMedium, color = dim, maxLines = 1)
            }
            SelectionMark(checked)
        }
    }
}

/** The combinations that were on before: choosing one puts it back. */
@Composable
private fun PreviousSheet(model: ModsModel, visible: Boolean, close: () -> Unit) {
    val original = stringResource(Res.string.settings_mods_original_game)
    val first = remember { FocusRequester() }
    ConsoleSideSheet(visible, stringResource(Res.string.settings_mods_history), close, initialFocus = first, tag = "mods-previous-panel") {
        Column(Modifier.focusRequester(first).focusGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            model.history.forEach { selections ->
                OptionRow(
                    model.describe(selections).ifEmpty { original },
                    {
                        close()
                        model.requestRestore(selections)
                    },
                    icon = Lucide.RotateCcw,
                    enabled = !model.busy,
                )
            }
        }
    }
}

/** The occasional actions, kept out of the way: refresh, reinstall, switch everything off, sync with the server. */
@Composable
private fun OptionsSheet(model: ModsModel, visible: Boolean, close: () -> Unit, showPrevious: () -> Unit) {
    val first = remember { FocusRequester() }
    ConsoleSideSheet(visible, stringResource(Res.string.console_hint_options), close, initialFocus = first, tag = "mods-options-panel") {
        Column(Modifier.focusRequester(first).focusGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (model.history.isNotEmpty()) {
                OptionRow(stringResource(Res.string.settings_mods_history), showPrevious, icon = Lucide.RotateCcw, enabled = !model.busy)
            }
            OptionRow(
                stringResource(Res.string.settings_mods_refresh),
                {
                    close()
                    model.refresh()
                },
                icon = Lucide.RefreshCw,
                enabled = model.canRefresh,
            )
            if (model.hasActive) {
                OptionRow(
                    stringResource(Res.string.settings_mods_reinstall),
                    {
                        close()
                        model.requestReinstall()
                    },
                    icon = Lucide.Download,
                    enabled = !model.busy,
                )
                OptionRow(
                    stringResource(Res.string.settings_mods_disable_all),
                    {
                        close()
                        model.requestDisableAll()
                    },
                    icon = Lucide.Power,
                    enabled = !model.busy,
                )
            }
            if (model.showSyncProfile) {
                OptionRow(
                    stringResource(if (model.state.profileConflict) Res.string.settings_mods_keep_local else Res.string.settings_mods_sync_profile),
                    {
                        close()
                        model.requestSyncProfile()
                    },
                    icon = Lucide.RefreshCw,
                    enabled = model.canRefresh,
                )
            }
            if (model.remoteSelections != null) {
                OptionRow(
                    stringResource(Res.string.settings_mods_install_server),
                    {
                        close()
                        model.requestServerProfile()
                    },
                    icon = Lucide.Download,
                    enabled = !model.busy,
                )
            }
        }
    }
}
