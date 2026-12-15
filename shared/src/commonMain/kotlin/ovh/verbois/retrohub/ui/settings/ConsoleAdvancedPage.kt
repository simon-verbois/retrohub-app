package ovh.verbois.retrohub.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.emulation.AdvancedVideoSettings
import ovh.verbois.retrohub.emulation.ConsoleSettings
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.emulation.CoreOptions
import ovh.verbois.retrohub.emulation.FrameSkip
import ovh.verbois.retrohub.emulation.GraphicsApi
import ovh.verbois.retrohub.emulation.Shader
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.console_fast_forward_description
import ovh.verbois.retrohub.resources.console_frameskip_description
import ovh.verbois.retrohub.resources.console_pixels_description
import ovh.verbois.retrohub.resources.console_resolution_description
import ovh.verbois.retrohub.resources.console_shader_description
import ovh.verbois.retrohub.resources.settings_advanced_fast_forward
import ovh.verbois.retrohub.resources.settings_advanced_filter
import ovh.verbois.retrohub.resources.settings_advanced_frame_skip
import ovh.verbois.retrohub.resources.settings_advanced_graphics
import ovh.verbois.retrohub.resources.settings_advanced_pixels
import ovh.verbois.retrohub.resources.settings_advanced_resolution
import ovh.verbois.retrohub.resources.settings_default
import ovh.verbois.retrohub.resources.settings_default_value
import ovh.verbois.retrohub.resources.settings_disabled
import ovh.verbois.retrohub.resources.settings_enabled
import ovh.verbois.retrohub.resources.settings_frame_skip_every_other
import ovh.verbois.retrohub.resources.settings_resolution_original
import ovh.verbois.retrohub.resources.settings_section_controls
import ovh.verbois.retrohub.resources.settings_section_image
import ovh.verbois.retrohub.resources.settings_section_smoothness
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.ChoiceRow
import ovh.verbois.retrohub.ui.components.GroupDivider
import ovh.verbois.retrohub.ui.components.SectionLabel
import ovh.verbois.retrohub.ui.components.SettingsGroup
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.play.CoreOptionText

