package ovh.verbois.retrohub.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import ovh.verbois.retrohub.AppContainer
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.game.LaunchCheck
import ovh.verbois.retrohub.library.Game
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.home.*
import ovh.verbois.retrohub.ui.nav.Navigator
import ovh.verbois.retrohub.ui.nav.Route

/** Shared state of the interface: navigation, background, messages and game launching. */
class UiController(val container: AppContainer, private val scope: CoroutineScope) {
    val nav = Navigator()
    val home: StateFlow<HomeLibrary> = combine(
        container.library.games,
        container.settings.settings.map { HomePreferences(it) }.distinctUntilChanged(),
    ) { games, preferences -> homeLibrary(games, preferences) }
        .flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, HomeLibrary.Empty)

    var homeMoving by mutableStateOf(false)
        private set
    private var homeMotionJob: Job? = null

    private fun homeMoved() {
        homeMoving = true
        homeMotionJob?.cancel()
        homeMotionJob = scope.launch {
            delay(180)
            homeMoving = false
        }
    }

    fun homeSelection(model: HomeLibrary = home.value): HomeSelection {
        val column = model.byColumn[homeColumn]
            ?: model.byId[homeGame]?.let { model.byColumn["console:${it.console}"] }
            ?: model.byColumn.getValue("recent")
        return HomeSelection(column, model.columnIndices.getValue(column.key), column.indices[homeGame] ?: 0)
    }

    fun moveHomeGame(step: Int) {
        val selection = homeSelection()
        selection.column.games.getOrNull((selection.gameIndex + step).coerceIn(0, (selection.column.games.size - 1).coerceAtLeast(0)))?.let {
            selectHomeGame(it.id)
        }
    }

    fun selectHomeGame(id: String) {
        if (homeGame == id) return
        homeGame = id
        homeMoved()
    }

    fun activateHomeGame() {
        homeSelection().game?.let { gameAction(this, it, container.downloads.states.value[it.playGameId]).run() }
    }
    var toast by mutableStateOf<String?>(null)
        private set
    var launching by mutableStateOf<String?>(null)
        private set

    /** Set when Y on the store page of the home must open the catalogue with its search field; read once. */
    var catalogueSearch by mutableStateOf(false)

    /**
     * Y: the search of the place the player is in. On the home it looks through the games of the account; on the
     * Catalogue (the store) it opens the whole catalogue on its search field. The catalogue pages (all games, one
     * console) filter their own list through their panel.
     */
    fun search() {
        if (!portrait && nav.contentRoute == Route.Home && homeSelection().column.key == "catalogue") {
            gameMenu = false
            catalogueSearch = true
            nav.go(Route.Catalogue)
        } else {
            searching = true
        }
    }

    var searching: Boolean
        get() = nav.current == Route.Search
        set(value) {
            if (value) {
                gameMenu = false
                nav.section(ovh.verbois.retrohub.ui.nav.Section.SEARCH)
            } else if (searching) {
                nav.back()
            }
        }
    var menuOpen: Boolean
        get() = nav.current == Route.User
        set(value) {
            if (value) {
                gameMenu = false
                nav.section(ovh.verbois.retrohub.ui.nav.Section.USER)
            } else if (menuOpen) {
                nav.back()
            }
        }
    var exitRequested by mutableStateOf(false)

    /** A newer GitHub release found at launch, offered once per version. */
    var updateOffer by mutableStateOf<ovh.verbois.retrohub.updates.AppRelease?>(null)

    /** The offer leads to About, where the notes, the download and the install are. */
    fun openUpdates() {
        updateOffer = null
        nav.section(ovh.verbois.retrohub.ui.nav.Section.HOME)
        nav.go(ovh.verbois.retrohub.ui.nav.Route.Settings(ovh.verbois.retrohub.ui.nav.SettingsPage.ABOUT))
    }
    var launchIssue by mutableStateOf<Route?>(null)
    var portrait by mutableStateOf(false)

    /** Pending parental code request: the reason shown and what to do once unlocked. */
    var pinRequest by mutableStateOf<Pair<StringResource, () -> Unit>?>(null)

    /** Settings unlocked until the application is closed. */
    var settingsUnlocked by mutableStateOf(false)

    /** Capture of the next controller key (the controller buttons page): native code. */
    var keyCapture by mutableStateOf<((Int) -> Unit)?>(null)

    /** Game chosen on the home: the library and the search lead back to it (no more game page). */
    var homeGame by mutableStateOf<String?>(null)

    var homeCategoryLane by mutableStateOf(false)

    /** The Catalogue page opened under the categories (Down from the Catalogue chip). */
    var homeCataloguePage by mutableStateOf(false)

    var homeColumn by mutableStateOf<String?>(null)
    private val homeSelections = mutableMapOf<String, String>()

    fun selectHomeColumn(key: String) {
        if (key == homeColumn) return
        homeMoved()
        homeColumn?.let { column -> homeGame?.let { homeSelections[column] = it } }
        homeCategoryLane = false
        homeCataloguePage = false
        homeColumn = key
        val column = home.value.byColumn[key]
        homeGame = homeSelections[key]?.takeIf { column?.indices?.containsKey(it) == true } ?: column?.games?.firstOrNull()?.id
        gameMenu = false
    }

    fun cycleHomeColumn(step: Int) {
        val columns = home.value.columns
        val index = columns.indexOfFirst { it.key == homeSelection().column.key }.coerceAtLeast(0)
        columns.getOrNull((index + step).coerceIn(0, columns.lastIndex))?.let { selectHomeColumn(it.key) }
    }

    /** Menu of the chosen game, dropping down from its title (long press or the square button). */
    var gameMenu by mutableStateOf(false)
    fun returnHome() {
        autoStarted = true
        homeCataloguePage = false
        selectHomeColumn("recent")
        homeCategoryLane = false
        gameMenu = false
        exitRequested = false
        downloadRequest = null
        launchIssue = null
        pinRequest = null
        keyCapture = null
        nav.section(ovh.verbois.retrohub.ui.nav.Section.HOME)
    }

    /** An explicit notification action takes priority over automatic last-game launch. */
    fun reviewSaveConflicts() {
        if (launchIssue == Route.Conflict() || nav.contentRoute == Route.Conflict()) return
        returnHome()
        launchIssue = Route.Conflict()
    }
    var downloadRequest by mutableStateOf<Game?>(null)
        private set

    fun requestDownload(game: Game) {
        gameMenu = false
        downloadRequest = game
    }

    fun dismissDownload() {
        downloadRequest = null
    }

    fun confirmDownload() {
        val game = downloadRequest ?: return
        downloadRequest = null
        container.settings.update { it.copy(homeActivity = it.homeActivity + (game.id to container.clock.now().toString())) }
        container.downloads.start(game)
    }

    fun deleteDownload(game: Game) {
        scope.launch {
            container.downloads.delete(game.playGameId)
            show(Res.string.shell_game_deleted, game.title)
        }
    }

    fun showGame(id: String) {
        homeCategoryLane = false
        if (!portrait) {
            val game = home.value.byId[id]
            val column = home.value.byColumn[homeColumn]
            if (column?.indices?.containsKey(id) != true && game != null) selectHomeColumn("console:${game.console}")
        }
        selectHomeGame(id)
        searching = false
        if (portrait) nav.go(Route.Game(id)) else nav.section(ovh.verbois.retrohub.ui.nav.Section.HOME)
    }
    private var autoStarted = false
    private var toastJob: Job? = null

    /** Shows a message already resolved in the current language. */
    fun show(message: String) {
        toast = message
        toastJob?.cancel()
        toastJob =
            scope.launch {
                delay(4200)
                toast = null
            }
    }

    /** Shows a message from the string resources, resolved in the current language. */
    fun show(message: StringResource, vararg args: Any) {
        scope.launch { show(getString(message, *args)) }
    }

    /** Navigation sounds (set by the root; a no-op when the setting is off). */
    var navSound: (ovh.verbois.retrohub.core.NavSound) -> Unit = {}

    /** The controller’s "system" buttons, valid everywhere in the interface. */
    enum class Button { B, Y, LB, RB, START, SELECT }

    fun onButton(button: Button): Boolean {
        // Back normally reaches the root's key observer; this covers a key that no element received.
        if (button == Button.B) navSound(ovh.verbois.retrohub.core.NavSound.Back)
        return dispatchButton(button)
    }

    private fun dispatchButton(button: Button): Boolean = when {
        exitRequested || downloadRequest != null || pinRequest != null || launchIssue != null -> {
            if (button == Button.B) back()
            true
        }

        else -> handleButton(button)
    }

    private fun handleButton(button: Button): Boolean = when (button) {
        Button.B -> back()

        Button.Y -> {
            search()
            true
        }

        Button.LB -> {
            gameMenu = false
            if (!portrait && nav.contentRoute == Route.Home && !searching && !menuOpen) {
                navSound(ovh.verbois.retrohub.core.NavSound.TabPrev)
                cycleHomeColumn(-1)
            } else if (portrait) {
                navSound(ovh.verbois.retrohub.core.NavSound.TabPrev)
                nav.cycleSection(-1)
            }
            true
        }

        Button.RB -> {
            gameMenu = false
            if (!portrait && nav.contentRoute == Route.Home && !searching && !menuOpen) {
                navSound(ovh.verbois.retrohub.core.NavSound.TabNext)
                cycleHomeColumn(1)
            } else if (portrait) {
                navSound(ovh.verbois.retrohub.core.NavSound.TabNext)
                nav.cycleSection(1)
            }
            true
        }

        Button.START -> {
            if (!portrait && nav.contentRoute == Route.Home && !menuOpen && !searching && homeGame != null) gameMenu = true else menuOpen = !menuOpen
            true
        }

        Button.SELECT -> {
            if (!portrait) {
                if (nav.contentRoute == Route.Home && !menuOpen && !searching && homeGame != null) gameMenu = true else menuOpen = !menuOpen
            } else {
                nav.go(ovh.verbois.retrohub.ui.nav.Route.Settings())
            }
            true
        }
    }

    fun back(): Boolean = when {
        exitRequested -> {
            exitRequested = false
            true
        }

        pinRequest != null -> {
            pinRequest = null
            true
        }

        launchIssue != null -> {
            launchIssue = null
            true
        }

        downloadRequest != null -> {
            dismissDownload()
            true
        }

        searching -> {
            searching = false
            true
        }

        gameMenu -> {
            gameMenu = false
            true
        }

        menuOpen -> {
            menuOpen = false
            true
        }

        homeCataloguePage && !portrait && nav.contentRoute == Route.Home -> {
            homeCataloguePage = false
            true
        }

        else -> {
            if (!nav.back()) exitRequested = true
            true
        }
    }

    /** Play: checks everything that can be checked, fixes what can be fixed, then launches. */
    fun play(game: Game, fresh: Boolean = false) {
        if (launching != null) return
        val settings = container.settings.settings.value
        if (settings.pinHash.isNotEmpty() && game.playGameId in settings.lockedGames && pinRequest == null) {
            pinRequest = Res.string.shell_game_locked to { launch(game, fresh) }
            return
        }
        launch(game, fresh)
    }

    /** At startup, if the player asked for it: relaunches the last game played, if it is on the phone. */
    fun autoStart() {
        if (autoStarted) return
        autoStarted = true
        if (container.platform.reportCapture?.reports?.value?.any { it.prompt && (it.owner == null || it.owner == container.reportOwner()) } == true) return
        if (!container.settings.settings.value.startOnLastGame) return
        val last = container.library.games.value.filter { it.downloaded && it.lastPlayed != null }.maxByOrNull { it.lastPlayed!! } ?: return
        play(last)
    }

    private fun launch(game: Game, fresh: Boolean) {
        if (launching != null) return
        launching = game.id
        scope.launch {
            try {
                val check =
                    container.launcher.prepare(
                        game,
                        container.settings.settings.value,
                        online = container.platform.online.value,
                        portrait = portrait,
                        fresh = fresh,
                    )
                when (check) {
                    is LaunchCheck.Ready -> container.platform.launchGame(check.plan)

                    LaunchCheck.NeedsDownload -> {
                        showGame(game.id)
                        requestDownload(game)
                    }

                    LaunchCheck.NeedsProgressionChoice -> launchIssue = Route.Progression(game.id)

                    is LaunchCheck.Conflicts -> launchIssue = Route.Conflict(check.gameId ?: game.playGameId)

                    is LaunchCheck.Blocked -> show(check.message)
                }
            } catch (error: ApiException) {
                error.message?.let { show(it) } ?: show(Res.string.shell_launch_failed)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                show(Res.string.shell_launch_failed)
            } finally {
                launching = null
            }
        }
    }

    fun syncNow() {
        scope.launch {
            container.sync.syncNow()
            container.sync.status.value.message?.let { show(it) }
        }
    }

    fun toggleFavorite(game: Game) {
        scope.launch {
            try {
                container.library.setFavorite(game, !game.favorite)
            } catch (error: ApiException.Offline) {
                show(Res.string.shell_favorites_offline)
            } catch (error: ApiException) {
                error.message?.let { show(it) } ?: show(Res.string.shell_favorites_failed)
            }
        }
    }
}
