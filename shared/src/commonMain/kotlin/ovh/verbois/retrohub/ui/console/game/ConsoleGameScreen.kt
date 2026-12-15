package ovh.verbois.retrohub.ui.console.game

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.core.formatBytes
import ovh.verbois.retrohub.core.formatPlayTime
import ovh.verbois.retrohub.core.formatRelative
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.emulation.GameRotation
import ovh.verbois.retrohub.library.DownloadState
import ovh.verbois.retrohub.library.Game
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.catalogue.CatalogueGameState
import ovh.verbois.retrohub.ui.catalogue.rememberCatalogueGameState
import ovh.verbois.retrohub.ui.components.ConfirmDialog
import ovh.verbois.retrohub.ui.components.ConsoleChoiceDialog
import ovh.verbois.retrohub.ui.components.ConsoleTone
import ovh.verbois.retrohub.ui.components.GameArt
import ovh.verbois.retrohub.ui.components.LocalScreenActive
import ovh.verbois.retrohub.ui.components.OrbitLoader
import ovh.verbois.retrohub.ui.components.PixelCard
import ovh.verbois.retrohub.ui.components.pixelFrame
import ovh.verbois.retrohub.ui.console.kit.ConsoleButton
import ovh.verbois.retrohub.ui.console.kit.ConsoleSideSheet
import ovh.verbois.retrohub.ui.console.kit.FocusMemory
import ovh.verbois.retrohub.ui.console.kit.FocusSurface
import ovh.verbois.retrohub.ui.console.kit.Hint
import ovh.verbois.retrohub.ui.console.kit.HintBarHeight
import ovh.verbois.retrohub.ui.console.kit.OptionRow
import ovh.verbois.retrohub.ui.console.kit.Pad
import ovh.verbois.retrohub.ui.console.kit.PageInset
import ovh.verbois.retrohub.ui.console.kit.PillShape
import ovh.verbois.retrohub.ui.console.kit.ProvideHints
import ovh.verbois.retrohub.ui.console.kit.RestoreFocus
import ovh.verbois.retrohub.ui.console.kit.Tone
import ovh.verbois.retrohub.ui.console.kit.dim
import ovh.verbois.retrohub.ui.console.kit.rememberFocusMemory
import ovh.verbois.retrohub.ui.console.kit.remembered
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.nav.SettingsPage
import ovh.verbois.retrohub.ui.settings.CheatList
import ovh.verbois.retrohub.ui.settings.SaveHistory
import ovh.verbois.retrohub.ui.theme.Palette

/** The main action of the page, whatever the game's state. */
private class MainAction(
    val label: StringResource,
    val icon: ImageVector,
    val progress: Float? = null,
    val enabled: Boolean = true,
    val args: List<Any> = emptyList(),
    /** The short label of the A hint, when it differs from the button (no size, no progress). */
    val hint: StringResource? = null,
    val run: () -> Unit,
)

/**
 * The PS5-like game page: big cover, title and facts, one big main action (play, resume, download with
 * its progress inside), secondary actions, then the game's own options (saves, cheats, picture…).
 * Works offline from the library alone.
 */
