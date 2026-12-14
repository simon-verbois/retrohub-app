package ovh.verbois.retrohub.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.core.InterfaceLanguage
import ovh.verbois.retrohub.core.Pin
import ovh.verbois.retrohub.core.formatBytes
import ovh.verbois.retrohub.emulation.GameLanguage
import ovh.verbois.retrohub.emulation.HintsMode
import ovh.verbois.retrohub.emulation.HomeOrder
import ovh.verbois.retrohub.emulation.InterfaceOrientation
import ovh.verbois.retrohub.emulation.MenuShortcut
import ovh.verbois.retrohub.emulation.Orientation
import ovh.verbois.retrohub.emulation.PerformanceProfile
import ovh.verbois.retrohub.emulation.PortraitPosition
import ovh.verbois.retrohub.emulation.Region
import ovh.verbois.retrohub.emulation.SkyMode
import ovh.verbois.retrohub.emulation.StorageLocation
import ovh.verbois.retrohub.emulation.TextSize
import ovh.verbois.retrohub.emulation.ThemeMode
import ovh.verbois.retrohub.library.StorageUsage
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.emulation_storage_internal
import ovh.verbois.retrohub.resources.setting_audio_description
import ovh.verbois.retrohub.resources.setting_battery_description
import ovh.verbois.retrohub.resources.setting_cache_description
import ovh.verbois.retrohub.resources.setting_cleanup_description
import ovh.verbois.retrohub.resources.setting_deadzone_description
import ovh.verbois.retrohub.resources.setting_favorites_description
import ovh.verbois.retrohub.resources.setting_fps_description
import ovh.verbois.retrohub.resources.setting_hide_touch_description
import ovh.verbois.retrohub.resources.setting_hints_description
import ovh.verbois.retrohub.resources.setting_latency_description
import ovh.verbois.retrohub.resources.setting_menu_shortcut_description
import ovh.verbois.retrohub.resources.setting_motion_description
import ovh.verbois.retrohub.resources.setting_multiplayer_description
import ovh.verbois.retrohub.resources.setting_mute_fast_forward_description
import ovh.verbois.retrohub.resources.setting_navigation_sound_description
import ovh.verbois.retrohub.resources.setting_offline_description
import ovh.verbois.retrohub.resources.setting_order_description
import ovh.verbois.retrohub.resources.setting_orientation_description
import ovh.verbois.retrohub.resources.setting_overwrite_description
import ovh.verbois.retrohub.resources.setting_parental_description
import ovh.verbois.retrohub.resources.setting_performance_description
import ovh.verbois.retrohub.resources.setting_portrait_image_description
import ovh.verbois.retrohub.resources.setting_rumble_description
import ovh.verbois.retrohub.resources.setting_sensitivity_description
import ovh.verbois.retrohub.resources.setting_start_last_description
import ovh.verbois.retrohub.resources.setting_text_description
import ovh.verbois.retrohub.resources.setting_theme_description
import ovh.verbois.retrohub.resources.setting_touch_opacity_description
import ovh.verbois.retrohub.resources.setting_touch_size_description
import ovh.verbois.retrohub.resources.settings_after_days
import ovh.verbois.retrohub.resources.settings_animated_background
import ovh.verbois.retrohub.resources.settings_ask_code
import ovh.verbois.retrohub.resources.settings_battery_saver
import ovh.verbois.retrohub.resources.settings_cellular
import ovh.verbois.retrohub.resources.settings_clear
import ovh.verbois.retrohub.resources.settings_clear_covers
import ovh.verbois.retrohub.resources.settings_clear_covers_text
import ovh.verbois.retrohub.resources.settings_clear_covers_title
import ovh.verbois.retrohub.resources.settings_confirm_overwrite
import ovh.verbois.retrohub.resources.settings_console_region
import ovh.verbois.retrohub.resources.settings_console_region_description
import ovh.verbois.retrohub.resources.settings_deadzone
import ovh.verbois.retrohub.resources.settings_download_favorites
import ovh.verbois.retrohub.resources.settings_downloads_section
import ovh.verbois.retrohub.resources.settings_follow_phone
import ovh.verbois.retrohub.resources.settings_fps_counter
import ovh.verbois.retrohub.resources.settings_free_space
import ovh.verbois.retrohub.resources.settings_free_space_line
import ovh.verbois.retrohub.resources.settings_game_language
import ovh.verbois.retrohub.resources.settings_game_language_description
import ovh.verbois.retrohub.resources.settings_game_orientation
import ovh.verbois.retrohub.resources.settings_game_sound
import ovh.verbois.retrohub.resources.settings_gamepad_connected
import ovh.verbois.retrohub.resources.settings_gamepad_connected_description
import ovh.verbois.retrohub.resources.settings_gamepad_none
import ovh.verbois.retrohub.resources.settings_gamepad_none_description
import ovh.verbois.retrohub.resources.settings_gamepad_section
import ovh.verbois.retrohub.resources.settings_games_section
import ovh.verbois.retrohub.resources.settings_games_stored_on
import ovh.verbois.retrohub.resources.settings_haptics
import ovh.verbois.retrohub.resources.settings_hide_touch
import ovh.verbois.retrohub.resources.settings_hints
import ovh.verbois.retrohub.resources.settings_home
import ovh.verbois.retrohub.resources.settings_home_order
import ovh.verbois.retrohub.resources.settings_interface_language
import ovh.verbois.retrohub.resources.settings_interface_orientation
import ovh.verbois.retrohub.resources.settings_interface_orientation_description
import ovh.verbois.retrohub.resources.settings_location_section
import ovh.verbois.retrohub.resources.settings_low_latency
import ovh.verbois.retrohub.resources.settings_manage_downloads
import ovh.verbois.retrohub.resources.settings_manage_downloads_description
import ovh.verbois.retrohub.resources.settings_menu_shortcut
import ovh.verbois.retrohub.resources.settings_move_done
import ovh.verbois.retrohub.resources.settings_move_failed
import ovh.verbois.retrohub.resources.settings_moving
import ovh.verbois.retrohub.resources.settings_multiplayer
import ovh.verbois.retrohub.resources.settings_mute_fast_forward
import ovh.verbois.retrohub.resources.settings_navigation_sounds
import ovh.verbois.retrohub.resources.settings_never
import ovh.verbois.retrohub.resources.settings_no_games
import ovh.verbois.retrohub.resources.settings_no_sd_card
import ovh.verbois.retrohub.resources.settings_offline_only
import ovh.verbois.retrohub.resources.settings_percent
import ovh.verbois.retrohub.resources.settings_pin_change
import ovh.verbois.retrohub.resources.settings_pin_choose
import ovh.verbois.retrohub.resources.settings_pin_code
import ovh.verbois.retrohub.resources.settings_pin_confirm
import ovh.verbois.retrohub.resources.settings_pin_description
import ovh.verbois.retrohub.resources.settings_pin_hint
import ovh.verbois.retrohub.resources.settings_pin_invalid
import ovh.verbois.retrohub.resources.settings_pin_mismatch
import ovh.verbois.retrohub.resources.settings_pin_new
import ovh.verbois.retrohub.resources.settings_pin_protect_settings
import ovh.verbois.retrohub.resources.settings_pin_remove
import ovh.verbois.retrohub.resources.settings_pin_remove_description
import ovh.verbois.retrohub.resources.settings_pin_remove_text
import ovh.verbois.retrohub.resources.settings_pin_remove_title
import ovh.verbois.retrohub.resources.settings_portrait_image
import ovh.verbois.retrohub.resources.settings_profile
import ovh.verbois.retrohub.resources.settings_protected_games
import ovh.verbois.retrohub.resources.settings_reduce_motion
import ovh.verbois.retrohub.resources.settings_remove
import ovh.verbois.retrohub.resources.settings_resume
import ovh.verbois.retrohub.resources.settings_rumble
import ovh.verbois.retrohub.resources.settings_save
import ovh.verbois.retrohub.resources.settings_sensitivity
import ovh.verbois.retrohub.resources.settings_sky
import ovh.verbois.retrohub.resources.settings_start_last
import ovh.verbois.retrohub.resources.settings_storage_location_description
import ovh.verbois.retrohub.resources.settings_system_default
import ovh.verbois.retrohub.resources.settings_text_size
import ovh.verbois.retrohub.resources.settings_theme
import ovh.verbois.retrohub.resources.settings_touch_choose
import ovh.verbois.retrohub.resources.settings_touch_opacity
import ovh.verbois.retrohub.resources.settings_touch_section
import ovh.verbois.retrohub.resources.settings_touch_size
import ovh.verbois.retrohub.resources.setup_background_description
import ovh.verbois.retrohub.resources.setup_cellular_description
import ovh.verbois.retrohub.resources.setup_haptics_description
import ovh.verbois.retrohub.resources.setup_resume_description
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.ChoiceRow
import ovh.verbois.retrohub.ui.components.ConfirmDialog
import ovh.verbois.retrohub.ui.components.DialogField
import ovh.verbois.retrohub.ui.components.FormDialog
import ovh.verbois.retrohub.ui.components.GroupDivider
import ovh.verbois.retrohub.ui.components.NavigationRow
import ovh.verbois.retrohub.ui.components.SectionLabel
import ovh.verbois.retrohub.ui.components.SettingRow
import ovh.verbois.retrohub.ui.components.SettingsGroup
import ovh.verbois.retrohub.ui.components.SliderRow
import ovh.verbois.retrohub.ui.components.StorageSummary
import ovh.verbois.retrohub.ui.components.SwitchRow
import ovh.verbois.retrohub.ui.components.TouchPresetSelector
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.Section
import ovh.verbois.retrohub.ui.theme.Palette

