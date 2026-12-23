package ovh.verbois.retrohub.emulation

import ovh.verbois.retrohub.api.ApiJson
import ovh.verbois.retrohub.core.DeviceClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GameLayoutsTest {
    @Test
    fun overlayUsesTheSameMaximalViewportAsAControllerInEveryDsOrientation() {
        for ((width, height) in listOf(640f to 295f, 360f to 780f, 800f to 1280f)) {
            for (ds in DsLayout.entries) {
                for (rotation in GameRotation.entries) {
                    val aspect = rotation.aspect(GameLayouts.dsAspect(ds))
                    val full = GameLayouts.compute(width, height, aspect, false, controlsUnit = 48f)
                    val overlay = GameLayouts.compute(width, height, aspect, true, controlsUnit = 48f, preset = TouchPreset.OVERLAY)
                    assertEquals(ControlsPlacement.OVERLAY, overlay.controls)
                    assertEquals(full.game, overlay.game)
                }
            }
        }
    }

    @Test
    fun presetsKeepTheImageInsideTheScreenWithoutChangingItsRatio() {
        for ((width, height) in listOf(640f to 295f, 320f to 640f, 800f to 1280f)) {
            for (preset in TouchPreset.entries) {
                for (aspect in listOf(4f / 3f, 512f / 192f, 2f / 3f)) {
                    for (scale in listOf(0.75f, 1f, 1.35f)) {
                        val game = GameLayouts.compute(width, height, aspect, true, controlsUnit = 48f * scale, preset = preset).game
                        assertTrue(game.left >= 0 && game.top >= 0 && game.right <= 1.001f && game.bottom <= 1.001f)
                        assertEquals(aspect, game.width * width / (game.height * height), 0.001f)
                    }
                }
            }
        }
        val compact = GameLayouts.compute(640f, 295f, 512f / 192f, true, controlsUnit = 48f, preset = TouchPreset.COMPACT)
        assertEquals(ControlsPlacement.SIDES, compact.controls)
    }

    @Test
    fun portraitPutsTheGameOnTopAndControlsBelow() {
        val layout = GameLayouts.compute(1080f, 2400f, 4f / 3f, touchControls = true, topInset = 100f)
        assertEquals(ControlsPlacement.BELOW, layout.controls)
        assertEquals(0f, layout.game.left)
        assertEquals(1f, layout.game.width, 0.001f)
        assertEquals(100f / 2400f, layout.game.top, 0.001f)
        assertTrue(layout.game.bottom * 2400 <= 2400 - 135f * 5.5f)
    }

    @Test
    fun landscapeKeepsSideColumnsForTheThumbs() {
        val layout = GameLayouts.compute(2400f, 1080f, 4f / 3f, touchControls = true)
        assertEquals(ControlsPlacement.SIDES, layout.controls)
        assertTrue(layout.game.height > 0.9f)
        assertTrue(layout.game.left >= 0.2f)
        assertEquals(0.5f, layout.game.left + layout.game.width / 2, 0.001f)
    }

    @Test
    fun wideDsScreensLeaveTheBottomCornersToTheControls() {
        val layout = GameLayouts.compute(2400f, 1080f, GameLayouts.dsAspect(DsLayout.SIDE_BY_SIDE), touchControls = true)
        assertEquals(ControlsPlacement.BOTTOM_CORNERS, layout.controls)
        assertEquals(0f, layout.game.top)
        assertTrue(layout.game.bottom <= 0.661f)
        assertTrue(layout.game.width > 0.6f)
    }

    @Test
    fun gamepadGivesTheWholeScreenToTheGame() {
        val layout = GameLayouts.compute(2400f, 1080f, 4f / 3f, touchControls = false)
        assertEquals(ControlsPlacement.NONE, layout.controls)
        assertEquals(1f, layout.game.height, 0.001f)
    }

    @Test
    fun dsDefaultsStackInPortraitAndSitSideBySideInLandscape() {
        assertEquals(DsLayout.STACKED, GameLayouts.defaultDsLayout(portrait = true))
        assertEquals(DsLayout.SIDE_BY_SIDE, GameLayouts.defaultDsLayout(portrait = false))
        assertEquals(256f / 384f, GameLayouts.dsAspect(DsLayout.STACKED))
        assertEquals(2f, GameLayouts.dsAspect(DsLayout.MAIN_LARGE))
    }

    @Test
    fun tallPhonesUseTheFullWidthForStackedDsScreens() {
        val layout = GameLayouts.compute(411f, 891f, 2f / 3f, true, controlsUnit = 48f)
        assertEquals(1f, layout.game.width, 0.001f)
        assertEquals(0f, layout.game.top)
        assertTrue(layout.game.bottom * 891f <= 891f - 48f * 5.5f)
    }

    @Test
    fun everyDsLayoutAndRotationFitsAndPreservesProportions() {
        for ((width, height) in listOf(411f to 891f, 891f to 411f, 800f to 1280f)) {
            for (ds in DsLayout.entries) {
                for (rotation in GameRotation.entries) {
                    for (touch in listOf(true, false)) {
                        val aspect = rotation.aspect(GameLayouts.dsAspect(ds))
                        val layout = GameLayouts.compute(width, height, aspect, touch, controlsUnit = 48f)
                        assertTrue(layout.game.left >= 0 && layout.game.top >= 0)
                        assertTrue(layout.game.right <= 1.001f && layout.game.bottom <= 1.001f)
                        assertEquals(aspect, layout.game.width * width / (layout.game.height * height), 0.001f)
                        if (!touch) assertTrue(layout.game.width > 0.999f || layout.game.height > 0.999f)
                    }
                }
            }
        }
    }

    @Test
    fun rotatedStylusCoordinatesReturnToTheOriginalScreen() {
        assertEquals(0.3f to 0.8f, GameRotation.RIGHT.unrotate(0.2f, 0.3f))
        assertEquals(0.8f to 0.7f, GameRotation.INVERTED.unrotate(0.2f, 0.3f))
        assertEquals(0.7f to 0.2f, GameRotation.LEFT.unrotate(0.2f, 0.3f))
        assertEquals(0.2f to 0.3f, GameRotation.NORMAL.unrotate(0.2f, 0.3f))
    }
}

