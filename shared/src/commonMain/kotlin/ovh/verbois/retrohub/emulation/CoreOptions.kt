package ovh.verbois.retrohub.emulation

import ovh.verbois.retrohub.core.DeviceClass

/**
 * Libretro options per core (keys and values taken from the cores' sources, see docs/cores.md):
 * recommended settings, adjusted to the performance profile and the device, the player's preset
 * and the preferences shared by all consoles.
 */
object CoreOptions {
    fun build(spec: ConsoleSpec, core: String, settings: AppSettings, device: DeviceClass, portrait: Boolean): Map<String, String> {
        val console = settings.console(spec.id)
        val scale = resolution(spec, settings, device, core)
        val preset = selectedPreset(spec, console)
        val lcdMotion = when (preset) {
            RenderPreset.ORIGINAL -> true
            RenderPreset.HIGH_DEFINITION -> false
            else -> settings.performance != PerformanceProfile.BATTERY
        }
        val options =
            when (core) {
                "fceumm" -> mapOf(
                    "fceumm_aspect" to "4:3",
                    "fceumm_sndquality" to "High",
                    "fceumm_overscan" to "enabled",
                    "fceumm_palette" to "default",
                )

                "snes9x" -> mapOf("snes9x_aspect" to "4:3", "snes9x_overscan" to "auto", "snes9x_audio_interpolation" to "gaussian")

                "gambatte" -> mapOf(
                    "gambatte_gb_colorization" to if (spec.id == "gb" && preset == RenderPreset.ORIGINAL) "internal" else "auto",
                    "gambatte_gb_internal_palette" to "GB - DMG",
                    "gambatte_gbc_color_correction" to "GBC only",
                    "gambatte_mix_frames" to if (lcdMotion) "lcd_ghosting_fast" else "disabled",
                )

                "mgba" ->
                    mapOf(
                        "mgba_color_correction" to "Auto",
                        "mgba_interframe_blending" to if (lcdMotion || spec.id == "gba") "mix_smart" else "OFF",
                        "mgba_skip_bios" to "ON",
                        "mgba_frameskip" to "disabled",
                        "mgba_idle_optimization" to "Remove Known",
                    )

                "genesis_plus_gx" ->
                    mapOf(
                        "genesis_plus_gx_aspect_ratio" to "auto",
                        "genesis_plus_gx_ym2612" to if (device == DeviceClass.MODEST) "mame (ym2612)" else "nuked (ym3438)",
                        "genesis_plus_gx_frameskip" to "disabled",
                        "genesis_plus_gx_no_sprite_limit" to "disabled",
                    )

                "pcsx_rearmed" ->
                    mapOf(
                        "pcsx_rearmed_neon_enhancement_enable" to if (scale >= 2) "enabled" else "disabled",
                        "pcsx_rearmed_neon_enhancement_tex_adj_v2" to "enabled",
                        "pcsx_rearmed_spu_interpolation" to "gaussian",
                        "pcsx_rearmed_frameskip_type" to "disabled",
                        "pcsx_rearmed_gpu_thread_rendering" to "auto",
                        "pcsx_rearmed_drc" to "enabled",
                        "pcsx_rearmed_memcard1" to "libretro",
                        "pcsx_rearmed_vibration" to "enabled",
                    )

                // SwanStation's OpenGL renderer needs a desktop context that LibretroDroid does not have.
                "swanstation" ->
                    mapOf(
                        "swanstation_GPU_Renderer" to "Software",
                        "swanstation_CPU_ExecutionMode" to "Recompiler",
                        "swanstation_Display_AspectRatio" to if (console.widescreen == true) "16:9" else "4:3",
                        "swanstation_GPU_WidescreenHack" to if (console.widescreen == true) "true" else "false",
                        "swanstation_MemoryCards_Card1Type" to "Libretro",
                        "swanstation_BIOS_PatchFastBoot" to "false",
                    )

                "melonds" ->
                    mapOf(
                        "melonds_screen_layout" to dsLayoutValue(settings, portrait),
                        "melonds_screen_gap" to "0",
                        "melonds_hybrid_small_screen" to if (console.dsSwapScreens == true) "Top" else "Bottom",
                        "melonds_touch_mode" to "Touch",
                        "melonds_boot_directly" to "enabled",
                        "melonds_jit_enable" to "enabled",
                        "melonds_threaded_renderer" to if (device == DeviceClass.MODEST) "disabled" else "enabled",
                        "melonds_audio_interpolation" to if (settings.performance == PerformanceProfile.BATTERY) "None" else "Cubic",
                    )

                "azahar" -> mapOf(
                    "citra_graphics_api" to "OpenGL",
                    "citra_resolution_factor" to scale.toString(),
                    "citra_layout_option" to threeDsLayoutValue(
                        (if (portrait) console.dsLayoutPortrait else console.dsLayoutLandscape) ?: GameLayouts.defaultDsLayout(portrait),
                    ),
                    "citra_swap_screen" to if (console.dsSwapScreens == true) "Bottom" else "Top",
                    "citra_use_libretro_save_path" to "LibRetro Default",
                )

                "ppsspp" -> mapOf(
                    "ppsspp_backend" to "opengl",
                    "ppsspp_cpu_core" to "JIT",
                    "ppsspp_fast_memory" to "disabled",
                    "ppsspp_internal_resolution" to "${480 * scale}x${272 * scale}",
                    "ppsspp_button_preference" to "Cross",
                    "ppsspp_enable_wlan" to "disabled",
                )

                "armsx2" -> mapOf(
                    "armsx2_renderer" to "OpenGL",
                    "armsx2_upscale" to "${scale}x",
                    "armsx2_fast_boot" to "enabled",
                )

                "stella2014" -> mapOf("stella2014_palette" to "standard", "stella2014_mix_frames" to "disabled")

                // Glide64 runs on GLES2; the default ParaLLEl renderer requires Vulkan.
                "parallel_n64" ->
                    mapOf(
                        "parallel-n64-gfxplugin" to "glide64",
                        "parallel-n64-rspplugin" to "hle",
                        "parallel-n64-enhanced-hle-audio" to "enabled",
                        "parallel-n64-enhanced-hle-audio-quality" to "32",
                        "parallel-n64-cpucore" to "dynamic_recompiler",
                        "parallel-n64-screensize" to n64ScreenSize(scale),
                        "parallel-n64-aspectratiohint" to if (console.widescreen == true) "widescreen" else "normal",
                        "parallel-n64-gfxplugin-accuracy" to "medium",
                        "parallel-n64-filtering" to "automatic",
                        "parallel-n64-pak1" to "memory",
                        "parallel-n64-disable_expmem" to "enabled",
                        "parallel-n64-astick-deadzone" to "15",
                    )

                "dolphin" ->
                    mapOf(
                        "dolphin_renderer" to "Hardware",
                        "dolphin_efb_scale" to scale.toString(),
                        "dolphin_cpu_core" to "4",
                        "dolphin_main_cpu_thread" to "enabled",
                        "dolphin_fastmem" to "enabled",
                        "dolphin_shader_compilation_mode" to "2",
                        "dolphin_aspect_ratio" to if (console.widescreen == true) "1" else "0",
                        "dolphin_widescreen_hack" to if (console.widescreen == true) "enabled" else "disabled",
                        "dolphin_skip_gc_bios" to "enabled",
                        "dolphin_dsp_hle" to "enabled",
                        "dolphin_skip_dupe_frames" to "enabled",
                        "dolphin_pal60" to "enabled",
                    )

                "flycast" ->
                    mapOf(
                        "reicast_internal_resolution" to "${640 * scale}x${480 * scale}",
                        "reicast_widescreen_hack" to if (console.widescreen == true) "enabled" else "disabled",
                        "reicast_threaded_rendering" to "enabled",
                        "reicast_frame_skipping" to "disabled",
                        "reicast_alpha_sorting" to "per-triangle (normal)",
                        "reicast_anisotropic_filtering" to if (device == DeviceClass.MODEST) "disabled" else "4",
                        "reicast_enable_purupuru" to "enabled",
                        "reicast_per_content_vmus" to "VMU A1",
                    )

                else -> emptyMap()
            }
        val savedOptions = (if (core == (console.core ?: spec.cores.first())) console.options else emptyMap()) + console.optionsByCore[core].orEmpty()
        val curated = playerOptions(core, spec.id)
        val custom = savedOptions.filter { (key, value) ->
            !CoreLocale.manages(key) && (console.renderPreset == null || !isPictureOption(key) || value in curated[key].orEmpty())
        }
        val effective = pictureSettings(console, core)
        val advanced = console.advancedVideo[core]
        val resolutionKey = resolutionKeys[core]
        val video = buildMap {
            if (advanced?.resolution != null && resolutionKey != null) options[resolutionKey]?.let { put(resolutionKey, it) }
            if (advanced?.frameSkip != null) putAll(frameSkipOption(core, effective.frameSkip))
        }
        return options + overrides(spec, core, effective) + custom + video + CoreLocale.options(core, settings) + when (core) {
            "azahar" -> mapOf("citra_use_libretro_save_path" to "LibRetro Default", "citra_graphics_api" to "OpenGL")
            "ppsspp" -> mapOf("ppsspp_backend" to "opengl")
            "armsx2" -> mapOf("armsx2_renderer" to "OpenGL")
            else -> emptyMap()
        }
    }

