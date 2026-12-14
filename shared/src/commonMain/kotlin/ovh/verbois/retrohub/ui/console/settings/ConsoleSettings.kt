package ovh.verbois.retrohub.ui.console.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.components_back
import ovh.verbois.retrohub.resources.console_settings_hint_adjust
import ovh.verbois.retrohub.resources.console_settings_hint_browse
import ovh.verbois.retrohub.resources.console_settings_hint_choose
import ovh.verbois.retrohub.resources.nav_settings_root
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.ConsoleTone
import ovh.verbois.retrohub.ui.components.LocalRowFocus
import ovh.verbois.retrohub.ui.components.RowFocus
import ovh.verbois.retrohub.ui.components.controllerVerticalScroll
import ovh.verbois.retrohub.ui.components.focusRoom
import ovh.verbois.retrohub.ui.console.kit.ConsolePage
import ovh.verbois.retrohub.ui.console.kit.FocusSurface
import ovh.verbois.retrohub.ui.console.kit.Hint
import ovh.verbois.retrohub.ui.console.kit.LocalHintInset
import ovh.verbois.retrohub.ui.console.kit.Pad
import ovh.verbois.retrohub.ui.console.kit.PageInset
import ovh.verbois.retrohub.ui.console.kit.ProvideHints
import ovh.verbois.retrohub.ui.console.kit.RestoreFocus
import ovh.verbois.retrohub.ui.console.kit.Tone
import ovh.verbois.retrohub.ui.console.kit.rememberFocusMemory
import ovh.verbois.retrohub.ui.console.kit.remembered
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.SettingsPage
import ovh.verbois.retrohub.ui.settings.SettingsPageBody
import ovh.verbois.retrohub.ui.settings.settingsPageTitle

/** Sections of the settings list, in order. */
internal val ConsoleSettingsSections: List<Pair<SettingsPage, ImageVector>> = listOf(
    SettingsPage.ACCOUNT to Lucide.UserRound,
    SettingsPage.SECURITY to Lucide.Shield,
    SettingsPage.SYNC to Lucide.RefreshCw,
    SettingsPage.APPEARANCE to Lucide.Palette,
    SettingsPage.DISPLAY to Lucide.Monitor,
    SettingsPage.CONTROLS to Lucide.Gamepad2,
    SettingsPage.AUDIO to Lucide.Volume2,
    SettingsPage.PERFORMANCE to Lucide.Gauge,
    SettingsPage.STORAGE to Lucide.HardDrive,
    SettingsPage.PARENTAL to Lucide.Lock,
    SettingsPage.GAME_LOCALE to Lucide.Languages,
    SettingsPage.CONSOLES to Lucide.Layers,
    SettingsPage.ABOUT to Lucide.BadgeInfo,
)

/**
 * PS5-like settings: sections on the left, their settings on the right. Moving in the list shows the
 * section; Right or A enters it; B or Left goes back to the list. Deeper pages open full screen.
 */
