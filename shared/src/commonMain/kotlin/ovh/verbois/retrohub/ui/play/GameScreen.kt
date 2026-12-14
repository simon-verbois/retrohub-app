package ovh.verbois.retrohub.ui.play

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.core.formatDate
import ovh.verbois.retrohub.core.parseInstant
import ovh.verbois.retrohub.emulation.ConsoleSettings
import ovh.verbois.retrohub.emulation.ConsoleSpec
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.emulation.ControlsPlacement
import ovh.verbois.retrohub.emulation.CoreOptions
import ovh.verbois.retrohub.emulation.DsLayout
import ovh.verbois.retrohub.emulation.EmulatorEngine
import ovh.verbois.retrohub.emulation.GameLayouts
import ovh.verbois.retrohub.emulation.GameRotation
import ovh.verbois.retrohub.emulation.PadKey
import ovh.verbois.retrohub.emulation.PortraitPosition
import ovh.verbois.retrohub.emulation.TouchPreset
import ovh.verbois.retrohub.game.Cheat
import ovh.verbois.retrohub.game.GameSession
import ovh.verbois.retrohub.game.InputRouter
import ovh.verbois.retrohub.game.SlotInfo
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.sync.SyncStatus
import ovh.verbois.retrohub.ui.components.ChoiceRow
import ovh.verbois.retrohub.ui.components.ConfirmDialog
import ovh.verbois.retrohub.ui.components.GlassButton
import ovh.verbois.retrohub.ui.components.PixelControl
import ovh.verbois.retrohub.ui.components.RoundButton
import ovh.verbois.retrohub.ui.components.consoleButtonSurface
import ovh.verbois.retrohub.ui.components.consoleFocus
import ovh.verbois.retrohub.ui.components.pixelFrame
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.theme.Palette

enum class MenuPage(private val titleRes: StringResource?) {
    MAIN(null),
    SAVE(Res.string.play_menu_save),
    LOAD(Res.string.play_menu_load),
    SCREENS(Res.string.play_menu_screens),
    CONTROLS(Res.string.play_menu_controls),
    CHEATS(Res.string.play_menu_cheats),
    ;

    /** The page's title in the interface language (empty for the main page). */
    val title: String
        @Composable get() = titleRes?.let { stringResource(it) }.orEmpty()
}

/**
 * What a landscape pause menu draws: the actions to run, the open [page] and [pageBody], which draws the
 * content of a page. The console interface supplies its own layout (see `ui/console/game`).
 */
class PauseMenuModel(
    val visible: Boolean,
    val session: GameSession,
    val fastForward: Boolean,
    val page: MenuPage,
    val onPage: (MenuPage) -> Unit,
    val onEditControls: (() -> Unit)?,
    val onReset: () -> Unit,
    val onReport: (() -> Unit)?,
    val onQuit: () -> Unit,
    val pageBody: @Composable (MenuPage) -> Unit,
)

