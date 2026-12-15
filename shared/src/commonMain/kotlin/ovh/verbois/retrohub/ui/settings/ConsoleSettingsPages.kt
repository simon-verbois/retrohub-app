package ovh.verbois.retrohub.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.emulation.AppSettings
import ovh.verbois.retrohub.emulation.BootMode
import ovh.verbois.retrohub.emulation.ConsoleSettings
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.emulation.CoreOptions
import ovh.verbois.retrohub.emulation.DsLayout
import ovh.verbois.retrohub.emulation.GameLayouts
import ovh.verbois.retrohub.emulation.Orientation
import ovh.verbois.retrohub.emulation.PadKey
import ovh.verbois.retrohub.emulation.RenderPreset
import ovh.verbois.retrohub.emulation.TouchPreset
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.console_analog_description
import ovh.verbois.retrohub.resources.console_boot_description
import ovh.verbois.retrohub.resources.console_ds_landscape_description
import ovh.verbois.retrohub.resources.console_ds_portrait_description
import ovh.verbois.retrohub.resources.console_ds_swap_description
import ovh.verbois.retrohub.resources.console_orientation_description
import ovh.verbois.retrohub.resources.console_widescreen_description
import ovh.verbois.retrohub.resources.settings_console_advanced_description
import ovh.verbois.retrohub.resources.settings_console_analog
import ovh.verbois.retrohub.resources.settings_console_boot
import ovh.verbois.retrohub.resources.settings_console_core_customized
import ovh.verbois.retrohub.resources.settings_console_core_hidden
import ovh.verbois.retrohub.resources.settings_console_core_unavailable
import ovh.verbois.retrohub.resources.settings_console_emulator
import ovh.verbois.retrohub.resources.settings_console_emulator_description
import ovh.verbois.retrohub.resources.settings_console_hd_description
import ovh.verbois.retrohub.resources.settings_console_legacy
import ovh.verbois.retrohub.resources.settings_console_legacy_description
import ovh.verbois.retrohub.resources.settings_console_orientation
import ovh.verbois.retrohub.resources.settings_console_original_description
import ovh.verbois.retrohub.resources.settings_console_remap_description
import ovh.verbois.retrohub.resources.settings_console_reset
import ovh.verbois.retrohub.resources.settings_console_reset_description
import ovh.verbois.retrohub.resources.settings_console_touch_layout
import ovh.verbois.retrohub.resources.settings_console_touch_layout_description
import ovh.verbois.retrohub.resources.settings_console_visual
import ovh.verbois.retrohub.resources.settings_console_visual_description
import ovh.verbois.retrohub.resources.settings_console_widescreen
import ovh.verbois.retrohub.resources.settings_customized
import ovh.verbois.retrohub.resources.settings_ds_landscape
import ovh.verbois.retrohub.resources.settings_ds_layouts
import ovh.verbois.retrohub.resources.settings_ds_portrait
import ovh.verbois.retrohub.resources.settings_ds_swap
import ovh.verbois.retrohub.resources.settings_game_reset
import ovh.verbois.retrohub.resources.settings_generation
import ovh.verbois.retrohub.resources.settings_hidden
import ovh.verbois.retrohub.resources.settings_key_dpad_down
import ovh.verbois.retrohub.resources.settings_key_dpad_left
import ovh.verbois.retrohub.resources.settings_key_dpad_right
import ovh.verbois.retrohub.resources.settings_key_dpad_up
import ovh.verbois.retrohub.resources.settings_key_unknown
import ovh.verbois.retrohub.resources.settings_like_app
import ovh.verbois.retrohub.resources.settings_like_console
import ovh.verbois.retrohub.resources.settings_page_console_advanced
import ovh.verbois.retrohub.resources.settings_page_remap
import ovh.verbois.retrohub.resources.settings_per_device
import ovh.verbois.retrohub.resources.settings_remap_button
import ovh.verbois.retrohub.resources.settings_remap_changed
import ovh.verbois.retrohub.resources.settings_remap_default
import ovh.verbois.retrohub.resources.settings_remap_key
import ovh.verbois.retrohub.resources.settings_remap_no_gamepad
import ovh.verbois.retrohub.resources.settings_remap_original
import ovh.verbois.retrohub.resources.settings_remap_pick
import ovh.verbois.retrohub.resources.settings_remap_press
import ovh.verbois.retrohub.resources.settings_section_controls
import ovh.verbois.retrohub.resources.settings_touch_reset
import ovh.verbois.retrohub.resources.settings_touch_reset_description
import ovh.verbois.retrohub.resources.settings_turbo
import ovh.verbois.retrohub.resources.settings_turbo_description
import ovh.verbois.retrohub.resources.settings_unavailable
import ovh.verbois.retrohub.resources.settings_visible_consoles
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.ChoiceRow
import ovh.verbois.retrohub.ui.components.ConsoleTone
import ovh.verbois.retrohub.ui.components.FilterChip
import ovh.verbois.retrohub.ui.components.FocusFill
import ovh.verbois.retrohub.ui.components.GlassButton
import ovh.verbois.retrohub.ui.components.GroupDivider
import ovh.verbois.retrohub.ui.components.LocalConsoleStyle
import ovh.verbois.retrohub.ui.components.NavigationRow
import ovh.verbois.retrohub.ui.components.SectionLabel
import ovh.verbois.retrohub.ui.components.SettingRow
import ovh.verbois.retrohub.ui.components.SettingsGroup
import ovh.verbois.retrohub.ui.components.SwitchRow
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.nav.SettingsPage
import ovh.verbois.retrohub.ui.play.padSpec
import ovh.verbois.retrohub.ui.theme.Palette

