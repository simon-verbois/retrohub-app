package ovh.verbois.retrohub.ui.console.kit

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.components.GameArt
import ovh.verbois.retrohub.ui.components.LocalReducedMotion
import ovh.verbois.retrohub.ui.components.PixelCard
import ovh.verbois.retrohub.ui.components.ProgressLine
import ovh.verbois.retrohub.ui.components.consoleFocus
import ovh.verbois.retrohub.ui.components.pixelFrame
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.theme.Palette

private val TileShape = PixelCard

/**
 * A game tile of a console grid, like the PS5 library, with its name over the bottom of the cover. With the focus
 * the cover grows, brightens and casts a shadow; at rest the cover is slightly dimmed.
 */
@Composable
fun GameTile(
    title: String,
    console: String,
    coverUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onDevice: Boolean = false,
    favorite: Boolean = false,
    progress: Float? = null,
    onLongClick: (() -> Unit)? = null,
    onFocus: (Boolean) -> Unit = {},
    /** A grid that scrolls the selection itself (the PS5 way) turns this off. */
    bringIntoView: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val shown = focused && keyboard
    val reduced = LocalReducedMotion.current
    val light by animateFloatAsState(if (shown || !keyboard) 1f else 0.8f, if (reduced) snap() else tween(120), label = "tile-light")
    val onDeviceLabel = stringResource(Res.string.console_on_device)
    Column(
        modifier.semantics(mergeDescendants = true) {
            contentDescription = listOfNotNull(title, subtitle, onDeviceLabel.takeIf { onDevice }).joinToString(", ")
        }.consoleFocus(
            TileShape,
            onClick,
            focusScale = 1.07f,
            highlightFocus = false,
            bringIntoView = bringIntoView,
            onLongClick = onLongClick,
            onFocus = {
                focused = it
                onFocus(it)
            },
        ),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f)
                .pixelFrame(TileShape, if (shown) Color.White else Palette.Ink, width = if (shown) 4.dp else 3.dp, shadow = if (shown) 5.dp else 3.dp),
        ) {
            GameArt(
                coverUrl,
                console,
                title,
                Modifier.matchParentSize().graphicsLayer { alpha = light },
                showTitleOnFallback = false,
            )
            if (onDevice || favorite) {
                Box(Modifier.align(Alignment.TopEnd).padding(6.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).background(if (onDevice) ConsoleColors.Selected else Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (onDevice) Lucide.Check else Lucide.HeartFilled,
                            if (onDevice) onDeviceLabel else stringResource(Res.string.home_favorite),
                            Modifier.size(14.dp),
                            tint = if (onDevice) ConsoleColors.OnSelected else Color.White,
                        )
                    }
                }
            }
            if (progress != null) ProgressLine(progress, Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp))
            // Every game shows its name over the bottom of its cover, with the controller as with touch.
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))))
                    .padding(start = 10.dp, end = 10.dp, top = 22.dp, bottom = 8.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start,
                )
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f), maxLines = 1)
                }
            }
        }
    }
}

/** An empty cover that breathes while its games are being fetched, so a page never appears out of nothing. */
@Composable
fun PlaceholderTile(modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "placeholder")
    val alpha by pulse.animateFloat(
        0.35f,
        0.6f,
        androidx.compose.animation.core.infiniteRepeatable(tween(900), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "placeholder-alpha",
    )
    Box(
        modifier.fillMaxWidth().aspectRatio(1f).pixelFrame(TileShape, Palette.Ink.copy(alpha = 0.5f), shadow = 0.dp)
            .background(Palette.Ink.copy(alpha = if (reduced) 0.45f else alpha)),
    )
}

/** Covers across the width of every store grid (catalogue page, console pages, search): fewer, so they stay readable. */
const val STORE_COLUMNS = 5

/**
 * A tile rises and fades in the first time it appears; one that comes back into view after a scroll, or
 * that was already seen, stays still. [seen] holds the ids already shown by the grid.
 */
@Composable
fun Modifier.appearOnce(seen: MutableSet<String>, key: String, delayMillis: Int = 0): Modifier {
    val reduced = LocalReducedMotion.current
    val fresh = remember { !reduced && seen.add(key) }
    val progress = remember { androidx.compose.animation.core.Animatable(if (fresh) 0f else 1f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (fresh) progress.animateTo(1f, tween(260, delayMillis, androidx.compose.animation.core.FastOutSlowInEasing))
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 32.dp.toPx()
    }
}