    /** The player's choices translated into each core's options. */
    private fun overrides(spec: ConsoleSpec, core: String, console: ConsoleSettings): Map<String, String> {
        val out = mutableMapOf<String, String>()
        val aspect = if (console.integerScale == true) AspectChoice.PIXELS else console.aspect
        aspect?.let {
            when (core) {
                "fceumm" -> out["fceumm_aspect"] = if (it == AspectChoice.TV) "4:3" else "8:7 PAR"
                "snes9x" -> out["snes9x_aspect"] = if (it == AspectChoice.TV) "4:3" else "uncorrected"
                "genesis_plus_gx" -> out["genesis_plus_gx_aspect_ratio"] = if (it == AspectChoice.TV) "4:3" else "Uncorrected"
                "swanstation" -> out["swanstation_Display_AspectRatio"] = if (it == AspectChoice.TV) "4:3" else "PAR 1:1"
            }
        }
        val boot = console.boot ?: defaultBoot(spec.id)
        val fast = boot == BootMode.FAST
        when (core) {
            "swanstation" -> out["swanstation_BIOS_PatchFastBoot"] = if (fast) "true" else "false"
            "melonds" -> out["melonds_boot_directly"] = if (fast) "enabled" else "disabled"
            "mgba" -> out["mgba_skip_bios"] = if (fast) "ON" else "OFF"
            "dolphin" -> out["dolphin_skip_gc_bios"] = if (fast) "enabled" else "disabled"
            "flycast" -> out["reicast_use_real_bios"] = if (fast) "disabled" else "enabled"
            "genesis_plus_gx" -> out["genesis_plus_gx_bios"] = if (fast) "disabled" else "enabled"
        }
        return out + frameSkipOption(core, console.frameSkip)
    }

