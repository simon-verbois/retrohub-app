package ovh.verbois.retrohub.ui.console.home

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.library.DownloadState
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.*
import ovh.verbois.retrohub.ui.console.kit.Hint
import ovh.verbois.retrohub.ui.console.kit.LocalHintInset
import ovh.verbois.retrohub.ui.console.kit.Pad
import ovh.verbois.retrohub.ui.console.kit.ProvideHints
import ovh.verbois.retrohub.ui.home.*
import ovh.verbois.retrohub.ui.icons.ConsoleIcons
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.icons.XmbIcons
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.theme.Palette
import kotlin.math.abs

internal const val HOME_MOVE_MS = 80
private const val PAGE_MOVE_MS = 260
internal data class HomeScene(val column: HomeColumn, val selectedIndex: Int)
private data class HomePresentation(
    val columnKey: String,
    val active: Boolean,
    val categoryLane: Boolean,
    val geometry: HomeLayout,
    val reducedMotion: Boolean,
)

/** One logical selection; only the bounded presentation around it is animated. */
@Composable
fun ConsoleHome(controller: UiController) {
    val model by controller.home.collectAsState()
    val settings by controller.container.settings.settings.collectAsState()
    val selection = controller.homeSelection(model)
    val column = selection.column
    val game = selection.game
    val reduced = settings.reduceMotion || controller.container.platform.reducedMotion
    val tree = LocalNavigationFocus.current
    val haptics = LocalHaptics.current
    val inputMode = LocalInputModeManager.current.inputMode
    val active = LocalScreenActive.current && !controller.gameMenu
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val categoryFocus = remember { FocusRequester() }
    val gameFocus = remember { FocusRequester() }
    val categoryLane = controller.homeCategoryLane
    var ownsFocus by remember { mutableStateOf(false) }
    val pageFocus = remember { FocusRequester() }
    val catalogue = column.key == "catalogue"
    val pageOpen = catalogue && controller.homeCataloguePage
    val selectedFocus = when {
        pageOpen -> pageFocus
        catalogue || categoryLane || game == null -> categoryFocus
        else -> gameFocus
    }
    SideEffect {
        tree.content = selectedFocus
        if (model !== HomeLibrary.Empty && model === controller.home.value) {
            if (controller.homeColumn != column.key && (model.games.isNotEmpty() || controller.homeColumn != null)) controller.homeColumn = column.key
            if (controller.homeGame != game?.id) controller.homeGame = game?.id
        }
    }
    val openLabel = stringResource(Res.string.components_open)
    val primary = when {
        pageOpen -> Hint(Pad.A, openLabel)

        catalogue -> Hint(Pad.A, openLabel) { controller.homeCataloguePage = true }

        // A only promises what it can do: no hint for a game that cannot be played or downloaded yet.
        game != null && game.supported && (game.downloaded || game.remote.rom != null) && downloadState(controller, game) !is DownloadState.Running ->
            Hint(Pad.A, gameAction(controller, game, downloadState(controller, game)).label) { controller.activateHomeGame() }

        else -> null
    }
    ProvideHints(
        *listOfNotNull(
            primary,
            Hint(Pad.START, stringResource(Res.string.console_hint_options)) { controller.gameMenu = true }.takeIf { game != null && !catalogue },
            Hint(Pad.B, stringResource(Res.string.components_back)) { controller.homeCataloguePage = false }.takeIf { pageOpen },
            Hint(Pad.Y, stringResource(Res.string.components_search)) { controller.search() },
            Hint(Pad.GUIDE, stringResource(Res.string.console_hint_menu)) { controller.menuOpen = true },
        ).toTypedArray(),
    )
    LaunchedEffect(column.key, game?.id, categoryLane, pageOpen, active, inputMode, windowFocused) {
        if ((ownsFocus || inputMode == InputMode.Keyboard) && active && windowFocused && !controller.searching && !controller.menuOpen &&
            controller.nav.contentRoute == Route.Home
        ) {
            runCatching { selectedFocus.requestFocus() }
        }
    }
    // Left and Right in the category row stay in that row, whatever the new category holds.
    val changeColumn = { step: Int ->
        val lane = controller.homeCategoryLane
        controller.cycleHomeColumn(step)
        controller.homeCategoryLane = lane
    }
    val changeGame = { step: Int ->
        controller.homeCategoryLane = false
        controller.moveHomeGame(step)
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().testTag("home-content").clipToBounds().onFocusChanged { ownsFocus = it.hasFocus }
            .focusProperties { onEnter = { runCatching { selectedFocus.requestFocus() } } }.focusGroup().progressiveNavigation()
            .onPreviewKeyEvent { event ->
                if (!active) return@onPreviewKeyEvent false
                // The Catalogue page owns its keys: its cards and tiles move the focus themselves.
                if (pageOpen) return@onPreviewKeyEvent false
                val current = controller.homeSelection()
                if (event.key in ConfirmKeys) {
                    if (event.type == KeyEventType.KeyUp) {
                        haptics()
                        when {
                            current.column.key == "catalogue" -> controller.homeCataloguePage = true
                            controller.homeCategoryLane -> controller.homeCategoryLane = false
                            else -> controller.activateHomeGame()
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (event.key == Key.ButtonX) {
                    if (event.type == KeyEventType.KeyUp && current.game != null) {
                        haptics()
                        controller.gameMenu = true
                    }
                    return@onPreviewKeyEvent true
                }
                if (event.key !in setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        // Two horizontal rows: Up and Down switch between them, Left and Right move inside.
                        Key.DirectionLeft, Key.DirectionRight -> {
                            val step = if (event.key == Key.DirectionLeft) -1 else 1
                            if (current.game == null || controller.homeCategoryLane) changeColumn(step) else changeGame(step)
                        }

                        Key.DirectionDown -> if (current.column.key == "catalogue") {
                            controller.homeCataloguePage = true
                        } else if (controller.homeCategoryLane && current.game != null) {
                            controller.homeCategoryLane = false
                        }

                        // The category row is the top: no header above it.
                        Key.DirectionUp -> if (!controller.homeCategoryLane && current.game != null) {
                            controller.homeCategoryLane = true
                        }
                    }
                }
                true
            },
    ) {
        val density = LocalDensity.current
        // The bottom strip belongs to the hint bubbles: the home lays out above it, and the Catalogue scrolls behind it.
        val hintInset = LocalHintInset.current
        // The home spans the whole screen: the rows run under the camera cutout, while the text and the panel stay clear of it.
        val direction = LocalLayoutDirection.current
        val safe = WindowInsets.safeDrawing
        val startInset = HomeLayout.MARGIN + with(density) { safe.getLeft(density, direction).toDp().value }
        val endInset = HomeLayout.MARGIN + with(density) { safe.getRight(density, direction).toDp().value }
        val titleStyle = MaterialTheme.typography.labelLarge
        val measurer = rememberTextMeasurer()
        val geometry = remember(maxWidth, maxHeight, hintInset, titleStyle, density, startInset, endInset) {
            val titleHeight = with(density) { measurer.measure("Mg", titleStyle, maxLines = 1).size.height.toDp().value }
            HomeLayout.fit(maxWidth.value, (maxHeight - hintInset).value, titleHeight, startInset, endInset)
        }
        val categoryPosition = animateFloatAsState(selection.categoryIndex.toFloat(), tween(if (reduced) 0 else HOME_MOVE_MS))
        // 0 = categories in place, 1 = Catalogue page open and the categories compact in the header.
        val open = animateFloatAsState(if (pageOpen) 1f else 0f, tween(if (reduced) 0 else PAGE_MOVE_MS))
        val scene = HomeScene(column, selection.gameIndex)
        // AnimatedContent retains outgoing content lambdas. Read live presentation through State.
        val presentation =
            rememberUpdatedState(HomePresentation(column.key, active, categoryLane, geometry, reduced))
        AnimatedContent(
            targetState = scene,
            modifier = Modifier.fillMaxSize(),
            contentKey = { it.column.key },
            transitionSpec = {
                val direction = if ((model.columnIndices[targetState.column.key] ?: 0) >= (model.columnIndices[initialState.column.key] ?: 0)) 1 else -1
                (fadeIn(tween(if (reduced) 0 else HOME_MOVE_MS)) + slideInHorizontally(tween(if (reduced) 0 else HOME_MOVE_MS)) { it / 14 * direction })
                    .togetherWith(
                        fadeOut(tween(if (reduced) 0 else 60)) + slideOutHorizontally(tween(if (reduced) 0 else HOME_MOVE_MS)) {
                            -it / 18 * direction
                        },
                    )
                    .using(SizeTransform(clip = false))
            },
            label = "home-column",
        ) { displayed ->
            val live = presentation.value
            val current = displayed.column.key == live.columnKey
            HomeColumnContent(
                controller = controller,
                scene = displayed,
                geometry = live.geometry,
                current = current,
                active = live.active && current,
                categoryLane = live.categoryLane,
                gameFocus = gameFocus,
                reduced = live.reducedMotion,
                changeGame = changeGame,
            )
        }
        // The panel shares the selected cover's top and bottom.
        Box(
            Modifier.width(geometry.panelWidth.dp).layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    // With very large text the panel rises instead of leaving the screen.
                    val top = minOf(geometry.panelTop.dp.roundToPx(), constraints.maxHeight - hintInset.roundToPx() - placeable.height).coerceAtLeast(0)
                    placeable.place(geometry.panelStart.dp.roundToPx(), top)
                }
            },
        ) {
            HomePanel(controller, scene, geometry, Modifier.fillMaxWidth())
        }
        // The section title: what the row below is.
        if (!catalogue) {
            Row(
                Modifier.offset(x = geometry.inset.dp, y = geometry.titleTop.dp).height(geometry.titleHeight.dp).testTag("home-title"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(column.label.uppercase(), style = titleStyle, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (column.games.isNotEmpty()) {
                    Text(
                        "· " + pluralStringResource(Res.plurals.home_games_count, column.games.size, column.games.size).uppercase(),
                        style = titleStyle,
                        color = Palette.TextDim,
                        maxLines = 1,
                    )
                }
            }
        }
        AnimatedVisibility(catalogue, enter = fadeIn(tween(if (reduced) 0 else 120)), exit = fadeOut(tween(if (reduced) 0 else 90))) {
            HomeCataloguePage(controller, geometry, open, pageOpen, pageFocus)
        }
        Box(
            Modifier.fillMaxWidth().height(geometry.categoryHeight.dp).offset(y = (geometry.categoryCenter - geometry.categoryHeight / 2).dp)
                .testTag("home-categories").pointerInput(model.columns, active, pageOpen, geometry.categoryPitch) {
                    if (!active || pageOpen) return@pointerInput
                    var drag = 0f
                    detectHorizontalDragGestures(onDragStart = { drag = 0f }) { change, delta ->
                        change.consume()
                        drag += delta
                        val threshold = (geometry.categoryPitch * 0.54f).dp.toPx()
                        while (abs(drag) >= threshold) {
                            val step = if (drag < 0) 1 else -1
                            changeColumn(step)
                            drag += step * threshold
                        }
                    }
                },
        ) {
            for ((index, item) in model.columns.withIndex()) {
                key(item.key) {
                    val chosen = item.key == column.key
                    val itemLabel = item.label
                    // White means focus. Once the focus is down in the covers, the chosen console keeps a cyan frame instead.
                    val focusedChip = chosen && (catalogue || categoryLane || game == null)
                    val scale = animateFloatAsState(if (chosen) HomeLayout.SELECTED_BOX_RATIO else 1f, tween(if (reduced) 0 else HOME_MOVE_MS))
                    Box(
                        Modifier.offset {
                            IntOffset(
                                (geometry.categoryCenterX(index, categoryPosition.value, open.value).dp - geometry.selectedBoxSize.dp / 2).roundToPx(),
                                (geometry.categoryCenterY(open.value) - geometry.categoryCenter).dp.roundToPx(),
                            )
                        }
                            .size(geometry.selectedBoxSize.dp)
                            .testTag("home-category-${item.key}")
                            .then(if (chosen) Modifier.focusRequester(categoryFocus) else Modifier)
                            .semantics {
                                selected = chosen
                                contentDescription = itemLabel
                            }
                            .focusProperties { canFocus = active && chosen && !pageOpen && (catalogue || categoryLane || game == null) }
                            .consoleFocus(RoundedCornerShape(0.dp), {
                                if (!chosen) controller.selectHomeColumn(item.key)
                                if (item.key == "catalogue") controller.homeCataloguePage = true else controller.homeCategoryLane = false
                            }, enabled = active && !pageOpen, highlightFocus = false, focusScale = 1f, bringIntoView = false),
                        contentAlignment = Alignment.Center,
                    ) {
                        val icon = when {
                            item.console != null -> ConsoleIcons.forConsole(item.console)
                            item.key == "favorites" -> Lucide.HeartFilled
                            item.key == "recent" -> Lucide.History
                            else -> XmbIcons.Catalogue
                        }
                        Box(
                            Modifier.size(geometry.categoryBoxSize.dp)
                                .graphicsLayer {
                                    val size = scale.value * geometry.chipScale(open.value)
                                    scaleX = size
                                    scaleY = size
                                    // The chips rise with the page and fade out on the way: the Catalogue page has no use for them.
                                    alpha = (1f - open.value * 1.6f).coerceIn(0f, 1f)
                                }
                                .pixelFrame(
                                    PixelChip,
                                    when {
                                        focusedChip -> Color.White
                                        chosen -> Palette.NeonCyan
                                        else -> Color.White.copy(alpha = 0.18f)
                                    },
                                    shadow = if (chosen && categoryLane) 3.dp else 0.dp,
                                )
                                .background(if (focusedChip) Color.White else Palette.Ink.copy(alpha = if (chosen) 0.55f else 0.35f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                icon,
                                null,
                                Modifier.size(geometry.categoryIconSize.dp),
                                tint = if (focusedChip) {
                                    Palette.Ink
                                } else if (chosen) {
                                    Color.White
                                } else {
                                    Palette.TextDim
                                },
                            )
                        }
                        if (chosen) {
                            Box(
                                Modifier.align(Alignment.TopEnd).size(8.dp).graphicsLayer { alpha = (1f - open.value * 1.6f).coerceIn(0f, 1f) }
                                    .background(Palette.NeonCyan),
                            )
                        }
                    }
                }
            }
        }
    }
}
