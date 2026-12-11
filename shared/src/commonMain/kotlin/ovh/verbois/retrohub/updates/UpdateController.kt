package ovh.verbois.retrohub.updates

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ovh.verbois.retrohub.core.Platform
import ovh.verbois.retrohub.core.UpdateInstall
import ovh.verbois.retrohub.data.SettingsRepository

enum class UpdateStage { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, NEEDS_PERMISSION, FAILED }

enum class UpdateProblem { NETWORK, VERIFY, INSTALL }

data class UpdateState(
    val stage: UpdateStage = UpdateStage.IDLE,
    val problem: UpdateProblem? = null,
    val release: AppRelease? = null,
    /** 0..1 while downloading, null when the size is not known. */
    val progress: Float? = null,
    /** The verified APK of [release] is already on the device: installing it needs no download. */
    val downloaded: Boolean = false,
)

/**
 * What the player sees about updates of the GitHub build: looks for a newer release, downloads it and
 * hands it to the system installer. One instance serves the launch offer and the About page.
 */
class UpdateController(
    private val platform: Platform,
    private val settings: SettingsRepository,
    private val updater: GithubUpdater,
    private val scope: CoroutineScope,
) {
    private val mutable = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = mutable
    private var job: Job? = null
    private var launchCheckDone = false

    /** Whether this installation updates itself from GitHub releases. */
    val enabled: Boolean get() = platform.githubUpdates

    /** Looks for a newer release. A quiet check (at launch) leaves no trace when it fails. */
    suspend fun check(quiet: Boolean = false): AppRelease? {
        val stage = mutable.value.stage
        if (!enabled || stage == UpdateStage.CHECKING || stage == UpdateStage.DOWNLOADING) return null
        mutable.value = UpdateState(UpdateStage.CHECKING)
        try {
            val latest = updater.latest()
            val current = versionCode(platform.appVersion)
            if (latest != null && current != null && latest.code > current) {
                mutable.value = UpdateState(UpdateStage.AVAILABLE, release = latest, downloaded = isDownloaded(latest))
                return latest
            }
            mutable.value = UpdateState(UpdateStage.UP_TO_DATE)
        } catch (_: UpdateException) {
            mutable.value = if (quiet) UpdateState() else UpdateState(UpdateStage.FAILED, UpdateProblem.NETWORK)
        }
        return null
    }

    private suspend fun isDownloaded(release: AppRelease): Boolean {
        val folder = platform.updateFolder() ?: return false
        return updater.downloaded(release, folder) != null
    }

    /** Downloads the release (unless it is already on the device), then opens the system installer. */
    fun install() {
        val target = mutable.value.release ?: return
        if (mutable.value.stage == UpdateStage.DOWNLOADING) return
        var downloaded = mutable.value.downloaded
        fun stopped(stage: UpdateStage, problem: UpdateProblem? = null) = UpdateState(stage, problem, target, downloaded = downloaded)
        mutable.value = UpdateState(UpdateStage.DOWNLOADING, release = target, progress = 0f)
        job = scope.launch {
            try {
                val folder = platform.updateFolder() ?: throw UpdateException(UpdateException.Kind.NETWORK)
                val file = updater.download(target, folder) { received, total ->
                    mutable.value = UpdateState(UpdateStage.DOWNLOADING, release = target, progress = if (total > 0) received.toFloat() / total else null)
                }
                downloaded = true
                // Whatever the installer does (even throwing), the file stays for the next try.
                val result = try {
                    platform.installUpdate(file)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    UpdateInstall.FAILED
                }
                mutable.value = when (result) {
                    UpdateInstall.STARTED -> stopped(UpdateStage.AVAILABLE)
                    UpdateInstall.NEEDS_PERMISSION -> stopped(UpdateStage.NEEDS_PERMISSION)
                    UpdateInstall.FAILED -> stopped(UpdateStage.FAILED, UpdateProblem.INSTALL)
                }
            } catch (error: CancellationException) {
                mutable.value = stopped(UpdateStage.AVAILABLE)
                throw error
            } catch (error: UpdateException) {
                mutable.value = when (error.kind) {
                    UpdateException.Kind.VERIFY -> stopped(UpdateStage.FAILED, UpdateProblem.VERIFY)
                    UpdateException.Kind.NETWORK -> stopped(UpdateStage.FAILED, UpdateProblem.NETWORK)
                }
            } catch (_: Exception) {
                // Disk full, folder not writable: a message for the player, never a crash.
                mutable.value = stopped(UpdateStage.FAILED, UpdateProblem.INSTALL)
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    /**
     * At launch: looks for a newer release unless the player turned it off, and returns it only the first
     * time that version is found. The caller shows the offer.
     */
    suspend fun releaseToOffer(): AppRelease? {
        if (launchCheckDone || !enabled) return null
        launchCheckDone = true
        if (!settings.settings.value.updateCheckAtLaunch) return null
        val release = check(quiet = true) ?: return null
        if (settings.settings.value.updatePromptedVersion == release.version) return null
        settings.updateNow { it.copy(updatePromptedVersion = release.version) }
        return release
    }
}
