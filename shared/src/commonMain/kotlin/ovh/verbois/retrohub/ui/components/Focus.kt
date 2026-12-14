package ovh.verbois.retrohub.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.onFocusedBoundsChanged
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ovh.verbois.retrohub.core.NavSound
import ovh.verbois.retrohub.ui.theme.Palette
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal class FocusActivity {
    var generation = 0

    /** A text field is being typed into: default focus must never steal it. */
    var typing = false

    /** Something in the main window has the focus. */
    var focused = false
}

internal val LocalFocusActivity = staticCompositionLocalOf { FocusActivity() }

/** Light haptic feedback, provided by the platform (can be turned off in the settings). */
val LocalHaptics = staticCompositionLocalOf<() -> Unit> { {} }

/** Navigation sounds in the menus with a controller or keyboard (the "Navigation sounds" setting). */
val LocalNavSound = staticCompositionLocalOf<(NavSound) -> Unit> { {} }

/** Outgoing animated screens must not reclaim focus from the incoming page. */
val LocalScreenActive = staticCompositionLocalOf { true }

val LocalReducedMotion = staticCompositionLocalOf { false }

/** The controller's A button (and Enter, remote OK) activates the focused element. */
internal val ConfirmKeys = setOf(Key.ButtonA, Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar)

/**
 * Controller and keyboard focus uses a soft highlight and scale; touch presses gently shrink.
 */
@Composable
fun Modifier.consoleFocus(
    shape: Shape,
    onClick: (() -> Unit)?,
    enabled: Boolean = true,
    focusScale: Float = 1.04f,
    highlightFocus: Boolean = true,
    role: Role = Role.Button,
    label: String? = null,
    onFocus: (Boolean) -> Unit = {},
    /** Long press, or the controller's square / X button: the element's menu. */
    onLongClick: (() -> Unit)? = null,
    bringIntoView: Boolean = true,
): Modifier {
    val activity = LocalFocusActivity.current
    val active = LocalScreenActive.current
    val intoView = remember { BringIntoViewRequester() }
    val interaction = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val pressed by interaction.collectIsPressedAsState()
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val haptics = LocalHaptics.current
    val navSound = LocalNavSound.current
    val reduced = LocalReducedMotion.current
    val consoleStyle = LocalConsoleStyle.current
    val scale by animateFloatAsState(
        when {
            pressed -> 0.97f
            focused && keyboard -> focusScale
            else -> 1f
        },
        if (reduced) snap() else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
    )
    val highlight by animateFloatAsState(
        if (focused && keyboard &&
            highlightFocus
        ) {
            1f
        } else {
            0f
        },
        if (reduced) snap() else androidx.compose.animation.core.tween(100),
    )
    LaunchedEffect(focused, bringIntoView) { if (focused && bringIntoView) intoView.bringIntoView() }
    return this
        .then(if (active) Modifier else Modifier.focusProperties { canFocus = false })
        .bringIntoViewRequester(intoView)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }.onFocusChanged {
            if (it.isFocused && !focused) {
                if (keyboard) navSound(NavSound.Move)
            }
            focused = it.isFocused
            onFocus(it.isFocused)
        }.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) activity.generation++
            if (enabled && onClick != null && event.key == Key.ButtonA) {
                // Consume both edges before combinedClickable can perform its own activation.
                if (event.type == KeyEventType.KeyUp) {
                    haptics()
                    navSound(NavSound.Confirm)
                    onClick()
                }
                true
            } else if (enabled && onLongClick != null && event.key == Key.ButtonX) {
                if (event.type == KeyEventType.KeyUp) {
                    haptics()
                    onLongClick()
                }
                true
            } else {
                false
            }
        }.combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = label,
            onLongClick =
            onLongClick?.let {
                {
                    activity.generation++
                    haptics()
                    it()
                }
            },
        ) {
            activity.generation++
            haptics()
            if (keyboard) navSound(NavSound.Confirm)
            onClick?.invoke()
        }.drawWithContent {
            drawContent()
            if (highlight > 0f) {
                val outline = shape.createOutline(size, layoutDirection, this)
                if (consoleStyle) {
                    // Console: never an outline, a white veil instead.
                    drawOutline(outline, Palette.Text.copy(alpha = highlight * 0.3f))
                } else {
                    drawOutline(outline, Palette.ButtonFocusTop.copy(alpha = highlight * 0.22f))
                    drawOutline(outline, Palette.Text.copy(alpha = highlight), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                }
            }
        }
}

