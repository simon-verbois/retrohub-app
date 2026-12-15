package ovh.verbois.retrohub.emulation

import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.emulation_aspect_pixels
import ovh.verbois.retrohub.resources.emulation_aspect_pixels_description
import ovh.verbois.retrohub.resources.emulation_aspect_tv
import ovh.verbois.retrohub.resources.emulation_aspect_tv_description
import ovh.verbois.retrohub.resources.emulation_boot_fast
import ovh.verbois.retrohub.resources.emulation_boot_fast_description
import ovh.verbois.retrohub.resources.emulation_boot_original
import ovh.verbois.retrohub.resources.emulation_boot_original_description
import ovh.verbois.retrohub.resources.emulation_ds_layout_main_large
import ovh.verbois.retrohub.resources.emulation_ds_layout_main_large_description
import ovh.verbois.retrohub.resources.emulation_ds_layout_side_by_side
import ovh.verbois.retrohub.resources.emulation_ds_layout_side_by_side_description
import ovh.verbois.retrohub.resources.emulation_ds_layout_stacked
import ovh.verbois.retrohub.resources.emulation_ds_layout_stacked_description
import ovh.verbois.retrohub.resources.emulation_ds_layout_top_only
import ovh.verbois.retrohub.resources.emulation_ds_layout_top_only_description
import ovh.verbois.retrohub.resources.emulation_frame_skip_auto
import ovh.verbois.retrohub.resources.emulation_frame_skip_off
import ovh.verbois.retrohub.resources.emulation_frame_skip_on
import ovh.verbois.retrohub.resources.emulation_game_language_english
import ovh.verbois.retrohub.resources.emulation_game_language_french
import ovh.verbois.retrohub.resources.emulation_graphics_auto
import ovh.verbois.retrohub.resources.emulation_graphics_opengl
import ovh.verbois.retrohub.resources.emulation_graphics_vulkan
import ovh.verbois.retrohub.resources.emulation_hints_always
import ovh.verbois.retrohub.resources.emulation_hints_auto
import ovh.verbois.retrohub.resources.emulation_hints_never
import ovh.verbois.retrohub.resources.emulation_home_order_favorites
import ovh.verbois.retrohub.resources.emulation_home_order_recent
import ovh.verbois.retrohub.resources.emulation_home_order_title
import ovh.verbois.retrohub.resources.emulation_interface_orientation_landscape
import ovh.verbois.retrohub.resources.emulation_interface_orientation_portrait
import ovh.verbois.retrohub.resources.emulation_interface_orientation_system
import ovh.verbois.retrohub.resources.emulation_menu_shortcut_guide
import ovh.verbois.retrohub.resources.emulation_menu_shortcut_guide_description
import ovh.verbois.retrohub.resources.emulation_menu_shortcut_select_start
import ovh.verbois.retrohub.resources.emulation_menu_shortcut_select_start_description
import ovh.verbois.retrohub.resources.emulation_menu_shortcut_sticks
import ovh.verbois.retrohub.resources.emulation_menu_shortcut_sticks_description
import ovh.verbois.retrohub.resources.emulation_orientation_auto
import ovh.verbois.retrohub.resources.emulation_orientation_landscape
import ovh.verbois.retrohub.resources.emulation_orientation_portrait
import ovh.verbois.retrohub.resources.emulation_performance_balanced
import ovh.verbois.retrohub.resources.emulation_performance_balanced_description
import ovh.verbois.retrohub.resources.emulation_performance_battery
import ovh.verbois.retrohub.resources.emulation_performance_battery_description
import ovh.verbois.retrohub.resources.emulation_performance_quality
import ovh.verbois.retrohub.resources.emulation_performance_quality_description
import ovh.verbois.retrohub.resources.emulation_portrait_position_center
import ovh.verbois.retrohub.resources.emulation_portrait_position_top
import ovh.verbois.retrohub.resources.emulation_region_auto
import ovh.verbois.retrohub.resources.emulation_region_europe
import ovh.verbois.retrohub.resources.emulation_region_japan
import ovh.verbois.retrohub.resources.emulation_region_usa
import ovh.verbois.retrohub.resources.emulation_render_preset_automatic
import ovh.verbois.retrohub.resources.emulation_render_preset_high_definition
import ovh.verbois.retrohub.resources.emulation_render_preset_original
import ovh.verbois.retrohub.resources.emulation_shader_crt
import ovh.verbois.retrohub.resources.emulation_shader_crt_description
import ovh.verbois.retrohub.resources.emulation_shader_lcd
import ovh.verbois.retrohub.resources.emulation_shader_lcd_description
import ovh.verbois.retrohub.resources.emulation_shader_sharp
import ovh.verbois.retrohub.resources.emulation_shader_sharp_description
import ovh.verbois.retrohub.resources.emulation_shader_smooth
import ovh.verbois.retrohub.resources.emulation_shader_smooth_description
import ovh.verbois.retrohub.resources.emulation_shader_upscale
import ovh.verbois.retrohub.resources.emulation_shader_upscale_description
import ovh.verbois.retrohub.resources.emulation_sky_auto
import ovh.verbois.retrohub.resources.emulation_sky_day
import ovh.verbois.retrohub.resources.emulation_sky_night
import ovh.verbois.retrohub.resources.emulation_storage_internal
import ovh.verbois.retrohub.resources.emulation_storage_sd_card
import ovh.verbois.retrohub.resources.emulation_text_size_large
import ovh.verbois.retrohub.resources.emulation_text_size_normal
import ovh.verbois.retrohub.resources.emulation_text_size_small
import ovh.verbois.retrohub.resources.emulation_theme_dark
import ovh.verbois.retrohub.resources.emulation_theme_light
import ovh.verbois.retrohub.resources.emulation_theme_system
import ovh.verbois.retrohub.resources.emulation_touch_preset_comfort
import ovh.verbois.retrohub.resources.emulation_touch_preset_compact
import ovh.verbois.retrohub.resources.emulation_touch_preset_overlay

