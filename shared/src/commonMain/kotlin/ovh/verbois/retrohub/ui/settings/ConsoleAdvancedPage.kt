package ovh.verbois.retrohub.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.emulation.AdvancedVideoSettings
import ovh.verbois.retrohub.emulation.ConsoleSettings
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.emulation.CoreOptions
import ovh.verbois.retrohub.emulation.FrameSkip
import ovh.verbois.retrohub.emulation.Shader
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.console_fast_forward_description
import ovh.verbois.retrohub.resources.console_frameskip_description
import ovh.verbois.retrohub.resources.console_pixels_description
import ovh.verbois.retrohub.resources.console_resolution_description
import ovh.verbois.retrohub.resources.console_shader_description
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.ChoiceRow
import ovh.verbois.retrohub.ui.components.GroupDivider
import ovh.verbois.retrohub.ui.components.SectionLabel
import ovh.verbois.retrohub.ui.components.SettingsGroup
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.play.CoreOptionText

@Composable
internal fun ConsoleAdvancedPage(controller: UiController, id: String) {
    val spec = Consoles[id] ?: return
    val repo = controller.container.settings
    val settings by repo.settings.collectAsState()
    val console = settings.console(id)
    val core = console.core ?: spec.cores.first()
    val device = controller.container.platform.deviceClass
    val effective = CoreOptions.pictureSettings(console, core)
    val maxResolution = CoreOptions.maxResolution(id, core)
    val editable = CoreOptions.playerOptions(core, id)
    val defaultSettings = settings.withConsole(id) {
        it.copy(shader = null, resolution = null, advancedVideo = it.advancedVideo - core)
    }
    fun updateVideo(clearLegacy: (ConsoleSettings) -> ConsoleSettings = { it }, change: (AdvancedVideoSettings) -> AdvancedVideoSettings) {
        repo.update { app ->
            app.withConsole(id) {
                val updated = change(it.advancedVideo[core] ?: AdvancedVideoSettings())
                val byCore = if (updated == AdvancedVideoSettings()) it.advancedVideo - core else it.advancedVideo + (core to updated)
                clearLegacy(it).copy(advancedVideo = byCore)
            }
        }
    }
    SectionLabel("Image")
    SettingsGroup {
        val filters = if (maxResolution == 1 && id != "nds" && core != "swanstation") {
            listOf(null, Shader.SHARP, Shader.SMOOTH, Shader.UPSCALE)
        } else {
            listOf(null, Shader.SHARP, Shader.SMOOTH)
        }
        ChoiceRow(
            "Filtre de l’image",
            filters,
            effective.shader,
            { filter -> filter?.label ?: "Par défaut · ${CoreOptions.shader(spec, defaultSettings, core).label}" },
            { value ->
                updateVideo({ if (value == null) it.copy(shader = null) else it }) { it.copy(shader = value) }
            },
            subtitle = stringResource(Res.string.console_shader_description),
            icon = Lucide.Monitor,
        )
        if (maxResolution > 1) {
            GroupDivider()
            val default = CoreOptions.resolution(spec, defaultSettings, device, core)
            val resolutionLabel: (Int) -> String = {
                when {
                    id == "n64" -> CoreOptions.n64ScreenSize(it).replace("x", " × ")
                    it == 1 -> "D’origine"
                    else -> "×$it"
                }
            }
            ChoiceRow(
                "Résolution interne",
                listOf(null) + (1..maxResolution),
                effective.resolution,
                { scale -> scale?.let(resolutionLabel) ?: "Par défaut · ${resolutionLabel(default)}" },
                { value ->
                    updateVideo({ if (value == null) it.copy(resolution = null) else it }) { it.copy(resolution = value) }
                },
                subtitle = stringResource(Res.string.console_resolution_description),
                icon = Lucide.Maximize,
            )
        }
        if (CoreOptions.supportsIntegerScale(id)) {
            GroupDivider()
            ChoiceRow(
                "Pixels de taille uniforme",
                listOf(null, true, false),
                effective.integerScale,
                { value ->
                    when (value) {
                        true -> "Activé"
                        false -> "Désactivé"
                        null -> "Par défaut · Désactivé"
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
            val clean = settings.withConsole(id) {
                it.copy(options = it.options - editable.keys, optionsByCore = it.optionsByCore - core)
            }
            val defaults = CoreOptions.build(spec, core, clean, device, controller.portrait)
            for ((key, choices) in editable) {
                GroupDivider()
                val saved = console.optionsByCore[core]?.get(key) ?: console.options[key]
                ChoiceRow(
                    CoreOptionText.pictureLabel(key),
                    listOf(null) + choices,
                    saved?.takeIf { it in choices },
                    { value ->
                        value?.let { CoreOptionText.pictureValue(key, it) }
                            ?: defaults[key]?.let { "Par défaut · ${CoreOptionText.pictureValue(key, it)}" } ?: "Par défaut"
                    },
                    { value ->
                        repo.update { app ->
                            app.withConsole(id) {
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
        SectionLabel("Fluidité")
        SettingsGroup {
            ChoiceRow(
                "Saut d’images",
                FrameSkip.entries,
                effective.frameSkip ?: FrameSkip.AUTO,
                {
                    when {
                        it == FrameSkip.AUTO -> "Par défaut · Jamais"
                        core == "flycast" && it == FrameSkip.ON -> "Une image sur deux"
                        else -> it.label
                    }
                },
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
    SectionLabel("Commandes")
    SettingsGroup {
        ChoiceRow(
            "Vitesse de l’avance rapide",
            listOf(2, 3, 4, 6),
            console.fastForwardSpeed ?: 3,
            { "×$it" },
            { speed -> repo.update { it.withConsole(id) { old -> old.copy(fastForwardSpeed = speed.takeUnless { it == 3 }) } } },
            subtitle = stringResource(Res.string.console_fast_forward_description),
            icon = Lucide.FastForward,
            recommended = 3,
        )
    }
}