@Composable
internal fun AppearancePage(controller: UiController) {
    val repo = controller.container.settings
    val settings by repo.settings.collectAsState()
    SettingsGroup {
        ChoiceRow(
            stringResource(Res.string.settings_theme),
            ThemeMode.entries,
            settings.theme,
            rememberLabels(ThemeMode.entries) { it.label },
            { v -> repo.update { it.copy(theme = v) } },
            stringResource(Res.string.setting_theme_description),
            Lucide.Palette,
            recommended = ThemeMode.SYSTEM,
        )
        GroupDivider()
        ChoiceRow(stringResource(Res.string.settings_sky), SkyMode.entries, settings.skyMode, rememberLabels(SkyMode.entries) { it.label }, { v ->
            repo.update { it.copy(skyMode = v) }
        }, null, Lucide.Moon, recommended = SkyMode.AUTO)
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_animated_background), settings.animatedBackground, { v ->
            repo.update { it.copy(animatedBackground = v) }
        }, stringResource(Res.string.setup_background_description), Lucide.Sparkles)
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_reduce_motion), settings.reduceMotion, { v ->
            repo.update { it.copy(reduceMotion = v) }
        }, stringResource(Res.string.setting_motion_description), Lucide.Pause)
        GroupDivider()
        ChoiceRow(
            stringResource(Res.string.settings_text_size),
            TextSize.entries,
            settings.textSize,
            rememberLabels(TextSize.entries) { it.label },
            { v -> repo.update { it.copy(textSize = v) } },
            stringResource(Res.string.setting_text_description),
            Lucide.Type,
            recommended = TextSize.NORMAL,
        )
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_navigation_sounds), settings.navigationSounds, { v ->
            repo.update { it.copy(navigationSounds = v) }
        }, stringResource(Res.string.setting_navigation_sound_description), Lucide.Music)
    }
    SectionLabel(stringResource(Res.string.settings_home))
    SettingsGroup {
        ChoiceRow(
            stringResource(Res.string.settings_home_order),
            HomeOrder.entries,
            settings.homeOrder,
            rememberLabels(HomeOrder.entries) { it.label },
            { v -> repo.update { it.copy(homeOrder = v) } },
            stringResource(Res.string.setting_order_description),
            Lucide.List,
            recommended = HomeOrder.RECENT,
        )
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_offline_only), settings.offlineOnly, { v ->
            repo.update { it.copy(offlineOnly = v) }
        }, stringResource(Res.string.setting_offline_description), Lucide.WifiOff)
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_start_last), settings.startOnLastGame, { v ->
            repo.update { it.copy(startOnLastGame = v) }
        }, stringResource(Res.string.setting_start_last_description), Lucide.Play)
    }
}