/**
 * Picture rendering: sharp (crisp pixels), smooth, CRT television or handheld LCD screen. The user-visible
 * [label] and [description] of this file's enums are string resources: resolve them in composition.
 */
@Serializable
enum class Shader(val label: StringResource, val description: StringResource) {
    SHARP(Res.string.emulation_shader_sharp, Res.string.emulation_shader_sharp_description),
    SMOOTH(Res.string.emulation_shader_smooth, Res.string.emulation_shader_smooth_description),
    CRT(Res.string.emulation_shader_crt, Res.string.emulation_shader_crt_description),
    LCD(Res.string.emulation_shader_lcd, Res.string.emulation_shader_lcd_description),
    UPSCALE(Res.string.emulation_shader_upscale, Res.string.emulation_shader_upscale_description),
}

@Serializable
enum class RenderPreset(val label: StringResource) {
    // Old preferences decode to this value and use the Modern preset.
    AUTOMATIC(Res.string.emulation_render_preset_automatic),
    ORIGINAL(Res.string.emulation_render_preset_original),
    HIGH_DEFINITION(Res.string.emulation_render_preset_high_definition),
}

/** Layout of the DS's two screens. */
@Serializable
enum class DsLayout(val label: StringResource, val description: StringResource) {
    STACKED(Res.string.emulation_ds_layout_stacked, Res.string.emulation_ds_layout_stacked_description),
    SIDE_BY_SIDE(Res.string.emulation_ds_layout_side_by_side, Res.string.emulation_ds_layout_side_by_side_description),
    MAIN_LARGE(Res.string.emulation_ds_layout_main_large, Res.string.emulation_ds_layout_main_large_description),
    TOP_ONLY(Res.string.emulation_ds_layout_top_only, Res.string.emulation_ds_layout_top_only_description),
}

@Serializable
enum class GameRotation(val degrees: Int) {
    NORMAL(0),
    RIGHT(90),
    INVERTED(180),
    LEFT(270),
    ;

    val label: String get() = "$degrees°"
    val sideways: Boolean get() = degrees % 180 != 0
    fun aspect(original: Float): Float = if (sideways) 1f / original else original
    fun native(size: Pair<Int, Int>): Pair<Int, Int> = if (sideways) size.second to size.first else size

    /** Map a point in the displayed image back to the core's unrotated touch screen. */
    fun unrotate(x: Float, y: Float): Pair<Float, Float> = when (this) {
        NORMAL -> x to y
        RIGHT -> y to (1f - x)
        INVERTED -> (1f - x) to (1f - y)
        LEFT -> (1f - y) to x
    }
}

/** Performance profile chosen at setup: it sets the default settings. */
@Serializable
enum class PerformanceProfile(val label: StringResource, val description: StringResource) {
    BATTERY(Res.string.emulation_performance_battery, Res.string.emulation_performance_battery_description),
    BALANCED(Res.string.emulation_performance_balanced, Res.string.emulation_performance_balanced_description),
    QUALITY(Res.string.emulation_performance_quality, Res.string.emulation_performance_quality_description),
}

