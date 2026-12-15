package ovh.verbois.retrohub.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.resources.*

sealed interface Route {
    data object Home : Route

    data class Library(val console: String? = null) : Route

    data class Game(val id: String) : Route

    data class Folder(val id: String) : Route

    data object Favorites : Route

    data object Downloads : Route

    data object Catalogue : Route

    /** The catalogue of one console, opened from a card of the Catalogue page (landscape). */
    data class CatalogueConsole(val console: String) : Route

    data class CatalogueGame(val id: String) : Route

    data object Search : Route

    data object User : Route

    /** Null reviews all pending games, as requested by the summary notification. */
    data class Conflict(val gameId: String? = null) : Route

    data class Progression(val gameId: String) : Route

    data class Settings(val page: SettingsPage = SettingsPage.ROOT, val console: String? = null) : Route
}

enum class SettingsPage(private val titleRes: StringResource) {
    ROOT(Res.string.nav_settings_root),

    // RetroHub account: shared with the web.
    ACCOUNT(Res.string.nav_settings_account),
    SECURITY(Res.string.nav_settings_security),
    SYNC(Res.string.nav_settings_sync),

    // This device.
    APPEARANCE(Res.string.nav_settings_appearance),
    DISPLAY(Res.string.nav_settings_display),
    CONTROLS(Res.string.nav_settings_controls),
    AUDIO(Res.string.nav_settings_audio),
    PERFORMANCE(Res.string.nav_settings_performance),
    GAME_LOCALE(Res.string.nav_settings_language),
    STORAGE(Res.string.nav_settings_storage),
    PARENTAL(Res.string.nav_settings_parental),

    // Consoles and games.
    CONSOLES(Res.string.nav_settings_consoles),
    CONSOLE(Res.string.nav_settings_console),
    CONSOLE_ADVANCED(Res.string.nav_settings_advanced),
    REMAP(Res.string.nav_settings_remap),
    GAME(Res.string.nav_settings_game),
    MODS(Res.string.nav_settings_mods),

    // A game's own settings, on top of its console's: [Route.Settings.console] is then the game id.
    GAME_SETTINGS(Res.string.nav_settings_game_settings),
    GAME_ADVANCED(Res.string.nav_settings_advanced),
    GAME_REMAP(Res.string.nav_settings_remap),

    ABOUT(Res.string.nav_settings_about),
    CHANGELOG(Res.string.nav_settings_changelog),
    ;

    /** The page title in the current language. */
    val title: String
        @Composable get() = stringResource(titleRes)
}

/** Visible sections, in the order of the LB / RB buttons. The library extends the home. */
enum class Section(private val titleRes: StringResource, val route: Route, val tab: Boolean = true) {
    HOME(Res.string.nav_section_home, Route.Home),
    FAVORITES(Res.string.nav_section_favorites, Route.Favorites),
    DOWNLOADS(Res.string.nav_section_downloads, Route.Downloads),
    CATALOGUE(Res.string.nav_section_catalogue, Route.Catalogue, tab = false),
    SEARCH(Res.string.nav_section_search, Route.Search, tab = false),
    USER(Res.string.nav_section_user, Route.User, tab = false),
    ;

    /** The section title in the current language. */
    val title: String
        @Composable get() = stringResource(titleRes)

    companion object {
        fun of(route: Route): Section? = when (route) {
            Route.Home, is Route.Game, is Route.Library, is Route.Folder, Route.Catalogue, is Route.CatalogueConsole, is Route.CatalogueGame -> HOME
            Route.Favorites -> FAVORITES
            Route.Downloads -> DOWNLOADS
            Route.Search -> SEARCH
            Route.User -> USER
            else -> null
        }
    }
}

/** Stack of screens: a section at the root, then game pages, conflicts and settings on top. */
class Navigator(start: Route = Route.Home) {
    val stack = mutableStateListOf(start)
    val current: Route get() = stack.last()
    val contentRoute: Route get() = stack.lastOrNull { it != Route.User && it != Route.Search } ?: Route.Home

    /** Direction of the last transition, for the animation. */
    val forward = mutableStateOf(true)

    fun go(route: Route) {
        if (route == current) return
        forward.value = true
        stack.add(route)
    }

    fun section(section: Section) {
        if (section == Section.USER || section == Section.SEARCH) {
            while (stack.size > 1 && (current == Route.User || current == Route.Search)) stack.removeAt(stack.lastIndex)
            go(section.route)
            return
        }
        val from = Section.of(stack.first())
        forward.value = (from?.ordinal ?: 0) <= section.ordinal
        stack.clear()
        stack.add(section.route)
    }

    fun cycleSection(step: Int) {
        val tabs = Section.entries.filter { it.tab }
        val current = stack.asReversed().firstNotNullOfOrNull { route -> Section.of(route)?.takeIf { it.tab } } ?: Section.HOME
        val next = tabs[(tabs.indexOf(current) + step).coerceIn(0, tabs.lastIndex)]
        if (next != current) section(next)
    }

    /** Back: the previous screen, then the home; false at the home (the platform decides). */
    fun back(): Boolean {
        forward.value = false
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
            return true
        }
        if (stack.first() != Route.Home) {
            stack[0] = Route.Home
            return true
        }
        return false
    }
}
