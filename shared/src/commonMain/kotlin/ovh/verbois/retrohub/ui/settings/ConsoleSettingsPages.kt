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
import org.jetbrains.compose.resources.stringResource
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
        SectionLabel("Génération $generation")
        SettingsGroup {
            consoles.forEachIndexed { index, spec ->
                if (index > 0) GroupDivider()
                val custom = settings.consoles[spec.id]?.let { it != ConsoleSettings() } == true
                if (ovh.verbois.retrohub.ui.components.LocalConsoleStyle.current) {
                    // Console look: the console's icon, and only what the player can act on.
                    SettingRow(
                        spec.name,
                        icon = ovh.verbois.retrohub.ui.icons.ConsoleIcons.forConsole(spec.id),
                        value = when {
                            spec.cores.none { it in cores } -> "Indisponible"
                            spec.id in settings.hiddenConsoles -> "Masquée"
                            custom -> "Personnalisée"
                            else -> null
                        },
                        onClick = { controller.nav.go(Route.Settings(SettingsPage.CONSOLE, spec.id)) },
                    ) { Icon(ovh.verbois.retrohub.ui.icons.Lucide.ChevronRight, null, Modifier.size(18.dp)) }
                    return@forEachIndexed
                }
                SettingRow(
                    spec.name,
                    subtitle =
                    coreLabel(settings.console(spec.id).core ?: spec.cores.first()) +
                        when {
                            spec.cores.none { it in cores } -> " · indisponible dans cette version"
                            spec.id in settings.hiddenConsoles -> " · masquée"
                            custom -> " · personnalisé"
                            else -> ""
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
    SectionLabel("Consoles affichées")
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

/** Valeur « comme le reste de l’application » dans un choix facultatif. */
private const val DEFAULT_LABEL = "Comme l’application"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConsolePage(controller: UiController, id: String) {
    val container = controller.container
    val repo = container.settings
    val settings by repo.settings.collectAsState()
    val spec = Consoles[id] ?: return
    val console = settings.console(id)
    val update = { change: (ConsoleSettings) -> ConsoleSettings -> repo.update { it.withConsole(id, change) } }
    val core = console.core ?: spec.cores.first()
    val presets = listOf(RenderPreset.ORIGINAL, RenderPreset.HIGH_DEFINITION)
    val choices = if (CoreOptions.hasLegacyPicture(spec, console)) presets + listOf(null) else presets
    SettingsGroup {
        ChoiceRow(
            "Expérience visuelle",
            choices,
            CoreOptions.selectedPreset(spec, console),
            { it?.label ?: "Personnalisé (ancien)" },
            { v -> update { it.copy(renderPreset = v) } },
            subtitle = "Choisit le style de rendu des jeux.",
            icon = Lucide.Monitor,
            describe = {
                when (it) {
                    RenderPreset.ORIGINAL -> "Reproduit le rendu d’époque."
                    RenderPreset.HIGH_DEFINITION, RenderPreset.AUTOMATIC -> "Optimise l’image pour votre appareil."
                    null -> "Vos réglages précédents."
                }
            },
            recommended = RenderPreset.HIGH_DEFINITION,
        )
        GroupDivider()
        ChoiceRow(
            "Orientation",
            listOf<Orientation?>(null) + Orientation.entries,
            console.orientation,
            { it?.label ?: DEFAULT_LABEL },
            { v -> update { it.copy(orientation = v) } },
            subtitle = stringResource(Res.string.console_orientation_description),
            icon = Lucide.Smartphone,
        )
        if (CoreOptions.supportsWidescreen(id, core)) {
            GroupDivider()
            SwitchRow("Écran large (16:9)", console.widescreen == true, { v ->
                update { it.copy(widescreen = v) }
            }, subtitle = stringResource(Res.string.console_widescreen_description), icon = Lucide.Maximize)
        }
        if (CoreOptions.supportsBoot(core)) {
            GroupDivider()
            ChoiceRow("Démarrage", BootMode.entries, console.boot ?: CoreOptions.defaultBoot(id), { it.label }, { v ->
                update { it.copy(boot = v) }
            }, subtitle = stringResource(Res.string.console_boot_description), icon = Lucide.Power, recommended = CoreOptions.defaultBoot(id))
        }
        if (spec.cores.size > 1) {
            GroupDivider()
            ChoiceRow("Émulateur", spec.cores, core, ::coreLabel, { v ->
                container.preferences.setCore(id, v)
            }, subtitle = "Choisit le moteur qui lance les jeux.", icon = Lucide.Cpu, recommended = spec.cores.first())
        }
    }
    if (spec.dualScreen) {
        SectionLabel("Disposition des écrans")
        SettingsGroup {
            ChoiceRow(
                "En portrait",
                DsLayout.entries,
                console.dsLayoutPortrait ?: GameLayouts.defaultDsLayout(true),
                { it.label },
                { v -> update { it.copy(dsLayoutPortrait = v) } },
                stringResource(Res.string.console_ds_portrait_description),
                Lucide.Rows2,
                recommended = GameLayouts.defaultDsLayout(true),
            )
            GroupDivider()
            ChoiceRow(
                "En paysage",
                DsLayout.entries,
                console.dsLayoutLandscape ?: GameLayouts.defaultDsLayout(false),
                { it.label },
                { v -> update { it.copy(dsLayoutLandscape = v) } },
                stringResource(Res.string.console_ds_landscape_description),
                Lucide.Columns2,
                recommended = GameLayouts.defaultDsLayout(false),
            )
            GroupDivider()
            SwitchRow("Inverser les écrans", console.dsSwapScreens == true, { v ->
                update { it.copy(dsSwapScreens = v) }
            }, stringResource(Res.string.console_ds_swap_description), Lucide.RotateCw)
        }
    }
    SectionLabel("Commandes")
    SettingsGroup {
        ChoiceRow(
            "Disposition tactile",
            listOf<TouchPreset?>(null) + TouchPreset.entries,
            console.touchPreset,
            { it?.label ?: "Selon l’appareil (${settings.touchPreset.label})" },
            { value -> update { it.copy(touchPreset = value) } },
            subtitle = "Règle la place des boutons à l’écran.",
            icon = Lucide.Hand,
        )
        GroupDivider()
        if (CoreOptions.supportsAnalog(id)) {
            SwitchRow("Manette analogique (DualShock)", console.analog == true, { v ->
                update { it.copy(analog = v) }
            }, stringResource(Res.string.console_analog_description), Lucide.Joystick)
            GroupDivider()
        }
        NavigationRow(
            "Boutons de la manette",
            Lucide.Gamepad2,
            { controller.nav.go(Route.Settings(SettingsPage.REMAP, id)) },
            subtitle = "Réaffecte les touches de la manette.",
            value = if (console.remap.isEmpty()) "Disposition d’origine" else "${console.remap.size} bouton(s) changé(s)",
        )
        if (console.touchLayout.isNotEmpty()) {
            GroupDivider()
            SettingRow(
                "Rétablir la place des commandes tactiles",
                subtitle = "Replace les boutons à leur position d’origine.",
                icon = Lucide.Move,
                onClick = { update { it.copy(touchLayout = emptyMap()) } },
            )
        }
    }
    val turboKeys = remember(id) { turboCandidates(spec.pad) }
    SectionLabel("Tir automatique")
    Text("Répète les boutons choisis quand ils sont maintenus.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        turboKeys.forEach { (key, label) ->
            val on = key.name in console.turbo
            FilterChip(label, on, { update { it.copy(turbo = if (on) it.turbo - key.name else it.turbo + key.name) } })
        }
    }
    SettingsGroup {
        if (settings.consoles[id] != null) {
            SettingRow(
                "Rétablir les réglages conseillés",
                subtitle = "Remet les choix d’origine de cette console.",
                icon = Lucide.RotateCcw,
                onClick = { repo.update { it.copy(consoles = it.consoles - id) } },
            )
            GroupDivider()
        }
        NavigationRow("Réglages avancés", Lucide.SlidersHorizontal, {
            controller.nav.go(Route.Settings(SettingsPage.CONSOLE_ADVANCED, id))
        }, "Ajuste le rendu et la fluidité.")
    }
}

/** Boutons d’action d’une manette, avec le libellé de la console. */
private fun turboCandidates(layout: ovh.verbois.retrohub.emulation.PadLayout): List<Pair<PadKey, String>> {
    val spec = padSpec(layout)
    return spec.face.map { it.key to it.label } + spec.shoulders.map { it.key to it.label }
}

/** Libellé d’une touche de manette Android (codes KeyEvent). */
fun keyLabel(code: Int): String = when (code) {
    19 -> "Croix haut"
    20 -> "Croix bas"
    21 -> "Croix gauche"
    22 -> "Croix droite"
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
    else -> "Touche $code"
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
internal fun RemapPage(controller: UiController, id: String) {
    val repo = controller.container.settings
    val settings by repo.settings.collectAsState()
    val gamepad by controller.container.platform.gamepadConnected.collectAsState()
    val console = settings.console(id)
    var waiting by remember { mutableStateOf<PadKey?>(null) }
    DisposableEffect(waiting) {
        val key = waiting
        controller.keyCapture =
            if (key == null) {
                null
            } else {
                { code ->
                    repo.update { it.withConsole(id) { c -> c.copy(remap = c.remap.filterValues { v -> v != code } + (key.name to code)) } }
                    waiting = null
                }
            }
        onDispose { controller.keyCapture = null }
    }
    Text(
        if (gamepad) {
            "Choisissez un bouton, puis appuyez sur la touche voulue."
        } else {
            "Aucune manette branchée."
        },
        style = MaterialTheme.typography.bodyMedium,
        color = Palette.TextDim,
    )
    SettingsGroup {
        RemapKeys.forEachIndexed { index, (key, label) ->
            if (index > 0) GroupDivider()
            val code = console.remap[key.name]
            SettingRow(
                "Bouton $label",
                subtitle =
                when {
                    waiting == key -> "Appuyez sur une touche de la manette…"
                    code != null -> "Touche ${keyLabel(code)}"
                    else -> "Touche d’origine"
                },
                icon = if (waiting == key) Lucide.Keyboard else Lucide.Gamepad2,
                onClick = if (gamepad) ({ waiting = if (waiting == key) null else key }) else null,
            )
        }
    }
    if (console.remap.isNotEmpty()) {
        GlassButton("Disposition d’origine", { repo.update { it.withConsole(id) { c -> c.copy(remap = emptyMap()) } } }, icon = Lucide.RotateCcw)
    }
}