@Serializable
enum class ThemeMode(val label: StringResource) {
    SYSTEM(Res.string.emulation_theme_system),
    LIGHT(Res.string.emulation_theme_light),
    DARK(Res.string.emulation_theme_dark),
}

/** What the background sky shows: the real sun and moon of the device's place and time, or a fixed day or night. */
@Serializable
enum class SkyMode(val label: StringResource) {
    AUTO(Res.string.emulation_sky_auto),
    DAY(Res.string.emulation_sky_day),
    NIGHT(Res.string.emulation_sky_night),
}

@Serializable
enum class TouchPreset(val label: StringResource) {
    COMFORT(Res.string.emulation_touch_preset_comfort),
    OVERLAY(Res.string.emulation_touch_preset_overlay),
    COMPACT(Res.string.emulation_touch_preset_compact),
}

@Serializable
enum class HintsMode(val label: StringResource) {
    AUTO(Res.string.emulation_hints_auto),
    ALWAYS(Res.string.emulation_hints_always),
    NEVER(Res.string.emulation_hints_never),
}

@Serializable
enum class InterfaceOrientation(val label: StringResource) {
    SYSTEM(Res.string.emulation_interface_orientation_system),
    PORTRAIT(Res.string.emulation_interface_orientation_portrait),
    LANDSCAPE(Res.string.emulation_interface_orientation_landscape),
}

@Serializable
enum class Orientation(val label: StringResource) {
    AUTO(Res.string.emulation_orientation_auto),
    LANDSCAPE(Res.string.emulation_orientation_landscape),
    PORTRAIT(Res.string.emulation_orientation_portrait),
}

@Serializable
enum class PortraitPosition(val label: StringResource) {
    TOP(Res.string.emulation_portrait_position_top),
    CENTER(Res.string.emulation_portrait_position_center),
}

@Serializable
enum class HomeOrder(val label: StringResource) {
    RECENT(Res.string.emulation_home_order_recent),
    TITLE(Res.string.emulation_home_order_title),
    FAVORITES(Res.string.emulation_home_order_favorites),
}

@Serializable
enum class MenuShortcut(val label: StringResource, val description: StringResource) {
    SELECT_START(Res.string.emulation_menu_shortcut_select_start, Res.string.emulation_menu_shortcut_select_start_description),
    GUIDE(Res.string.emulation_menu_shortcut_guide, Res.string.emulation_menu_shortcut_guide_description),
    L3_R3(Res.string.emulation_menu_shortcut_sticks, Res.string.emulation_menu_shortcut_sticks_description),
}

@Serializable
enum class TextSize(val label: StringResource, val scale: Float) {
    SMALL(Res.string.emulation_text_size_small, 0.9f),
    NORMAL(Res.string.emulation_text_size_normal, 1f),
    LARGE(Res.string.emulation_text_size_large, 1.15f),
}

@Serializable
enum class StorageLocation(val label: StringResource) {
    INTERNAL(Res.string.emulation_storage_internal),
    SD_CARD(Res.string.emulation_storage_sd_card),
}

@Serializable
enum class GameLanguage(val label: StringResource, val code: String) {
    FRENCH(Res.string.emulation_game_language_french, "fr"),
    ENGLISH(Res.string.emulation_game_language_english, "en"),
}

/** The phone's interface language (lowercase ISO 639-1 code, for example "fr"). */
fun deviceLanguageCode(): String = androidx.compose.ui.text.intl.Locale.current.language.lowercase()

@Serializable
enum class Region(val label: StringResource) {
    AUTO(Res.string.emulation_region_auto),
    EUROPE(Res.string.emulation_region_europe),
    USA(Res.string.emulation_region_usa),
    JAPAN(Res.string.emulation_region_japan),
}

@Serializable
enum class AspectChoice(val label: StringResource, val description: StringResource) {
    TV(Res.string.emulation_aspect_tv, Res.string.emulation_aspect_tv_description),
    PIXELS(Res.string.emulation_aspect_pixels, Res.string.emulation_aspect_pixels_description),
}

@Serializable
enum class BootMode(val label: StringResource, val description: StringResource) {
    FAST(Res.string.emulation_boot_fast, Res.string.emulation_boot_fast_description),
    ORIGINAL(Res.string.emulation_boot_original, Res.string.emulation_boot_original_description),
}

