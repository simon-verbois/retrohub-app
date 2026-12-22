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
import ovh.verbois.retrohub.mods.ModLayering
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
import ovh.verbois.retrohub.resources.settings_mods_preparing
import ovh.verbois.retrohub.resources.settings_mods_refresh
import ovh.verbois.retrohub.resources.settings_mods_reinstall
import ovh.verbois.retrohub.resources.settings_mods_remove
import ovh.verbois.retrohub.resources.settings_mods_reorder
import ovh.verbois.retrohub.resources.settings_mods_replaced
import ovh.verbois.retrohub.resources.settings_mods_replaces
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
 * The mods of a game, as one landscape screen: a fixed panel (cover, what is on, Apply, Options) and the list of
 * versions as cards, each a checkbox. The previous combinations are a second tab and the occasional actions
 * (refresh, reinstall, turn everything off…) open from Options, so nothing needs a page scroll.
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
    var tab by rememberSaveable { mutableStateOf(0) }
    var options by remember { mutableStateOf(false) }
    // The release under the focus, for the hint that removes it from the device.
    var focused by remember { mutableStateOf<ModRelease?>(null) }
    // The mod whose place is being changed with the D-pad, and the one whose handle has the focus.
    var grabbed by remember { mutableStateOf<String?>(null) }
    var handled by remember { mutableStateOf<String?>(null) }
    val history = model.history
    val tabbed = history.isNotEmpty()
    val shownTab = if (tabbed) tab.coerceIn(0, 1) else 0
    val removable = focused?.takeIf { shownTab == 0 && model.isInstalled(it) && !model.isEnabled(it) && !model.busy }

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
    CompositionLocalProvider(LocalScreenActive provides (active && !options)) {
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
            tabs = if (tabbed) listOf(stringResource(Res.string.nav_settings_mods), stringResource(Res.string.settings_mods_history)) else emptyList(),
            tab = shownTab,
            onTab = { tab = it },
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = PageInset).padding(top = 8.dp, bottom = LocalHintInset.current + 8.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                SidePanel(model, game, Modifier.width(220.dp).fillMaxHeight()) { options = true }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Notices(model)
                    if (shownTab == 0) {
                        ModList(model, memory, grabbed, onGrab = {
                            grabbed = if (grabbed ==
                                it
                            ) {
                                null
                            } else {
                                it
                            }
                        }, onHandle = { handled = it }, onFocus = { focused = it })
                    } else {
                        HistoryList(model)
                    }
                }
            }
        }
    }
    OptionsSheet(model, options) { options = false }
    ModsDialogs(model)
}

