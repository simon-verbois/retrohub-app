package ovh.verbois.retrohub.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.api.FEATURE_GAME_MODS
import ovh.verbois.retrohub.api.ModRelease
import ovh.verbois.retrohub.api.ModSelection
import ovh.verbois.retrohub.library.Game
import ovh.verbois.retrohub.mods.ModLayering
import ovh.verbois.retrohub.mods.ModLocalState
import ovh.verbois.retrohub.mods.ModOrder
import ovh.verbois.retrohub.mods.ModOverride
import ovh.verbois.retrohub.mods.ModPlanner
import ovh.verbois.retrohub.mods.ModProblem
import ovh.verbois.retrohub.mods.ModProgress
import ovh.verbois.retrohub.mods.ModTransfer
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.settings_delete
import ovh.verbois.retrohub.resources.settings_mods_apply
import ovh.verbois.retrohub.resources.settings_mods_confirm_default
import ovh.verbois.retrohub.resources.settings_mods_confirm_gameplay
import ovh.verbois.retrohub.resources.settings_mods_confirm_local
import ovh.verbois.retrohub.resources.settings_mods_confirm_original
import ovh.verbois.retrohub.resources.settings_mods_confirm_profile
import ovh.verbois.retrohub.resources.settings_mods_confirm_progress_found
import ovh.verbois.retrohub.resources.settings_mods_confirm_progress_new
import ovh.verbois.retrohub.resources.settings_mods_error_install
import ovh.verbois.retrohub.resources.settings_mods_error_maintenance
import ovh.verbois.retrohub.resources.settings_mods_error_offline
import ovh.verbois.retrohub.resources.settings_mods_error_profile_changed
import ovh.verbois.retrohub.resources.settings_mods_error_server
import ovh.verbois.retrohub.resources.settings_mods_remove_text
import ovh.verbois.retrohub.resources.settings_mods_remove_title
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.ConfirmDialog

/** A set of mods the player is about to apply; [localVariant] when only the quality of an enabled version changes. */
internal data class ModConfirm(val selections: List<ModSelection>, val localVariant: Boolean = false)

/**
 * Everything the mods of one game need, for the interface that draws them: the local state, the checklist being
 * edited, the running work and what to confirm. Both interfaces draw it their own way.
 */
@Stable
internal class ModsModel(private val controller: UiController, game: Game, private val scope: CoroutineScope) {
    private val repository = controller.container.mods

    var game by mutableStateOf(game)
        internal set
    var online by mutableStateOf(true)
        internal set
    var available by mutableStateOf(false)
        internal set
    var transfer by mutableStateOf<ModTransfer?>(null)
        internal set
    var state by mutableStateOf(ModLocalState())
        private set
    var error by mutableStateOf<Exception?>(null)
    var loading by mutableStateOf(true)
        internal set
    var confirm by mutableStateOf<ModConfirm?>(null)
    var removing by mutableStateOf<ModSelection?>(null)

    private var work by mutableStateOf<Job?>(null)

    /** The checklist the player is editing; null while it matches the active profile. */
    private var draft by mutableStateOf<List<ModSelection>?>(null)

    /** The order the player is arranging; null while it is the stored one. */
    private var orderDraft by mutableStateOf<List<String>?>(null)

    val activeSelections: List<ModSelection> get() = state.active?.releases.orEmpty().map { it.selection }

    /** The mods in the order of the list, enabled or not: the enabled ones, top to bottom, are the load order. */
    val order: List<String>
        get() = orderDraft?.let { ModOrder.normalize(modIds, it) } ?: ModOrder.arrange(modIds, state.order, activeSelections.map { it.id })

    /** The checked versions in load order. */
    val selected: List<ModSelection> get() = ModOrder.sort(draft ?: activeSelections, order)
    val changed: Boolean get() = selected != activeSelections
    val busy: Boolean get() = work?.isActive == true

    /** Fraction downloaded, or null while the size is not known yet. */
    val fraction: Float? get() = transfer?.takeIf { it.total > 0 }?.let { it.received.toFloat() / it.total }

    val hasActive: Boolean get() = state.active?.releases?.isNotEmpty() == true
    val canRefresh: Boolean get() = !busy && online && available
    val showSyncProfile: Boolean get() = state.pending
    val remoteSelections: List<ModSelection>?
        get() = state.catalogue?.profile?.takeIf {
            state.profileConflict || state.recoveryRequired || it.selections != state.active?.profile?.selections.orEmpty()
        }?.selections

    /** Every version the player can see, the server's first, then what is only installed. */
    val releases: List<ModRelease> get() = (state.catalogue?.releases.orEmpty() + state.installed).distinctBy { it.selection }

