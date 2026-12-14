package ovh.verbois.retrohub.ui.console.catalogue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.api.ApiJson
import ovh.verbois.retrohub.api.CatalogueSource
import ovh.verbois.retrohub.api.ServerJob
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.library.DownloadState
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.catalogue.CatalogueFilters
import ovh.verbois.retrohub.ui.catalogue.rememberCatalogueFeed
import ovh.verbois.retrohub.ui.components.EmptyState
import ovh.verbois.retrohub.ui.components.LocalScreenActive
import ovh.verbois.retrohub.ui.components.gridNavigation
import ovh.verbois.retrohub.ui.components.progressiveNavigation
import ovh.verbois.retrohub.ui.console.kit.ConsoleButton
import ovh.verbois.retrohub.ui.console.kit.ConsolePage
import ovh.verbois.retrohub.ui.console.kit.ConsoleSideSheet
import ovh.verbois.retrohub.ui.console.kit.ConsoleTextField
import ovh.verbois.retrohub.ui.console.kit.GameTile
import ovh.verbois.retrohub.ui.console.kit.Hint
import ovh.verbois.retrohub.ui.console.kit.LocalCurrentTab
import ovh.verbois.retrohub.ui.console.kit.LocalHintInset
import ovh.verbois.retrohub.ui.console.kit.OptionHeading
import ovh.verbois.retrohub.ui.console.kit.OptionRow
import ovh.verbois.retrohub.ui.console.kit.Pad
import ovh.verbois.retrohub.ui.console.kit.PageInset
import ovh.verbois.retrohub.ui.console.kit.PlaceholderTile
import ovh.verbois.retrohub.ui.console.kit.ProvideHints
import ovh.verbois.retrohub.ui.console.kit.RestoreFocus
import ovh.verbois.retrohub.ui.console.kit.STORE_COLUMNS
import ovh.verbois.retrohub.ui.console.kit.appearOnce
import ovh.verbois.retrohub.ui.console.kit.dim
import ovh.verbois.retrohub.ui.console.kit.rememberFocusMemory
import ovh.verbois.retrohub.ui.console.kit.remembered
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.Route

private enum class CatalogueTab(private val labelRes: StringResource) {
    ALL(Res.string.console_catalogue_tab_all),
    SERVER(Res.string.console_catalogue_tab_server),
    DEVICE(Res.string.console_catalogue_tab_device),
    ;

    /** The tab title in the current language. */
    val label: String
        @Composable get() = stringResource(labelRes)
}

/** One tile, whatever its source (server catalogue or games on this device). */
private data class Tile(val id: String, val title: String, val console: String, val coverUrl: String?, val onDevice: Boolean, val favorite: Boolean)

private val FiltersSaver = Saver<CatalogueFilters, String>(
    { ApiJson.encodeToString(CatalogueFilters.serializer(), it) },
    { runCatching { ApiJson.decodeFromString(CatalogueFilters.serializer(), it) }.getOrNull() },
)

