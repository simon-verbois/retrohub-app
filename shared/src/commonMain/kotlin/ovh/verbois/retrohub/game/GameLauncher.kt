package ovh.verbois.retrohub.game

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.getString
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.core.DeviceClass
import ovh.verbois.retrohub.core.parseInstant
import ovh.verbois.retrohub.data.AppPaths
import ovh.verbois.retrohub.data.LocalSave
import ovh.verbois.retrohub.emulation.AppSettings
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.emulation.CoreOptions
import ovh.verbois.retrohub.emulation.GameLayouts
import ovh.verbois.retrohub.library.DownloadManager
import ovh.verbois.retrohub.library.Game
import ovh.verbois.retrohub.library.LibraryRepository
import ovh.verbois.retrohub.mods.userMessage
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.sync.SaveStore
import ovh.verbois.retrohub.sync.SaveSync
import ovh.verbois.retrohub.sync.file

sealed interface LaunchCheck {
    data class Ready(val plan: LaunchPlan) : LaunchCheck

    data object NeedsDownload : LaunchCheck

    data object NeedsProgressionChoice : LaunchCheck

    data class Conflicts(val saves: List<LocalSave>, val gameId: String? = saves.firstOrNull()?.gameId) : LaunchCheck

    /** Launch impossible for now; [message] tells the player what to do. */
    data class Blocked(val message: String) : LaunchCheck
}

/**
 * Prepares a game launch (docs/native-api.md, "Before launching a game"): up-to-date catalogue,
 * saves fetched or conflict, BIOS, then the choice of compatible saves.
 */