@Composable
fun ConsoleGameScreen(controller: UiController, id: String) {
    val container = controller.container
    val library by container.library.games.collectAsState()
    val downloads by container.downloads.states.collectAsState()
    val online by container.platform.online.collectAsState()
    val state = rememberCatalogueGameState(container, id)
    val known = library.firstOrNull { it.id == id }
    val detail = state.detail
    val memory = rememberFocusMemory()
    var chooseVersion by remember { mutableStateOf(false) }
    var confirmVersion by remember { mutableStateOf(false) }
    val title = detail?.title ?: known?.title
    val console = detail?.console ?: known?.console
    val cover = detail?.coverUrl ?: known?.remote?.coverUrl
    if (title == null || console == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (online && state.error == null) OrbitLoader(color = Color.White)
                Text(
                    state.error ?: stringResource(if (online) Res.string.components_loading else Res.string.console_game_offline),
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (state.error != null) {
                    ConsoleButton(stringResource(Res.string.components_retry), { state.reload() }, icon = Lucide.RefreshCw, enabled = online)
                }
            }
        }
        ProvideHints(Hint(Pad.B, stringResource(Res.string.components_back)) { controller.back() })
        return
    }
    val download = known?.let { downloads[it.playGameId] }
    val main = mainAction(controller, state, known, download, online) { confirmVersion = true }
    var sheet by remember { mutableStateOf<GameSheet?>(null) }
    // What A does follows the focus: the main action, or opening the focused option.
    var focusedAction by remember { mutableStateOf<StringResource?>(null) }
    ProvideHints(
        Hint(Pad.A, focusedAction?.let { stringResource(it) } ?: stringResource(main.hint ?: main.label, *main.args.toTypedArray())),
        Hint(Pad.B, stringResource(Res.string.components_back)) { controller.back() },
    )
    val active = LocalScreenActive.current
    CompositionLocalProvider(LocalScreenActive provides (active && sheet == null)) {
        // One screen, no scrolling: the header, the actions, then the options as a row of tiles.
        Column(
            Modifier.fillMaxSize().testTag("console-game")
                .padding(horizontal = PageInset).padding(top = 24.dp, bottom = HintBarHeight + 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // The cover stays at the top: a message under the header must never push it around.
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Top) {
                GameArt(
                    cover,
                    console,
                    title,
                    Modifier.width(208.dp).aspectRatio(1f).pixelFrame(PixelCard, Palette.Ink, shadow = 5.dp),
                    showTitleOnFallback = false,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(facts(controller, detail?.year, detail?.genre, console, known), style = MaterialTheme.typography.bodyMedium, color = dim, maxLines = 1)
                    // A game not on the phone has no tiles below: its description takes that room.
                    detail?.description?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            Modifier.widthIn(max = 900.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = dim,
                            maxLines = if (known == null) 5 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MainButton(
                            main,
                            Modifier.remembered(memory, "main").testTag("game-primary-action"),
                        ) { if (it) focusedAction = null }
                        if (known != null) {
                            ConsoleButton(
                                stringResource(if (known.favorite) Res.string.home_favorite else Res.string.home_menu_add_favorite),
                                { controller.toggleFavorite(known) },
                                Modifier.remembered(memory, "favorite").focusAction { focusedAction = Res.string.components_choose },
                                icon = if (known.favorite) Lucide.HeartFilled else Lucide.Heart,
                            )
                        }
                        val versions = detail?.versions.orEmpty()
                        if (versions.size > 1) {
                            ConsoleButton(
                                stringResource(Res.string.console_game_version),
                                { chooseVersion = true },
                                Modifier.remembered(memory, "version").focusAction { focusedAction = Res.string.components_choose },
                                icon = Lucide.Layers,
                            )
                        }
                        if (download is DownloadState.Running && known != null) {
                            ConsoleButton(
                                stringResource(Res.string.components_cancel),
                                { container.downloads.cancel(known.playGameId) },
                                Modifier.focusAction { focusedAction = Res.string.components_cancel },
                                icon = Lucide.X,
                            )
                        }
                        if (state.job?.active == true) {
                            ConsoleButton(
                                stringResource(Res.string.console_game_cancel_server),
                                { state.cancelServerDownload() },
                                Modifier.focusAction { focusedAction = Res.string.components_cancel },
                                icon = Lucide.X,
                            )
                        }
                    }
                    state.version?.takeIf { (detail?.versions?.size ?: 0) > 1 }?.let { version ->
                        Text(
                            stringResource(Res.string.console_game_version_label, versionLabel(version)),
                            style = MaterialTheme.typography.bodySmall,
                            color = dim,
                            maxLines = 1,
                        )
                    }
                    if (Consoles[console] == null) {
                        Text(stringResource(Res.string.console_game_unsupported), style = MaterialTheme.typography.bodyMedium, color = dim)
                    }
                }
            }
            // Its own line under the header, taken from the free space above the tiles: nothing else moves.
            state.error?.let { ErrorNotice(it) }
            Spacer(Modifier.weight(1f))
            if (known != null) {
                GameOptionTiles(controller, known, download, memory, { sheet = it }) { focusedAction = it }
            } else if (detail != null) {
                GameInfoTiles(detail)
            }
        }
        // Also runs when a panel closes: the focus goes back to the tile that opened it.
        RestoreFocus(memory, "main")
    }
    if (known != null) GameSheets(controller, known, sheet) { sheet = null }
    if (chooseVersion) {
        val versions = detail?.versions.orEmpty()
        ConsoleChoiceDialog(
            stringResource(Res.string.console_game_version),
            versions,
            state.version ?: versions.first(),
            { versionLabel(it) },
            onDismiss = { chooseVersion = false },
        ) {
            state.select(it.id)
            chooseVersion = false
        }
    }
    if (confirmVersion) {
        ConfirmDialog(
            stringResource(Res.string.console_game_change_version_title),
            stringResource(Res.string.console_game_change_version_message),
            stringResource(Res.string.console_game_download),
            onConfirm = {
                confirmVersion = false
                state.downloadToDevice()
            },
            onDismiss = { confirmVersion = false },
        )
    }
    state.files?.let { files ->
        ConsoleChoiceDialog(
            stringResource(Res.string.console_game_file_title),
            files,
            files.first(),
            { listOf(it.name, it.size).filter(String::isNotBlank).joinToString(" · ") },
            onDismiss = { state.dismissFiles() },
        ) { state.startServerDownload(it.id) }
    }
}