/** The landscape catalogue: a full-screen PS5-like library with LB/RB tabs (general store only), an endless grid and an options panel. */
@Composable
fun ConsoleCatalogue(controller: UiController, console: String? = null) {
    val container = controller.container
    val online by container.platform.online.collectAsState()
    val library by container.library.games.collectAsState()
    val downloads by container.downloads.states.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var filters by rememberSaveable(stateSaver = FiltersSaver) {
        mutableStateOf(CatalogueFilters(console = console.orEmpty()))
    }
    var sheet by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    // Y opens the panel on its search field, Start on its filters.
    var searchFirst by remember { mutableStateOf(false) }
    // Y on the store page of the home lands here with the search field ready.
    LaunchedEffect(Unit) {
        if (controller.catalogueSearch) {
            controller.catalogueSearch = false
            searchFirst = true
            sheet = true
        }
    }
    var jobs by remember { mutableStateOf<List<ServerJob>>(emptyList()) }
    var sources by remember { mutableStateOf<List<CatalogueSource>>(emptyList()) }
    var consoles by remember { mutableStateOf(Consoles.all.map { it.id to it.name }) }
    // A console page lists that console's whole catalogue: the three tabs only exist on the general store.
    val tabbed = console == null
    val current = CatalogueTab.entries[if (tabbed) tab else 0]
    val serverFilters = filters.copy(installed = if (current == CatalogueTab.SERVER) true else filters.installed)
    // The pages the player scrolled through are kept with the screen: back from a game, they all come back.
    var pages by rememberSaveable { mutableIntStateOf(1) }
    val feed = rememberCatalogueFeed(container, serverFilters, online && current != CatalogueTab.DEVICE, refresh, restorePages = pages)
    LaunchedEffect(feed.pagesLoaded, feed.loaded) { if (feed.loaded) pages = feed.pagesLoaded.coerceAtLeast(1) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val memory = rememberFocusMemory()
    val searchFocus = remember { FocusRequester() }
    val sheetFocus = remember { FocusRequester() }
    val active = LocalScreenActive.current
    // The library already knows which catalogue games are on this device: refresh it when the server installs one.
    LaunchedEffect(online, lifecycle) {
        if (!online) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            runCatching { consoles = container.api.consoles().map { it.id to it.name } }
            runCatching { sources = container.api.catalogueSources() }
            while (true) {
                try {
                    val next = container.api.activeServerDownloads()
                    if (jobs.any { old -> next.none { it.id == old.id } }) {
                        container.library.refresh()
                        refresh++
                    }
                    jobs = next
                } catch (_: ApiException) { }
                delay(3000)
            }
        }
    }
    LaunchedEffect(library.size) { if (online && current != CatalogueTab.DEVICE && feed.loaded) refresh++ }
    val byId = remember(library) { library.associateBy { it.id } }
    val tiles = if (current == CatalogueTab.DEVICE) {
        library.filter { game ->
            game.downloaded && (filters.console.isBlank() || game.console == filters.console) &&
                (filters.search.isBlank() || ovh.verbois.retrohub.ui.shell.matches(game, filters.search))
        }.sortedBy { if (filters.sort == "title") it.sortTitle else "" }.map { Tile(it.id, it.title, it.console, it.remote.coverUrl, true, it.favorite) }
    } else {
        feed.items.map { entry ->
            val known = byId[entry.id]
            Tile(entry.id, entry.title, entry.console, entry.coverUrl, known?.downloaded == true, known?.favorite == true)
        }
    }
    val openTile = { id: String -> controller.nav.go(Route.CatalogueGame(id)) }
    if (!sheet) {
        ProvideHints(
            Hint(Pad.A, stringResource(Res.string.components_open)),
            *listOfNotNull(Hint(Pad.LB_RB, stringResource(Res.string.console_catalogue_hint_tabs)).takeIf { tabbed }).toTypedArray(),
            Hint(Pad.Y, stringResource(Res.string.components_search)) {
                searchFirst = true
                sheet = true
            },
            Hint(Pad.START, stringResource(Res.string.console_catalogue_hint_filters)) {
                searchFirst = false
                sheet = true
            },
            Hint(Pad.B, stringResource(Res.string.components_back)) { controller.back() },
        )
    }
    CompositionLocalProvider(LocalScreenActive provides (active && !sheet)) {
        ConsolePage(
            if (console != null) {
                stringResource(Res.string.console_catalogue_title_console, Consoles.name(console))
            } else {
                stringResource(Res.string.nav_section_catalogue)
            },
            Modifier.testTag("catalogue").onPreviewKeyEvent { event ->
                when (event.key) {
                    Key.ButtonY -> {
                        if (event.type == KeyEventType.KeyUp) {
                            searchFirst = true
                            sheet = true
                        }
                        true
                    }

                    Key.ButtonStart -> {
                        if (event.type == KeyEventType.KeyUp) {
                            searchFirst = false
                            sheet = true
                        }
                        true
                    }

                    else -> false
                }
            },
            // A console page is filtered by definition: only the other filters count.
            subtitle = subtitle(current, feed.total, tiles.size, online, jobs, filters.copy(console = "").active || filters.search.isNotBlank()),
            tabs = if (tabbed) CatalogueTab.entries.map { it.label } else emptyList(),
            tab = tab,
            onTab = { tab = it },
        ) {
            when {
                current != CatalogueTab.DEVICE && !online -> Message(stringResource(Res.string.console_catalogue_offline))

                current != CatalogueTab.DEVICE && feed.error != null && tiles.isEmpty() -> Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(feed.error.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                    ConsoleButton(stringResource(Res.string.components_retry), { refresh++ }, icon = Lucide.RefreshCw)
                }

                // Empty covers hold the grid's place while the first page comes, so the page never shows a hole.
                current != CatalogueTab.DEVICE && !feed.loaded -> LazyVerticalGrid(
                    GridCells.Fixed(STORE_COLUMNS),
                    Modifier.fillMaxSize().testTag("catalogue-loading"),
                    contentPadding = PaddingValues(start = PageInset, end = PageInset, top = 16.dp, bottom = 16.dp + LocalHintInset.current),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    userScrollEnabled = false,
                ) {
                    items(18, key = { "loading-$it" }) { PlaceholderTile() }
                }

                tiles.isEmpty() -> Message(
                    stringResource(
                        when {
                            filters.copy(console = "").active || filters.search.isNotBlank() -> Res.string.console_catalogue_none_filtered
                            current == CatalogueTab.DEVICE -> Res.string.console_catalogue_none_device
                            else -> Res.string.console_catalogue_none_server
                        },
                    ),
                )

                else -> {
                    val grid = rememberLazyGridState()
                    val currentTab = LocalCurrentTab.current
                    val columns = STORE_COLUMNS
                    val navigation = gridNavigation(grid, tiles.size, columns, stickyRow = true)
                    val seen = remember(current, filters.search, filters.console) { HashSet<String>() }
                    LaunchedEffect(grid, tiles.size) {
                        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect {
                            if (it >= tiles.size - columns * 4) feed.more()
                        }
                    }
                    LazyVerticalGrid(
                        GridCells.Fixed(columns),
                        Modifier.fillMaxSize().testTag("catalogue-grid").progressiveNavigation(),
                        state = grid,
                        contentPadding = PaddingValues(start = PageInset, end = PageInset, top = 16.dp, bottom = 16.dp + LocalHintInset.current),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(tiles, key = { _, tile -> tile.id }) { index, tile ->
                            val running = downloads[byId[tile.id]?.playGameId] as? DownloadState.Running
                            GameTile(
                                tile.title,
                                tile.console,
                                tile.coverUrl,
                                { openTile(tile.id) },
                                navigation(index).appearOnce(seen, tile.id, delayMillis = (index % columns) * 30)
                                    .remembered(memory, tile.id).testTag("catalogue-game-${tile.id}")
                                    // Up from the first row: the current tab, as on a PS5 hub.
                                    .focusProperties { if (index < columns) up = currentTab ?: searchFocus },
                                subtitle = Consoles.name(tile.console),
                                onDevice = tile.onDevice,
                                favorite = tile.favorite,
                                progress = running?.fraction,
                                bringIntoView = false,
                            )
                        }
                        // The next page is already on its way: empty covers hold its place at the end.
                        if (current != CatalogueTab.DEVICE && feed.error == null && tiles.size < feed.total) {
                            items(columns, key = { "placeholder-$it" }) { PlaceholderTile() }
                        }
                    }
                    // Back from a game: the tile that had the focus is on screen again before it takes it back.
                    LaunchedEffect(Unit) {
                        val index = memory.key?.let { id -> tiles.indexOfFirst { it.id == id } } ?: -1
                        if (index >= 0 && grid.layoutInfo.visibleItemsInfo.none { it.index == index }) grid.scrollToItem(index)
                    }
                    RestoreFocus(memory, tiles.first().id)
                }
            }
        }
    }
    ConsoleSideSheet(
        sheet,
        stringResource(Res.string.console_catalogue_sheet_title),
        { sheet = false },
        initialFocus = if (searchFirst) searchFocus else sheetFocus,
        tag = "catalogue-filter-sheet",
    ) {
        val choose = { next: CatalogueFilters -> filters = next }
        ConsoleTextField(
            filters.search,
            { choose(filters.copy(search = it.take(250))) },
            stringResource(Res.string.components_search),
            Modifier.focusRequester(searchFocus),
            icon = Lucide.Search,
            imeAction = ImeAction.Search,
            editRequest = if (sheet && searchFirst) 1 else 0,
            tag = "catalogue-search",
        )
        OptionHeading(stringResource(Res.string.console_catalogue_sort_by))
        OptionRow(
            stringResource(Res.string.console_catalogue_sort_recent),
            { choose(filters.copy(sort = "recent")) },
            Modifier.focusRequester(sheetFocus),
            selected = filters.sort == "recent",
        )
        OptionRow(stringResource(Res.string.console_catalogue_sort_title), { choose(filters.copy(sort = "title")) }, selected = filters.sort == "title")
        if (console == null) {
            OptionHeading(stringResource(Res.string.console_catalogue_console))
            OptionRow(
                stringResource(Res.string.console_catalogue_all_consoles),
                { choose(filters.copy(console = "")) },
                selected = filters.console.isBlank(),
            )
            consoles.forEach { (id, name) -> OptionRow(name, { choose(filters.copy(console = id)) }, selected = filters.console == id) }
        }
        if (current != CatalogueTab.DEVICE) {
            OptionHeading(stringResource(Res.string.console_catalogue_language))
            listOf(
                "" to Res.string.console_catalogue_all_languages,
                "fr" to Res.string.console_catalogue_lang_fr,
                "en" to Res.string.console_catalogue_lang_en,
                "ja" to Res.string.console_catalogue_lang_ja,
            ).forEach { (id, name) ->
                OptionRow(stringResource(name), { choose(filters.copy(language = id)) }, selected = filters.language == id)
            }
            if (sources.isNotEmpty()) {
                OptionHeading(stringResource(Res.string.console_catalogue_source))
                OptionRow(
                    stringResource(Res.string.console_catalogue_all_sources),
                    { choose(filters.copy(source = "")) },
                    selected = filters.source.isBlank(),
                )
                sources.forEach { source -> OptionRow(source.name, { choose(filters.copy(source = source.id)) }, selected = filters.source == source.id) }
            }
            OptionHeading(stringResource(Res.string.console_catalogue_genre_year))
            ConsoleTextField(
                filters.genre,
                { choose(filters.copy(genre = it.take(60))) },
                stringResource(Res.string.console_catalogue_genre),
                icon = Lucide.Type,
            )
            ConsoleTextField(
                filters.year?.toString().orEmpty(),
                { choose(filters.copy(year = it.filter(Char::isDigit).take(4).toIntOrNull())) },
                stringResource(Res.string.console_catalogue_year),
                icon = Lucide.Clock,
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
            )
        }
        OptionHeading("")
        OptionRow(
            stringResource(Res.string.console_catalogue_reset),
            { choose(CatalogueFilters(search = filters.search, console = console.orEmpty())) },
            icon = Lucide.RotateCcw,
        )
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(horizontal = PageInset), contentAlignment = Alignment.Center) {
        EmptyState(text, color = dim)
    }
}

@Composable
private fun subtitle(tab: CatalogueTab, total: Int, shown: Int, online: Boolean, jobs: List<ServerJob>, filtered: Boolean): String? {
    val count = if (tab == CatalogueTab.DEVICE) shown else total
    val games = when {
        tab != CatalogueTab.DEVICE && !online -> null
        count == 0 -> null
        else -> pluralStringResource(Res.plurals.home_games_count, count, count)
    }
    val filteredLabel = stringResource(Res.string.console_catalogue_filtered)
    val fallback = stringResource(Res.string.console_catalogue_job_fallback)
    val job = jobs.firstOrNull()?.let {
        stringResource(Res.string.console_catalogue_job, it.label.ifBlank { fallback }, it.progress.toInt())
    }
    return listOfNotNull(games, filteredLabel.takeIf { filtered && games != null }, job).joinToString(" · ").ifBlank { null }
}