@Composable
internal fun DisplayPage(controller: UiController) {
    val repo = controller.container.settings
    val settings by repo.settings.collectAsState()
    SettingsGroup {
        ChoiceRow(
            stringResource(Res.string.settings_interface_orientation),
            InterfaceOrientation.entries,
            settings.interfaceOrientation,
            rememberLabels(InterfaceOrientation.entries) { it.label },
            { value -> repo.update { it.copy(interfaceOrientation = value) } },
            subtitle = stringResource(Res.string.settings_interface_orientation_description),
            icon = Lucide.Smartphone,
            recommended = InterfaceOrientation.SYSTEM,
        )
        GroupDivider()
        ChoiceRow(
            stringResource(Res.string.settings_game_orientation),
            Orientation.entries,
            settings.orientation,
            rememberLabels(Orientation.entries) { it.label },
            { v -> repo.update { it.copy(orientation = v) } },
            stringResource(Res.string.setting_orientation_description),
            Lucide.RotateCw,
            recommended = Orientation.AUTO,
        )
        GroupDivider()
        ChoiceRow(
            stringResource(Res.string.settings_portrait_image),
            PortraitPosition.entries,
            settings.portraitPosition,
            rememberLabels(PortraitPosition.entries) { it.label },
            { v -> repo.update { it.copy(portraitPosition = v) } },
            stringResource(Res.string.setting_portrait_image_description),
            Lucide.Rows2,
            recommended = PortraitPosition.TOP,
        )
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_fps_counter), settings.showFps, { v ->
            repo.update { it.copy(showFps = v) }
        }, stringResource(Res.string.setting_fps_description), Lucide.Gauge)
    }
}

