package ovh.verbois.retrohub.ui.components

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import ovh.verbois.retrohub.emulation.SkyMode
import ovh.verbois.retrohub.ui.sky.PixelSky
import ovh.verbois.retrohub.ui.sky.rememberSkyFrame
import ovh.verbois.retrohub.ui.theme.Palette

/** The sky moves in whole pixels, eight times a second, and yields to navigation. */
private const val FRAME_MS = 1000L / 8

/**
 * The background of every screen: a pixel sky that follows the real sun and moon of the device's time zone
 * (or a fixed day or night). [animated] false keeps the same sky, still.
 */
@Composable
fun AnimatedBackground(animated: Boolean, modifier: Modifier = Modifier, skyMode: SkyMode = SkyMode.AUTO, paused: Boolean = false) {
    val frame = rememberSkyFrame(skyMode)
    var time by remember { mutableFloatStateOf(6f) }
    val moving = animated && !paused
    LaunchedEffect(moving) {
        if (!moving) return@LaunchedEffect
        // Animation « infinie » au sens de Compose : elle ne bloque ni l’inactivité ni les tests.
        val initial = time
        val start = withInfiniteAnimationFrameMillis { it }
        var last = start - FRAME_MS
        while (true) {
            withInfiniteAnimationFrameMillis { now ->
                if (now - last >= FRAME_MS) {
                    last = now
                    time = initial + (now - start) / 1000f
                }
            }
        }
    }
    PixelSky(frame, Palette.scheme.dark, { time }, modifier)
}
