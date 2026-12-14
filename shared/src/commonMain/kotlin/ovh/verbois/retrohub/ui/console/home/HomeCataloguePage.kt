package ovh.verbois.retrohub.ui.console.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.library.DownloadState
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.catalogue.CatalogueFilters
import ovh.verbois.retrohub.ui.catalogue.CataloguePrefetch
import ovh.verbois.retrohub.ui.catalogue.rememberCatalogueFeed
import ovh.verbois.retrohub.ui.components.EmptyState
import ovh.verbois.retrohub.ui.components.LocalScreenActive
import ovh.verbois.retrohub.ui.components.PixelCard
import ovh.verbois.retrohub.ui.components.artworkResource
import ovh.verbois.retrohub.ui.components.consoleFocus
import ovh.verbois.retrohub.ui.components.gridNavigation
import ovh.verbois.retrohub.ui.components.pixelFrame
import ovh.verbois.retrohub.ui.components.progressiveNavigation
import ovh.verbois.retrohub.ui.console.kit.ConsoleButton
import ovh.verbois.retrohub.ui.console.kit.GameTile
import ovh.verbois.retrohub.ui.console.kit.LocalHintInset
import ovh.verbois.retrohub.ui.console.kit.PlaceholderTile
import ovh.verbois.retrohub.ui.console.kit.STORE_COLUMNS
import ovh.verbois.retrohub.ui.console.kit.appearOnce
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.theme.Palette

private const val COLUMNS = STORE_COLUMNS

/** How long the Catalogue chip must rest before its games are fetched. */
private const val PREFETCH_MS = 200L

/** Height of the soft edge under which the scrolled page slides below the header. */
private val TOP_FADE = 36.dp

/** How long a console card must rest before its first page is fetched. */
private const val CARD_REST_MS = 350L

/** Grid items before the first game tile: the two section titles and the row of console cards. */
private const val HEADER_ITEMS = 3

/**
 * The Catalogue page that opens under the categories, like a PS5 hub: "Browse by console" as a row of
 * cards, then "All games" as a grid. Closed it only previews the row of cards.
 */
