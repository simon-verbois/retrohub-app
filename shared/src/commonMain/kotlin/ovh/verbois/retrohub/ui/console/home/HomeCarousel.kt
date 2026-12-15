package ovh.verbois.retrohub.ui.console.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.core.formatPlayTime
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.library.DownloadState
import ovh.verbois.retrohub.library.Game
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.Badge
import ovh.verbois.retrohub.ui.components.EmptyCartridge
import ovh.verbois.retrohub.ui.components.GameArt
import ovh.verbois.retrohub.ui.components.PixelCard
import ovh.verbois.retrohub.ui.components.PixelChip
import ovh.verbois.retrohub.ui.components.PixelControl
import ovh.verbois.retrohub.ui.components.ProgressLine
import ovh.verbois.retrohub.ui.components.consoleFocus
import ovh.verbois.retrohub.ui.components.pixelFrame
import ovh.verbois.retrohub.ui.console.xmbHalo
import ovh.verbois.retrohub.ui.home.downloadState
import ovh.verbois.retrohub.ui.home.gameAction
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.icons.XmbIcons
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.theme.Palette
import kotlin.math.abs

/** The row of covers of the selected category: the selected one first, then three, with no text at all. */
@Composable
internal fun HomeColumnContent(
    controller: UiController,
    scene: HomeScene,
    geometry: HomeLayout,
    current: Boolean,
    active: Boolean,
    categoryLane: Boolean,
    gameFocus: FocusRequester,
    reduced: Boolean,
    changeGame: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val column = scene.column
    val cover = geometry.coverSize.dp
    Box(
        Modifier.fillMaxSize().then(if (current && column.games.isNotEmpty()) Modifier.testTag("home-games") else Modifier)
            .then(if (!current) Modifier.clearAndSetSemantics { } else Modifier)
            .pointerInput(column.key, active, geometry.smallSize) {
                if (!active) return@pointerInput
                var drag = 0f
                detectHorizontalDragGestures(onDragStart = { drag = 0f }) { change, delta ->
                    change.consume()
                    drag += delta
                    val threshold = (geometry.smallSize * 0.85f).dp.toPx()
                    while (abs(drag) >= threshold) {
                        val step = if (drag < 0) 1 else -1
                        changeGame(step)
                        drag += step * threshold
                    }
                }
            },
    ) {
        if (column.key == "catalogue") {
            // The Catalogue page is drawn by the home itself, under the categories.
        } else if (column.games.isEmpty()) {
            Row(
                Modifier.offset(x = geometry.rowStart.dp, y = geometry.rowTop.dp).height(cover),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                EmptyCartridge()
                Text(
                    stringResource(Res.string.console_home_no_recent),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            for (index in geometry.visibleIndices(scene.selectedIndex, column.games.size)) {
                val item = column.games[index]
                key(item.id) {
                    val chosen = index == scene.selectedIndex
                    val relative = index - scene.selectedIndex
                    val x by animateFloatAsState(geometry.center(relative), tween(if (reduced) 0 else HOME_MOVE_MS))
                    val scale by animateFloatAsState(if (chosen) 1f else HomeLayout.SMALL_RATIO, tween(if (reduced) 0 else HOME_MOVE_MS))
                    // The selected cover shows at once: going left, it comes from the hidden slot and must not fade in.
                    val opacity by animateFloatAsState(if (geometry.shown(relative)) 1f else 0f, tween(if (reduced || chosen) 0 else HOME_MOVE_MS))
                    val lit = chosen && current && active && !categoryLane
                    Box(
                        Modifier.offset(y = geometry.rowTop.dp).size(cover)
                            .graphicsLayer {
                                translationX = with(density) { (x - geometry.coverSize / 2).dp.toPx() }
                                // The smaller covers sit on the bottom line of the selected one.
                                translationY = with(density) { ((1f - scale) * geometry.coverSize / 2).dp.toPx() }
                                scaleX = scale
                                scaleY = scale
                                alpha = opacity
                            }
                            .then(if (current) Modifier.testTag("home-game-${item.id}") else Modifier)
                            .then(if (chosen && current) Modifier.focusRequester(gameFocus) else Modifier)
                            .then(
                                if (current) {
                                    Modifier.semantics {
                                        selected = chosen
                                        if (!chosen) contentDescription = item.title
                                    }
                                } else {
                                    Modifier
                                },
                            )
                            .focusProperties { canFocus = active && chosen && !categoryLane }
                            .consoleFocus(
                                RoundedCornerShape(0.dp),
                                {
                                    if (chosen) controller.activateHomeGame() else controller.selectHomeGame(item.id)
                                },
                                // The selected cover must take the focus at once: going left it comes from the hidden slot,
                                // still at zero opacity, and a disabled cover would drop the focus and eat the next press.
                                enabled = active && (chosen || opacity > 0f),
                                highlightFocus = false,
                                focusScale = 1f,
                                bringIntoView = false,
                                onLongClick = {
                                    controller.selectHomeGame(item.id)
                                    controller.gameMenu = true
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(cover).then(if (current) Modifier.testTag("home-cover-${item.id}") else Modifier).xmbHalo {
                                if (chosen) 0.9f else 0f
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            GameArt(
                                item.remote.coverUrl,
                                item.console,
                                item.title,
                                Modifier.requiredSize(if (chosen) cover else cover * 0.94f)
                                    .pixelFrame(
                                        PixelChip,
                                        if (lit) Color.White else Palette.Ink,
                                        width = if (lit) 4.dp else 3.dp,
                                        shadow = if (lit) 5.dp else 4.dp,
                                    ),
                                showTitleOnFallback = false,
                            )
                            if (lit) Box(Modifier.align(Alignment.TopEnd).size(10.dp).background(Palette.NeonCyan))
                        }
                    }
                }
            }
        }
    }
}

/** Everything about the selected game, in one frame at the right: what the covers no longer say. */
@Composable
internal fun HomePanel(controller: UiController, scene: HomeScene, geometry: HomeLayout, modifier: Modifier = Modifier) {
    val column = scene.column
    val game = column.games.getOrNull(scene.selectedIndex)
    if (column.key == "catalogue" || game == null) return
    // Same top and bottom as the selected cover; it only grows when the text needs more room.
    Column(
        modifier.heightIn(min = geometry.panelHeight.dp).pixelFrame(PixelCard, Palette.Ink, width = 3.dp, shadow = 5.dp)
            .background(Palette.Ink.copy(alpha = 0.82f)).padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag("home-panel"),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        GamePanel(controller, game, scene.selectedIndex, column.games.size)
    }
}

@Composable
private fun GamePanel(controller: UiController, game: Game, index: Int, count: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Badge(Consoles[game.console]?.shortName ?: game.console, Palette.NeonCyan)
            if (game.favorite) {
                Icon(
                    Lucide.HeartFilled,
                    stringResource(Res.string.home_favorite),
                    Modifier.size(16.dp).testTag("home-favorite-${game.id}"),
                    tint = Palette.Text,
                )
            }
        }
        Text(game.title, style = MaterialTheme.typography.titleLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
        val dash = Palette.TextDim.copy(alpha = 0.45f)
        Spacer(
            Modifier.fillMaxWidth().height(2.dp).drawBehind {
                drawLine(
                    dash,
                    Offset(0f, size.height / 2),
                    Offset(size.width, size.height / 2),
                    strokeWidth = size.height,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                )
            },
        )
        Column(Modifier.testTag("console-game-info"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            InfoRow(stringResource(Res.string.console_info_year).uppercase(), game.remote.year?.toString())
            InfoRow(
                stringResource(Res.string.console_info_playtime).uppercase(),
                game.remote.playedSeconds.takeIf { it > 0 }?.let { formatPlayTime(it) },
            )
            InfoRow(stringResource(Res.string.console_info_game).uppercase(), "${index + 1} / $count")
        }
    }
    val download = downloadState(controller, game)
    val action = gameAction(controller, game, download)
    // Plain status, not a button: the cover itself plays, downloads and opens the options.
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(Palette.NeonCyan))
            Text(
                if (controller.launching == game.id) stringResource(Res.string.home_launching) else action.label,
                style = MaterialTheme.typography.labelMedium,
                color = Palette.Text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (download is DownloadState.Running) ProgressLine(download.fraction, Modifier.fillMaxWidth())
    }
}

@Composable
private fun InfoRow(label: String, value: String?) {
    if (value == null) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim, maxLines = 1)
        Text(value, style = MaterialTheme.typography.bodySmall, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