    private fun frameSkipOption(core: String, frameSkip: FrameSkip?): Map<String, String> {
        val (key, off, on) = FRAMESKIP_KEYS[core] ?: return emptyMap()
        return when (frameSkip) {
            FrameSkip.OFF -> mapOf(key to off)
            FrameSkip.ON -> mapOf(key to on)
            else -> emptyMap()
        }
    }

    private val FRAMESKIP_KEYS =
        mapOf(
            "mgba" to Triple("mgba_frameskip", "disabled", "auto"),
            "genesis_plus_gx" to Triple("genesis_plus_gx_frameskip", "disabled", "auto"),
            "pcsx_rearmed" to Triple("pcsx_rearmed_frameskip_type", "disabled", "auto"),
            "flycast" to Triple("reicast_frame_skipping", "disabled", "1"),
        )

    private val resolutionKeys = mapOf(
        "pcsx_rearmed" to "pcsx_rearmed_neon_enhancement_enable",
        "parallel_n64" to "parallel-n64-screensize",
        "dolphin" to "dolphin_efb_scale",
        "flycast" to "reicast_internal_resolution",
        "azahar" to "citra_resolution_factor",
        "armsx2" to "armsx2_upscale",
        "ppsspp" to "ppsspp_internal_resolution",
    )

    fun defaultBoot(console: String): BootMode = if (console == "dreamcast") BootMode.ORIGINAL else BootMode.FAST

