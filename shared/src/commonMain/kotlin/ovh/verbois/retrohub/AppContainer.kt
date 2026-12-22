package ovh.verbois.retrohub

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.getString
import ovh.verbois.retrohub.account.AccountPreferences
import ovh.verbois.retrohub.account.AccountRepository
import ovh.verbois.retrohub.account.AuthState
import ovh.verbois.retrohub.api.RetroHubApi
import ovh.verbois.retrohub.api.ServerStatus
import ovh.verbois.retrohub.api.apiHttpClient
import ovh.verbois.retrohub.api.artworkHttpClient
import ovh.verbois.retrohub.core.AppClock
import ovh.verbois.retrohub.core.Platform
import ovh.verbois.retrohub.data.AppDatabase
import ovh.verbois.retrohub.data.AppPaths
import ovh.verbois.retrohub.data.KeyValueStore
import ovh.verbois.retrohub.data.RoomSaveStore
import ovh.verbois.retrohub.data.RoomSessionStore
import ovh.verbois.retrohub.data.SettingsRepository
import ovh.verbois.retrohub.emulation.EmulatorEngine
import ovh.verbois.retrohub.game.CheatsRepository
import ovh.verbois.retrohub.game.GameLauncher
import ovh.verbois.retrohub.game.GameSession
import ovh.verbois.retrohub.game.LaunchPlan
import ovh.verbois.retrohub.library.DownloadManager
import ovh.verbois.retrohub.library.LibraryRepository
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.sync.FileDownloader
import ovh.verbois.retrohub.sync.SaveSync
import ovh.verbois.retrohub.sync.SessionUploader
import ovh.verbois.retrohub.sync.SyncCoordinator

/** Manual injection: a single object graph for the whole app. */
class AppContainer(val platform: Platform, val database: AppDatabase, val clock: AppClock = AppClock.System) {
    val scope = CoroutineScope(SupervisorJob())
    val fs = platform.fs
    val keyValues = KeyValueStore(database.settings())
    val settings = SettingsRepository(keyValues, scope)
    val paths =
        AppPaths(platform.filesDir) {
            if (settings.settings.value.storage == ovh.verbois.retrohub.emulation.StorageLocation.SD_CARD) platform.sdCardRoot()?.let { it / "roms" } else null
        }
    val account = AccountRepository(platform, keyValues)
    val api = RetroHubApi(apiHttpClient(), account).also { account.api = it }
    val updates = ovh.verbois.retrohub.updates.UpdateController(
        platform,
        settings,
        ovh.verbois.retrohub.updates.GithubUpdater(apiHttpClient(), fs),
        scope,
    )
    val reports = platform.reportCapture?.let { capture ->
        ovh.verbois.retrohub.diagnostics.ReportSender(capture, api, ::reportOwner)
    }
    val reportRequest = MutableStateFlow<String?>(null)

    fun openReport() {
        scope.launch {
            try {
                platform.reportCapture?.createReport(reportOwner())?.let { reportRequest.value = it.id }
            } catch (_: Exception) {
                reportRequest.value = "history"
            }
        }
    }

    fun reportOwner(): String? = account.account?.let {
        ovh.verbois.retrohub.diagnostics.reportOwner(it.server, it.userId, it.deviceId)
    }
    val artworkClient = artworkHttpClient(account)
    val saveStore = ovh.verbois.retrohub.data.NativeSaveStore(RoomSaveStore(database.saves(), fs, paths), fs, paths.root / "native-saves", owner = {
        nativeOwner()
    })
    val sessionStore = RoomSessionStore(database.sessions())
    val saveSync = SaveSync(api, saveStore, clock)
    val library = LibraryRepository(api, database, keyValues, saveSync, scope)
    val downloads =
        DownloadManager(FileDownloader(api, fs), fs, paths, database, library, scope, platform::freeBytes, clock) {
            if (platform.meteredNetwork() && !settings.settings.value.cellularDownloads) waitForWifiText else null
        }