    private val modIds: List<String> get() = releases.map { it.selection.id }.distinct()

    /** The mods in the order of the list, with their versions: id, name, versions. */
    val mods: List<Triple<String, String, List<ModRelease>>>
        get() {
            val byId = releases.groupBy { it.selection.id }
            return order.mapNotNull { id -> byId[id]?.let { versions -> Triple(id, versions.first().name, versions) } }
        }

    /** How the order of the checked mods decides their files: what each replaces and what replaces it. */
    val layering: Map<String, ModLayering>
        get() {
            val known = releases + state.history.flatMap { it.releases }
            return ModPlanner.layering(selected.mapNotNull { selection -> known.firstOrNull { it.selection == selection } })
        }

    /** The same contest, mod against mod, for the lines that name who replaces what. */
    val overrides: List<ModOverride>
        get() {
            val known = releases + state.history.flatMap { it.releases }
            return ModPlanner.overrides(selected.mapNotNull { selection -> known.firstOrNull { it.selection == selection } })
        }
    val showEmpty: Boolean get() = !loading && releases.isEmpty() && (available || !online)

    /** Previous combinations, the most recent first. */
    val history: List<List<ModSelection>>
        get() = (
            state.history.map { it.releases.map { r -> r.selection } } +
                state.catalogue?.profileHistory.orEmpty().sortedByDescending { it.revision }.map { it.selections }
            ).distinctBy { it.toSet() }.take(20)

    fun isChecked(release: ModRelease) = release.selection in selected
    fun isEnabled(release: ModRelease) = release.selection in activeSelections
    fun isInstalled(release: ModRelease) = state.installed.any { it.selection == release.selection }
    fun problem(release: ModRelease): ModProblem? = repository.compatibility(game, release)
    fun sizeOf(release: ModRelease): Long = release.components.mapNotNull { it.artifact }.sumOf { it.size }

    /** The version and variant of a release, as one short label. */
    fun label(release: ModRelease): String {
        val variant = release.variantLabel.ifEmpty { release.selection.variant.takeUnless { it == "default" }.orEmpty() }
        return listOf(release.selection.version, variant).filter { it.isNotBlank() }.joinToString(" · ")
    }

    /** What a combination is called in the history: each mod with its version, or the original game. */
    fun describe(selections: List<ModSelection>): String = selections.joinToString(" + ") { selection ->
        val release = (releases + state.history.flatMap { it.releases }).firstOrNull { it.selection == selection }
        "${release?.name ?: selection.id} ${selection.version} ${release?.variantLabel.orEmpty()}".trim()
    }

    private fun run(action: suspend () -> Unit) {
        if (work?.isActive == true || controller.launching != null) return
        work = scope.launch {
            error = null
            try {
                action()
                state = repository.state(game)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                error = failure
            } finally {
                work = null
            }
        }
    }

    /** Reads the local state again, after the repository changed it. */
    suspend fun reload() {
        try {
            state = repository.state(game)
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            error = failure
        }
    }

    /** Asks the server for the catalogue, when [online] and the server has mods. */
    suspend fun load() {
        loading = true
        try {
            state = repository.refresh(game, online && available)
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            error = failure
        } finally {
            loading = false
        }
    }

    fun toggle(release: ModRelease) {
        if (busy) return
        val problem = problem(release)
        if (problem != null) {
            error = problem
            return
        }
        try {
            draft = repository.selecting(state, release.selection, !isChecked(release), selected)
        } catch (failure: Exception) {
            error = failure
        }
    }

    /** Puts the mod [id] at [to] in the list. */
    fun move(id: String, to: Int) {
        if (busy) return
        val next = ModOrder.move(order, id, to)
        if (next != order) orderDraft = next
    }

    fun refresh() {
        if (canRefresh) run { state = repository.refresh(game, true) }
    }

    fun requestApply() {
        if (busy || !changed) return
        // A combination that cannot run is explained at once, not after the confirmation and the downloads.
        val known = releases + state.history.flatMap { it.releases }
        repository.conflict(game, selected.mapNotNull { selection -> known.firstOrNull { it.selection == selection } })?.let {
            error = it
            return
        }
        // Only the quality of an already enabled version stays on this device.
        val sameVersions = selected.map { it.id to it.version } == activeSelections.map { it.id to it.version }
        confirm = ModConfirm(selected, sameVersions)
    }

    fun requestReinstall() {
        if (!busy && hasActive) confirm = ModConfirm(activeSelections)
    }

    fun requestDisableAll() {
        if (!busy && hasActive) confirm = ModConfirm(emptyList())
    }