    fun supportsBoot(core: String) = core in setOf("swanstation", "melonds", "mgba", "dolphin", "flycast", "genesis_plus_gx")

    fun supportsAnalog(console: String) = console == "psx"

    fun supportsFrameSkip(core: String) = core in FRAMESKIP_KEYS

    fun supportsIntegerScale(console: String) = console in setOf("gb", "gbc", "gba")

    /** Settings editable in game, with only the choices shown to the player. */
    fun playerOptions(core: String, console: String): Map<String, Set<String>> = when {
        core == "fceumm" -> mapOf("fceumm_palette" to setOf("default", "unsaturated-final"))
        core == "snes9x" -> mapOf("snes9x_overscan" to setOf("auto", "enabled", "disabled"))
        core == "gambatte" && console == "gb" -> mapOf("gambatte_gb_colorization" to setOf("auto", "internal", "disabled"))
        else -> emptyMap()
    }

    fun selectedPreset(spec: ConsoleSpec, console: ConsoleSettings): RenderPreset? = when (console.renderPreset) {
        RenderPreset.AUTOMATIC -> RenderPreset.HIGH_DEFINITION
        null -> RenderPreset.HIGH_DEFINITION.takeUnless { hasLegacyPicture(spec, console) }
        else -> console.renderPreset
    }

    fun hasLegacyPicture(spec: ConsoleSpec, console: ConsoleSettings): Boolean {
        val core = console.core ?: spec.cores.first()
        return console.shader != null || console.resolution != null || console.integerScale != null || console.aspect != null ||
            console.frameSkip != null || legacyOptions(core, spec.id, console.options) ||
            console.optionsByCore.any { (id, options) -> legacyOptions(id, spec.id, options) }
    }

    private fun legacyOptions(core: String, console: String, options: Map<String, String>): Boolean {
        val curated = playerOptions(core, console)
        return options.any { (key, value) -> isPictureOption(key) && value !in curated[key].orEmpty() }
    }

    /** Old audio, controller or save settings stay independent of the rendering. */
    private fun isPictureOption(key: String): Boolean {
        val name = key.lowercase()
        return pictureOptionNames.any { it in name }
    }

    private val pictureOptionNames = listOf(
        "resolution", "upscale", "enhancement", "efb_scale", "screensize", "filtering", "texture_filter", "ntsc_filter",
        "aspect", "shader", "widescreen", "palette", "overscan", "colorization", "color_correction", "mix_frames", "interframe_blending",
        "frameskip", "frame_skipping",
    )

    /** Cores that can render through the app's own Vulkan frontend; each one was checked on a real phone. */
    private val vulkanCores = setOf("dolphin", "armsx2", "azahar", "ppsspp")

    fun supportsVulkan(core: String): Boolean = core in vulkanCores

    /**
     * Vulkan is what "Auto" picks for Dolphin only: its OpenGL output is black on some recent drivers. The other
     * cores keep OpenGL, which has been in use longer, until the player chooses Vulkan.
     */
    fun vulkanByDefault(core: String): Boolean = core == "dolphin"

    /** The player's choice of graphics API for [core]; AUTO when nothing was chosen. */
    fun graphics(console: ConsoleSettings, core: String): GraphicsApi = console.advancedVideo[core]?.graphics ?: GraphicsApi.AUTO

    /** Options a core needs to draw with Vulkan instead of the OpenGL values [build] sets. */
    fun vulkanOptions(core: String): Map<String, String> = when (core) {
        "armsx2" -> mapOf("armsx2_renderer" to "Vulkan")
        "azahar" -> mapOf("citra_graphics_api" to "Vulkan")
        "ppsspp" -> mapOf("ppsspp_backend" to "vulkan")
        else -> emptyMap()
    }