private fun versionLabel(version: ovh.verbois.retrohub.api.CatalogueVersion) =
    listOf(version.label, version.source, version.languages.joinToString(", ").uppercase()).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
private fun facts(controller: UiController, year: Int?, genre: String?, console: String, game: Game?): String {
    val played = game?.remote?.playedSeconds?.takeIf { it > 0 }?.let { stringResource(Res.string.game_progression_played, formatPlayTime(it)) }
    val last = game?.lastPlayed?.let {
        stringResource(
            Res.string.console_game_last_played,
            formatRelative(it, controller.container.clock.now()).replaceFirstChar { c -> c.lowercase() },
        )
    }
    return listOfNotNull(Consoles.name(console), year?.toString(), genre?.takeIf { it.isNotBlank() }, played, last).joinToString(" · ")
}

private fun mainAction(
    controller: UiController,
    state: CatalogueGameState,
    known: Game?,
    download: DownloadState?,
    online: Boolean,
    askVersion: () -> Unit,
): MainAction {
    val detail = state.detail
    val version = state.version
    val job = state.job
    val playable = known != null && known.downloaded && !known.updateAvailable && (detail == null || version == null || detail.versionId == version.id)
    return when {
        download is DownloadState.Running ->
            MainAction(Res.string.home_action_downloading, Lucide.Download, download.fraction, args = listOf((download.fraction * 100).toInt())) {}

        job?.active == true ->
            MainAction(Res.string.console_game_server_progress, Lucide.Download, job.progress / 100f, args = listOf(job.progress.toInt())) {}

        playable -> MainAction(
            if (known.lastPlayed != null || known.remote.saves.isNotEmpty()) Res.string.home_action_resume else Res.string.home_action_play,
            Lucide.Play,
            enabled = known.supported && controller.launching != known.id,
        ) { controller.play(known) }

        known?.updateAvailable == true && detail == null ->
            MainAction(Res.string.console_game_update, Lucide.Download) { controller.container.downloads.start(known) }

        detail == null || version == null -> MainAction(Res.string.console_game_unavailable_offline, Lucide.CloudOff, enabled = false) {}

        version.available -> {
            val size = known?.remote?.rom?.size
            MainAction(
                if (size != null) Res.string.home_action_download else Res.string.console_game_download,
                Lucide.Download,
                enabled = online && !state.busy && Consoles[detail.console] != null,
                args = listOfNotNull(size?.let { formatBytes(it) }),
                hint = Res.string.console_game_download,
            ) { if (state.changesServerVersion) askVersion() else state.downloadToDevice() }
        }

        version.downloadable -> MainAction(
            if (job?.status == "failed") Res.string.console_game_retry_server else Res.string.console_game_download_server,
            Lucide.Download,
            enabled = online && !state.busy,
        ) { state.prepareServerDownload() }

        else -> MainAction(Res.string.console_game_not_available, Lucide.Info, enabled = false) {}
    }
}