class CoreOptionsTest {
    // La langue des jeux suit sinon celle de la machine de test : on la fixe.
    private val settings = AppSettings(gameLanguage = GameLanguage.FRENCH)

    @Test
    fun melonDsLayoutFollowsTheOrientation() {
        val nds = Consoles["nds"]!!
        assertEquals(
            "Top/Bottom",
            CoreOptions.build(nds, "melonds", settings, DeviceClass.CAPABLE, portrait = true)["melonds_screen_layout"],
        )
        assertEquals(
            "Left/Right",
            CoreOptions.build(nds, "melonds", settings, DeviceClass.CAPABLE, portrait = false)["melonds_screen_layout"],
        )
        val swapped = settings.withConsole("nds") { it.copy(dsSwapScreens = true, dsLayoutLandscape = DsLayout.MAIN_LARGE) }
        assertEquals(
            "Hybrid Bottom",
            CoreOptions.build(nds, "melonds", swapped, DeviceClass.CAPABLE, portrait = false)["melonds_screen_layout"],
        )
        assertEquals("Touch", CoreOptions.build(nds, "melonds", settings, DeviceClass.CAPABLE, portrait = true)["melonds_touch_mode"])
        assertEquals("French", CoreOptions.build(nds, "melonds", settings, DeviceClass.CAPABLE, portrait = true)["melonds_language"])
    }

    @Test
    fun n64UsesAGlesRendererNotVulkan() {
        val options = CoreOptions.build(Consoles["n64"]!!, "parallel_n64", settings, DeviceClass.CAPABLE, false)
        assertEquals("glide64", options["parallel-n64-gfxplugin"])
        assertEquals("hle", options["parallel-n64-rspplugin"])
    }

    @Test
    fun swanStationRendersInSoftware() {
        assertEquals(
            "Software",
            CoreOptions.build(Consoles["psx"]!!, "swanstation", settings, DeviceClass.POWERFUL, false)["swanstation_GPU_Renderer"],
        )
    }

    @Test
    fun resolutionFollowsTheProfileTheDeviceAndThePlayer() {
        val gc = Consoles["gamecube"]!!
        assertEquals(1, CoreOptions.resolution(gc, settings.copy(performance = PerformanceProfile.BATTERY), DeviceClass.POWERFUL))
        assertEquals(3, CoreOptions.resolution(gc, settings.copy(performance = PerformanceProfile.QUALITY), DeviceClass.POWERFUL))
        assertEquals(1, CoreOptions.resolution(gc, settings.copy(performance = PerformanceProfile.QUALITY), DeviceClass.MODEST))
        assertEquals(2, CoreOptions.resolution(gc, settings.withConsole("gamecube") { it.copy(resolution = 2) }, DeviceClass.MODEST))
        assertEquals(
            "3",
            CoreOptions.build(
                gc,
                "dolphin",
                settings.copy(performance = PerformanceProfile.QUALITY),
                DeviceClass.POWERFUL,
                false,
            )["dolphin_efb_scale"],
        )
        assertEquals("3", CoreOptions.build(gc, "dolphin", settings, DeviceClass.CAPABLE, false)["dolphin_language"])
    }