@Composable
internal fun ControlsPage(controller: UiController) {
    val repo = controller.container.settings
    val settings by repo.settings.collectAsState()
    val gamepad by controller.container.platform.gamepadConnected.collectAsState()
    SectionLabel(stringResource(Res.string.settings_gamepad_section))
    SettingsGroup {
        SettingRow(
            stringResource(if (gamepad) Res.string.settings_gamepad_connected else Res.string.settings_gamepad_none),
            subtitle =
            if (gamepad) {
                stringResource(Res.string.settings_gamepad_connected_description, stringResource(settings.menuShortcut.label))
            } else {
                stringResource(Res.string.settings_gamepad_none_description)
            },
            icon = Lucide.Gamepad2,
        )
    }
    SettingsGroup {
        ChoiceRow(
            stringResource(Res.string.settings_menu_shortcut),
            MenuShortcut.entries,
            settings.menuShortcut,
            rememberLabels(MenuShortcut.entries) { it.label },
            { v -> repo.update { it.copy(menuShortcut = v) } },
            stringResource(Res.string.setting_menu_shortcut_description),
            Lucide.Menu,
            recommended = MenuShortcut.SELECT_START,
        )
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_rumble), settings.rumble, { v ->
            repo.update { it.copy(rumble = v) }
        }, stringResource(Res.string.setting_rumble_description), Lucide.Vibrate)
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_multiplayer), settings.multiplayer, { v ->
            repo.update { it.copy(multiplayer = v) }
        }, stringResource(Res.string.setting_multiplayer_description), Lucide.Swords)
        GroupDivider()
        SliderRow(
            stringResource(Res.string.settings_deadzone),
            settings.stickDeadzone,
            0f..0.4f,
            { v -> repo.update { it.copy(stickDeadzone = v) } },
            stringResource(Res.string.settings_percent, (settings.stickDeadzone * 100).toInt()),
            stringResource(Res.string.setting_deadzone_description),
            Lucide.Joystick,
        )
        GroupDivider()
        SliderRow(
            stringResource(Res.string.settings_sensitivity),
            settings.stickSensitivity,
            0.5f..1.5f,
            { v -> repo.update { it.copy(stickSensitivity = v) } },
            stringResource(Res.string.settings_percent, (settings.stickSensitivity * 100).toInt()),
            stringResource(Res.string.setting_sensitivity_description),
            Lucide.Gauge,
        )
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_hide_touch), settings.hideTouchWithGamepad, { v ->
            repo.update { it.copy(hideTouchWithGamepad = v) }
        }, stringResource(Res.string.setting_hide_touch_description), Lucide.EyeOff)
        GroupDivider()
        ChoiceRow(
            stringResource(Res.string.settings_hints),
            HintsMode.entries,
            settings.hints,
            rememberLabels(HintsMode.entries) { it.label },
            { v -> repo.update { it.copy(hints = v) } },
            stringResource(Res.string.setting_hints_description),
            Lucide.Keyboard,
        )
    }
    SectionLabel(stringResource(Res.string.settings_touch_section))
    Text(stringResource(Res.string.settings_touch_choose), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
    TouchPresetSelector(settings.touchPreset) { value -> repo.update { it.copy(touchPreset = value) } }
    SettingsGroup {
        SliderRow(
            stringResource(Res.string.settings_touch_opacity),
            settings.touchOpacity,
            0.2f..1f,
            { v ->
                repo.update { it.copy(touchOpacity = v) }
            },
            stringResource(
                Res.string.settings_percent,
                (settings.touchOpacity * 100).toInt(),
            ),
            subtitle = stringResource(Res.string.setting_touch_opacity_description),
            icon = Lucide.Eye,
        )
        GroupDivider()
        SliderRow(
            stringResource(Res.string.settings_touch_size),
            settings.touchScale,
            0.75f..1.35f,
            { v ->
                repo.update { it.copy(touchScale = v) }
            },
            stringResource(
                Res.string.settings_percent,
                (settings.touchScale * 100).toInt(),
            ),
            subtitle = stringResource(Res.string.setting_touch_size_description),
            icon = Lucide.Hand,
        )
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_haptics), settings.haptics, { v ->
            repo.update { it.copy(haptics = v) }
        }, stringResource(Res.string.setup_haptics_description), Lucide.Vibrate)
    }
}