class GameLauncher(
    private val library: LibraryRepository,
    private val downloads: DownloadManager,
    private val saveSync: SaveSync,
    private val saves: SaveStore,
    private val fs: FileSystem,
    private val paths: AppPaths,
    private val availableCores: () -> Set<String>,
    private val deviceClass: DeviceClass,
    private val cheats: suspend (String) -> List<Cheat> = { emptyList() },
    private val batteryLow: () -> Boolean = { false },
    private val coreBuild: (String) -> String? = { null },
    private val saveOwner: () -> String = { "local" },
    private val resources: SystemResources? = null,
    private val mods: ovh.verbois.retrohub.mods.ModRepository? = null,
) {
    suspend fun prepare(start: Game, chosen: AppSettings, online: Boolean, portrait: Boolean, fresh: Boolean = false): LaunchCheck =
        withContext(Dispatchers.IO) {
            // Low battery: power-saving settings apply to this game, without changing the profile.
            val saver = chosen.batterySaver && chosen.performance != ovh.verbois.retrohub.emulation.PerformanceProfile.BATTERY && batteryLow()
            // The game's own settings sit on top of its console's, so everything below reads the console as usual.
            val settings = (if (saver) chosen.copy(performance = ovh.verbois.retrohub.emulation.PerformanceProfile.BATTERY) else chosen)
                .forGame(start.console, start.id)
            val spec = start.spec ?: return@withContext LaunchCheck.Blocked(getString(Res.string.launch_unsupported_console))
            saves.prepareGame(start.playGameId, start.console)
            var game = start
            if (online) {
                try {
                    library.refresh()
                    game = library.find(start.id) ?: start
                } catch (_: ApiException.Offline) {
                } catch (_: ApiException.Maintenance) {
                }
            }
            if (game.remote.progressionChoiceRequired) return@withContext LaunchCheck.NeedsProgressionChoice
            val rom = game.local ?: return@withContext LaunchCheck.NeedsDownload
            if (!fs.exists(rom.path.toPath())) return@withContext LaunchCheck.NeedsDownload

            val chosen = settings.console(spec.id).core?.takeIf { it in spec.cores } ?: spec.cores.first()
            val cores = availableCores()
            val core = if (chosen in cores) chosen else spec.cores.firstOrNull { it in cores }
            if (core == null) {
                return@withContext LaunchCheck.Blocked(getString(Res.string.launch_core_missing, spec.name))
            }

            val native = spec.id in setOf("3ds", "ps2", "psp")
            val launchOwner = if (native) saveOwner() else null
            val titleId = rom.nativeTitleId ?: game.remote.rom?.takeIf { it.sha256.equals(rom.sha256, true) }?.nativeTitleId
            val build = if (native) coreBuild(core) else null
            val sourceGame = game
            val modRuntime = try {
                if (spec.id == "3ds") mods?.runtime(game, ovh.verbois.retrohub.mods.ModEnvironment(spec.id, core, build, titleId, rom.sha256), online) else null
            } catch (error: ovh.verbois.retrohub.mods.ModProblem) {
                return@withContext LaunchCheck.Blocked(error.userMessage())
            }
            if (modRuntime != null) {
                game = game.copy(remote = game.remote.copy(playGameId = modRuntime.saveGameId, saves = modRuntime.saves))
                saves.prepareGame(game.playGameId, spec.id)
            }

            // Recover a stopped core's flushed progress before changing runtime directories,
            // including when offline after an interrupted session.
            if (native) {
                try {
                    saves.checkpointGame(game.playGameId)
                } catch (error: Exception) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    return@withContext LaunchCheck.Blocked(getString(Res.string.launch_data_kept_free_space))
                }
            }

            if (online) {
                try {
                    val conflicts = saveSync.pull(game.remote)
                    if (conflicts.isNotEmpty()) return@withContext LaunchCheck.Conflicts(conflicts)
                } catch (_: ApiException.Offline) {
                } catch (_: ApiException.Maintenance) {
                }
            }
            val pendingConflicts = saves.forGame(game.playGameId).filter { it.inConflict }
            if (pendingConflicts.isNotEmpty()) return@withContext LaunchCheck.Conflicts(pendingConflicts)

            game.remote.bios?.let { bios ->
                if (!downloads.biosInstalled(spec.id, bios)) {
                    if (!online) {
                        return@withContext LaunchCheck.Blocked(getString(Res.string.launch_bios_needs_internet, spec.name))
                    }
                    try {
                        downloads.ensureBios(spec.id, bios)
                    } catch (error: ApiException) {
                        return@withContext LaunchCheck.Blocked(getString(Res.string.launch_bios_failed, spec.name))
                    }
                }
            }

            if (native &&
                build == null
            ) {
                return@withContext LaunchCheck.Blocked(getString(Res.string.launch_emulator_incomplete))
            }
            val owner = launchOwner
            val local = saves.forGame(game.playGameId)
            val sram = local.firstOrNull { it.kind == "sram" && it.slot == 0 && fs.exists(saves.file(it)) }
            val sramCompatible = sram == null || sram.romSha.isEmpty() || sram.romSha.equals(rom.sha256, ignoreCase = true)
            val state =
                if (fresh || !settings.resumeLastState) {
                    null
                } else {
                    local
                        .filter {
                            it.kind == "state" && it.core == core && it.modFingerprint == modRuntime?.plan?.fingerprint &&
                                (!native || (it.coreBuild == build && it.console == spec.id && it.romSha.equals(rom.sha256, true))) &&
                                (it.romSha.isEmpty() || it.romSha.equals(rom.sha256, true)) &&
                                fs.exists(saves.file(it))
                        }
                        .maxByOrNull { parseInstant(it.localPlayedAt)?.toEpochMilliseconds() ?: 0L }
                }
            val consoleSettings = CoreOptions.pictureSettings(settings.console(spec.id), core)
            val coreSaves = if (native) {
                val base = paths.coreSaves / owner!! / spec.id / ovh.verbois.retrohub.core.sha256(game.playGameId.encodeToByteArray()) / rom.sha256
                modRuntime?.plan?.fingerprint?.let { base / "mod-profiles" / it } ?: base
            } else {
                paths.coreSaves /
                    spec.id
            }
            if (native) {
                try {
                    NativeGameSaves.recover(fs, coreSaves)
                    resources?.install(spec.id, game.remote.systemResources, coreSaves, online)
                    if (sram != null &&
                        sramCompatible
                    ) {
                        NativeGameSaves.install(fs, saves.file(sram), coreSaves, spec.id, game.playGameId, rom.sha256, titleId)
                    }
                    if (modRuntime != null) mods?.prepare(modRuntime, coreSaves)
                } catch (error: Exception) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    return@withContext LaunchCheck.Blocked(
                        if (error is ovh.verbois.retrohub.mods.ModProblem) {
                            error.userMessage()
                        } else if (error is SystemResourceProblem) {
                            error.message!!
                        } else {
                            getString(Res.string.launch_files_failed)
                        },
                    )
                }
            }
            // GameCube: this game's .gci files are put back in Dolphin's card folder.
            val gameCode = if (spec.id == "gamecube") runCatching { GameCubeSaves.gameCode(fs, rom.path.toPath()) }.getOrNull() else null
            val dolphinUser = coreSaves / "User"
            if (gameCode != null && sram != null && sramCompatible) {
                runCatching { GameCubeSaves.install(fs, saves.file(sram), dolphinUser, gameCode) }
            }
            val content = try {
                GameContent.prepare(fs, rom.path.toPath(), rom.sha256, spec.id)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                return@withContext LaunchCheck.Blocked(getString(Res.string.launch_disc_failed))
            }
            val plan =
                LaunchPlan(
                    gameId = game.id,
                    playGameId = game.playGameId,
                    title = game.title,
                    console = spec.id,
                    core = core,
                    coreBuild = build,
                    saveOwner = owner,
                    nativeTitleId = titleId,
                    romPath = content.toString(),
                    romSha = rom.sha256,
                    systemDir = (if (native) coreSaves else paths.system).toString(),
                    savesDir = coreSaves.toString(),
                    sramPath = saves.file(game.playGameId, "sram", 0).toString(),
                    // The core does not load the GameCube SRAM: the GCI files above are used instead.
                    loadSram = sram != null && sramCompatible && spec.id != "gamecube" && !native,
                    statePath = state?.let { saves.file(it).toString() },
                    options = CoreOptions.build(spec, core, settings, deviceClass, portrait) + if (spec.id == "3ds") {
                        mapOf(
                            "citra_custom_textures" to
                                if (modRuntime?.plan?.releases?.any { r ->
                                        r.components.any { it.installer == ovh.verbois.retrohub.mods.ModPlanner.TEXTURES }
                                    } ==
                                    true
                                ) {
                                    "enabled"
                                } else {
                                    "disabled"
                                },
                        )
                    } else {
                        emptyMap()
                    },
                    shader = CoreOptions.shader(spec, settings, core),
                    graphics = CoreOptions.graphics(consoleSettings, core),
                    dsLayoutPortrait = consoleSettings.dsLayoutPortrait ?: GameLayouts.defaultDsLayout(portrait = true),
                    dsLayoutLandscape = consoleSettings.dsLayoutLandscape ?: GameLayouts.defaultDsLayout(portrait = false),
                    dsSwapScreens = consoleSettings.dsSwapScreens == true,
                    fastForwardSpeed = consoleSettings.fastForwardSpeed ?: 3,
                    audio = settings.audio,
                    touchOpacity = settings.touchOpacity,
                    touchScale = settings.touchScale,
                    touchPreset = consoleSettings.touchPreset ?: settings.touchPreset,
                    hideTouchWithGamepad = settings.hideTouchWithGamepad,
                    haptics = settings.haptics,
                    showFps = settings.showFps,
                    gameCode = gameCode,
                    dolphinUserDir = if (gameCode != null) dolphinUser.toString() else null,
                    notice =
                    when {
                        !sramCompatible -> getString(Res.string.launch_save_other_version)
                        game.updateAvailable -> getString(Res.string.launch_update_available)
                        saver -> getString(Res.string.launch_battery_saver)
                        else -> null
                    },
                    integerScale = consoleSettings.integerScale == true && Consoles.nativeSize(spec.id) != null,
                    rotation = settings.gameRotations[sourceGame.playGameId] ?: ovh.verbois.retrohub.emulation.GameRotation.NORMAL,
                    displayAspect = when {
                        consoleSettings.widescreen == true && CoreOptions.supportsWidescreen(spec.id, core) -> 16f / 9f

                        consoleSettings.aspect == ovh.verbois.retrohub.emulation.AspectChoice.PIXELS || consoleSettings.integerScale == true ->
                            Consoles.nativeSize(spec.id)?.let { it.first.toFloat() / it.second } ?: spec.aspect

                        else -> spec.aspect
                    },
                    portraitPosition = settings.portraitPosition,
                    orientation = settings.orientation(spec.id),
                    turbo = consoleSettings.turbo,
                    remap = consoleSettings.remap,
                    stickDeadzone = settings.stickDeadzone,
                    stickSensitivity = settings.stickSensitivity,
                    rumble = settings.rumble,
                    menuShortcut = settings.menuShortcut,
                    multiplayer = settings.multiplayer,
                    muteFastForward = settings.muteFastForward,
                    lowLatencyAudio = settings.lowLatencyAudio && spec.id != "n64",
                    analog = CoreOptions.supportsAnalog(spec.id) && consoleSettings.analog == true,
                    confirmOverwrite = settings.confirmOverwrite,
                    touchLayout = consoleSettings.touchLayout,
                    cheats = cheats(sourceGame.playGameId),
                    modFingerprint = modRuntime?.plan?.fingerprint,
                )
            if (native && saveOwner() != launchOwner) return@withContext LaunchCheck.Blocked(getString(Res.string.launch_account_changed))
            saves.registerNativeRuntime(game.playGameId, spec.id, core, coreSaves.toString(), rom.sha256, titleId)
            return@withContext LaunchCheck.Ready(plan)
        }
}