    @Test
    fun advancedOptionsWinOverEverything() {
        val custom = settings.withConsole("nes") { it.copy(options = mapOf("fceumm_palette" to "nescap")) }
        assertEquals("nescap", CoreOptions.build(Consoles["nes"]!!, "fceumm", custom, DeviceClass.CAPABLE, false)["fceumm_palette"])
    }

    @Test
    fun shaderDefaultsDependOnTheConsole() {
        assertEquals(Shader.UPSCALE, CoreOptions.shader(Consoles["gb"]!!, settings))
        assertEquals(Shader.UPSCALE, CoreOptions.shader(Consoles["gbc"]!!, settings))
        assertEquals(Shader.SHARP, CoreOptions.shader(Consoles["gba"]!!, settings))
        assertEquals(Shader.SHARP, CoreOptions.shader(Consoles["snes"]!!, settings))
        assertEquals(Shader.SMOOTH, CoreOptions.shader(Consoles["n64"]!!, settings))
        val custom = settings.withConsole("gb") { it.copy(shader = Shader.LCD) }
        assertEquals(Shader.LCD, CoreOptions.shader(Consoles["gb"]!!, custom))
    }

    @Test
    fun everyEmulatorHasAnOriginalAndHighDefinitionPreset() {
        for (spec in Consoles.all) {
            for (core in spec.cores) {
                val original = settings.withConsole(spec.id) { it.copy(core = core, renderPreset = RenderPreset.ORIGINAL) }
                val hd = original.withConsole(spec.id) { it.copy(renderPreset = RenderPreset.HIGH_DEFINITION) }
                assertEquals(RenderPreset.HIGH_DEFINITION, CoreOptions.selectedPreset(spec, settings.console(spec.id)), core)
                assertEquals(1, CoreOptions.resolution(spec, original, DeviceClass.POWERFUL, core), core)
                assertTrue(CoreOptions.shader(spec, original, core) != CoreOptions.shader(spec, hd, core), core)
                assertEquals(1, CoreOptions.resolution(spec, hd, DeviceClass.MODEST, core), core)
                assertTrue(CoreOptions.resolution(spec, hd, DeviceClass.POWERFUL, core) in 1..CoreOptions.maxResolution(spec.id, core), core)
            }
        }
    }

    @Test
    fun formerAutomaticPresetUsesHighDefinitionWhenDecoded() {
        val old = ApiJson.decodeFromString(AppSettings.serializer(), """{"consoles":{"snes":{"renderPreset":"AUTOMATIC"}}}""")
        assertEquals(RenderPreset.HIGH_DEFINITION, CoreOptions.selectedPreset(Consoles["snes"]!!, old.console("snes")))
    }

    @Test
    fun playStationUsesNativeRenderingUntilThePlayerChangesTheCoreSpecificOverride() {
        val psx = Consoles["psx"]!!
        val defaultOptions = CoreOptions.build(psx, "pcsx_rearmed", settings, DeviceClass.POWERFUL, false)
        assertEquals("disabled", defaultOptions["pcsx_rearmed_neon_enhancement_enable"])
        val advanced = settings.withConsole(psx.id) {
            it.copy(
                renderPreset = RenderPreset.HIGH_DEFINITION,
                advancedVideo = mapOf("pcsx_rearmed" to AdvancedVideoSettings(Shader.SHARP, 2, frameSkip = FrameSkip.ON)),
            )
        }
        val options = CoreOptions.build(psx, "pcsx_rearmed", advanced, DeviceClass.POWERFUL, false)
        assertEquals("enabled", options["pcsx_rearmed_neon_enhancement_enable"])
        assertEquals("auto", options["pcsx_rearmed_frameskip_type"])
        assertEquals(Shader.SHARP, CoreOptions.shader(psx, advanced, "pcsx_rearmed"))
        assertEquals(1, CoreOptions.resolution(psx, advanced, DeviceClass.POWERFUL, "swanstation"))
        assertEquals(Shader.SMOOTH, CoreOptions.shader(psx, advanced, "swanstation"))
    }