@Composable
internal fun HomeCataloguePage(controller: UiController, geometry: HomeLayout, open: State<Float>, pageOpen: Boolean, entryFocus: FocusRequester) {
    val container = controller.container
    val online by container.platform.online.collectAsState()
    val library by container.library.games.collectAsState()
    val downloads by container.downloads.states.collectAsState()
    val byId = remember(library) { library.associateBy { it.id } }
    var reload by remember { mutableIntStateOf(0) }
    val filters = remember { CatalogueFilters() }
    // The server is asked once the player rests on the Catalogue (not while passing over it), so the games are
    // already there when the page opens.
    var wanted by remember { mutableStateOf(false) }
    if (pageOpen) wanted = true
    LaunchedEffect(Unit) {
        delay(PREFETCH_MS)
        wanted = true
    }
    // A screen opened over the home takes the focus: the page behind must not keep it.
    val focusable = pageOpen && LocalScreenActive.current
    val feed = rememberCatalogueFeed(container, filters, online && wanted, reload)
    val gridShown by remember { derivedStateOf { open.value > 0.01f } }
    var lastCard by remember { mutableIntStateOf(0) }
    // Where the focus was: a console card, or a game of the grid. A screen opened over the page gives the focus
    // back to exactly that place, whichever of the two it was.
    var lastTile by remember { mutableStateOf<String?>(null) }
    var inGrid by remember { mutableStateOf(false) }
    val cardFocus = remember { FocusRequester() }
    val cards = remember { Consoles.all.map { it.id } }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val tiles = feed.items
    val navigation = gridNavigation(grid, tiles.size, COLUMNS, HEADER_ITEMS, stickyRow = true)
    // The page runs behind the hint bubbles, as every console page does: its last row scrolls clear of them.
    val hintInset = LocalHintInset.current
    val seen = remember { HashSet<String>() }
    LaunchedEffect(grid, tiles.size) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect {
            if (it - HEADER_ITEMS >= tiles.size - COLUMNS * 4) feed.more()
        }
    }
    // Resting on a console card fetches its games, so its catalogue opens already filled.
    LaunchedEffect(lastCard, pageOpen) {
        if (pageOpen) {
            delay(CARD_REST_MS)
            CataloguePrefetch.warm(container, CatalogueFilters(console = cards[lastCard]))
        }
    }
    LaunchedEffect(pageOpen) {
        if (!pageOpen) {
            grid.scrollToItem(0)
            inGrid = false
            lastTile = null
        }
    }
    Box(
        Modifier.fillMaxSize().testTag("home-catalogue-page")
            // It follows the header while it opens: read the progress in the layout phase only.
            .layout { measurable, constraints ->
                val top = geometry.pageTop(open.value).dp.roundToPx()
                val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = (constraints.maxHeight - top).coerceAtLeast(0)))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, top) }
            }
            .graphicsLayer { alpha = 0.55f + 0.45f * open.value },
    ) {
        LazyVerticalGrid(
            GridCells.Fixed(COLUMNS),
            Modifier.fillMaxSize().fadeTopWhenScrolled(grid, TOP_FADE).testTag("home-catalogue-grid").progressiveNavigation(),
            state = grid,
            userScrollEnabled = pageOpen,
            contentPadding = PaddingValues(start = geometry.inset.dp, end = geometry.endInset.dp, bottom = 16.dp + hintInset),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionTitle(stringResource(Res.string.console_home_browse).uppercase(), null)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(
                    // The row runs from edge to edge of the screen, past the page margins: the cards scroll under the
                    // cutout and the focused one, which grows by 10%, is never cut. The margins come back as padding.
                    Modifier.bleed(geometry.inset.dp, geometry.endInset.dp)
                        .testTag("home-catalogue-cards").progressiveNavigation(),
                    contentPadding = PaddingValues(start = geometry.inset.dp + 6.dp, end = geometry.endInset.dp + 6.dp, top = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    itemsIndexed(cards) { index, id ->
                        ConsoleCard(
                            id,
                            Modifier.then(if (index == lastCard) Modifier.focusRequester(cardFocus) else Modifier)
                                .then(if (index == lastCard && !inGrid) Modifier.focusRequester(entryFocus) else Modifier)
                                .testTag("home-catalogue-console-$id")
                                .focusProperties { canFocus = focusable }
                                .onPreviewKeyEvent { event ->
                                    // Up from the row of cards goes back to the categories.
                                    if (event.key == Key.DirectionUp && pageOpen) {
                                        if (event.type == KeyEventType.KeyDown) controller.homeCataloguePage = false
                                        true
                                    } else {
                                        false
                                    }
                                },
                            enabled = pageOpen,
                            onFocus = {
                                // While a screen opens over the page its cards stop being focusable one after the other and the
                                // focus slides along them: only a focus given while the home is showing counts. The route is read
                                // live because the lambdas of the cards still to be updated are stale.
                                if (it && controller.nav.contentRoute == Route.Home) {
                                    lastCard = index
                                    inGrid = false
                                }
                            },
                        ) {
                            controller.nav.go(Route.CatalogueConsole(id))
                        }
                    }
                }
            }
            if (gridShown) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.graphicsLayer { alpha = open.value }) {
                        SectionTitle(
                            stringResource(Res.string.console_home_all_games).uppercase(),
                            if (feed.loaded && feed.total > 0) groupThousands(feed.total) else null,
                        )
                    }
                }
                itemsIndexed(tiles, key = { _, tile -> tile.id }) { index, tile ->
                    val known = byId[tile.id]
                    val running = downloads[known?.playGameId] as? DownloadState.Running
                    GameTile(
                        tile.title,
                        tile.console,
                        tile.coverUrl,
                        { controller.nav.go(Route.CatalogueGame(tile.id)) },
                        navigation(index)
                            // Only the first screenful rises in; what the scroll brings later is already in place.
                            .let { if (index < COLUMNS * 3) it.appearOnce(seen, tile.id, delayMillis = (index % COLUMNS) * 30) else it }
                            .graphicsLayer {
                                alpha = open.value
                                translationY = (1f - open.value) * 48.dp.toPx()
                            }
                            .then(if (inGrid && tile.id == lastTile) Modifier.focusRequester(entryFocus) else Modifier)
                            .testTag("home-catalogue-game-${tile.id}")
                            .focusProperties { canFocus = focusable }
                            .onPreviewKeyEvent { event ->
                                // Up from the first row: the row of cards, as on a PS5 hub. It is scrolled out of the
                                // grid, so bring it back before giving it the focus.
                                if (index < COLUMNS && event.key == Key.DirectionUp) {
                                    if (event.type == KeyEventType.KeyDown) {
                                        scope.launch {
                                            grid.scrollToItem(0)
                                            runCatching { cardFocus.requestFocus() }
                                        }
                                    }
                                    true
                                } else {
                                    false
                                }
                            },
                        subtitle = Consoles.name(tile.console),
                        // Coming down from the console cards, or back up to the first row, the grid locks on its title:
                        // "All games" at the top, the covers rows aligned under it, like a finger swipe would leave it.
                        // Below the first row the selection keeps its screen row and the games scroll under it, as in the Catalogue.
                        onFocus = { gained ->
                            if (gained && controller.nav.contentRoute == Route.Home) {
                                lastTile = tile.id
                                inGrid = true
                            }
                            val locked = grid.firstVisibleItemIndex == HEADER_ITEMS - 1 && grid.firstVisibleItemScrollOffset == 0
                            if (gained && index < COLUMNS && !locked && grid.firstVisibleItemIndex <= HEADER_ITEMS) {
                                scope.launch { grid.animateScrollToItem(HEADER_ITEMS - 1) }
                            }
                        },
                        onDevice = known?.downloaded == true,
                        favorite = known?.favorite == true,
                        progress = running?.fraction,
                        bringIntoView = false,
                    )
                }
                // The next page is already on its way: empty covers hold its place, so nothing pops in at the end.
                if (online && feed.error == null && tiles.isNotEmpty() && tiles.size < feed.total) {
                    items(COLUMNS, key = { "placeholder-$it" }) { PlaceholderTile(Modifier.graphicsLayer { alpha = open.value }) }
                }
                when {
                    !online -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            EmptyState(stringResource(Res.string.console_catalogue_offline), color = Palette.TextDim)
                        }
                    }

                    feed.error != null && tiles.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            Modifier.fillMaxWidth().padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(feed.error.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                            ConsoleButton(stringResource(Res.string.components_retry), { reload++ }, icon = Lucide.RefreshCw)
                        }
                    }

                    !feed.loaded -> items(COLUMNS * 2, key = { "loading-$it" }) { PlaceholderTile(Modifier.graphicsLayer { alpha = open.value }) }

                    tiles.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            EmptyState(stringResource(Res.string.console_catalogue_none_server), color = Palette.TextDim)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, trailing: String?) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = Palette.Text, maxLines = 1)
        if (trailing != null) Text("· $trailing", style = MaterialTheme.typography.labelLarge, color = Palette.TextDim, maxLines = 1)
    }
}