@Composable
internal fun ConsolesPage(controller: UiController) {
    val settings by controller.container.settings.settings.collectAsState()
    val cores = remember { controller.container.platform.availableCores() }
    VisibleConsoles(controller)
    Consoles.all.groupBy { it.generation }.toSortedMap().forEach { (generation, consoles) ->
        SectionLabel(stringResource(Res.string.settings_generation, generation))
        SettingsGroup {
            consoles.forEachIndexed { index, spec ->
                if (index > 0) GroupDivider()
                val custom = settings.consoles[spec.id]?.let { it != ConsoleSettings() } == true
                val unavailable = spec.cores.none { it in cores }
                val hidden = spec.id in settings.hiddenConsoles
                if (ovh.verbois.retrohub.ui.components.LocalConsoleStyle.current) {
                    // Console look: the console's icon, and only what the player can act on.
                    SettingRow(
                        spec.name,
                        icon = ovh.verbois.retrohub.ui.icons.ConsoleIcons.forConsole(spec.id),
                        value = when {
                            unavailable -> stringResource(Res.string.settings_unavailable)
                            hidden -> stringResource(Res.string.settings_hidden)
                            custom -> stringResource(Res.string.settings_customized)
                            else -> null
                        },
                        onClick = { controller.nav.go(Route.Settings(SettingsPage.CONSOLE, spec.id)) },
                    ) { Icon(ovh.verbois.retrohub.ui.icons.Lucide.ChevronRight, null, Modifier.size(18.dp)) }
                    return@forEachIndexed
                }
                val core = coreLabel(settings.console(spec.id).core ?: spec.cores.first())
                SettingRow(
                    spec.name,
                    subtitle =
                    when {
                        unavailable -> stringResource(Res.string.settings_console_core_unavailable, core)
                        hidden -> stringResource(Res.string.settings_console_core_hidden, core)
                        custom -> stringResource(Res.string.settings_console_core_customized, core)
                        else -> core
                    },
                    onClick = { controller.nav.go(Route.Settings(SettingsPage.CONSOLE, spec.id)) },
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color(spec.color)))
                }
            }
        }
    }
}

/** Which consoles the home shows: a grid of equal tiles in the console look, so every direction has a neighbour. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisibleConsoles(controller: UiController) {
    val repo = controller.container.settings
    val settings by repo.settings.collectAsState()
    val toggle = { id: String, shown: Boolean ->
        repo.update { it.copy(hiddenConsoles = if (shown) it.hiddenConsoles + id else it.hiddenConsoles - id) }
    }
    SectionLabel(stringResource(Res.string.settings_visible_consoles))
    if (!LocalConsoleStyle.current) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Consoles.all.forEach { spec ->
                val shown = spec.id !in settings.hiddenConsoles
                FilterChip(spec.shortName, shown, { toggle(spec.id, shown) }, dot = Color(spec.color))
            }
        }
        return
    }
    val columns = 4
    val tiles = remember { List(Consoles.all.size) { FocusRequester() } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Consoles.all.chunked(columns).forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { column, spec ->
                    val index = rowIndex * columns + column
                    val shown = spec.id !in settings.hiddenConsoles
                    FocusFill(
                        { toggle(spec.id, shown) },
                        Modifier.weight(1f).heightIn(min = 42.dp).focusRequester(tiles[index]).onKeyEvent { event ->
                            // Left and Right stay on the row; Left from the first tile goes back to the section list.
                            val target = when (event.key) {
                                Key.DirectionLeft -> if (column == 0) return@onKeyEvent false else index - 1
                                Key.DirectionRight -> if (column == row.lastIndex) null else index + 1
                                else -> return@onKeyEvent false
                            }
                            if (event.type == KeyEventType.KeyDown && target != null) runCatching { tiles[target].requestFocus() }
                            true
                        }.semantics {
                            role = Role.Checkbox
                            toggleableState = ToggleableState(shown)
                        },
                        rest = if (shown) ConsoleTone.Selected else ConsoleTone.Rest,
                        restContent = if (shown) ConsoleTone.OnSelected else Color.White,
                        role = Role.Checkbox,
                        focusScale = 1.03f,
                        frame = true,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                spec.shortName,
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (shown) Icon(Lucide.Check, null, Modifier.size(16.dp))
                        }
                    }
                }
                // A short last row keeps the same tile width.
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Where a console settings page reads and writes: the console itself, or one game ([gameId]) whose own choices
 * sit on top of the console's.
 */