    @Test
    fun graphicsApiIsAutomaticUntilThePlayerChoosesOneForThatCore() {
        assertEquals(GraphicsApi.AUTO, CoreOptions.graphics(ConsoleSettings(), "dolphin"))
        val chosen = ConsoleSettings(advancedVideo = mapOf("dolphin" to AdvancedVideoSettings(graphics = GraphicsApi.OPENGL)))
        assertEquals(GraphicsApi.OPENGL, CoreOptions.graphics(chosen, "dolphin"))
        assertEquals(GraphicsApi.AUTO, CoreOptions.graphics(chosen, "ppsspp"))
        assertTrue(CoreOptions.supportsVulkan("dolphin"))
        assertTrue(!CoreOptions.supportsVulkan("snes9x"))
    }

    @Test
    fun autoPicksVulkanForEveryCoreThatSupportsItAndEachHasItsOwnOption() {
        for (core in listOf("dolphin", "armsx2", "azahar", "ppsspp")) {
            assertTrue(CoreOptions.supportsVulkan(core), core)
            assertTrue(CoreOptions.vulkanByDefault(core), core)
        }
        for (core in listOf("armsx2", "azahar", "ppsspp")) assertTrue(CoreOptions.vulkanOptions(core).isNotEmpty(), core)
        assertTrue(CoreOptions.vulkanOptions("dolphin").isEmpty())
        assertTrue(!CoreOptions.vulkanByDefault("snes9x"))
    }

    @Test
    fun graphicsChoiceSurvivesSerializationAndOlderSettingsStillDecode() {
        val chosen = AdvancedVideoSettings(graphics = GraphicsApi.VULKAN)
        val json = ApiJson.encodeToString(AdvancedVideoSettings.serializer(), chosen)
        assertEquals(chosen, ApiJson.decodeFromString(AdvancedVideoSettings.serializer(), json))
        assertEquals(null, ApiJson.decodeFromString(AdvancedVideoSettings.serializer(), """{"resolution":2}""").graphics)
    }

    @Test
    fun dreamcastUsesSupportedPixelDimensionsAndAccurateTransparency() {
        val spec = Consoles["dreamcast"]!!
        val modest = CoreOptions.build(spec, "flycast", settings, DeviceClass.MODEST, false)
        assertEquals("640x480", modest["reicast_internal_resolution"])
        assertEquals("disabled", modest["reicast_frame_skipping"])
        assertEquals("per-triangle (normal)", modest["reicast_alpha_sorting"])
        val capable = CoreOptions.build(spec, "flycast", settings, DeviceClass.CAPABLE, false)
        assertEquals("1280x960", capable["reicast_internal_resolution"])
    }

    @Test
    fun gameBoyPresetsSwitchTheFilterAndLcdMotionTogether() {
        val gb = Consoles["gb"]!!
        val original = settings.withConsole(gb.id) { it.copy(renderPreset = RenderPreset.ORIGINAL, shader = Shader.CRT) }
        assertEquals(Shader.LCD, CoreOptions.shader(gb, original))
        assertEquals(Shader.UPSCALE, CoreOptions.shader(gb, settings))
        val originals = CoreOptions.build(gb, "gambatte", original, DeviceClass.CAPABLE, false)
        assertEquals("lcd_ghosting_fast", originals["gambatte_mix_frames"])
        assertEquals("internal", originals["gambatte_gb_colorization"])
        assertEquals("disabled", CoreOptions.build(gb, "gambatte", settings, DeviceClass.CAPABLE, false)["gambatte_mix_frames"])
        assertEquals("mix_smart", CoreOptions.build(gb, "mgba", original, DeviceClass.CAPABLE, false)["mgba_interframe_blending"])
        assertEquals("OFF", CoreOptions.build(gb, "mgba", settings, DeviceClass.CAPABLE, false)["mgba_interframe_blending"])
    }

    @Test
    fun presetsKeepCuratedChoicesAndLeavePreviousCustomSettingsRecoverable() {
        val nes = Consoles["nes"]!!
        val custom = settings.withConsole(nes.id) {
            it.copy(
                optionsByCore = mapOf(
                    "fceumm" to mapOf("fceumm_palette" to "unsaturated-final", "fceumm_aspect" to "8:7 PAR", "fceumm_turbo_enable" to "Both"),
                ),
            )
        }
        val original = custom.withConsole(nes.id) { it.copy(renderPreset = RenderPreset.ORIGINAL) }
        val presetOptions = CoreOptions.build(nes, "fceumm", original, DeviceClass.CAPABLE, false)
        assertEquals(null, CoreOptions.selectedPreset(nes, custom.console(nes.id)))
        assertEquals("4:3", presetOptions["fceumm_aspect"])
        assertEquals("unsaturated-final", presetOptions["fceumm_palette"])
        assertEquals("Both", presetOptions["fceumm_turbo_enable"])
        assertEquals("8:7 PAR", CoreOptions.build(nes, "fceumm", custom, DeviceClass.CAPABLE, false)["fceumm_aspect"])
        assertEquals(custom, original.withConsole(nes.id) { it.copy(renderPreset = null) })
    }