    fun pictureSettings(console: ConsoleSettings, core: String): ConsoleSettings {
        val legacy = console.takeIf { it.renderPreset == null }
        val advanced = console.advancedVideo[core]
        return console.copy(
            shader = advanced?.shader ?: legacy?.shader,
            resolution = advanced?.resolution ?: legacy?.resolution,
            integerScale = advanced?.integerScale ?: legacy?.integerScale,
            aspect = legacy?.aspect,
            frameSkip = advanced?.frameSkip ?: legacy?.frameSkip,
        )
    }

    /** The resolution depends on the core's video engine and the device's budget. */
    fun resolution(spec: ConsoleSpec, settings: AppSettings, device: DeviceClass, core: String = settings.console(spec.id).core ?: spec.cores.first()): Int {
        val console = settings.console(spec.id)
        val max = maxResolution(spec.id, core)
        pictureSettings(console, core).resolution?.let { return it.coerceIn(1, max) }
        if (max == 1 || selectedPreset(spec, console) == RenderPreset.ORIGINAL ||
            settings.performance == PerformanceProfile.BATTERY || device == DeviceClass.MODEST
        ) {
            return 1
        }
        val quality = settings.performance == PerformanceProfile.QUALITY
        return when (spec.id) {
            // PCSX's NEON enhancement can distort some polygons and 2D effects.
            "psx", "ps2" -> 1

            "gamecube", "3ds" -> if (device == DeviceClass.POWERFUL || quality) 2 else 1

            "n64", "dreamcast", "psp" -> if (device == DeviceClass.POWERFUL && quality) 3 else 2

            else -> 1
        }
    }

    /** Multipliers offered to the player for each 3D console (a single one = no setting). */
    fun maxResolution(console: String, core: String): Int = when (console) {
        "psx" -> if (core == "pcsx_rearmed") 2 else 1
        "n64" -> 4
        "gamecube" -> 4
        "dreamcast", "3ds", "ps2", "psp" -> 4
        else -> 1
    }

    fun supportsWidescreen(console: String, core: String): Boolean = core in setOf("swanstation", "parallel_n64", "dolphin", "flycast") && console != "nds"

    fun shader(spec: ConsoleSpec, settings: AppSettings, core: String = settings.console(spec.id).core ?: spec.cores.first()): Shader {
        val console = settings.console(spec.id)
        pictureSettings(console, core).shader?.let { return it }
        return if (selectedPreset(spec, console) == RenderPreset.ORIGINAL) {
            when {
                spec.id in setOf("gb", "gbc", "gba", "nds") -> Shader.LCD
                maxResolution(spec.id, core) > 1 || core == "swanstation" -> Shader.SHARP
                else -> Shader.CRT
            }
        } else {
            when {
                spec.id in setOf("gb", "gbc") -> Shader.UPSCALE
                maxResolution(spec.id, core) > 1 || core == "swanstation" -> Shader.SMOOTH
                else -> Shader.SHARP
            }
        }
    }

    /** melonDS draws the layout of the two screens itself. */
    fun dsLayoutValue(settings: AppSettings, portrait: Boolean): String {
        val console = settings.console("nds")
        val layout = (if (portrait) console.dsLayoutPortrait else console.dsLayoutLandscape) ?: GameLayouts.defaultDsLayout(portrait)
        return dsLayoutValue(layout, console.dsSwapScreens == true)
    }

    fun dsLayoutValue(layout: DsLayout, swap: Boolean): String = when (layout) {
        DsLayout.STACKED -> if (swap) "Bottom/Top" else "Top/Bottom"
        DsLayout.SIDE_BY_SIDE -> if (swap) "Right/Left" else "Left/Right"
        DsLayout.MAIN_LARGE -> if (swap) "Hybrid Bottom" else "Hybrid Top"
        DsLayout.TOP_ONLY -> if (swap) "Bottom Only" else "Top Only"
    }

    fun threeDsLayoutValue(layout: DsLayout): String = when (layout) {
        DsLayout.STACKED -> "default"
        DsLayout.SIDE_BY_SIDE -> "side_by_side"
        DsLayout.MAIN_LARGE -> "large_screen"
        DsLayout.TOP_ONLY -> "single_screen"
    }

    fun n64ScreenSize(scale: Int): String = when (scale) {
        1 -> "640x480"
        2 -> "960x720"
        3 -> "1280x960"
        else -> "1920x1440"
    }
}