internal class SettingsTarget(val console: String, val gameId: String? = null) {
    fun read(settings: AppSettings): ConsoleSettings = settings.consoleFor(console, gameId)

    fun write(settings: AppSettings, change: (ConsoleSettings) -> ConsoleSettings): AppSettings =
        if (gameId == null) settings.withConsole(console, change) else settings.withGameChange(console, gameId, change)

    /** The settings as this target sees them, for computing what a value would default to. */
    fun view(settings: AppSettings): AppSettings = settings.forGame(console, gameId)

    fun routeTo(page: SettingsPage, game: SettingsPage): Route.Settings = if (gameId == null) Route.Settings(page, console) else Route.Settings(game, gameId)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConsolePage(controller: UiController, id: String, gameId: String? = null) {
    val container = controller.container
    val repo = container.settings
    val settings by repo.settings.collectAsState()
    val spec = Consoles[id] ?: return
    val target = remember(id, gameId) { SettingsTarget(id, gameId) }
    val console = target.read(settings)
    val update = { change: (ConsoleSettings) -> ConsoleSettings -> repo.update { target.write(it, change) } }
    val core = console.core ?: spec.cores.first()
    val presets = listOf(RenderPreset.ORIGINAL, RenderPreset.HIGH_DEFINITION)
    val choices = if (CoreOptions.hasLegacyPicture(spec, console)) presets + listOf(null) else presets
    // A choice of "same as the application" for the optional values below.
    val likeApp = stringResource(if (gameId == null) Res.string.settings_like_app else Res.string.settings_like_console)
    val presetLabels = labelsBy(choices) { stringResource(it?.label ?: Res.string.settings_console_legacy) }
    val presetDescriptions = labelsBy(choices) {
        stringResource(
            when (it) {
                RenderPreset.ORIGINAL -> Res.string.settings_console_original_description
                RenderPreset.HIGH_DEFINITION, RenderPreset.AUTOMATIC -> Res.string.settings_console_hd_description
                null -> Res.string.settings_console_legacy_description
            },
        )
    }
    val orientationLabels = rememberLabels(Orientation.entries) { it.label }
    SettingsGroup {
        ChoiceRow(
            stringResource(Res.string.settings_console_visual),
            choices,
            CoreOptions.selectedPreset(spec, console),
            presetLabels,
            { v -> update { it.copy(renderPreset = v) } },
            subtitle = stringResource(Res.string.settings_console_visual_description),
            icon = Lucide.Monitor,
            describe = presetDescriptions,
            recommended = RenderPreset.HIGH_DEFINITION,
        )
        GroupDivider()
        ChoiceRow(
            stringResource(Res.string.settings_console_orientation),
            listOf<Orientation?>(null) + Orientation.entries,
            console.orientation,
            { it?.let(orientationLabels) ?: likeApp },
            { v -> update { it.copy(orientation = v) } },
            subtitle = stringResource(Res.string.console_orientation_description),
            icon = Lucide.Smartphone,
        )
        if (CoreOptions.supportsWidescreen(id, core)) {
            GroupDivider()
            SwitchRow(stringResource(Res.string.settings_console_widescreen), console.widescreen == true, { v ->
                update { it.copy(widescreen = v) }
            }, subtitle = stringResource(Res.string.console_widescreen_description), icon = Lucide.Maximize)
        }
        if (CoreOptions.supportsBoot(core)) {
            GroupDivider()
            ChoiceRow(
                stringResource(Res.string.settings_console_boot),
                BootMode.entries,
                console.boot ?: CoreOptions.defaultBoot(id),
                rememberLabels(BootMode.entries) { it.label },
                { v -> update { it.copy(boot = v) } },
                subtitle = stringResource(Res.string.console_boot_description),
                icon = Lucide.Power,
                recommended = CoreOptions.defaultBoot(id),
            )
        }
        if (spec.cores.size > 1) {
            GroupDivider()
            ChoiceRow(stringResource(Res.string.settings_console_emulator), spec.cores, core, ::coreLabel, { v ->
                if (gameId == null) container.preferences.setCore(id, v) else update { it.copy(core = v) }
            }, subtitle = stringResource(Res.string.settings_console_emulator_description), icon = Lucide.Cpu, recommended = spec.cores.first())
        }
    }
    if (spec.dualScreen) {
        val layoutLabels = rememberLabels(DsLayout.entries) { it.label }
        SectionLabel(stringResource(Res.string.settings_ds_layouts))
        SettingsGroup {
            ChoiceRow(
                stringResource(Res.string.settings_ds_portrait),
                DsLayout.entries,
                console.dsLayoutPortrait ?: GameLayouts.defaultDsLayout(true),
                layoutLabels,
                { v -> update { it.copy(dsLayoutPortrait = v) } },
                stringResource(Res.string.console_ds_portrait_description),
                Lucide.Rows2,
                recommended = GameLayouts.defaultDsLayout(true),
            )
            GroupDivider()
            ChoiceRow(
                stringResource(Res.string.settings_ds_landscape),
                DsLayout.entries,
                console.dsLayoutLandscape ?: GameLayouts.defaultDsLayout(false),
                layoutLabels,
                { v -> update { it.copy(dsLayoutLandscape = v) } },
                stringResource(Res.string.console_ds_landscape_description),
                Lucide.Columns2,
                recommended = GameLayouts.defaultDsLayout(false),
            )
            GroupDivider()
            SwitchRow(stringResource(Res.string.settings_ds_swap), console.dsSwapScreens == true, { v ->
                update { it.copy(dsSwapScreens = v) }
            }, stringResource(Res.string.console_ds_swap_description), Lucide.RotateCw)
        }
    }
    val touchLabels = rememberLabels(TouchPreset.entries) { it.label }
    val perDevice = if (gameId == null) {
        stringResource(Res.string.settings_per_device, touchLabels(settings.touchPreset))
    } else {
        likeApp
    }
    SectionLabel(stringResource(Res.string.settings_section_controls))
    SettingsGroup {
        ChoiceRow(
            stringResource(Res.string.settings_console_touch_layout),
            listOf<TouchPreset?>(null) + TouchPreset.entries,
            console.touchPreset,
            { it?.let(touchLabels) ?: perDevice },
            { value -> update { it.copy(touchPreset = value) } },
            subtitle = stringResource(Res.string.settings_console_touch_layout_description),
            icon = Lucide.Hand,
        )
        GroupDivider()
        if (CoreOptions.supportsAnalog(id)) {
            SwitchRow(stringResource(Res.string.settings_console_analog), console.analog == true, { v ->
                update { it.copy(analog = v) }
            }, stringResource(Res.string.console_analog_description), Lucide.Joystick)
            GroupDivider()
        }
        NavigationRow(
            stringResource(Res.string.settings_page_remap),
            Lucide.Gamepad2,
            { controller.nav.go(target.routeTo(SettingsPage.REMAP, SettingsPage.GAME_REMAP)) },
            subtitle = stringResource(Res.string.settings_console_remap_description),
            value = if (console.remap.isEmpty()) {
                stringResource(Res.string.settings_remap_original)
            } else {
                pluralStringResource(Res.plurals.settings_remap_changed, console.remap.size, console.remap.size)
            },
        )
        if (console.touchLayout.isNotEmpty()) {
            GroupDivider()
            SettingRow(
                stringResource(Res.string.settings_touch_reset),
                subtitle = stringResource(Res.string.settings_touch_reset_description),
                icon = Lucide.Move,
                onClick = { update { it.copy(touchLayout = emptyMap()) } },
            )
        }
    }
    val turboKeys = remember(id) { turboCandidates(spec.pad) }
    SectionLabel(stringResource(Res.string.settings_turbo))
    Text(stringResource(Res.string.settings_turbo_description), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        turboKeys.forEach { (key, label) ->
            val on = key.name in console.turbo
            FilterChip(label, on, { update { it.copy(turbo = if (on) it.turbo - key.name else it.turbo + key.name) } })
        }
    }
    SettingsGroup {
        if (gameId == null && settings.consoles[id] != null) {
            SettingRow(
                stringResource(Res.string.settings_console_reset),
                subtitle = stringResource(Res.string.settings_console_reset_description),
                icon = Lucide.RotateCcw,
                onClick = { repo.update { it.copy(consoles = it.consoles - id) } },
            )
            GroupDivider()
        }
        if (gameId != null && settings.gameSettings[gameId] != null) {
            SettingRow(
                stringResource(Res.string.settings_game_reset),
                icon = Lucide.RotateCcw,
                onClick = { repo.update { it.copy(gameSettings = it.gameSettings - gameId) } },
            )
            GroupDivider()
        }
        NavigationRow(stringResource(Res.string.settings_page_console_advanced), Lucide.SlidersHorizontal, {
            controller.nav.go(target.routeTo(SettingsPage.CONSOLE_ADVANCED, SettingsPage.GAME_ADVANCED))
        }, stringResource(Res.string.settings_console_advanced_description))
    }
}

/** The action buttons of a controller, with the console's own label. */
private fun turboCandidates(layout: ovh.verbois.retrohub.emulation.PadLayout): List<Pair<PadKey, String>> {
    val spec = padSpec(layout)
    return spec.face.map { it.key to it.label } + spec.shoulders.map { it.key to it.label }
}

/** Label of an Android controller key (KeyEvent codes). */
@Composable
fun keyLabel(code: Int): String = when (code) {
    19 -> stringResource(Res.string.settings_key_dpad_up)
    20 -> stringResource(Res.string.settings_key_dpad_down)
    21 -> stringResource(Res.string.settings_key_dpad_left)
    22 -> stringResource(Res.string.settings_key_dpad_right)
    96 -> "A"
    97 -> "B"
    98 -> "C"
    99 -> "X"
    100 -> "Y"
    101 -> "Z"
    102 -> "L1"
    103 -> "R1"
    104 -> "L2"
    105 -> "R2"
    106 -> "L3"
    107 -> "R3"
    108 -> "Start"
    109 -> "Select"
    110 -> "Guide"
    else -> stringResource(Res.string.settings_key_unknown, code)
}

private val RemapKeys =
    listOf(
        PadKey.A to "A",
        PadKey.B to "B",
        PadKey.X to "X",
        PadKey.Y to "Y",
        PadKey.L to "L",
        PadKey.R to "R",
        PadKey.L2 to "L2",
        PadKey.R2 to "R2",
        PadKey.L3 to "L3",
        PadKey.R3 to "R3",
        PadKey.START to "Start",
        PadKey.SELECT to "Select",
    )

@Composable
internal fun RemapPage(controller: UiController, id: String, gameId: String? = null) {
    val repo = controller.container.settings
    val settings by repo.settings.collectAsState()
    val gamepad by controller.container.platform.gamepadConnected.collectAsState()
    val target = remember(id, gameId) { SettingsTarget(id, gameId) }
    val console = target.read(settings)
    var waiting by remember { mutableStateOf<PadKey?>(null) }
    DisposableEffect(waiting) {
        val key = waiting
        controller.keyCapture =
            if (key == null) {
                null
            } else {
                { code ->
                    repo.update { target.write(it) { c -> c.copy(remap = c.remap.filterValues { v -> v != code } + (key.name to code)) } }
                    waiting = null
                }
            }
        onDispose { controller.keyCapture = null }
    }
    Text(
        stringResource(if (gamepad) Res.string.settings_remap_pick else Res.string.settings_remap_no_gamepad),
        style = MaterialTheme.typography.bodyMedium,
        color = Palette.TextDim,
    )
    SettingsGroup {
        RemapKeys.forEachIndexed { index, (key, label) ->
            if (index > 0) GroupDivider()
            val code = console.remap[key.name]
            SettingRow(
                stringResource(Res.string.settings_remap_button, label),
                subtitle =
                when {
                    waiting == key -> stringResource(Res.string.settings_remap_press)
                    code != null -> stringResource(Res.string.settings_remap_key, keyLabel(code))
                    else -> stringResource(Res.string.settings_remap_default)
                },
                icon = if (waiting == key) Lucide.Keyboard else Lucide.Gamepad2,
                onClick = if (gamepad) ({ waiting = if (waiting == key) null else key }) else null,
            )
        }
    }
    if (console.remap.isNotEmpty()) {
        GlassButton(stringResource(Res.string.settings_remap_original), {
            repo.update { target.write(it) { c -> c.copy(remap = emptyMap()) } }
        }, icon = Lucide.RotateCcw)
    }
}