/**
 * Gives the focus to the main element of a screen as soon as one navigates with a controller or a
 * keyboard (in touch mode, Compose does not focus clickable elements).
 */
@Composable
fun AutoFocus(requester: androidx.compose.ui.focus.FocusRequester, enabled: Boolean = true) {
    val mode = LocalInputModeManager.current.inputMode
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val activity = LocalFocusActivity.current
    val active = LocalScreenActive.current
    val target by androidx.compose.runtime.rememberUpdatedState(requester)
    val generation = activity.generation
    val first = remember { booleanArrayOf(true) }
    androidx.compose.runtime.LaunchedEffect(mode, windowFocused, active, enabled) {
        if (!active) first[0] = true
        if (mode != InputMode.Keyboard || !windowFocused || !active || !enabled) return@LaunchedEffect
        val start = activity.generation
        kotlinx.coroutines.delay(60)
        // A delayed default must never override a direction the player has already chosen. Later runs
        // (the window comes back after a system dialog, keys after touch) only fill an empty focus.
        val wanted = if (first[0]) activity.generation == generation else activity.generation == start && !activity.focused
        first[0] = false
        if (wanted && !activity.typing) runCatching { target.requestFocus() }
    }
}

/** Tracks whether the main window holds a focused control, for [AutoFocus]. Set once on the root. */
@Composable
fun Modifier.trackFocus(): Modifier {
    val activity = LocalFocusActivity.current
    return onFocusChanged { activity.focused = it.hasFocus }
}

/**
 * Keeps the navigation sounds clean. A screen change moves the focus by itself (several elements in a few
 * milliseconds): a Move right after Confirm, Back or a tab change would stack on top of it, so it is dropped.
 * The same sound reported twice (a key seen by the screen and by the activity) plays once.
 */
internal class NavSoundGate(private val play: (NavSound) -> Unit) {
    private var lastMove: TimeMark? = null
    private var lastAction: TimeMark? = null
    private var lastKind: NavSound? = null

    fun request(sound: NavSound) {
        if (sound == NavSound.Move) {
            if (lastAction?.let { it.elapsedNow() < SETTLE } == true) return
            if (lastMove?.let { it.elapsedNow() < MOVE_GAP } == true) return
            lastMove = TimeSource.Monotonic.markNow()
        } else {
            if (sound == lastKind && lastAction?.let { it.elapsedNow() < DUPLICATE } == true) return
            lastKind = sound
            lastAction = TimeSource.Monotonic.markNow()
        }
        play(sound)
    }

    private companion object {
        val SETTLE = 450.milliseconds
        val MOVE_GAP = 45.milliseconds
        val DUPLICATE = 120.milliseconds
    }
}

@Composable
fun ProvideHaptics(enabled: Boolean, vibrate: () -> Unit, sound: ((NavSound) -> Unit)? = null, content: @Composable () -> Unit) {
    val gate = remember(sound == null) { sound?.let { play -> NavSoundGate(play) } }
    CompositionLocalProvider(
        LocalHaptics provides if (enabled) vibrate else ({}),
        LocalNavSound provides (gate?.let { it::request } ?: {}),
        content = content,
    )
}

/** Explicit parent/child link between the section bar and the current screen. */
class NavigationFocus {
    val header = androidx.compose.ui.focus.FocusRequester()
    var content by mutableStateOf(androidx.compose.ui.focus.FocusRequester.Default)
}

val LocalNavigationFocus = staticCompositionLocalOf { NavigationFocus() }

/** A Guide hold is available inside popup windows as well as the activity window. */
val LocalReturnHome = staticCompositionLocalOf<() -> Unit> { {} }