/** A card of the "Browse by console" row. */
@Composable
private fun ConsoleCard(console: String, modifier: Modifier, enabled: Boolean, onFocus: (Boolean) -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val name = Consoles.name(console)
    // The row scrolls to the focused card plus the room its 10% growth takes, so the first and last cards show whole.
    val intoView = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val room = with(LocalDensity.current) { 24.dp.toPx() }
    LaunchedEffect(focused, size) {
        if (focused && size != IntSize.Zero) intoView.bringIntoView(Rect(-room, 0f, size.width + room, size.height.toFloat()))
    }
    Box(
        modifier.size(width = 170.dp, height = 104.dp).semantics { contentDescription = name }
            .onSizeChanged { size = it }
            .bringIntoViewRequester(intoView)
            .consoleFocus(
                PixelCard,
                onClick,
                enabled = enabled,
                focusScale = 1.1f,
                highlightFocus = false,
                bringIntoView = false,
                onFocus = {
                    focused = it
                    onFocus(it)
                },
            )
            .pixelFrame(PixelCard, if (focused) Color.White else Palette.Ink, width = if (focused) 4.dp else 3.dp, shadow = if (focused) 5.dp else 3.dp)
            .background(Palette.Ink),
    ) {
        Image(painterResource(artworkResource(console)), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Palette.Ink.copy(alpha = 0.92f))))
                .padding(start = 10.dp, end = 10.dp, top = 18.dp, bottom = 7.dp),
        ) {
            Text(name, style = MaterialTheme.typography.labelMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** 21690 → "21 690" (non-breaking spaces). */
private fun groupThousands(value: Int): String = value.toString().reversed().chunked(3).joinToString("\u00A0").reversed()

/** Widens a child past the horizontal padding of its parent, so it reaches the screen edges. */
private fun Modifier.bleed(start: Dp, end: Dp): Modifier = layout { measurable, constraints ->
    val before = start.roundToPx()
    val after = end.roundToPx()
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth + before + after else constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-before, 0) }
}

/**
 * What scrolls past the top edge fades out smoothly instead of being cut by a hard line. At rest the page
 * is untouched; the fade grows with the first pixels of scroll.
 */
private fun Modifier.fadeTopWhenScrolled(state: LazyGridState, height: Dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val fade = height.toPx()
        val scrolled = if (state.firstVisibleItemIndex > 0) fade else state.firstVisibleItemScrollOffset.toFloat()
        val strength = (scrolled / fade).coerceIn(0f, 1f)
        if (strength > 0f) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - strength), Color.Black), startY = 0f, endY = fade),
                size = Size(size.width, fade),
                blendMode = BlendMode.DstIn,
            )
        }
    }