    @Test
    fun globalLanguageReachesAllCoresWithASystemLanguage() {
        val choices = listOf(
            Triple("nds", "melonds", "melonds_language"),
            Triple("3ds", "azahar", "citra_language_value"),
            Triple("gamecube", "dolphin", "dolphin_language"),
            Triple("psp", "ppsspp", "ppsspp_language"),
            Triple("dreamcast", "flycast", "reicast_language"),
        )
        for ((id, core, key) in choices) {
            val english = if (core == "dolphin") "1" else "English"
            val french = if (core == "dolphin") "3" else "French"
            val old = settings.withConsole(id) {
                it.copy(language = GameLanguage.ENGLISH, optionsByCore = mapOf(core to mapOf(key to english)))
            }
            val spec = Consoles[id]!!
            val chosen = old.copy(gameLanguage = GameLanguage.FRENCH)
            assertEquals(french, CoreOptions.build(spec, core, chosen, DeviceClass.CAPABLE, false)[key], core)
            val override = old.copy(gameLanguage = GameLanguage.ENGLISH)
            assertEquals(english, CoreOptions.build(spec, core, override, DeviceClass.CAPABLE, false)[key], core)
        }
        val nds = Consoles["nds"]!!
        val firmware = settings.withConsole("nds") { it.copy(options = mapOf("melonds_use_fw_settings" to "enabled")) }
        assertEquals("disabled", CoreOptions.build(nds, "melonds", firmware, DeviceClass.CAPABLE, false)["melonds_use_fw_settings"])
    }

    @Test
    fun globalRegionTranslatesAllChoicesAndWinsOverOldSettings() {
        val choices = listOf(
            Triple("nes", "fceumm", listOf("fceumm_region", "Auto", "PAL", "NTSC", "NTSC")),
            Triple("snes", "snes9x", listOf("snes9x_region", "auto", "pal", "ntsc", "ntsc")),
            Triple("mastersystem", "genesis_plus_gx", listOf("genesis_plus_gx_region_detect", "auto", "pal", "ntsc-u", "ntsc-j")),
            Triple("megadrive", "genesis_plus_gx", listOf("genesis_plus_gx_region_detect", "auto", "pal", "ntsc-u", "ntsc-j")),
            Triple("psx", "pcsx_rearmed", listOf("pcsx_rearmed_region", "auto", "PAL", "NTSC", "NTSC")),
            Triple("psx", "swanstation", listOf("swanstation_Console_Region", "Auto", "PAL", "NTSC-U", "NTSC-J")),
            Triple("3ds", "azahar", listOf("citra_region_value", "Auto", "Europe", "USA", "Japan")),
            Triple("dreamcast", "flycast", listOf("reicast_region", "Default", "Europe", "USA", "Japan")),
        )
        for ((id, core, values) in choices) {
            val key = values.first()
            val old = settings.withConsole(id) {
                it.copy(region = Region.JAPAN, options = mapOf(key to "old"), optionsByCore = mapOf(core to mapOf(key to "old")))
            }
            for ((region, value) in Region.entries.zip(values.drop(1))) {
                val options = CoreOptions.build(Consoles[id]!!, core, old.copy(gameRegion = region), DeviceClass.CAPABLE, false)
                assertEquals(value, options[key], "$id /$core /$region")
            }
        }
    }

    @Test
    fun everyConsoleUsesACoreTheServerAccepts() {
        // Core names accepted by the server (consoles.py: web + native cores).
        val accepted =
            mapOf(
                "nes" to setOf("fceumm", "nestopia"),
                "snes" to setOf("snes9x"),
                "gb" to setOf("gambatte", "mgba"),
                "gbc" to setOf("gambatte", "mgba"),
                "gba" to setOf("mgba"),
                "mastersystem" to setOf("genesis_plus_gx", "smsplus"),
                "megadrive" to setOf("genesis_plus_gx", "picodrive"),
                "psx" to setOf("pcsx_rearmed", "mednafen_psx_hw", "swanstation"),
                "nds" to setOf("melonds", "desmume"),
                "atari2600" to setOf("stella2014"),
                "n64" to setOf("mupen64plus_next", "parallel_n64"),
                "gamecube" to setOf("dolphin"),
            )
        for ((console, cores) in accepted) {
            assertTrue(Consoles[console]!!.cores.all { it in cores }, "Core refused by the server for $console")
        }
    }
}