@Composable
internal fun AudioPage(controller: UiController) {
    val repo = controller.container.settings
    val settings by repo.settings.collectAsState()
    SettingsGroup {
        SwitchRow(stringResource(Res.string.settings_game_sound), settings.audio, { v ->
            repo.update { it.copy(audio = v) }
        }, stringResource(Res.string.setting_audio_description), if (settings.audio) Lucide.Volume2 else Lucide.VolumeX)
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_mute_fast_forward), settings.muteFastForward, { v ->
            repo.update { it.copy(muteFastForward = v) }
        }, stringResource(Res.string.setting_mute_fast_forward_description), Lucide.FastForward)
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_low_latency), settings.lowLatencyAudio, { v ->
            repo.update { it.copy(lowLatencyAudio = v) }
        }, stringResource(Res.string.setting_latency_description), Lucide.Zap)
    }
}

@Composable
internal fun GameLocalePage(controller: UiController) {
    val platform = controller.container.platform
    val repo = controller.container.settings
    val settings by repo.settings.collectAsState()
    val interfaceLanguage by platform.interfaceLanguage.collectAsState()
    val systemDefault = stringResource(Res.string.settings_system_default)
    val gameLanguages = rememberLabels(GameLanguage.entries) { it.label }
    val followPhone = stringResource(Res.string.settings_follow_phone, gameLanguages(settings.effectiveGameLanguage()))
    SettingsGroup {
        ChoiceRow(
            stringResource(Res.string.settings_interface_language),
            listOf<InterfaceLanguage?>(null) + InterfaceLanguage.entries,
            interfaceLanguage,
            { it?.nativeName ?: systemDefault },
            { v -> platform.setInterfaceLanguage(v) },
            icon = Lucide.Globe,
        )
        GroupDivider()
        ChoiceRow(
            stringResource(Res.string.settings_game_language),
            listOf<GameLanguage?>(null) + GameLanguage.entries,
            settings.gameLanguage,
            { it?.let(gameLanguages) ?: followPhone },
            { v -> repo.update { it.copy(gameLanguage = v) } },
            subtitle = stringResource(Res.string.settings_game_language_description),
            icon = Lucide.Languages,
        )
        GroupDivider()
        ChoiceRow(
            stringResource(Res.string.settings_console_region),
            Region.entries,
            settings.gameRegion,
            rememberLabels(Region.entries) { it.label },
            { v -> repo.update { it.copy(gameRegion = v) } },
            subtitle = stringResource(Res.string.settings_console_region_description),
            icon = Lucide.MapPin,
            recommended = Region.AUTO,
        )
    }
}