/** The big main button; a running download fills it from the left. */
@Composable
private fun MainButton(action: MainAction, modifier: Modifier, onFocus: (Boolean) -> Unit) {
    // Always focusable: while a download starts the button waits, and the focus stays on it for "Play".
    val usable = action.enabled || action.progress != null
    FocusSurface(
        { if (action.enabled) action.run() },
        modifier.heightIn(min = 52.dp).alpha(if (usable) 1f else 0.55f),
        shape = PillShape,
        tone = Tone.PRIMARY,
        focusScale = 1.05f,
        onFocus = onFocus,
        contentAlignment = Alignment.Center,
    ) {
        val fill = ConsoleTone.Selected.copy(alpha = 0.45f)
        Row(
            Modifier.then(
                if (action.progress != null) Modifier.drawBehind { drawRect(fill, size = Size(size.width * action.progress, size.height)) } else Modifier,
            ).padding(horizontal = 28.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(action.icon, null, Modifier.size(24.dp))
            Text(stringResource(action.label, *action.args.toTypedArray()), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
    }
}

private fun Modifier.focusAction(onFocused: () -> Unit) = onFocusChanged { if (it.isFocused) onFocused() }

/** What the catalogue says about a game that is not on the phone yet: one tile per fact, nothing to focus. */
@Composable
private fun GameInfoTiles(detail: ovh.verbois.retrohub.api.CatalogueGame) {
    val facts = listOfNotNull(
        Triple(stringResource(Res.string.console_catalogue_console), Consoles.name(detail.console), Lucide.Gamepad2),
        detail.year?.let { Triple(stringResource(Res.string.console_catalogue_year), it.toString(), Lucide.Clock) },
        detail.genre?.takeIf { it.isNotBlank() }?.let { Triple(stringResource(Res.string.console_catalogue_genre), it, Lucide.Sparkles) },
        detail.languages.takeIf { it.isNotEmpty() }?.let {
            Triple(stringResource(Res.string.console_game_info_languages), it.joinToString(", ") { code -> code.uppercase() }, Lucide.Globe)
        },
        detail.versions.size.takeIf { it > 1 }?.let {
            Triple(stringResource(Res.string.console_game_info_versions), pluralStringResource(Res.plurals.console_game_versions_count, it, it), Lucide.Layers)
        },
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("game-info")) {
        Text(stringResource(Res.string.console_game_info), style = MaterialTheme.typography.labelMedium, color = dim)
        Row(Modifier.padding(vertical = 6.dp, horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            facts.forEach { (label, value, icon) ->
                Column(
                    Modifier.size(width = 172.dp, height = 96.dp).pixelFrame(PixelCard, Palette.Ink, width = 3.dp, shadow = 4.dp)
                        .background(Palette.Ink.copy(alpha = 0.55f)).padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Icon(icon, null, Modifier.size(22.dp))
                    Column {
                        Text(
                            label,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(value, style = MaterialTheme.typography.bodySmall, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private enum class GameSheet(private val titleRes: StringResource) {
    SAVES(Res.string.console_game_sheet_saves),
    CHEATS(Res.string.console_game_sheet_cheats),
    ROTATION(Res.string.console_game_sheet_rotation),
    ;

    /** The panel title in the current language. */
    val title: String
        @Composable get() = stringResource(titleRes)
}

/**
 * The game's options as one row of tiles, like the PS5 game hub: each tile shows its current value and
 * opens a panel (saves, cheats, rotation) or acts directly (new game, delete).
 */
@Composable
private fun GameOptionTiles(
    controller: UiController,
    game: Game,
    download: DownloadState?,
    memory: FocusMemory,
    open: (GameSheet) -> Unit,
    onAction: (StringResource) -> Unit,
) {
    val container = controller.container
    val settings by container.settings.settings.collectAsState()
    var saves by remember { mutableStateOf<Int?>(null) }
    var cheats by remember { mutableStateOf<Int?>(null) }
    var conflict by remember { mutableStateOf(false) }
    var confirmFresh by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val active = LocalScreenActive.current
    // Counts are read again each time a panel closes, so the tiles show what was just changed.
    LaunchedEffect(game.playGameId, active) {
        val local = container.saveStore.forGame(game.playGameId)
        saves = local.size
        conflict = local.any { it.inConflict }
        cheats = container.cheats.get(game.playGameId).size
    }
    val running = download is DownloadState.Running
    val rotation = settings.gameRotations[game.playGameId] ?: GameRotation.NORMAL
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(Res.string.console_game_options), style = MaterialTheme.typography.labelMedium, color = dim)
        LazyRow(
            Modifier.focusProperties { up = memory.requester("main") },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
        ) {
            if (conflict) {
                item("conflict") {
                    OptionTile(
                        Res.string.console_game_tile_conflict,
                        stringResource(Res.string.console_game_tile_conflict_value),
                        Lucide.CloudAlert,
                        memory,
                        "conflict",
                        onAction,
                    ) {
                        controller.nav.go(Route.Conflict(game.playGameId))
                    }
                }
            }
            if (game.updateAvailable && !running) {
                item("update") {
                    OptionTile(
                        Res.string.console_game_tile_update,
                        stringResource(Res.string.console_game_tile_update_value),
                        Lucide.Download,
                        memory,
                        "update",
                        onAction,
                    ) { controller.requestDownload(game) }
                }
            }
            item("saves") {
                OptionTile(
                    Res.string.console_game_sheet_saves,
                    when (saves) {
                        null -> " "
                        0 -> stringResource(Res.string.console_game_tile_none_f)
                        else -> pluralStringResource(Res.plurals.console_game_saves_count, saves ?: 0, saves ?: 0)
                    },
                    Lucide.History,
                    memory,
                    "saves",
                    onAction,
                ) { open(GameSheet.SAVES) }
            }
            item("cheats") {
                OptionTile(
                    Res.string.console_game_sheet_cheats,
                    when (cheats) {
                        null -> " "
                        0 -> stringResource(Res.string.console_game_tile_none_m)
                        else -> pluralStringResource(Res.plurals.console_game_codes_count, cheats ?: 0, cheats ?: 0)
                    },
                    Lucide.Sparkles,
                    memory,
                    "cheats",
                    onAction,
                ) { open(GameSheet.CHEATS) }
            }
            item("settings") {
                OptionTile(
                    Res.string.nav_settings_game_settings,
                    stringResource(if (settings.gameSettings[game.id] != null) Res.string.settings_game_custom else Res.string.settings_like_console),
                    Lucide.SlidersHorizontal,
                    memory,
                    "settings",
                    onAction,
                ) { controller.nav.go(Route.Settings(SettingsPage.GAME_SETTINGS, game.id)) }
            }
            item("rotation") {
                OptionTile(Res.string.console_game_tile_rotation, rotation.label, Lucide.RotateCw, memory, "rotation", onAction) {
                    open(GameSheet.ROTATION)
                }
            }
            if (game.console == "3ds") {
                item("mods") {
                    OptionTile(Res.string.home_menu_mods, stringResource(Res.string.console_game_tile_manage), Lucide.Layers, memory, "mods", onAction) {
                        controller.nav.go(Route.Settings(SettingsPage.MODS, game.id))
                    }
                }
            }
            if (settings.pinHash.isNotEmpty()) {
                item("lock") {
                    val locked = game.playGameId in settings.lockedGames
                    OptionTile(
                        Res.string.console_game_tile_protection,
                        stringResource(if (locked) Res.string.console_game_tile_on else Res.string.console_game_tile_off),
                        Lucide.Lock,
                        memory,
                        "lock",
                        onAction,
                    ) {
                        container.settings.update {
                            it.copy(lockedGames = if (locked) it.lockedGames - game.playGameId else it.lockedGames + game.playGameId)
                        }
                    }
                }
            }
            if (game.downloaded) {
                item("fresh") {
                    OptionTile(
                        Res.string.console_game_tile_fresh,
                        stringResource(Res.string.console_game_tile_fresh_value),
                        Lucide.RotateCcw,
                        memory,
                        "fresh",
                        onAction,
                    ) { confirmFresh = true }
                }
                item("delete") {
                    OptionTile(
                        Res.string.console_game_tile_delete,
                        stringResource(Res.string.console_game_tile_delete_value),
                        Lucide.Trash2,
                        memory,
                        "delete",
                        onAction,
                        danger = true,
                    ) { confirmDelete = true }
                }
            }
        }
    }
    if (confirmFresh) {
        ConfirmDialog(
            stringResource(Res.string.console_game_fresh_title),
            stringResource(Res.string.console_game_fresh_message),
            stringResource(Res.string.home_action_play),
            onConfirm = {
                confirmFresh = false
                controller.play(game, fresh = true)
            },
            onDismiss = { confirmFresh = false },
            focusDismiss = true,
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            stringResource(Res.string.home_menu_remove_title),
            stringResource(Res.string.console_game_delete_message),
            stringResource(Res.string.components_delete),
            onConfirm = {
                confirmDelete = false
                controller.deleteDownload(game)
                controller.back()
            },
            onDismiss = { confirmDelete = false },
            destructive = true,
            focusDismiss = true,
        )
    }
}

@Composable
private fun OptionTile(
    label: StringResource,
    value: String,
    icon: ImageVector,
    memory: FocusMemory,
    key: String,
    onAction: (StringResource) -> Unit,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val labelText = stringResource(label)
    FocusSurface(
        onClick,
        Modifier.size(width = 172.dp, height = 96.dp).remembered(memory, key).testTag("game-option-$key"),
        shape = PixelCard,
        tone = if (danger) Tone.DANGER else Tone.GLASS,
        label = labelText,
        onFocus = { if (it) onAction(if (key == "fresh" || key == "delete" || key == "update") label else Res.string.components_open) },
        contentAlignment = Alignment.TopStart,
    ) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, null, Modifier.size(22.dp))
            Column {
                Text(
                    labelText,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(value, style = MaterialTheme.typography.bodySmall, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The panels behind the tiles: saves history, cheat codes, picture rotation. */
@Composable
private fun GameSheets(controller: UiController, game: Game, sheet: GameSheet?, close: () -> Unit) {
    val first = remember { FocusRequester() }
    var shown by remember { mutableStateOf(GameSheet.SAVES) }
    if (sheet != null) shown = sheet
    ConsoleSideSheet(sheet != null, shown.title, close, width = 480.dp, initialFocus = first, tag = "game-options-panel") {
        Column(Modifier.focusRequester(first).focusGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (shown) {
                GameSheet.SAVES -> SaveHistory(controller, game.playGameId, game.console)

                GameSheet.CHEATS -> CheatList(controller, game.playGameId)

                GameSheet.ROTATION -> {
                    val settings by controller.container.settings.settings.collectAsState()
                    val current = settings.gameRotations[game.playGameId] ?: GameRotation.NORMAL
                    GameRotation.entries.forEach { rotation ->
                        OptionRow(rotation.label, {
                            controller.container.settings.update { it.copy(gameRotations = it.gameRotations + (game.playGameId to rotation)) }
                        }, selected = rotation == current)
                    }
                }
            }
        }
    }
}

/** A failure the player can act on: framed in red, white text, impossible to miss. */
@Composable
private fun ErrorNotice(text: String) {
    Row(
        Modifier.fillMaxWidth().testTag("game-error").pixelFrame(PixelCard, Palette.Danger, width = 3.dp, shadow = 4.dp)
            .background(Palette.Ink.copy(alpha = 0.92f)).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Lucide.CircleAlert, null, Modifier.size(24.dp), tint = Palette.Danger)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}