    /** The Wi-Fi wait message, resolved in the current language at startup and after every sync (the download gate is not suspending). */
    private var waitForWifiText = "Download waiting for Wi-Fi. To download over mobile data: Settings → Downloads and storage."
    val preferences = AccountPreferences(api, settings, scope) { library.consoles(online = true).associate { it.id to it.acceptedCores } }

    /** Last known server state (app versions, available features). */
    val serverStatus = MutableStateFlow<ServerStatus?>(null)

    val sync =
        SyncCoordinator(library, saveSync, saveStore, SessionUploader(api, sessionStore), { database.sessions().count() }, clock) {
            afterSync()
        }
    val foregroundLibrary = ovh.verbois.retrohub.library.ForegroundLibraryRefresh(
        events = ovh.verbois.retrohub.api.LibraryEventSource { cursor, receive -> api.libraryEvents(cursor, receive) },
    ) { sync.refreshLibrary() }
    val cheats = CheatsRepository(keyValues)
    val mods = ovh.verbois.retrohub.mods.ModRepository(
        api, fs, paths.root / "mods", ::nativeOwner,
        { serverStatus.value?.features?.contains(ovh.verbois.retrohub.api.FEATURE_GAME_MODS) == true },
        { platform.freeBytes() },
        { game ->
            ovh.verbois.retrohub.mods.ModEnvironment(
                game.console,
                if ("azahar" in platform.availableCores()) "azahar" else "",
                platform.coreBuild("azahar"),
                game.local?.nativeTitleId ?: game.remote.rom?.nativeTitleId,
                game.local?.sha256 ?: game.remote.rom?.sha256.orEmpty(),
                layered = serverStatus.value?.features?.contains(ovh.verbois.retrohub.api.FEATURE_GAME_MODS_ORDER) == true,
                programs = serverStatus.value?.features?.contains(ovh.verbois.retrohub.api.FEATURE_GAME_MODS_PROGRAM_ORDER) == true,
            )
        },
        saveStore::isGameActive,
        { !platform.meteredNetwork() || settings.settings.value.cellularDownloads },
        { library.invalidate() },
    )
    val launcher =
        GameLauncher(
            library, downloads, saveSync, saveStore, fs, paths, platform::availableCores, platform.deviceClass,
            cheats::get, platform::batteryLow, platform::coreBuild, ::nativeOwner,
            ovh.verbois.retrohub.game.SystemResources(api, fs),
            mods,
        )

    private val startLock = Mutex()
    private var started = false
    private var statusServer: String? = null
    private var statusCheckedAt: kotlin.time.Instant? = null
    private var notifiedConflicts = 0

    init {
        downloads.backgroundLauncher = { id, title -> platform.startBackgroundDownload(id, title) }
    }

    /** Server version and capabilities, at most every 15 minutes; the last known status is kept offline. */
    suspend fun refreshServerStatus(force: Boolean = false) {
        val server = account.server ?: return
        if (!force && statusServer == server && statusCheckedAt != null && (clock.now() - statusCheckedAt!!).inWholeMinutes < 15) return
        try {
            serverStatus.value = api.status(server)
            statusServer = server
            statusCheckedAt = clock.now()
        } catch (error: ovh.verbois.retrohub.api.ApiException) { /* Keep the last known version. */ }
    }