@Composable
internal fun PerformancePage(controller: UiController) {
    val repo = controller.container.settings
    val settings by repo.settings.collectAsState()
    SettingsGroup {
        ChoiceRow(
            stringResource(Res.string.settings_profile),
            PerformanceProfile.entries,
            settings.performance,
            rememberLabels(PerformanceProfile.entries) { it.label },
            { v -> repo.update { it.copy(performance = v) } },
            stringResource(Res.string.setting_performance_description),
            Lucide.Gauge,
            recommended = PerformanceProfile.BALANCED,
        )
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_battery_saver), settings.batterySaver, { v ->
            repo.update { it.copy(batterySaver = v) }
        }, stringResource(Res.string.setting_battery_description), Lucide.Battery)
    }
    SectionLabel(stringResource(Res.string.settings_games_section))
    SettingsGroup {
        SwitchRow(stringResource(Res.string.settings_resume), settings.resumeLastState, { v ->
            repo.update { it.copy(resumeLastState = v) }
        }, stringResource(Res.string.setup_resume_description), Lucide.History)
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_confirm_overwrite), settings.confirmOverwrite, { v ->
            repo.update { it.copy(confirmOverwrite = v) }
        }, stringResource(Res.string.setting_overwrite_description), Lucide.Save)
    }
}

@Composable
internal fun StoragePage(controller: UiController) {
    val imageLoader = SingletonImageLoader.get(LocalPlatformContext.current)
    val container = controller.container
    val repo = container.settings
    val settings by repo.settings.collectAsState()
    val scope = rememberCoroutineScope()
    var usage by remember { mutableStateOf<StorageUsage?>(null) }
    var moving by remember { mutableStateOf(false) }
    var confirmCovers by remember { mutableStateOf(false) }
    val sdCard = remember { container.platform.sdCardRoot() }
    val moved = stringResource(Res.string.settings_move_done)
    val moveFailed = stringResource(Res.string.settings_move_failed)
    val never = stringResource(Res.string.settings_never)
    val afterDays = listOf(30, 60, 90).associateWith { stringResource(Res.string.settings_after_days, it) }
    LaunchedEffect(moving) { usage = container.downloads.usage() }
    usage?.let { StorageSummary(it) }
    SectionLabel(stringResource(Res.string.settings_downloads_section))
    SettingsGroup {
        SwitchRow(stringResource(Res.string.settings_cellular), settings.cellularDownloads, { v ->
            repo.update { it.copy(cellularDownloads = v) }
        }, stringResource(Res.string.setup_cellular_description), Lucide.Globe)
        GroupDivider()
        SwitchRow(stringResource(Res.string.settings_download_favorites), settings.autoDownloadFavorites, { v ->
            repo.update { it.copy(autoDownloadFavorites = v) }
        }, stringResource(Res.string.setting_favorites_description), Lucide.Heart)
        GroupDivider()
        ChoiceRow(
            stringResource(Res.string.settings_free_space),
            listOf(0, 30, 60, 90),
            settings.cleanupDays,
            { if (it == 0) never else afterDays.getValue(it) },
            { v -> repo.update { it.copy(cleanupDays = v) } },
            stringResource(Res.string.setting_cleanup_description),
            Lucide.Trash2,
            recommended = 0,
        )
        if (controller.portrait) {
            GroupDivider()
            NavigationRow(stringResource(Res.string.settings_manage_downloads), Lucide.HardDriveDownload, {
                controller.nav.section(Section.DOWNLOADS)
            }, stringResource(Res.string.settings_manage_downloads_description))
        }
    }
    SectionLabel(stringResource(Res.string.settings_location_section))
    SettingsGroup {
        if (sdCard != null) {
            ChoiceRow(
                stringResource(Res.string.settings_games_stored_on),
                StorageLocation.entries,
                settings.storage,
                rememberLabels(StorageLocation.entries) { it.label },
                { v ->
                    if (v != settings.storage && !moving) {
                        moving = true
                        scope.launch {
                            repo.updateNow { it.copy(storage = v) }
                            runCatching { container.downloads.moveAll() }
                                .onSuccess { controller.show(moved) }
                                .onFailure { controller.show(moveFailed) }
                            moving = false
                        }
                    }
                },
                stringResource(if (moving) Res.string.settings_moving else Res.string.settings_storage_location_description),
                Lucide.MemoryStick,
                recommended = StorageLocation.INTERNAL,
            )
        } else {
            SettingRow(
                stringResource(Res.string.emulation_storage_internal),
                subtitle = stringResource(Res.string.settings_no_sd_card),
                icon = Lucide.MemoryStick,
            )
        }
        GroupDivider()
        SettingRow(
            stringResource(Res.string.settings_clear_covers),
            subtitle = stringResource(Res.string.setting_cache_description),
            icon = Lucide.Image,
            onClick = { confirmCovers = true },
        )
    }
    usage?.let {
        Text(
            stringResource(Res.string.settings_free_space_line, formatBytes(it.free)),
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.TextDim,
        )
    }
    if (confirmCovers) {
        ConfirmDialog(
            stringResource(Res.string.settings_clear_covers_title),
            stringResource(Res.string.settings_clear_covers_text),
            stringResource(Res.string.settings_clear),
            onConfirm = {
                confirmCovers = false
                scope.launch {
                    imageLoader.memoryCache?.clear()
                    withContext(Dispatchers.IO) { imageLoader.diskCache?.clear() }
                    usage = container.downloads.usage()
                }
            },
            onDismiss = { confirmCovers = false },
        )
    }
}

