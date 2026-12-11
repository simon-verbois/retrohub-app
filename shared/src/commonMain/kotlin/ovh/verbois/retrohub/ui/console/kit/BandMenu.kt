package ovh.verbois.retrohub.ui.console.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ovh.verbois.retrohub.ui.components.LocalReducedMotion
import kotlin.math.roundToInt

/**
 * Dimmed backdrop of a band menu: the page underneath stays visible, a tap outside closes the menu.
 * Draw it below the [BandMenu], in its own layer so it fades instead of sliding with the band.
 */
@Composable
fun BandScrim(
    visible: Boolean,
    modifier: Modifier = Modifier,
    /** Darkness at the top and at the bottom: a bright game needs more than a home screen. */
    top: Float = 0.15f,
    bottom: Float = 0.55f,
    onDismiss: () -> Unit,
) {
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(visible, modifier, enter = fadeIn(tween(if (reduced) 0 else 140)), exit = fadeOut(tween(if (reduced) 0 else 120))) {
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = top), Color.Black.copy(alpha = bottom))))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        )
    }
}

/**
 * The standard console menu: a compact row of round icons at the bottom of the screen, over the dimmed
 * page ([BandScrim]). The focused icon becomes a white disc with its label above it. What an icon opens
 * (a card, a list, a form) appears right above the row, centred on that icon: [top] draws it, and
 * applies [anchor] to place a panel over the icon in [shown]. With nothing [shown], [top] draws the
 * resting content (cards, a title).
 *
 * The caller owns the focus: [focus] holds one requester per item, and [icon] must draw a `RoundIcon`
 * with the modifier it receives (focus requester, row edges, position of the icon).
 */
@Composable
fun <T : Any> BandMenu(
    items: List<T>,
    shown: T?,
    focus: Map<T, FocusRequester>,
    top: @Composable (shown: T?, anchor: Modifier) -> Unit,
    icon: @Composable (item: T, modifier: Modifier) -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = 16.dp,
    bottom: Dp = HintBarHeight + 4.dp,
) {
    // Where each icon sits, so its panel opens right above it.
    val centers = remember { mutableStateMapOf<T, Float>() }
    var bandLeft by remember { mutableStateOf(0f) }
    Column(
        modifier.fillMaxWidth().focusGroup().pointerInput(Unit) { detectTapGestures { } },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AnimatedContent(
            shown,
            transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(90)) },
            label = "band-top",
        ) { current ->
            Box(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(horizontal = 40.dp)
                    .onGloballyPositioned { bandLeft = it.positionInWindow().x },
            ) {
                top(
                    current,
                    if (current == null) {
                        Modifier
                    } else {
                        Modifier.layout { measurable, constraints ->
                            val panel = measurable.measure(constraints.copy(minWidth = 0))
                            val center = (centers[current] ?: 0f) - bandLeft
                            val x = (center - panel.width / 2f).roundToInt().coerceIn(0, (constraints.maxWidth - panel.width).coerceAtLeast(0))
                            layout(constraints.maxWidth, panel.height) { panel.place(x, 0) }
                        }
                    },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(start = 40.dp, end = 40.dp, top = 18.dp, bottom = bottom),
            horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                icon(
                    item,
                    Modifier.focusRequester(focus.getValue(item)).focusProperties {
                        if (item == items.first()) left = FocusRequester.Cancel
                        if (item == items.last()) right = FocusRequester.Cancel
                        down = FocusRequester.Cancel
                    }.onGloballyPositioned { centers[item] = it.positionInWindow().x + it.size.width / 2f },
                )
            }
        }
    }
}