/** The cover, what is switched on, and the two actions the player comes here for. */
@Composable
private fun SidePanel(model: ModsModel, game: Game, modifier: Modifier, onOptions: () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GameArt(
            game.remote.coverUrl,
            game.console,
            game.title,
            Modifier.size(124.dp).clip(RoundedCornerShape(10.dp)),
            showTitleOnFallback = false,
        )
        val count = model.activeSelections.size
        Text(
            if (count == 0) {
                stringResource(Res.string.settings_mods_original_game)
            } else {
                pluralStringResource(Res.plurals.console_mods_enabled, count, count)
            },
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!model.online) ConsoleTag(stringResource(Res.string.settings_offline_badge), color = Palette.TextDim)
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        if (model.busy) {
            val fraction = model.fraction
            BlockProgress(fraction ?: 0f, Modifier.fillMaxWidth())
            ConsoleButton(
                if (fraction == null) {
                    stringResource(Res.string.settings_mods_preparing)
                } else {
                    stringResource(Res.string.settings_mods_downloading, (fraction * 100).toInt())
                },
                {},
                Modifier.fillMaxWidth(),
                loading = true,
                height = 44.dp,
            )
            ConsoleButton(stringResource(Res.string.action_cancel), { model.cancel() }, Modifier.fillMaxWidth(), icon = Lucide.X, height = 44.dp)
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
            ConsoleButton(stringResource(Res.string.console_hint_options), onOptions, Modifier.fillMaxWidth(), icon = Lucide.Settings2, height = 44.dp)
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

@Composable
private fun ColumnScope.ModList(
    model: ModsModel,
    memory: ovh.verbois.retrohub.ui.console.kit.FocusMemory,
    grabbed: String?,
    onGrab: (String) -> Unit,
    onHandle: (String?) -> Unit,
    onFocus: (ModRelease?) -> Unit,
) {
    val mods = model.mods
    if (model.showEmpty) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            EmptyState(stringResource(Res.string.settings_mods_none))
        }
        return
    }
    val first = mods.firstOrNull()?.third?.firstOrNull()
    val layering = model.layering
    Column(listPanel().controllerVerticalScroll(rememberScrollState()).focusGroup().padding(8.dp)) {
        ReorderableColumn(mods.map { it.first }, { id, to -> model.move(id, to) }, Modifier.fillMaxWidth(), spacing = 4.dp) { id, handle, dragging ->
            val (_, name, versions) = mods.first { it.first == id }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ModHeader(name, layering[id], handle, grabbed == id || dragging, onGrab = { onGrab(id) }, onFocus = { onHandle(if (it) id else null) })
                for (release in versions) {
                    val key = "${release.selection.id}/${release.selection.version}/${release.selection.variant}"
                    ModRow(model, release, Modifier.remembered(memory, key), onFocus)
                }
            }
        }
    }
    if (first != null) {
        RestoreFocus(memory, "${first.selection.id}/${first.selection.version}/${first.selection.variant}")
    }
}

/** The mod's name, what its place in the order does to the files of the others, and the handle that moves it. */
@Composable
private fun ModHeader(name: String, layering: ModLayering?, handle: Modifier, moving: Boolean, onGrab: () -> Unit, onFocus: (Boolean) -> Unit) {
    val reorder = stringResource(Res.string.settings_mods_reorder)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FocusSurface(
            onGrab,
            handle.size(44.dp).semantics { contentDescription = reorder },
            tone = if (moving) Tone.PRIMARY else Tone.QUIET,
            focusScale = 1.04f,
            onFocus = onFocus,
        ) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(Lucide.GripVertical, null, Modifier.size(22.dp))
            }
        }
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (layering != null) {
            if (layering.replaces > 0) ConsoleTag(pluralStringResource(Res.plurals.settings_mods_replaces, layering.replaces, layering.replaces))
            if (layering.replaced > 0) {
                ConsoleTag(pluralStringResource(Res.plurals.settings_mods_replaced, layering.replaced, layering.replaced), color = Palette.TextDim)
            }
        }
    }
}

/** The dark card the list sits on, so the rows read against the animated background. */
private fun ColumnScope.listPanel(): Modifier =
    Modifier.fillMaxWidth().weight(1f).pixelFrame(PixelCard, Palette.Ink, width = 3.dp, shadow = 4.dp).background(Palette.Ink.copy(alpha = 0.88f))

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

@Composable
private fun ColumnScope.HistoryList(model: ModsModel) {
    val original = stringResource(Res.string.settings_mods_original_game)
    val first = remember { FocusRequester() }
    Column(
        listPanel().controllerVerticalScroll(rememberScrollState()).focusGroup().padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        model.history.forEachIndexed { index, selections ->
            OptionRow(
                model.describe(selections).ifEmpty { original },
                { model.requestRestore(selections) },
                if (index == 0) Modifier.focusRequester(first) else Modifier,
                icon = Lucide.RotateCcw,
                enabled = !model.busy,
            )
        }
    }
}

/** The occasional actions, kept out of the way: refresh, reinstall, switch everything off, sync with the server. */
@Composable
private fun OptionsSheet(model: ModsModel, visible: Boolean, close: () -> Unit) {
    val first = remember { FocusRequester() }
    ConsoleSideSheet(visible, stringResource(Res.string.console_hint_options), close, initialFocus = first, tag = "mods-options-panel") {
        Column(Modifier.focusRequester(first).focusGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