@Serializable
enum class FrameSkip(val label: StringResource) {
    AUTO(Res.string.emulation_frame_skip_auto),
    OFF(Res.string.emulation_frame_skip_off),
    ON(Res.string.emulation_frame_skip_on),
}

/** The graphics API a core renders with; AUTO lets the app pick the best one the phone supports. */
@Serializable
enum class GraphicsApi(val label: StringResource) {
    AUTO(Res.string.emulation_graphics_auto),
    OPENGL(Res.string.emulation_graphics_opengl),
    VULKAN(Res.string.emulation_graphics_vulkan),
}

/** Position and size of a group of touch controls, changed in the editor. */
@Serializable
data class ControlPlacement(val dx: Float = 0f, val dy: Float = 0f, val scale: Float = 1f)

@Serializable
data class AdvancedVideoSettings(
    val shader: Shader? = null,
    val resolution: Int? = null,
    val integerScale: Boolean? = null,
    val frameSkip: FrameSkip? = null,
    val graphics: GraphicsApi? = null,
)

/** A console's settings, editable by the player; null = recommended value. */
@Serializable
data class ConsoleSettings(
    val core: String? = null,
    val shader: Shader? = null,
    val dsLayoutPortrait: DsLayout? = null,
    val dsLayoutLandscape: DsLayout? = null,
    val dsSwapScreens: Boolean? = null,
    /** Internal resolution multiplier of 3D consoles (1 = original). */
    val resolution: Int? = null,
    val widescreen: Boolean? = null,
    val fastForwardSpeed: Int? = null,
    val integerScale: Boolean? = null,
    // Kept to read old preferences. Language and region are now global.
    val language: GameLanguage? = null,
    val region: Region? = null,
    val aspect: AspectChoice? = null,
    val boot: BootMode? = null,
    val frameSkip: FrameSkip? = null,
    val analog: Boolean? = null,
    val orientation: Orientation? = null,
    /** RetroPad buttons in autofire (PadKey names). */
    val turbo: Set<String> = emptySet(),
    /** Physical controller: RetroPad button (PadKey name) → Android key code. */
    val remap: Map<String, Int> = emptyMap(),
    /** Touch editor: group ("left", "right", "shoulders", "center") and orientation → placement. */
    val touchLayout: Map<String, ControlPlacement> = emptyMap(),
    val touchPreset: TouchPreset? = null,
    /** Advanced libretro options, taking priority over everything else. */
    val options: Map<String, String> = emptyMap(),
    val optionsByCore: Map<String, Map<String, String>> = emptyMap(),
    val renderPreset: RenderPreset? = null,
    val advancedVideo: Map<String, AdvancedVideoSettings> = emptyMap(),
) {
    /** [over] on top of these settings: whatever it sets replaces the value here, the rest is inherited. */
    fun overlay(over: ConsoleSettings): ConsoleSettings = slots.fold(this) { result, slot -> if (slot.isSet(over)) slot.copyFrom(result, over) else result }

    /** What [edited] changes from these settings, in the form of [overlay]: unchanged values stay unset. */
    fun diff(edited: ConsoleSettings): ConsoleSettings =
        slots.fold(ConsoleSettings()) { result, slot -> if (slot.differs(this, edited)) slot.copyFrom(result, edited) else result }

    /**
     * One overridable value. A nullable value is "set" when not null; a set or a map when not empty, so a game
     * cannot override a console's list with an empty one: empty means "like the console".
     */
    internal class Slot<T>(
        private val get: (ConsoleSettings) -> T,
        private val set: (ConsoleSettings, T) -> ConsoleSettings,
        private val unset: (T) -> Boolean,
    ) {
        fun isSet(from: ConsoleSettings) = !unset(get(from))
        fun differs(a: ConsoleSettings, b: ConsoleSettings) = get(a) != get(b)
        fun copyFrom(to: ConsoleSettings, from: ConsoleSettings) = set(to, get(from))
    }

    companion object {
        private fun <T : Any> optional(get: (ConsoleSettings) -> T?, set: (ConsoleSettings, T?) -> ConsoleSettings) = Slot(get, set) { it == null }

        private fun <T> collection(get: (ConsoleSettings) -> T, set: (ConsoleSettings, T) -> ConsoleSettings, empty: (T) -> Boolean) = Slot(get, set, empty)

        /** Every value a game can override. The legacy language and region are global now and stay out. */
        internal val slots: List<Slot<*>> = listOf(
            optional({ it.core }, { c, v -> c.copy(core = v) }),
            optional({ it.shader }, { c, v -> c.copy(shader = v) }),
            optional({ it.dsLayoutPortrait }, { c, v -> c.copy(dsLayoutPortrait = v) }),
            optional({ it.dsLayoutLandscape }, { c, v -> c.copy(dsLayoutLandscape = v) }),
            optional({ it.dsSwapScreens }, { c, v -> c.copy(dsSwapScreens = v) }),
            optional({ it.resolution }, { c, v -> c.copy(resolution = v) }),
            optional({ it.widescreen }, { c, v -> c.copy(widescreen = v) }),
            optional({ it.fastForwardSpeed }, { c, v -> c.copy(fastForwardSpeed = v) }),
            optional({ it.integerScale }, { c, v -> c.copy(integerScale = v) }),
            optional({ it.aspect }, { c, v -> c.copy(aspect = v) }),
            optional({ it.boot }, { c, v -> c.copy(boot = v) }),
            optional({ it.frameSkip }, { c, v -> c.copy(frameSkip = v) }),
            optional({ it.analog }, { c, v -> c.copy(analog = v) }),
            optional({ it.orientation }, { c, v -> c.copy(orientation = v) }),
            optional({ it.touchPreset }, { c, v -> c.copy(touchPreset = v) }),
            optional({ it.renderPreset }, { c, v -> c.copy(renderPreset = v) }),
            collection({ it.turbo }, { c, v -> c.copy(turbo = v) }, { it.isEmpty() }),
            collection({ it.remap }, { c, v -> c.copy(remap = v) }, { it.isEmpty() }),
            collection({ it.touchLayout }, { c, v -> c.copy(touchLayout = v) }, { it.isEmpty() }),
            collection({ it.options }, { c, v -> c.copy(options = v) }, { it.isEmpty() }),
            collection({ it.optionsByCore }, { c, v -> c.copy(optionsByCore = v) }, { it.isEmpty() }),
            collection({ it.advancedVideo }, { c, v -> c.copy(advancedVideo = v) }, { it.isEmpty() }),
        )
    }
}

