package ovh.verbois.retrohub.ui.home

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.core.parseInstant
import ovh.verbois.retrohub.emulation.AppSettings
import ovh.verbois.retrohub.emulation.HomeOrder
import ovh.verbois.retrohub.library.Game
import ovh.verbois.retrohub.resources.*
import kotlin.time.Instant

/** Only preferences that change the home model invalidate its background computation. */
data class HomePreferences(
    val order: HomeOrder = HomeOrder.RECENT,
    val hidden: Set<String> = emptySet(),
    val downloadedOnly: Boolean = false,
    val activity: Map<String, String> = emptyMap(),
) {
    constructor(settings: AppSettings) : this(settings.homeOrder, settings.hiddenConsoles, settings.offlineOnly, settings.homeActivity)
}

/** Indexes are built once with the library, never while handling a direction or confirmation. */
class HomeColumn(
    val key: String,
    /** The plain title: a console name, or the English name of a built-in column (see [titleRes]). */
    val title: String,
    val games: List<Game>,
    val console: String? = null,
    /** The title in the player's language, for the built-in columns (Catalogue, Recent, Favorites). */
    val titleRes: StringResource? = null,
) {
    val indices: Map<String, Int> = games.mapIndexed { index, game -> game.id to index }.toMap()

    /** The title to show, in the current language. */
    val label: String
        @Composable get() = titleRes?.let { stringResource(it) } ?: title
}

class HomeLibrary(val games: List<Game>, val columns: List<HomeColumn>, val favorites: List<Game> = games.filter { it.favorite }) {
    val byId = games.associateBy { it.id }
    val byColumn = columns.associateBy { it.key }
    val columnIndices = columns.mapIndexed { index, column -> column.key to index }.toMap()

    companion object {
        val Empty = homeLibrary(emptyList(), HomePreferences())
    }
}

data class HomeSelection(val column: HomeColumn, val categoryIndex: Int, val gameIndex: Int) {
    val game: Game? get() = column.games.getOrNull(gameIndex)
}

/** Games in the "Recent" column. */
const val RECENT_GAMES = 15

fun homeLibrary(games: List<Game>, preferences: HomePreferences): HomeLibrary {
    val ordered = homeOrder(games, preferences.order, preferences.hidden, preferences.downloadedOnly, preferences.activity)
    val consoles = ordered.groupBy { it.console }.map { (console, items) ->
        HomeColumn("console:$console", ovh.verbois.retrohub.emulation.Consoles.name(console), items, console)
    }.sortedBy { it.title }
    val recent = ordered.filter { it.lastPlayed != null }.sortedByDescending { it.lastPlayed }.take(RECENT_GAMES)
    val favorites = ordered.filter { it.favorite }
    return HomeLibrary(
        ordered,
        listOfNotNull(
            HomeColumn("catalogue", "Catalogue", emptyList(), titleRes = Res.string.home_column_catalogue),
            HomeColumn("recent", "Recent", recent, titleRes = Res.string.home_column_recent),
            HomeColumn("favorites", "Favorites", favorites, titleRes = Res.string.home_column_favorites).takeIf { favorites.isNotEmpty() },
        ) + consoles,
        favorites,
    )
}

fun homeColumns(games: List<Game>, settings: AppSettings): List<HomeColumn> = homeLibrary(games, HomePreferences(settings)).columns

/** Downloads and offline play count as activity. Parse timestamps once, before sorting. */
fun homeOrder(
    games: List<Game>,
    order: HomeOrder = HomeOrder.RECENT,
    hidden: Set<String> = emptySet(),
    downloadedOnly: Boolean = false,
    activity: Map<String, String> = emptyMap(),
): List<Game> {
    val shown = games.filter { it.console !in hidden && (!downloadedOnly || it.downloaded) }
    if (order == HomeOrder.TITLE) return shown.sortedBy { it.sortTitle }
    val dates = shown.associate { game ->
        game.id to
            maxOf(
                game.lastPlayed ?: Instant.DISTANT_PAST,
                parseInstant(game.local?.downloadedAt) ?: Instant.DISTANT_PAST,
                parseInstant(activity[game.id]) ?: Instant.DISTANT_PAST,
            )
    }
    val recent = compareByDescending<Game> { dates.getValue(it.id) }.thenBy { it.sortTitle }
    return shown.sortedWith(if (order == HomeOrder.FAVORITES) compareByDescending<Game> { it.favorite }.then(recent) else recent)
}