/**
 * The shared game screen: the core's image placed according to the orientation, the console's touch
 * controls (hidden with a gamepad) and the pause menu (states, fast forward, DS screens, quit).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameScreen(
    session: GameSession,
    engine: EmulatorEngine,
    gamepadConnected: StateFlow<Boolean>,
    syncStatus: StateFlow<SyncStatus>,
    menuRequests: Flow<Unit>,
    backRequests: Flow<Unit> = emptyFlow(),
    controllerInput: StateFlow<ovh.verbois.retrohub.game.ControllerInput> = kotlinx.coroutines.flow.MutableStateFlow(
        ovh.verbois.retrohub.game.ControllerInput(),
    ),
    onInspectControls: (Boolean) -> Unit = {},
    haptic: () -> Unit,
    onQuit: () -> Unit,
    onReport: (() -> Unit)? = null,
    /** Records a change to the console settings (advanced options, touch controls). */
    onConsoleSettings: ((ConsoleSettings) -> ConsoleSettings) -> Unit = {},
    onCheats: (List<Cheat>) -> Unit = {},
    onRumble: (Float) -> Unit = {},
    onRotation: (GameRotation) -> Unit = {},
    /** Landscape pause menu supplied by the console interface; without it, landscape uses the portrait card. */
    pauseBand: (@Composable (PauseMenuModel) -> Unit)? = null,
    surface: @Composable () -> Unit,
) {
    val plan = session.plan
    val spec = Consoles[plan.console]!!
    val ui by session.ui.collectAsState()
    val gamepad by gamepadConnected.collectAsState()
    val physicalInput by controllerInput.collectAsState()
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(MenuPage.MAIN) }
    var dsPortrait by remember { mutableStateOf(plan.dsLayoutPortrait) }
    var dsLandscape by remember { mutableStateOf(plan.dsLayoutLandscape) }
    var rotation by remember { mutableStateOf(plan.rotation) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmQuit by remember { mutableStateOf(false) }
    var overwrite by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf(false) }
    var touchLayout by remember { mutableStateOf(plan.touchLayout) }
    var touchPreset by remember { mutableStateOf(plan.touchPreset) }
    var cheats by remember { mutableStateOf(plan.cheats) }
    val router =
        remember {
            InputRouter(
                engine,
                scope,
                plan.turbo.mapNotNull { name -> PadKey.entries.firstOrNull { it.name == name } }.toSet(),
                plan.stickDeadzone,
                plan.stickSensitivity,
            )
        }
    DisposableEffect(Unit) {
        onDispose {
            router.releaseAll()
            onInspectControls(false)
        }
    }
    LaunchedEffect(ui.paused, page) { onInspectControls(ui.paused && page == MenuPage.CONTROLS) }
    LaunchedEffect(ui.paused, gamepad) { router.releaseAll() }
    if (plan.rumble) LaunchedEffect(Unit) { engine.rumble.collect { if (it > 0.05f) onRumble(it) } }
    // The frame counter changes 60 times a second: it is never read as screen state.
    LaunchedEffect(Unit) {
        engine.frames.first { it > 0 }
        session.onFirstFrame()
    }
    LaunchedEffect(Unit) {
        menuRequests.collect {
            if (session.ui.value.failed) return@collect
            if (session.ui.value.paused && page == MenuPage.CONTROLS) {
                page = MenuPage.MAIN
            } else if (session.ui.value.paused) {
                session.resume()
            } else {
                page = MenuPage.MAIN
                session.pause()
            }
        }
    }
    LaunchedEffect(ui.message, ui.failed) {
        if (ui.message != null && !ui.failed) {
            delay(3500)
            session.flash(null)
        }
    }
    val showTouch = !(gamepad && plan.hideTouchWithGamepad)
    val handleBack by rememberUpdatedState {
        when {
            session.ui.value.failed -> onQuit()
            confirmQuit -> confirmQuit = false
            confirmReset -> confirmReset = false
            overwrite != null -> overwrite = null
            editing -> editing = false
            page != MenuPage.MAIN -> page = MenuPage.MAIN
            else -> session.resume()
        }
    }
    LaunchedEffect(backRequests) { backRequests.collect { handleBack() } }
    // The two small buttons show for 5 s at the start, then whenever the player taps outside the controls.
    var dockPing by remember { mutableIntStateOf(0) }
    var dockShown by remember { mutableStateOf(true) }
    LaunchedEffect(dockPing, ui.paused, ui.started) {
        dockShown = true
        if (!ui.started) return@LaunchedEffect
        delay(DOCK_SHOWN_MS)
        dockShown = false
    }
    val wake = remember { arrayOf<(Offset) -> Unit>({}) }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Palette.Deep).onKeyEvent { event ->
            if (ui.paused && event.key in listOf(Key.ButtonB, Key.Escape)) {
                if (event.type == KeyEventType.KeyUp) handleBack()
                true
            } else {
                false
            }
        }.pointerInput(Unit) {
            // Watch only: controls consume their touches, so what reaches the end unconsumed is a tap in the void.
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    event.changes.firstOrNull { it.pressed && !it.previousPressed && !it.isConsumed }?.let { wake[0](it.position) }
                }
            }
        },
    ) {
        val density = LocalDensity.current
        val touchDensity = ovh.verbois.retrohub.ui.components.LocalBaseDensity.current ?: density
        val portrait = maxHeight > maxWidth
        val dsLayout = if (portrait) dsPortrait else dsLandscape
        val aspect = rotation.aspect(if (spec.dualScreen) GameLayouts.dsAspect(dsLayout, spec.id, plan.dsSwapScreens) else plan.displayAspect ?: spec.aspect)
        val pad = padSpec(spec.pad).let { if (plan.analog) it.copy(leftStick = true) else it }
        val layout =
            with(density) {
                GameLayouts.compute(
                    maxWidth.toPx(),
                    maxHeight.toPx(),
                    aspect,
                    showTouch || editing,
                    native = if (plan.integerScale) Consoles.nativeSize(plan.console, if (spec.dualScreen) dsLayout else null)?.let(rotation::native) else null,
                    portraitCentered = plan.portraitPosition == PortraitPosition.CENTER,
                    // Touch controls keep the real screen density, even when the console menus shrink.
                    controlsUnit = with(touchDensity) { (48.dp * plan.touchScale).toPx() },
                    portraitControlRows = if (pad.leftStick && pad.dpad) 6.6f else 5.5f,
                    preset = touchPreset,
                )
            }
        val cutout = WindowInsets.displayCutout
        val direction = LocalLayoutDirection.current
        val controlsLeft = cutout.getLeft(density, direction).toFloat()
        val controlsTop = cutout.getTop(density).toFloat()
        val controlsRight = cutout.getRight(density, direction).toFloat()
        val controlsBottom = cutout.getBottom(density).toFloat()
        val screenWidth = with(density) { maxWidth.toPx() }
        val screenHeight = with(density) { maxHeight.toPx() }
        wake[0] = { point ->
            val game = layout.game
            val x = point.x / screenWidth
            val y = point.y / screenHeight
            val onGame = x >= game.left && x <= game.right && y >= game.top && y <= game.bottom
            val shows = if (!onGame) {
                true
            } else {
                val (u, v) = rotation.unrotate((x - game.left) / game.width, (y - game.top) / game.height)
                !touchScreenAt(spec, dsLayout, plan.dsSwapScreens, u, v)
            }
            if (shows) dockPing++
        }
        val safeGameBottom = (
            (layout.game.bottom * screenHeight - controlsTop) / (screenHeight - controlsTop - controlsBottom).coerceAtLeast(
                1f,
            )
            ).coerceIn(0f, 1f)
        val safeGameLeft = ((layout.game.left * screenWidth - controlsLeft) / (screenWidth - controlsLeft - controlsRight).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val controlsModifier = Modifier.windowInsetsPadding(cutout)
        val orientationSuffix = if (portrait) "@p" else "@l"
        val suffix = "@${touchPreset.name.lowercase()}$orientationSuffix"
        val custom = touchLayout.filterKeys { it.endsWith(suffix) }.mapKeys { it.key.removeSuffix(suffix) }
        val groupLayout = if (custom.isEmpty() && touchPreset == TouchPreset.COMFORT) {
            touchLayout.filterKeys { it.endsWith(orientationSuffix) && it.count { char -> char == '@' } == 1 }
                .mapKeys { it.key.removeSuffix(orientationSuffix) }
        } else {
            custom
        }
        LaunchedEffect(touchPreset, portrait) { router.releaseAll() }
        LaunchedEffect(layout.game) { engine.setViewport(layout.game) }
        LaunchedEffect(rotation, dsLayout) {
            if (spec.id == "nds") engine.setOptions(mapOf("melonds_screen_layout" to CoreOptions.dsLayoutValue(dsLayout, plan.dsSwapScreens)))
            if (spec.id == "3ds") engine.setOptions(mapOf("citra_layout_option" to CoreOptions.threeDsLayoutValue(dsLayout)))
            // Let the core publish its new geometry before applying the rotated aspect.
            val frame = engine.frames.value
            engine.frames.first { it > frame }
            engine.setRotation(rotation, aspect)
        }
        surface()
        if (showTouch || editing) {
            // Handheld console frame around the image: the controls do not cover the game.
            val game = layout.game
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val frame = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Palette.SkyLow, Palette.Deep.copy(alpha = 1f)))
                val left = game.left * size.width
                val top = game.top * size.height
                val right = game.right * size.width
                val bottom = game.bottom * size.height
                drawRect(frame, size = androidx.compose.ui.geometry.Size(size.width, top))
                drawRect(
                    frame,
                    androidx.compose.ui.geometry.Offset(0f, bottom),
                    androidx.compose.ui.geometry.Size(
                        size.width,
                        size.height - bottom,
                    ),
                )
                drawRect(frame, androidx.compose.ui.geometry.Offset(0f, top), androidx.compose.ui.geometry.Size(left, bottom - top))
                drawRect(
                    frame,
                    androidx.compose.ui.geometry.Offset(right, top),
                    androidx.compose.ui.geometry.Size(
                        size.width - right,
                        bottom - top,
                    ),
                )
            }
        }
        key(touchPreset, portrait, dsLayout) {
            androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides touchDensity) {
                if (editing) {
                    TouchControls(
                        padSpec(spec.pad).let { if (plan.analog) it.copy(leftStick = true) else it },
                        layout.controls,
                        maxOf(plan.touchOpacity, 0.8f),
                        plan.touchScale,
                        onKey = { _, _ -> },
                        onStick = { _, _, _ -> },
                        onScreenTouch = {},
                        onHaptic = {},
                        modifier = controlsModifier,
                        gameBottom = safeGameBottom,
                        gameLeft = safeGameLeft,
                        layout = groupLayout,
                        editing = true,
                        onLayout = { id, place -> touchLayout = touchLayout + (id + suffix to place) },
                    )
                    TouchEditorBar(
                        Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 8.dp),
                        onReset = {
                            touchLayout =
                                touchLayout.filterKeys {
                                    !it.endsWith(suffix) &&
                                        !(touchPreset == TouchPreset.COMFORT && it.endsWith(orientationSuffix) && it.count { char -> char == '@' } == 1)
                                }
                        },
                        onDone = {
                            editing = false
                            val saved = touchLayout
                            onConsoleSettings { it.copy(touchLayout = saved) }
                            session.resume()
                        },
                    )
                } else if (showTouch && !ui.paused) {
                    TouchControls(
                        padSpec(spec.pad).let { if (plan.analog) it.copy(leftStick = true) else it },
                        layout.controls,
                        plan.touchOpacity,
                        plan.touchScale,
                        onKey = { key, down -> router.key(key, down) },
                        onStick = { stick, x, y -> router.stick(stick, x, y) },
                        onScreenTouch = { point ->
                            val x = point?.x?.plus(controlsLeft)
                            val y = point?.y?.plus(controlsTop)
                            val game = layout.game
                            if (x == null || y == null || x < game.left * screenWidth || x > game.right * screenWidth || y < game.top * screenHeight ||
                                y > game.bottom * screenHeight
                            ) {
                                engine.touch(null, null)
                            } else {
                                val (u, v) = rotation.unrotate((x / screenWidth - game.left) / game.width, (y / screenHeight - game.top) / game.height)
                                engine.touch((game.left + u * game.width) * screenWidth, (game.top + v * game.height) * screenHeight)
                            }
                        },
                        onHaptic = { if (plan.haptics) haptic() },
                        modifier = controlsModifier,
                        gameBottom = safeGameBottom,
                        gameLeft = safeGameLeft,
                        layout = groupLayout,
                    )
                }
            }
        }
        AnimatedVisibility(
            dockShown && !ui.paused && !editing,
            Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 4.dp, end = 12.dp),
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(300)),
        ) {
            InGameButtons(ui.fastForward, onMenu = {
                page = MenuPage.MAIN
                session.pause()
            }, onFastForward = {
                dockPing++
                session.toggleFastForward()
            })
        }
        if (plan.showFps) FpsText(engine.frames, Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp))
        AnimatedVisibility(
            ui.message != null && !ui.failed,
            Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 56.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Text(
                ui.message ?: "",
                Modifier.widthIn(
                    max = 520.dp,
                ).padding(
                    horizontal = 16.dp,
                ).clip(RoundedCornerShape(16.dp)).background(Palette.Deep).padding(horizontal = 18.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (!ui.started && !ui.failed) {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(plan.title, style = MaterialTheme.typography.headlineMedium)
                    Text(
                        ui.startupError ?: stringResource(Res.string.play_starting, spec.name),
                        Modifier.padding(horizontal = 24.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.TextDim,
                    )
                    if (ui.startupError != null) {
                        onReport?.let { GlassButton(stringResource(Res.string.play_report_problem), it, icon = Lucide.Share2) }
                        GlassButton(stringResource(Res.string.action_back), onQuit, icon = Lucide.ArrowLeft)
                    }
                }
            }
        }
        // Landscape: the menu and its confirmations take the compact console look.
        ovh.verbois.retrohub.ui.components.ConsoleDensity(!portrait) {
            CompositionLocalProvider(ovh.verbois.retrohub.ui.components.LocalConsoleStyle provides !portrait) {
                PauseMenu(
                    portrait,
                    ui.paused && !editing && !ui.failed,
                    pauseBand,
                    session,
                    physicalInput,
                    ui.fastForward,
                    ui.slots,
                    page,
                    { page = it },
                    dualScreen = spec.dualScreen,
                    dsLayout = dsLayout,
                    onDsLayout = { if (portrait) dsPortrait = it else dsLandscape = it },
                    rotation = rotation,
                    touchPreset = touchPreset,
                    onTouchPreset = { value ->
                        touchPreset = value
                        onConsoleSettings { it.copy(touchPreset = value) }
                    },
                    onRotation = { value ->
                        rotation = value
                        onRotation(value)
                    },
                    onReset = { confirmReset = true },
                    onSaveSlot = { slot ->
                        if (plan.confirmOverwrite && !slot.empty) {
                            overwrite = slot.slot
                        } else {
                            scope.launch { if (session.saveState(slot.slot)) session.resume() }
                        }
                    },
                    onEditControls = if (showTouch) ({ editing = true }) else null,
                    cheats = cheats,
                    onCheats = { updated ->
                        cheats = updated
                        session.applyCheats(updated)
                        onCheats(updated)
                    },
                    engine = engine,
                    onOption = { key, value ->
                        engine.setOptions(mapOf(key to value))
                        onConsoleSettings {
                            it.copy(optionsByCore = it.optionsByCore + (plan.core to (it.optionsByCore[plan.core].orEmpty() + (key to value))))
                        }
                    },
                    onQuit = { confirmQuit = true },
                    onReport = onReport,
                )
                if (ui.failed) GameFailurePanel(ui.message, onQuit, onReport)
                overwrite?.takeIf { !ui.failed }?.let { slot ->
                    ConfirmDialog(
                        stringResource(Res.string.play_replace_slot_title, slot),
                        stringResource(Res.string.play_replace_slot_body),
                        stringResource(Res.string.play_replace),
                        onConfirm = {
                            overwrite = null
                            scope.launch { if (session.saveState(slot)) session.resume() }
                        },
                        onDismiss = { overwrite = null },
                    )
                }
                if (confirmQuit && !ui.failed) {
                    ConfirmDialog(
                        stringResource(Res.string.play_quit_title),
                        stringResource(if (ui.failed) Res.string.play_failed_default else Res.string.play_quit_body),
                        stringResource(Res.string.play_quit),
                        onConfirm = {
                            confirmQuit = false
                            scope.launch {
                                session.finish()
                                onQuit()
                            }
                        },
                        onDismiss = { confirmQuit = false },
                    )
                }
                if (confirmReset && !ui.failed) {
                    ConfirmDialog(
                        stringResource(Res.string.play_restart_title),
                        stringResource(Res.string.play_restart_body),
                        stringResource(Res.string.play_restart),
                        onConfirm = {
                            confirmReset = false
                            scope.launch { session.reset() }
                        },
                        onDismiss = { confirmReset = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun TouchEditorBar(modifier: Modifier, onReset: () -> Unit, onDone: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Palette.Deep).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(Res.string.play_touch_editor_hint), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton(stringResource(Res.string.play_default), onReset, icon = Lucide.RotateCcw, height = 40.dp)
            GlassButton(stringResource(Res.string.play_done), onDone, icon = Lucide.Check, height = 40.dp)
        }
    }
}

/** How long the two buttons stay on screen after the last tap outside the controls. */
private const val DOCK_SHOWN_MS = 5_000L

/**
 * Whether a point of the game image (0..1, unrotated) is on the screen the finger drives. Consoles with
 * a single screen have none, so any tap on the image reaches the dock. Two-screen consoles keep their
 * top screen free: a tap there is a tap on a non-touch screen.
 */
private fun touchScreenAt(spec: ConsoleSpec, layout: DsLayout, swapped: Boolean?, u: Float, v: Float): Boolean {
    if (!spec.dualScreen) return false
    val bottomOrRight = when (layout) {
        DsLayout.STACKED -> v >= 0.5f
        DsLayout.SIDE_BY_SIDE -> u >= 0.5f
        DsLayout.MAIN_LARGE -> true
        DsLayout.TOP_ONLY -> false
    }
    return if (swapped == true && (layout == DsLayout.STACKED || layout == DsLayout.SIDE_BY_SIDE)) !bottomOrRight else bottomOrRight
}

@Composable
private fun InGameButtons(fastForward: Boolean, onMenu: () -> Unit, onFastForward: () -> Unit) {
    val dockDescription = stringResource(Res.string.play_game_controls)
    Row(
        Modifier.height(40.dp).testTag("game-utility-dock").semantics { contentDescription = dockDescription }
            .pixelFrame().background(Palette.Ink.copy(alpha = 0.85f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockButton(Lucide.Menu, stringResource(Res.string.play_game_menu), onMenu)
        DockButton(
            Lucide.FastForward,
            stringResource(if (fastForward) Res.string.play_normal_speed else Res.string.play_fast_forward),
            onFastForward,
            active = fastForward,
        )
    }
}

@Composable
private fun DockButton(icon: ImageVector, label: String, onClick: () -> Unit, active: Boolean = false) {
    Box(
        // Touch only: a controller opens the menu with its own buttons, so no focus ring stays on screen.
        Modifier.size(width = 48.dp, height = 40.dp).semantics { contentDescription = label }.focusProperties { canFocus = false }
            .consoleFocus(PixelControl, onClick, focusScale = 1f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = if (active) Palette.NeonCyan else Color.White)
    }
}

@Composable
private fun FpsText(frames: StateFlow<Long>, modifier: Modifier) {
    var fps by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        var reference = frames.value
        while (true) {
            delay(1000)
            fps = frames.value - reference
            reference = frames.value
        }
    }
    Text(
        stringResource(Res.string.play_fps, fps),
        modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelSmall,
        color = Palette.Success,
    )
}

@Composable
private fun PauseMenu(
    portrait: Boolean,
    visible: Boolean,
    pauseBand: (@Composable (PauseMenuModel) -> Unit)?,
    session: GameSession,
    physicalInput: ovh.verbois.retrohub.game.ControllerInput,
    fastForward: Boolean,
    slots: List<SlotInfo>,
    page: MenuPage,
    onPage: (MenuPage) -> Unit,
    dualScreen: Boolean,
    dsLayout: DsLayout,
    onDsLayout: (DsLayout) -> Unit,
    rotation: GameRotation,
    touchPreset: TouchPreset,
    onTouchPreset: (TouchPreset) -> Unit,
    onRotation: (GameRotation) -> Unit,
    onReset: () -> Unit,
    onSaveSlot: (SlotInfo) -> Unit,
    onEditControls: (() -> Unit)?,
    cheats: List<Cheat>,
    onCheats: (List<Cheat>) -> Unit,
    engine: EmulatorEngine,
    onOption: (String, String) -> Unit,
    onQuit: () -> Unit,
    onReport: (() -> Unit)?,
) {
    val pageBody: @Composable (MenuPage) -> Unit = { shown ->
        PausePageBody(
            shown, session, physicalInput, slots, dualScreen, dsLayout, onDsLayout, rotation, touchPreset, onTouchPreset, onRotation,
            onSaveSlot, cheats, onCheats, engine, onOption,
        )
    }
    CompositionLocalProvider(
        ovh.verbois.retrohub.ui.components.LocalOverlayControls provides true,
        ovh.verbois.retrohub.ui.components.LocalConsoleStyle provides !portrait,
    ) {
        if (!portrait && pauseBand != null) {
            pauseBand(PauseMenuModel(visible, session, fastForward, page, onPage, onEditControls, onReset, onReport, onQuit, pageBody))
        } else {
            AnimatedVisibility(
                visible,
                enter = fadeIn() + slideInHorizontally { -it / 6 },
                exit = fadeOut() + slideOutHorizontally { -it / 6 },
            ) {
                PauseCard(session, fastForward, page, onPage, onEditControls, onReset, onReport, onQuit, pageBody)
            }
        }
    }
}

/** Portrait: a card over the dimmed game, a list of actions or the open page. */
@Composable
private fun PauseCard(
    session: GameSession,
    fastForward: Boolean,
    page: MenuPage,
    onPage: (MenuPage) -> Unit,
    onEditControls: (() -> Unit)?,
    onReset: () -> Unit,
    onReport: (() -> Unit)?,
    onQuit: () -> Unit,
    pageBody: @Composable (MenuPage) -> Unit,
) {
    val first = remember { FocusRequester() }
    var lastAction by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Palette.Scrim.copy(alpha = 0.8f))
            .pointerInput(Unit) { detectTapGestures { session.resume() } }
            .windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
    ) {
        val columns = when {
            maxWidth >= 660.dp && LocalDensity.current.fontScale <= 1.3f -> 3
            maxWidth >= 320.dp -> 2
            else -> 1
        }
        Column(
            Modifier.align(Alignment.Center).widthIn(max = 900.dp).fillMaxWidth()
                .clip(RoundedCornerShape(20.dp)).background(Palette.Deep)
                .border(1.dp, Palette.Line, RoundedCornerShape(20.dp))
                .pointerInput(Unit) { detectTapGestures { } }.testTag("pause-menu"),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (page != MenuPage.MAIN) {
                    BackEntry(Modifier) {
                        onPage(MenuPage.MAIN)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(Consoles.name(session.plan.console), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    Text(
                        if (page == MenuPage.MAIN) session.plan.title else page.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                RoundButton(Lucide.X, stringResource(Res.string.play_close_menu), { session.resume() }, size = 48.dp)
            }
            androidx.compose.material3.HorizontalDivider(color = Palette.Line)
            key(page) {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                        // A sub-page opens on its first choice, never on the back button.
                        .then(if (page != MenuPage.MAIN) Modifier.focusRequester(first).focusGroup() else Modifier)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (page == MenuPage.MAIN) {
                        PauseActions(columns, session, fastForward, first, lastAction, { lastAction = it }, onPage, onEditControls, onReset, onReport, onQuit)
                    } else {
                        pageBody(page)
                    }
                }
            }
        }
    }
    // Rotating swaps the entries' look (phone or console): give the focus back to the current action.
    LaunchedEffect(page) {
        delay(80)
        runCatching { first.requestFocus() }
    }
}

/** The content of a pause page: save slots, cheats, controller, picture options. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PausePageBody(
    page: MenuPage,
    session: GameSession,
    physicalInput: ovh.verbois.retrohub.game.ControllerInput,
    slots: List<SlotInfo>,
    dualScreen: Boolean,
    dsLayout: DsLayout,
    onDsLayout: (DsLayout) -> Unit,
    rotation: GameRotation,
    touchPreset: TouchPreset,
    onTouchPreset: (TouchPreset) -> Unit,
    onRotation: (GameRotation) -> Unit,
    onSaveSlot: (SlotInfo) -> Unit,
    cheats: List<Cheat>,
    onCheats: (List<Cheat>) -> Unit,
    engine: EmulatorEngine,
    onOption: (String, String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    when (page) {
        MenuPage.MAIN -> Unit

        MenuPage.SAVE, MenuPage.LOAD -> {
            Text(
                if (page ==
                    MenuPage.SAVE
                ) {
                    stringResource(Res.string.play_choose_slot)
                } else {
                    stringResource(Res.string.play_choose_load)
                },
                style = MaterialTheme.typography.titleMedium,
            )
            val shownSlots = if (page == MenuPage.LOAD) slots.filter { !it.empty } else slots.filter { it.slot > 0 }
            if (shownSlots.isEmpty()) {
                Text(stringResource(Res.string.play_no_saves), style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                shownSlots.forEach { slot ->
                    SlotCard(slot, enabled = true) {
                        if (page == MenuPage.SAVE) {
                            onSaveSlot(slot)
                        } else {
                            scope.launch { if (session.loadState(slot.slot)) session.resume() }
                        }
                    }
                }
            }
        }

        MenuPage.CHEATS -> {
            var adding by remember { mutableStateOf(false) }
            MenuEntry(Lucide.Plus, stringResource(Res.string.play_add_code)) { adding = true }
            if (adding) {
                val codeRequired = stringResource(Res.string.play_code_required)
                ovh.verbois.retrohub.ui.components.FormDialog(
                    stringResource(Res.string.play_new_code),
                    null,
                    listOf(
                        ovh.verbois.retrohub.ui.components.DialogField(stringResource(Res.string.play_code_name)),
                        ovh.verbois.retrohub.ui.components.DialogField(stringResource(Res.string.play_code), singleLine = false),
                    ),
                    stringResource(Res.string.play_add),
                    onConfirm = { (name, code) ->
                        if (code.isBlank()) {
                            codeRequired
                        } else {
                            onCheats(cheats + Cheat(name.trim(), code.trim(), true))
                            adding = false
                            null
                        }
                    },
                    onDismiss = { adding = false },
                )
            }
            cheats.forEachIndexed { index, cheat ->
                MenuEntry(
                    if (cheat.enabled) Lucide.CircleCheck else Lucide.Circle,
                    cheat.name.ifBlank { stringResource(Res.string.play_code_default_name, index + 1) },
                    subtitle = stringResource(if (cheat.enabled) Res.string.play_code_on else Res.string.play_code_off),
                ) {
                    onCheats(cheats.mapIndexed { i, c -> if (i == index) c.copy(enabled = !c.enabled) else c })
                }
            }
        }

        MenuPage.CONTROLS -> {
            ControllerInspector(session, physicalInput)
            Text(
                stringResource(Res.string.play_controls_hint),
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextDim,
            )
        }

        MenuPage.SCREENS -> {
            val touchPresetLabels = TouchPreset.entries.associateWith { stringResource(it.label) }
            ChoiceRow(stringResource(Res.string.play_touch_layout), TouchPreset.entries, touchPreset, {
                touchPresetLabels.getValue(it)
            }, onTouchPreset, stringResource(Res.string.play_touch_layout_hint))
            Text(stringResource(Res.string.play_image_rotation), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(Res.string.play_image_rotation_hint), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GameRotation.entries.forEach { option ->
                    ovh.verbois.retrohub.ui.components.FilterChip(option.label, option == rotation, { onRotation(option) })
                }
            }
            if (dualScreen) {
                DsLayout.entries.forEach { option ->
                    MenuEntry(
                        if (option ==
                            dsLayout
                        ) {
                            Lucide.CircleCheck
                        } else {
                            Lucide.Columns2
                        },
                        stringResource(option.label),
                        subtitle = stringResource(option.description),
                    ) {
                        onDsLayout(option)
                        session.resume()
                    }
                }
            }
            PlayerPictureOptions(engine, session.plan.console, session.plan.core, onOption)
        }
    }
}

/** Live view of the controller: each button lights up while pressed. */
@Composable
private fun ControllerInspector(session: GameSession, physicalInput: ovh.verbois.retrohub.game.ControllerInput) {
    Box(Modifier.fillMaxWidth().height(250.dp).testTag("controller-inspector")) {
        val spec = padSpec(Consoles[session.plan.console]!!.pad).let {
            it.copy(
                dpad = true,
                leftStick = it.leftStick || session.plan.analog,
                stickButtons = if (session.plan.console == "gamecube") emptyList() else it.stickButtons,
            )
        }
        TouchControls(
            spec, ovh.verbois.retrohub.emulation.ControlsPlacement.OVERLAY, 1f, 0.8f,
            onKey = { _, _ -> }, onStick = { _, _, _ -> }, onScreenTouch = {}, onHaptic = {}, physicalInput = physicalInput,
        )
        if (session.plan.console != "psp" && (session.plan.analog || session.plan.console == "gamecube")) {
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnalogStick(
                    56.dp,
                    androidx.compose.ui.geometry.Offset(physicalInput.rightX, physicalInput.rightY),
                    Modifier,
                    "controller-right-stick",
                )
                Text(
                    stringResource(
                        if (session.plan.console ==
                            "gamecube"
                        ) {
                            Res.string.play_c_stick
                        } else {
                            Res.string.play_right_stick
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                )
                if (session.plan.analog) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(PadKey.L3 to "L3", PadKey.R3 to "R3").forEach { (key, label) ->
                            Box(
                                Modifier.size(40.dp).consoleButtonSurface(CircleShape, primary = key in physicalInput.keys),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    color = if (key in
                                        physicalInput.keys
                                    ) {
                                        Palette.OnAccent
                                    } else {
                                        Palette.Text
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuEntry(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    tint: Color = Palette.Text,
    primary: Boolean = false,
    selected: Boolean? = null,
    onClick: () -> Unit,
) {
    if (ovh.verbois.retrohub.ui.components.LocalConsoleStyle.current) {
        ovh.verbois.retrohub.ui.components.FocusFill(
            onClick,
            modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { if (selected != null) this.selected = selected },
            shape = RoundedCornerShape(14.dp),
            rest = if (primary) Color(0x3DFFFFFF) else Color(0x14FFFFFF),
            restContent = if (tint == Palette.Text) Color.White else tint,
            focusScale = 1.03f,
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(icon, null, Modifier.size(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.titleSmall)
                    subtitle?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = androidx.compose.material3.LocalContentColor.current.copy(alpha = 0.72f))
                    }
                }
                if (selected == true) {
                    Box(
                        Modifier.size(20.dp).clip(CircleShape).background(ovh.verbois.retrohub.ui.components.ConsoleTone.Selected),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Lucide.Check, null, Modifier.size(13.dp), tint = ovh.verbois.retrohub.ui.components.ConsoleTone.OnSelected) }
                }
            }
        }
        return
    }
    val foreground = if (primary) Palette.OnAccent else tint
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { if (selected != null) this.selected = selected }.consoleFocus(
            RoundedCornerShape(12.dp),
            onClick,
            focusScale = 1f,
        ).clip(RoundedCornerShape(12.dp)).background(if (primary) Palette.Accent else Palette.Raised).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = foreground)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = foreground)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        if (selected == true) Icon(Lucide.Check, null, Modifier.size(16.dp), tint = foreground)
    }
}

@Composable
private fun BackEntry(modifier: Modifier, onClick: () -> Unit) {
    RoundButton(Lucide.ChevronLeft, stringResource(Res.string.action_back), onClick, modifier, size = 48.dp)
}

@Composable
private fun slotName(slot: SlotInfo): String =
    if (slot.slot == 0) stringResource(Res.string.play_slot_auto) else stringResource(Res.string.play_slot_n, slot.slot)

@Composable
private fun SlotCard(slot: SlotInfo, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    if (ovh.verbois.retrohub.ui.components.LocalConsoleStyle.current) {
        ovh.verbois.retrohub.ui.components.FocusFill(
            onClick,
            modifier.width(150.dp),
            shape = shape,
            rest = if (slot.slot == 0) Color(0x33FFFFFF) else Color(0x1AFFFFFF),
            enabled = enabled,
            focusScale = 1.05f,
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(slotName(slot), style = MaterialTheme.typography.titleSmall)
                Text(
                    slot.save?.localPlayedAt?.let { parseInstant(it) }?.let { formatDate(it) } ?: stringResource(Res.string.play_slot_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = androidx.compose.material3.LocalContentColor.current.copy(alpha = 0.72f),
                )
            }
        }
        return
    }
    Column(
        modifier.width(
            140.dp,
        ).consoleFocus(
            shape,
            onClick,
            enabled = enabled,
        ).clip(shape).background(if (slot.empty) Color(0x0FFFFFFF) else Color(0x22FFFFFF)).border(1.dp, Palette.Line, shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            slotName(slot),
            style = MaterialTheme.typography.titleSmall,
            color = if (enabled) Palette.Text else Palette.TextFaint,
        )
        Text(
            slot.save?.localPlayedAt?.let { parseInstant(it) }?.let { formatDate(it) } ?: stringResource(Res.string.play_slot_empty),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun PlayerPictureOptions(engine: EmulatorEngine, console: String, core: String, onOption: (String, String) -> Unit) {
    val allowed = CoreOptions.playerOptions(core, console)
    if (allowed.isEmpty()) return
    var variables by remember(engine) { mutableStateOf(engine.variables()) }
    val customOld = stringResource(Res.string.play_option_custom_old)
    variables.forEach { variable ->
        val values = variable.values.filter { it in allowed[variable.key].orEmpty() }
        if (values.size > 1) {
            ChoiceRow(CoreOptionText.pictureLabel(variable.key), values, variable.value, {
                if (it in values) CoreOptionText.pictureValue(variable.key, it) else customOld
            }, { value ->
                onOption(variable.key, value)
                variables = variables.map { if (it.key == variable.key) it.copy(value = value) else it }
            }, subtitle = CoreOptionText.pictureDescription(variable.key))
        }
    }
}

private data class PauseCommand(val icon: ImageVector, val label: String, val run: () -> Unit, val selected: Boolean? = null, val destructive: Boolean = false)

/** Explicit rows avoid width-rounding wrap and keep every everyday action on screen. */
@Composable
private fun PauseActions(
    columns: Int,
    session: GameSession,
    fastForward: Boolean,
    first: FocusRequester,
    lastAction: Int,
    onAction: (Int) -> Unit,
    onPage: (MenuPage) -> Unit,
    onEditControls: (() -> Unit)?,
    onReset: () -> Unit,
    onReport: (() -> Unit)?,
    onQuit: () -> Unit,
) {
    val actions = buildList {
        add(PauseCommand(Lucide.Play, stringResource(Res.string.play_resume), { session.resume() }))
        add(PauseCommand(Lucide.Save, MenuPage.SAVE.title, { onPage(MenuPage.SAVE) }))
        add(PauseCommand(Lucide.FolderOpen, MenuPage.LOAD.title, { onPage(MenuPage.LOAD) }))
        add(PauseCommand(Lucide.FastForward, stringResource(Res.string.play_fast_forward), { session.toggleFastForward() }, selected = fastForward))
        add(PauseCommand(Lucide.Gamepad2, MenuPage.CONTROLS.title, { onPage(MenuPage.CONTROLS) }))
        add(PauseCommand(Lucide.Monitor, MenuPage.SCREENS.title, { onPage(MenuPage.SCREENS) }))
        if (onEditControls != null) add(PauseCommand(Lucide.Move, stringResource(Res.string.play_move_controls), onEditControls))
        add(PauseCommand(Lucide.Sparkles, MenuPage.CHEATS.title, { onPage(MenuPage.CHEATS) }))
        add(PauseCommand(Lucide.RotateCcw, stringResource(Res.string.play_restart_game), onReset))
        if (onReport != null) add(PauseCommand(Lucide.Share2, stringResource(Res.string.play_report_problem), onReport))
        add(PauseCommand(Lucide.LogOut, stringResource(Res.string.play_quit), onQuit, destructive = true))
    }
    // The action used last gets the focus back when returning from one of its pages.
    val remembered = lastAction.coerceIn(0, actions.lastIndex)
    val focus = remember(actions.size, remembered) { List(actions.size) { if (it == remembered) first else FocusRequester() } }
    Column(Modifier.fillMaxWidth().testTag("pause-actions"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.chunked(columns).forEachIndexed { row, entries ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                entries.forEachIndexed { column, action ->
                    val index = row * columns + column
                    MenuEntry(
                        action.icon,
                        action.label,
                        Modifier.weight(1f).focusRequester(focus[index]).focusProperties {
                            left = if (column > 0) focus[index - 1] else FocusRequester.Cancel
                            right = if (column < entries.lastIndex) focus[index + 1] else FocusRequester.Cancel
                            up = if (index >= columns) focus[index - columns] else FocusRequester.Cancel
                            down = if (index + columns < actions.size) focus[index + columns] else FocusRequester.Cancel
                        },
                        tint = if (action.destructive) Palette.Danger else Palette.Text,
                        primary = index == 0,
                        selected = action.selected,
                        onClick = {
                            onAction(index)
                            action.run()
                        },
                    )
                }
                repeat(columns - entries.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}