/** Legacy collections remain decodable without changing older local preferences. */
@Serializable
data class HomeFolder(val id: String, val name: String, val gameIds: List<String> = emptyList(), val favorite: Boolean = false, val onHome: Boolean = true) {
    val key: String get() = "folder:$id"
    val consoleId: String? get() = id.removePrefix("console:").takeIf { id.startsWith("console:") }
}

@Serializable
data class AppSettings(
    val setupDone: Boolean = false,
    val deviceName: String = "",
    val performance: PerformanceProfile = PerformanceProfile.BALANCED,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val animatedBackground: Boolean = true,
    val skyMode: SkyMode = SkyMode.AUTO,
    val reduceMotion: Boolean = false,
    val haptics: Boolean = true,
    val touchOpacity: Float = 0.6f,
    val touchScale: Float = 1f,
    val touchPreset: TouchPreset = TouchPreset.COMFORT,
    val hideTouchWithGamepad: Boolean = true,
    val hints: HintsMode = HintsMode.ALWAYS,
    val resumeLastState: Boolean = true,
    val audio: Boolean = true,
    val showFps: Boolean = false,
    val cellularDownloads: Boolean = false,
    // Synchronization
    val autoSync: Boolean = true,
    val periodicSyncHours: Int = 6,
    val conflictNotifications: Boolean = true,
    // Appearance
    val startOnLastGame: Boolean = false,
    val homeOrder: HomeOrder = HomeOrder.RECENT,
    val homePins: List<String> = emptyList(),
    val homeConsoleFavorites: List<String> = emptyList(),
    val homeFolders: List<HomeFolder> = emptyList(),
    val homeActivity: Map<String, String> = emptyMap(),
    val hiddenConsoles: Set<String> = emptySet(),
    val offlineOnly: Boolean = false,
    // Updates (GitHub build): check at launch, last version already offered
    val updateCheckAtLaunch: Boolean = true,
    val updatePromptedVersion: String = "",
    val navigationSounds: Boolean = false,
    val textSize: TextSize = TextSize.NORMAL,
    // Display
    val interfaceOrientation: InterfaceOrientation = InterfaceOrientation.SYSTEM,
    val orientation: Orientation = Orientation.AUTO,
    val portraitPosition: PortraitPosition = PortraitPosition.TOP,
    // Controls
    val rumble: Boolean = true,
    val menuShortcut: MenuShortcut = MenuShortcut.SELECT_START,
    val stickDeadzone: Float = 0.15f,
    val stickSensitivity: Float = 1f,
    val multiplayer: Boolean = true,
    // Audio
    val muteFastForward: Boolean = true,
    val lowLatencyAudio: Boolean = true,
    // Performance
    val batterySaver: Boolean = true,
    // Downloads and storage
    val storage: StorageLocation = StorageLocation.INTERNAL,
    val autoDownloadFavorites: Boolean = false,
    val cleanupDays: Int = 0,
    // Per game
    val confirmOverwrite: Boolean = true,
    // Parental control: hash of the code (empty = disabled) and locked games.
    val pinHash: String = "",
    val lockSettings: Boolean = true,
    val lockedGames: Set<String> = emptySet(),
    val gameRotations: Map<String, GameRotation> = emptyMap(),
    /** Per game id: only what this game changes from its console's settings (see [ConsoleSettings.overlay]). */
    val gameSettings: Map<String, ConsoleSettings> = emptyMap(),
    /** Per console and core (see [PerformanceTiers.stepKey]): levels learned from past sessions, 0 or below. */
    val performanceSteps: Map<String, Int> = emptyMap(),
    val consoles: Map<String, ConsoleSettings> = emptyMap(),
    val gameLanguage: GameLanguage? = null,
    val gameRegion: Region = Region.AUTO,
) {
    fun console(id: String): ConsoleSettings = consoles[id] ?: ConsoleSettings()

    fun withConsole(id: String, update: (ConsoleSettings) -> ConsoleSettings): AppSettings = copy(consoles = consoles + (id to update(console(id))))

    /** What a game really runs with: its console's settings with the game's own choices on top. */
    fun consoleFor(consoleId: String, gameId: String?): ConsoleSettings =
        console(consoleId).let { base -> gameId?.let { gameSettings[it] }?.let(base::overlay) ?: base }

    /** These settings with the game's choices applied to its console, for code that only knows the console. */
    fun forGame(consoleId: String, gameId: String?): AppSettings =
        if (gameId == null || gameSettings[gameId] == null) this else copy(consoles = consoles + (consoleId to consoleFor(consoleId, gameId)))

    /**
     * A change made from the game's own settings pages: only what ends up different from the console is kept for
     * the game, so putting a value back to the console's one lets the game follow the console again.
     */
    fun withGameChange(consoleId: String, gameId: String, change: (ConsoleSettings) -> ConsoleSettings): AppSettings {
        val own = console(consoleId).diff(change(consoleFor(consoleId, gameId)))
        return copy(gameSettings = if (own == ConsoleSettings()) gameSettings - gameId else gameSettings + (gameId to own))
    }

    /**
     * A change made while playing (touch layout, a core option…): each value changed goes where it comes from,
     * to the game when the game sets it, otherwise to the console as before.
     */
    fun withPlayChange(consoleId: String, gameId: String, change: (ConsoleSettings) -> ConsoleSettings): AppSettings {
        val effective = consoleFor(consoleId, gameId)
        val changed = change(effective)
        val ownBefore = gameSettings[gameId] ?: ConsoleSettings()
        var own = ownBefore
        var shared = console(consoleId)
        for (slot in ConsoleSettings.slots) {
            if (slot.differs(effective, changed)) {
                if (slot.isSet(ownBefore)) own = slot.copyFrom(own, changed) else shared = slot.copyFrom(shared, changed)
            }
        }
        val owned = if (own == ConsoleSettings()) gameSettings - gameId else gameSettings + (gameId to own)
        return copy(consoles = consoles + (consoleId to shared), gameSettings = owned)
    }

    /** Language of the emulator menus: the player's choice, otherwise the phone's (the cores only offer two here). */
    fun effectiveGameLanguage(deviceLanguage: String = deviceLanguageCode()): GameLanguage =
        gameLanguage ?: if (deviceLanguage == GameLanguage.FRENCH.code) GameLanguage.FRENCH else GameLanguage.ENGLISH

    /** Language code of the versions to prefer when downloading: the player's choice, otherwise the phone's. */
    fun preferredVersionLanguage(deviceLanguage: String = deviceLanguageCode()): String = gameLanguage?.code ?: deviceLanguage

    fun orientation(console: String?): Orientation = console?.let { console(it).orientation } ?: orientation
}