@Composable
fun ConsoleSettings(controller: UiController, page: SettingsPage, console: String?) {
    if (ConsoleSettingsSections.none { it.first == page } && page != SettingsPage.ROOT) {
        ConsoleSettingsSubPage(controller, page, console)
        return
    }
    val requested = if (page == SettingsPage.ROOT) SettingsPage.ACCOUNT else page
    var section by rememberSaveable { mutableStateOf(requested) }
    // Compose may focus the first row while the page appears; the first visit always lands on the requested section.
    var visited by rememberSaveable { mutableStateOf(false) }
    var inDetail by remember { mutableStateOf(false) }
    val memory = rememberFocusMemory()
    // The row of the settings that had the focus, and whether the focus was in the settings or in the list: coming
    // back from a sub page (a console, its advanced options…) lands on the row that opened it.
    val rows = rememberFocusMemory()
    var inSettings by rememberSaveable { mutableStateOf(false) }
    val backToList = {
        runCatching { memory.requester(section.name).requestFocus() }
        Unit
    }
    // Entering a section always lands on its first setting, never on whichever row is nearest.
    val detailFocus = remember { FocusRequester() }
    val enterDetail = {
        runCatching { detailFocus.requestFocus() }
        Unit
    }
    // A touch (a screenshot gesture, a tap) clears the focus, and the next key then lands on the first section.
    // That cold focus is not a choice: it sends the player back to where they were.
    val cold = remember { ColdFocus() }
    val scope = rememberCoroutineScope()
    val restore = {
        scope.launch {
            withFrameNanos { }
            if (cold.inDetail) enterDetail() else backToList()
        }
        Unit
    }
    ProvideHints(
        Hint(Pad.A, stringResource(Res.string.console_settings_hint_choose)),
        Hint(Pad.DPAD, stringResource(if (inDetail) Res.string.console_settings_hint_adjust else Res.string.console_settings_hint_browse)),
        Hint(Pad.B, stringResource(Res.string.components_back)) { if (inDetail) backToList() else controller.back() },
    )
    ConsolePage(stringResource(Res.string.nav_settings_root), Modifier.testTag("console-settings")) {
        Row(
            Modifier.fillMaxSize().padding(start = PageInset - 12.dp, end = PageInset).onFocusChanged {
                cold.has = it.hasFocus
                if (it.hasFocus) {
                    cold.had = true
                } else if (cold.had) {
                    // Moving between the list and the settings briefly reports no focus: only a lasting loss counts.
                    scope.launch {
                        withFrameNanos { }
                        withFrameNanos { }
                        if (!cold.has) {
                            cold.had = false
                            cold.lost = true
                        }
                    }
                }
            },
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Column(
                Modifier.width(270.dp).fillMaxHeight().focusRoom(6.dp).verticalScroll(rememberScrollState()).padding(horizontal = 6.dp)
                    .onKeyEvent { event ->
                        // Stacked rows share their edges, so the geometric search cannot be trusted for Right.
                        if (event.key == Key.DirectionRight) {
                            if (event.type == KeyEventType.KeyDown) enterDetail()
                            true
                        } else {
                            false
                        }
                    }
                    .then(StayInColumn)
                    .focusGroup().padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                ConsoleSettingsSections.forEach { (target, icon) ->
                    val label = settingsPageTitle(target)
                    val chosen = target == section
                    FocusSurface(
                        {
                            section = target
                            enterDetail()
                        },
                        // Short rows: the twelve sections fit the screen, like the PS5 settings list.
                        Modifier.fillMaxWidth().heightIn(min = 29.dp).remembered(memory, target.name).testTag("settings-section-${target.name.lowercase()}"),
                        tone = Tone.QUIET,
                        focusScale = 1.02f,
                        onFocus = {
                            if (it) {
                                if (cold.lost) {
                                    cold.lost = false
                                    restore()
                                } else {
                                    cold.inDetail = false
                                    inSettings = false
                                    section = target
                                }
                            }
                        },
                    ) { focused ->
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                Modifier.width(3.dp).heightIn(min = 18.dp).clip(RoundedCornerShape(2.dp))
                                    .background(if (chosen && !focused) ConsoleTone.Selected else Color.Transparent),
                            )
                            Icon(icon, null, Modifier.size(17.dp))
                            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .focusRequester(detailFocus)
                    .onFocusChanged {
                        inDetail = it.hasFocus
                        if (it.hasFocus) {
                            cold.inDetail = true
                            cold.lost = false
                            inSettings = true
                        }
                    }
                    .then(StayInColumn)
                    .focusGroup()
                    .onKeyEvent { event ->
                        // Left that no setting used (a slider, a tile row) goes back to the current section.
                        if (event.key == Key.DirectionLeft) {
                            if (event.type == KeyEventType.KeyDown) backToList()
                            true
                        } else {
                            false
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        if (inDetail && (event.key == Key.ButtonB || event.key == Key.Escape)) {
                            if (event.type == KeyEventType.KeyUp) backToList()
                            true
                        } else {
                            false
                        }
                    },
            ) {
                // A fresh column per section: its scroll position never leaks into the next section.
                key(section) {
                    Column(
                        // The hint bar is outside the scrolled area, so the focused row never slides under it.
                        Modifier.fillMaxSize().padding(bottom = LocalHintInset.current).focusRoom(
                            10.dp,
                        ).controllerVerticalScroll(
                            rememberScrollState(),
                        ).padding(start = 10.dp, end = 10.dp, bottom = 24.dp, top = 4.dp).widthIn(max = 860.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val prefix = section.name
                        CompositionLocalProvider(LocalRowFocus provides RowFocus { title -> Modifier.remembered(rows, "$prefix/$title") }) {
                            SettingsPageBody(controller, section, console)
                        }
                    }
                }
            }
        }
    }
    if (visited) {
        val row = rows.key?.takeIf { inSettings && it.startsWith(section.name + "/") }
        if (row != null) ovh.verbois.retrohub.ui.components.AutoFocus(rows.requester(row)) else RestoreFocus(memory, section.name)
    } else {
        val target = memory.requester(requested.name)
        LaunchedEffect(Unit) {
            section = requested
            withFrameNanos { }
            runCatching { target.requestFocus() }
            section = requested
            visited = true
        }
    }
}

/**
 * The list and the settings are two separate columns: Up and Down at the end of one never jump to the other.
 * Only Left and Right (handled above) cross from one column to the other. The settings column moves with
 * Previous and Next (see `controllerVerticalScroll`), so those directions stay in the column too.
 */
private val StayInColumn = Modifier.focusProperties {
    onExit = {
        when (requestedFocusDirection) {
            FocusDirection.Up, FocusDirection.Down, FocusDirection.Previous, FocusDirection.Next -> cancelFocusChange()
            else -> Unit
        }
    }
}

/** Where the focus was when a touch cleared it, so the next key can put it back. */
private class ColdFocus {
    var has = false
    var had = false
    var lost = false
    var inDetail = false
}

/** A settings page reached from a section (one console, its buttons, the changelog…), full screen. */
@Composable
private fun ConsoleSettingsSubPage(controller: UiController, page: SettingsPage, console: String?) {
    val games by controller.container.library.games.collectAsState()
    val title = settingsPageTitle(page, console, games.firstOrNull { it.id == console }?.title.orEmpty())
    ProvideHints(
        Hint(Pad.A, stringResource(Res.string.console_settings_hint_choose)),
        Hint(Pad.B, stringResource(Res.string.components_back)) { controller.back() },
    )
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    // Back from a deeper page puts the focus on the row that opened it, not on the first one.
    val rows = rememberFocusMemory()
    ConsolePage(title, Modifier.testTag("console-settings-page")) {
        Column(
            // Entering the group focuses its first control.
            Modifier.fillMaxSize().padding(bottom = LocalHintInset.current).focusRequester(first).controllerVerticalScroll(rememberScrollState())
                .padding(horizontal = PageInset).padding(bottom = 24.dp).widthIn(max = 1000.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompositionLocalProvider(LocalRowFocus provides RowFocus { name -> Modifier.remembered(rows, name) }) {
                SettingsPageBody(controller, page, console)
            }
        }
    }
    ovh.verbois.retrohub.ui.components.AutoFocus(rows.key?.let { rows.requester(it) } ?: first)
}
