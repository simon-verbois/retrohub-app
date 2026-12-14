package ovh.verbois.retrohub.ui.catalogue

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.getString
import ovh.verbois.retrohub.AppContainer
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.api.CatalogueGame
import ovh.verbois.retrohub.api.CataloguePage
import ovh.verbois.retrohub.api.CatalogueQuery
import ovh.verbois.retrohub.resources.*
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Catalogue filters, independent of paging (saved with the screen). */
@Serializable
data class CatalogueFilters(
    val search: String = "",
    val console: String = "",
    val language: String = "",
    val installed: Boolean? = null,
    val source: String = "",
    val genre: String = "",
    val year: Int? = null,
    val sort: String = "recent",
) {
    val active: Boolean get() = console.isNotBlank() || language.isNotBlank() || source.isNotBlank() || genre.isNotBlank() || year != null

    fun query(page: Int, preferLanguage: String) = CatalogueQuery(search, console, language, installed, source, genre, year, sort, page, preferLanguage)
}

/**
 * Pages already fetched, kept for a short while: the player resting on a console card warms its first page,
 * so the catalogue of that console opens with its games already there.
 */
object CataloguePrefetch {
    private class Entry(val page: CataloguePage, val at: TimeMark)

    private val pages = LinkedHashMap<CatalogueQuery, Entry>()
    private val lifetime = 45.seconds

    internal fun take(query: CatalogueQuery): CataloguePage? {
        val entry = pages[query] ?: return null
        if (entry.at.elapsedNow() > lifetime) {
            pages.remove(query)
            return null
        }
        return entry.page
    }

    internal fun put(query: CatalogueQuery, page: CataloguePage) {
        pages.remove(query)
        pages[query] = Entry(page, TimeSource.Monotonic.markNow())
        while (pages.size > 8) pages.remove(pages.keys.first())
    }

    fun clear() = pages.clear()

    /** Fetches the first page of [filters] in the background; a failure is simply not kept. */
    suspend fun warm(container: AppContainer, filters: CatalogueFilters) {
        val query = filters.query(1, container.settings.settings.value.preferredVersionLanguage())
        if (take(query) != null) return
        try {
            put(query, container.api.catalogue(query))
        } catch (_: ApiException) {
        }
    }
}

/** Server catalogue pages, appended as the player scrolls. */
@Stable
class CatalogueFeed {
    val items = mutableStateListOf<CatalogueGame>()
    var total by mutableIntStateOf(0)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** True once the first page answered, even with no game. */
    var loaded by mutableStateOf(false)
        private set
    private var page = 0
    private var wanted by mutableIntStateOf(1)

    /** How many pages are in [items]: kept with the screen, so a return from a game page brings them all back. */
    val pagesLoaded: Int get() = page

    /** Asks for the next page when more games exist. */
    fun more() {
        if (!loading && error == null && items.size < total && wanted <= page) wanted = page + 1
    }

    internal fun reset() {
        items.clear()
        total = 0
        page = 0
        wanted = 1
        error = null
        loaded = false
    }

    /** Asks for the first [pages] pages at once (a screen coming back to where the player was). */
    internal fun restore(pages: Int) {
        wanted = pages.coerceIn(1, MAX_RESTORED_PAGES)
    }

    /** Loads every page up to [number]; the grid only appears once all of them are there. */
    internal suspend fun load(container: AppContainer, filters: CatalogueFilters, number: Int) {
        if (number <= page) return
        loading = true
        error = null
        try {
            for (next in page + 1..number) {
                val query = filters.query(next, container.settings.settings.value.preferredVersionLanguage())
                val result = CataloguePrefetch.take(query) ?: container.api.catalogue(query).also { CataloguePrefetch.put(query, it) }
                val known = items.mapTo(HashSet()) { it.id }
                items.addAll(result.items.filter { it.id !in known })
                total = result.total
                page = next
            }
            loaded = true
        } catch (failure: ApiException) {
            error = failure.message ?: getString(Res.string.catalogue_unavailable)
            // What came before the failure stays on screen.
            if (items.isNotEmpty()) loaded = true
        } finally {
            loading = false
        }
    }

    internal val requested: Int get() = wanted

    private companion object {
        const val MAX_RESTORED_PAGES = 12
    }
}

/** Loads [filters] from the first page; [refresh] reloads everything. */
@Composable
fun rememberCatalogueFeed(container: AppContainer, filters: CatalogueFilters, online: Boolean, refresh: Int, restorePages: Int = 1): CatalogueFeed {
    val feed = remember { CatalogueFeed() }
    val lastSearch = remember { arrayOf<String?>(null) }
    // The first load of a screen, and a refresh with the same filters, come back to the pages already shown:
    // only a new filter starts again from the top.
    val previous = remember { arrayOf<CatalogueFilters?>(null) }
    LaunchedEffect(filters, online, refresh) {
        val keep = when {
            previous[0] == null -> restorePages
            previous[0] == filters -> feed.pagesLoaded
            else -> 1
        }
        previous[0] = filters
        feed.reset()
        if (!online) return@LaunchedEffect
        feed.restore(keep)
        // Only typing is debounced: opening a page or choosing a filter asks the server at once.
        val typing = lastSearch[0] != null && lastSearch[0] != filters.search
        lastSearch[0] = filters.search
        if (refresh > 0) CataloguePrefetch.clear()
        if (typing) delay(250)
        snapshotFlow { feed.requested }.collect { feed.load(container, filters, it) }
    }
    return feed
}