@Composable
internal fun ParentalPage(controller: UiController) {
    val repo = controller.container.settings
    val settings by repo.settings.collectAsState()
    val games by controller.container.library.games.collectAsState()
    var editing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val enabled = settings.pinHash.isNotEmpty()
    val pinInvalid = stringResource(Res.string.settings_pin_invalid)
    val pinMismatch = stringResource(Res.string.settings_pin_mismatch)
    SettingsGroup {
        SettingRow(
            stringResource(if (enabled) Res.string.settings_pin_change else Res.string.settings_pin_choose),
            subtitle = stringResource(Res.string.settings_pin_description),
            icon = Lucide.Lock,
            onClick = { editing = true },
        )
        if (enabled) {
            GroupDivider()
            SwitchRow(stringResource(Res.string.settings_pin_protect_settings), settings.lockSettings, { v ->
                repo.update { it.copy(lockSettings = v) }
            }, stringResource(Res.string.setting_parental_description), Lucide.Settings)
            GroupDivider()
            SettingRow(
                stringResource(Res.string.settings_pin_remove),
                subtitle = stringResource(Res.string.settings_pin_remove_description),
                icon = Lucide.X,
                onClick = { removing = true },
            )
        }
    }
    if (enabled) {
        SectionLabel(stringResource(Res.string.settings_protected_games))
        if (games.isEmpty()) {
            Text(stringResource(Res.string.settings_no_games), style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        }
        SettingsGroup {
            games.sortedBy { it.title.lowercase() }.forEachIndexed { index, game ->
                if (index > 0) GroupDivider()
                val locked = game.playGameId in settings.lockedGames
                SwitchRow(game.title, locked, { v ->
                    repo.update { it.copy(lockedGames = if (v) it.lockedGames + game.playGameId else it.lockedGames - game.playGameId) }
                }, stringResource(Res.string.settings_ask_code))
            }
        }
    }
    if (editing) {
        FormDialog(
            stringResource(if (enabled) Res.string.settings_pin_new else Res.string.settings_pin_choose),
            stringResource(Res.string.settings_pin_hint),
            listOf(
                DialogField(stringResource(Res.string.settings_pin_code), secret = true, digits = true),
                DialogField(stringResource(Res.string.settings_pin_confirm), secret = true, digits = true),
            ),
            stringResource(Res.string.settings_save),
            onConfirm = { (pin, again) ->
                when {
                    !Pin.valid(pin) -> pinInvalid

                    pin != again -> pinMismatch

                    else -> {
                        repo.updateNow { it.copy(pinHash = Pin.hash(pin)) }
                        controller.settingsUnlocked = true
                        editing = false
                        null
                    }
                }
            },
            onDismiss = { editing = false },
        )
    }
    if (removing) {
        ConfirmDialog(
            stringResource(Res.string.settings_pin_remove_title),
            stringResource(Res.string.settings_pin_remove_text),
            stringResource(Res.string.settings_remove),
            onConfirm = {
                removing = false
                repo.update { it.copy(pinHash = "", lockedGames = emptySet()) }
            },
            onDismiss = { removing = false },
            destructive = true,
        )
    }
}