    /** After every sync: account, server version, favorites to download, space to free. */
    private suspend fun afterSync() {
        try {
            preferences.pull()
        } catch (error: ovh.verbois.retrohub.api.ApiException) { /* Retry at the next sync. */ }
        waitForWifiText = getString(Res.string.app_download_waiting_wifi)
        refreshServerStatus()
        try {
            account.refreshAvatar(serverStatus.value?.features?.contains(ovh.verbois.retrohub.api.FEATURE_ACCOUNT_AVATARS) == true)
        } catch (error: ovh.verbois.retrohub.api.ApiException) { /* Preserve the cached profile until the next sync. */ }
        val current = settings.settings.value
        val games = library.games.value
        try {
            mods.synchronize(games)
        } catch (error: ovh.verbois.retrohub.api.ApiException) {
            /* Preserve queued profiles until the next sync. */
        } catch (error: ovh.verbois.retrohub.mods.ModProblem) { /* Review profile conflicts from the game's Mods page. */ }
        if (current.autoDownloadFavorites) {
            games.filter { it.favorite && !it.downloaded && it.downloadable && it.playGameId !in downloads.states.value }.forEach { downloads.start(it) }
        }
        if (current.cleanupDays > 0) downloads.cleanup(current.cleanupDays, games)
        val conflicts = saveStore.all().count { it.inConflict }
        if (current.conflictNotifications && conflicts > notifiedConflicts) {
            platform.notify(
                NOTIFY_CONFLICT,
                getString(Res.string.app_conflict_title),
                getString(Res.string.app_conflict_text),
            )
        }
        notifiedConflicts = conflicts
    }

    /** Initial load: settings, account, then a sync every time the network is back. */
    suspend fun start() = startLock.withLock {
        if (started) return@withLock
        settings.load()
        waitForWifiText = getString(Res.string.app_download_waiting_wifi)
        try {
            platform.reportCapture?.initialize()
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            // Optional diagnostics must never prevent the library from opening.
        }
        account.load()
        if (platform.reportCapture?.reports?.value?.any { it.approved?.owner == reportOwner() && !it.sent && !it.deliveryError } == true) {
            platform.scheduleReports()
        }
        sync.refreshCounts()
        scope.launch {
            platform.online.drop(1).collect { online ->
                if (online) {
                    sync.markOnline()
                    if (account.auth.value is AuthState.SignedIn) requestSync()
                } else {
                    sync.markOffline()
                }
            }
        }
        if (!platform.online.value) sync.markOffline()
        applyPeriodicSync()
        started = true
    }

    /** Periodic sync according to the settings (off when automatic sync is off). */
    fun applyPeriodicSync() {
        val current = settings.settings.value
        platform.schedulePeriodicSync(if (current.autoSync) current.periodicSyncHours else 0)
    }

    /** Sync requested by the app (not by the player): honors the setting. */
    fun requestSync() {
        if (settings.settings.value.autoSync) platform.scheduleSync()
    }

    /** After signing in: another account replaces the previous one's local library. */
    suspend fun afterSignIn() {
        if (account.accountChanged) {
            library.clear()
            settings.updateNow { it.copy(homePins = emptyList(), homeFolders = emptyList(), homeConsoleFavorites = emptyList(), homeActivity = emptyMap()) }
            account.acknowledgeAccountChange()
        }
        platform.scheduleSync()
    }

    private fun nativeOwner(): String = ovh.verbois.retrohub.core.sha256(
        (account.account?.let { "${it.server}\u0000${it.userId}" } ?: "signed-out").encodeToByteArray(),
    )

    fun gameSession(
        plan: LaunchPlan,
        engine: EmulatorEngine,
        scope: CoroutineScope,
        onAutoSave: (ovh.verbois.retrohub.game.AutoSaveReport) -> Unit = {},
    ): GameSession {
        val store = plan.saveOwner?.let { saveStore.boundTo(it).also { scoped -> scoped.prepareGame(plan.playGameId, plan.console) } } ?: saveStore
        return GameSession(plan, engine, fs, store, SaveSync(api, store, clock), sessionStore, { requestSync() }, scope, clock, onStarted = {
            settings.update { it.copy(homeActivity = it.homeActivity + (plan.gameId to clock.now().toString())) }
        }, onAutoSave = onAutoSave)
    }

    companion object {
        const val NOTIFY_CONFLICT = 1001
    }
}