/** Dismiss the local overlay first and keep global shortcuts out of the page underneath. */
@Composable
fun Modifier.controllerDialog(onDismiss: () -> Unit, dismissOnStart: Boolean = false): Modifier {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val returnHome by androidx.compose.runtime.rememberUpdatedState(LocalReturnHome.current)
    val dismiss by androidx.compose.runtime.rememberUpdatedState(onDismiss)
    val guide = remember { ovh.verbois.retrohub.game.GuideButton(scope, { dismiss() }, { returnHome() }) }
    androidx.compose.runtime.DisposableEffect(guide) { onDispose { guide.cancel() } }
    return onPreviewKeyEvent { event ->
        if (event.key == Key.ButtonMode || event.key == Key.Menu) {
            guide.event(event.type == KeyEventType.KeyDown)
            true
        } else {
            false
        }
    }.onKeyEvent { event ->
        val back = event.key == Key.ButtonB || event.key == Key.Escape || (dismissOnStart && event.key == Key.ButtonStart)
        if (back) {
            if (event.type == KeyEventType.KeyUp) onDismiss()
            true
        } else {
            event.key in setOf(Key.ButtonY, Key.ButtonL1, Key.ButtonR1, Key.ButtonStart, Key.ButtonSelect)
        }
    }
}

/**
 * Up and Down follow reading order, except when that would only slide sideways inside the current row (a grid or a row
 * of cards): then they move straight to the control above or below, keeping the column. Scrolls past the last control
 * to reach information.
 */
@Composable
fun Modifier.controllerVerticalScroll(scroll: androidx.compose.foundation.ScrollState): Modifier {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val activity = LocalFocusActivity.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val step = with(androidx.compose.ui.platform.LocalDensity.current) { 120.dp.toPx() }
    var focusedBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    return verticalScroll(scroll).focusProperties {
        onExit = {
            val next = requestedFocusDirection
            if (next == androidx.compose.ui.focus.FocusDirection.Next || next == androidx.compose.ui.focus.FocusDirection.Down) cancelFocusChange()
        }
    }.onFocusedBoundsChanged { coordinates ->
        focusedBounds = coordinates?.takeIf { it.isAttached }?.boundsInRoot()
    }.focusGroup().onPreviewKeyEvent { event ->
        val (straight, reading, undo) = when (event.key) {
            Key.DirectionDown -> Triple(
                androidx.compose.ui.focus.FocusDirection.Down,
                androidx.compose.ui.focus.FocusDirection.Next,
                androidx.compose.ui.focus.FocusDirection.Previous,
            )

            Key.DirectionUp -> Triple(
                androidx.compose.ui.focus.FocusDirection.Up,
                androidx.compose.ui.focus.FocusDirection.Previous,
                androidx.compose.ui.focus.FocusDirection.Next,
            )

            else -> return@onPreviewKeyEvent false
        }
        if (event.type == KeyEventType.KeyDown) {
            activity.generation++
            val before = focusedBounds
            var moved = focus.moveFocus(reading)
            val target = focusedBounds
            if (moved && before != null && target != null) {
                // Reading order is the baseline. Prefer going straight to the row above or below (a grid keeps its
                // column) when it lands in the same row reading order reached, or when reading order only slid
                // along the current row. Otherwise go back to the reading-order control.
                val slid = sameRow(before, target)
                focus.moveFocus(undo)
                if (focus.moveFocus(straight)) {
                    val landed = focusedBounds
                    if (landed == null || !(slid || sameRow(landed, target))) {
                        var guard = 0
                        while (guard++ < 6 && focusedBounds?.let { it.top != target.top || it.left != target.left } == true) {
                            if (!focus.moveFocus(undo)) break
                        }
                    }
                } else {
                    moved = focus.moveFocus(reading)
                }
            }
            if (!moved) scope.launch { scroll.animateScrollBy(if (event.key == Key.DirectionDown) step else -step) }
        }
        true
    }
}

/** Two controls share a row when they overlap vertically by more than half of the smaller one. */
private fun sameRow(a: androidx.compose.ui.geometry.Rect, b: androidx.compose.ui.geometry.Rect): Boolean {
    val overlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
    return overlap > 0.5f * minOf(a.height, b.height)
}