@Composable
internal fun ConsoleAdvancedPage(controller: UiController, id: String, gameId: String? = null) {
    val spec = Consoles[id] ?: return
    val repo = controller.container.settings
    val settings by repo.settings.collectAsState()
    val target = remember(id, gameId) { SettingsTarget(id, gameId) }
    val console = target.read(settings)
    val core = console.core ?: spec.cores.first()
    val device = controller.container.platform.deviceClass
    val effective = CoreOptions.pictureSettings(console, core)
    val maxResolution = CoreOptions.maxResolution(id, core)
    val editable = CoreOptions.playerOptions(core, id)
    val defaultSettings = target.view(settings).withConsole(id) {
        it.copy(shader = null, resolution = null, advancedVideo = it.advancedVideo - core)
    }
    fun updateVideo(clearLegacy: (ConsoleSettings) -> ConsoleSettings = { it }, change: (AdvancedVideoSettings) -> AdvancedVideoSettings) {
        repo.update { app ->
            target.write(app) {
                val updated = change(it.advancedVideo[core] ?: AdvancedVideoSettings())
                val byCore = if (updated == AdvancedVideoSettings()) it.advancedVideo - core else it.advancedVideo + (core to updated)
                clearLegacy(it).copy(advancedVideo = byCore)
            }
        }
    }
    SectionLabel(stringResource(Res.string.settings_section_image))
    SettingsGroup {
        val filters = if (maxResolution == 1 && id != "nds" && core != "swanstation") {
            listOf(null, Shader.SHARP, Shader.SMOOTH, Shader.UPSCALE)
        } else {
            listOf(null, Shader.SHARP, Shader.SMOOTH)
        }
        val filterLabels = labelsBy(filters) { filter ->
            if (filter != null) {
                stringResource(filter.label)
            } else {
                stringResource(Res.string.settings_default_value, stringResource(CoreOptions.shader(spec, defaultSettings, core).label))
            }
        }
        ChoiceRow(
            stringResource(Res.string.settings_advanced_filter),
            filters,
            effective.shader,
            filterLabels,
            { value ->
                updateVideo({ if (value == null) it.copy(shader = null) else it }) { it.copy(shader = value) }
            },
            subtitle = stringResource(Res.string.console_shader_description),
            icon = Lucide.Monitor,
        )
        if (CoreOptions.supportsVulkan(core)) {
            GroupDivider()
            val apis = listOf(null, GraphicsApi.OPENGL, GraphicsApi.VULKAN)
            val apiLabels = labelsBy(apis) { stringResource((it ?: GraphicsApi.AUTO).label) }
            ChoiceRow(
                stringResource(Res.string.settings_advanced_graphics),
                apis,
                console.advancedVideo[core]?.graphics,
                apiLabels,
                { value -> updateVideo { it.copy(graphics = value) } },
                icon = Lucide.Monitor,
            )
        }
        if (maxResolution > 1) {
            GroupDivider()
            val default = CoreOptions.resolution(spec, defaultSettings, device, core)
            val original = stringResource(Res.string.settings_resolution_original)
            val resolutionLabels = labelsBy((1..maxResolution).toList()) {
                when {
                    id == "n64" -> CoreOptions.n64ScreenSize(it).replace("x", " × ")
                    it == 1 -> original
                    else -> "×$it"
                }
            }
            val defaultResolution = stringResource(Res.string.settings_default_value, resolutionLabels(default))
            ChoiceRow(
                stringResource(Res.string.settings_advanced_resolution),
                listOf(null) + (1..maxResolution),
                effective.resolution,
                { scale -> scale?.let(resolutionLabels) ?: defaultResolution },
                { value ->
                    updateVideo({ if (value == null) it.copy(resolution = null) else it }) { it.copy(resolution = value) }
                },
                subtitle = stringResource(Res.string.console_resolution_description),
                icon = Lucide.Maximize,
            )
        }
        if (CoreOptions.supportsIntegerScale(id)) {
            GroupDivider()
            val enabled = stringResource(Res.string.settings_enabled)
            val disabled = stringResource(Res.string.settings_disabled)
            val defaultDisabled = stringResource(Res.string.settings_default_value, disabled)
            ChoiceRow(
                stringResource(Res.string.settings_advanced_pixels),
                listOf(null, true, false),
                effective.integerScale,
                { value ->
                    when (value) {
                        true -> enabled
                        false -> disabled
                        null -> defaultDisabled
                    }
                },
                { value ->
                    updateVideo({ if (value == null) it.copy(integerScale = null) else it }) { it.copy(integerScale = value) }
                },
                subtitle = stringResource(Res.string.console_pixels_description),
                icon = Lucide.ScanLine,
            )
        }
        if (editable.isNotEmpty()) {
            val clean = target.view(settings).withConsole(id) {
                it.copy(options = it.options - editable.keys, optionsByCore = it.optionsByCore - core)
            }
            val defaults = CoreOptions.build(spec, core, clean, device, controller.portrait)
            val defaultLabel = stringResource(Res.string.settings_default)
            for ((key, choices) in editable) {
                GroupDivider()
                val saved = console.optionsByCore[core]?.get(key) ?: console.options[key]
                val options = listOf(null) + choices
                val valueLabels = labelsBy(options) { value ->
                    if (value != null) {
                        CoreOptionText.pictureValue(key, value)
                    } else {
                        defaults[key]?.let { stringResource(Res.string.settings_default_value, CoreOptionText.pictureValue(key, it)) } ?: defaultLabel
                    }
                }
                ChoiceRow(
                    CoreOptionText.pictureLabel(key),
                    options,
                    saved?.takeIf { it in choices },
                    valueLabels,
                    { value ->
                        repo.update { app ->
                            target.write(app) {
                                val current = it.optionsByCore[core].orEmpty()
                                val updated = if (value == null) current - key else current + (key to value)
                                val byCore = if (updated.isEmpty()) it.optionsByCore - core else it.optionsByCore + (core to updated)
                                it.copy(options = it.options - key, optionsByCore = byCore)
                            }
                        }
                    },
                    subtitle = CoreOptionText.pictureDescription(key),
                    icon = Lucide.Palette,
                )
            }
        }
    }
    if (CoreOptions.supportsFrameSkip(core)) {
        SectionLabel(stringResource(Res.string.settings_section_smoothness))
        SettingsGroup {
            val frameSkipLabels = labelsBy(FrameSkip.entries) {
                when {
                    it == FrameSkip.AUTO -> stringResource(Res.string.settings_default_value, stringResource(FrameSkip.OFF.label))
                    core == "flycast" && it == FrameSkip.ON -> stringResource(Res.string.settings_frame_skip_every_other)
                    else -> stringResource(it.label)
                }
            }
            ChoiceRow(
                stringResource(Res.string.settings_advanced_frame_skip),
                FrameSkip.entries,
                effective.frameSkip ?: FrameSkip.AUTO,
                frameSkipLabels,
                { value ->
                    updateVideo({ if (value == FrameSkip.AUTO) it.copy(frameSkip = null) else it }) {
                        it.copy(frameSkip = value.takeUnless { it == FrameSkip.AUTO })
                    }
                },
                subtitle = stringResource(Res.string.console_frameskip_description),
                icon = Lucide.Gauge,
                recommended = FrameSkip.AUTO,
            )
        }
    }
    SectionLabel(stringResource(Res.string.settings_section_controls))
    SettingsGroup {
        ChoiceRow(
            stringResource(Res.string.settings_advanced_fast_forward),
            listOf(2, 3, 4, 6),
            console.fastForwardSpeed ?: 3,
            { "×$it" },
            { speed -> repo.update { target.write(it) { old -> old.copy(fastForwardSpeed = speed.takeUnless { it == 3 }) } } },
            subtitle = stringResource(Res.string.console_fast_forward_description),
            icon = Lucide.FastForward,
            recommended = 3,
        )
    }
}
