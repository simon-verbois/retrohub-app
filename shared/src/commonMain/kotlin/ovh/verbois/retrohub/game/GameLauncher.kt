package ovh.verbois.retrohub.game

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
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
import ovh.verbois.retrohub.sync.SaveStore
import ovh.verbois.retrohub.sync.SaveSync
import ovh.verbois.retrohub.sync.file

sealed interface LaunchCheck {
    data class Ready(val plan: LaunchPlan) : LaunchCheck

    data object NeedsDownload : LaunchCheck

    data object NeedsProgressionChoice : LaunchCheck

    data class Conflicts(val saves: List<LocalSave>, val gameId: String? = saves.firstOrNull()?.gameId) : LaunchCheck

    /** Lancement impossible pour l’instant ; [message] dit au joueur quoi faire. */
    data class Blocked(val message: String) : LaunchCheck
}

/**
 * Prépare le lancement d’un jeu (docs/native-api.md, « Avant de lancer un jeu ») : catalogue à
 * jour, sauvegardes récupérées ou conflit, BIOS, puis choix des sauvegardes compatibles.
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
            // Batterie faible : les réglages économes s’appliquent à cette partie, sans changer le profil.
            val saver = chosen.batterySaver && chosen.performance != ovh.verbois.retrohub.emulation.PerformanceProfile.BATTERY && batteryLow()
            val settings = if (saver) chosen.copy(performance = ovh.verbois.retrohub.emulation.PerformanceProfile.BATTERY) else chosen
            val spec = start.spec ?: return@withContext LaunchCheck.Blocked("Cette console ne se joue pas encore dans l’application.")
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
                return@withContext LaunchCheck.Blocked(
                    "L’émulateur ${spec.name} manque dans cette version de l’application. Installez la dernière version.",
                )
            }

            val native = spec.id in setOf("3ds", "ps2", "psp")
            val launchOwner = if (native) saveOwner() else null
            val titleId = rom.nativeTitleId ?: game.remote.rom?.takeIf { it.sha256.equals(rom.sha256, true) }?.nativeTitleId
            val build = if (native) coreBuild(core) else null
            val sourceGame = game
            val modRuntime = try {
                if (spec.id == "3ds") mods?.runtime(game, ovh.verbois.retrohub.mods.ModEnvironment(spec.id, core, build, titleId, rom.sha256), online) else null
            } catch (error: ovh.verbois.retrohub.mods.ModProblem) {
                return@withContext LaunchCheck.Blocked(error.message!!)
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
                    return@withContext LaunchCheck.Blocked("Vos données sont conservées. Libérez de l’espace puis relancez le jeu.")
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
                        return@withContext LaunchCheck.Blocked(
                            "Connectez-vous une fois à Internet pour installer les fichiers de la ${spec.name}.",
                        )
                    }
                    try {
                        downloads.ensureBios(spec.id, bios)
                    } catch (error: ApiException) {
                        return@withContext LaunchCheck.Blocked("Les fichiers de la ${spec.name} ne se sont pas installés. Réessayez dans un instant.")
                    }
                }
            }

            if (native &&
                build == null
            ) {
                return@withContext LaunchCheck.Blocked("L’émulateur n’est pas complet. Installez la dernière version de l’application.")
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
                            error.message!!
                        } else if (error is IllegalArgumentException && error.message?.startsWith("Importez") == true) {
                            error.message!!
                        } else {
                            "Les fichiers ou la sauvegarde de cette console ne se préparent pas. Synchronisez la bibliothèque et vérifiez ses ressources dans les réglages du serveur."
                        },
                    )
                }
            }
            // GameCube : les fichiers .gci de ce jeu sont remis dans le dossier de cartes de Dolphin.
            val gameCode = if (spec.id == "gamecube") runCatching { GameCubeSaves.gameCode(fs, rom.path.toPath()) }.getOrNull() else null
            val dolphinUser = coreSaves / "User"
            if (gameCode != null && sram != null && sramCompatible) {
                runCatching { GameCubeSaves.install(fs, saves.file(sram), dolphinUser, gameCode) }
            }
            val content = try {
                GameContent.prepare(fs, rom.path.toPath(), rom.sha256, spec.id)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                return@withContext LaunchCheck.Blocked(
                    "Le disque du jeu ne se prépare pas. Choisissez une autre version dans le catalogue ou téléchargez-le de nouveau.",
                )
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
                    // La SRAM GameCube n’est pas chargée par le cœur : ce sont les fichiers GCI ci-dessus.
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
                    dsLayoutPortrait = consoleSettings.dsLayoutPortrait ?: GameLayouts.defaultDsLayout(portrait = true),
                    dsLayoutLandscape = consoleSettings.dsLayoutLandscape ?: GameLayouts.defaultDsLayout(portrait = false),
                    dsSwapScreens = consoleSettings.dsSwapScreens == true,
                    fastForwardSpeed = consoleSettings.fastForwardSpeed ?: 3,
                    autoSaveSeconds = settings.autoSaveSeconds,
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
                        !sramCompatible ->
                            "Votre sauvegarde vient d’une autre version du jeu : elle est conservée. " +
                                "Mettez le jeu à jour depuis sa fiche pour la retrouver."

                        game.updateAvailable ->
                            "Une nouvelle version du jeu est disponible. Votre progression reste sur ce téléphone tant que le jeu n’est pas à jour."

                        saver -> "Batterie faible : réglages économes pour cette partie."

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
                    useDisplayCutout = settings.useDisplayCutout,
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
            if (native && saveOwner() != launchOwner) return@withContext LaunchCheck.Blocked("Le compte a changé. Rouvrez le jeu depuis votre bibliothèque.")
            saves.registerNativeRuntime(game.playGameId, spec.id, core, coreSaves.toString(), rom.sha256, titleId)
            return@withContext LaunchCheck.Ready(plan)
        }
}