    fun requestSyncProfile() {
        if (canRefresh && showSyncProfile) confirm = ModConfirm(activeSelections)
    }

    fun requestServerProfile() {
        val remote = remoteSelections
        if (!busy && remote != null) confirm = ModConfirm(remote)
    }

    fun requestRestore(selections: List<ModSelection>) {
        if (!busy) confirm = ModConfirm(selections)
    }

    fun requestRemove(release: ModRelease) {
        if (!busy && isInstalled(release) && !isEnabled(release)) removing = release.selection
    }

    fun cancel() {
        work?.cancel()
    }

    fun applyConfirmed(request: ModConfirm) {
        confirm = null
        run {
            repository.apply(game, request.selections, online, request.localVariant, order)
            draft = null
            orderDraft = null
        }
    }

    fun removeConfirmed(selection: ModSelection) {
        removing = null
        run { repository.uninstall(game, selection) }
    }

    /** Whether a set of gameplay mods resumes progress made before, for the confirmation text. */
    fun progressOf(selections: List<ModSelection>): ModProgress? {
        val gameplay = selections.mapNotNull { selection -> (releases + state.history.flatMap { it.releases }).firstOrNull { it.selection == selection } }
            .any { r -> r.components.any { it.installer != ModPlanner.TEXTURES } }
        return if (gameplay) repository.progress(game, state, selections) else null
    }

    fun isGameplay(selections: List<ModSelection>): Boolean {
        val known = releases + state.history.flatMap { it.releases }
        return selections.mapNotNull { selection -> known.firstOrNull { it.selection == selection } }
            .any { r -> r.components.any { it.installer != ModPlanner.TEXTURES } }
    }
}

/** The mods of [game], loaded and kept up to date while the page is shown. */
@Composable
internal fun rememberModsModel(controller: UiController, game: Game): ModsModel {
    val container = controller.container
    val online by container.platform.online.collectAsState()
    val status by container.serverStatus.collectAsState()
    val available = status?.features?.contains(FEATURE_GAME_MODS) == true
    val changes by container.mods.changes.collectAsState()
    val transfers by container.mods.progress.collectAsState()
    val scope = rememberCoroutineScope()
    val model = remember(game.id) { ModsModel(controller, game, scope) }
    model.game = game
    model.online = online
    model.available = available
    model.transfer = transfers[game.id]
    LaunchedEffect(game.id, changes) { model.reload() }
    LaunchedEffect(game.id, online, available) { model.load() }
    return model
}

/** The two confirmations of the mods: applying a combination and removing an installed version. */
@Composable
internal fun ModsDialogs(model: ModsModel) {
    model.confirm?.let { request ->
        val progress = remember(request, model.state) { if (request.localVariant) null else model.progressOf(request.selections) }
        val explanation = stringResource(
            when {
                request.localVariant -> Res.string.settings_mods_confirm_local
                progress == ModProgress.FOUND -> Res.string.settings_mods_confirm_progress_found
                progress == ModProgress.NEW -> Res.string.settings_mods_confirm_progress_new
                model.isGameplay(request.selections) -> Res.string.settings_mods_confirm_gameplay
                else -> Res.string.settings_mods_confirm_default
            },
        )
        ConfirmDialog(
            stringResource(if (request.selections.isEmpty()) Res.string.settings_mods_confirm_original else Res.string.settings_mods_confirm_profile),
            explanation,
            stringResource(Res.string.settings_mods_apply),
            onConfirm = { model.applyConfirmed(request) },
            onDismiss = { model.confirm = null },
        )
    }
    model.removing?.let { selection ->
        ConfirmDialog(
            stringResource(Res.string.settings_mods_remove_title),
            stringResource(Res.string.settings_mods_remove_text),
            stringResource(Res.string.settings_delete),
            onConfirm = { model.removeConfirmed(selection) },
            onDismiss = { model.removing = null },
            destructive = true,
        )
    }
}

/** The explanation of a failed mod operation: a [ModProblem] carries its own, the others map to a general message. */
@Composable
internal fun modFailureText(failure: Exception): String = when (failure) {
    is ModProblem -> if (failure.argument == null) stringResource(failure.reason.text) else stringResource(failure.reason.text, failure.argument)

    is ApiException.Offline -> stringResource(Res.string.settings_mods_error_offline)

    is ApiException.Maintenance -> stringResource(Res.string.settings_mods_error_maintenance)

    is ApiException.SaveConflict -> stringResource(Res.string.settings_mods_error_profile_changed)

    is ApiException.Http ->
        stringResource(if (failure.status == 409) Res.string.settings_mods_error_profile_changed else Res.string.settings_mods_error_server)

    else -> stringResource(Res.string.settings_mods_error_install)
}
