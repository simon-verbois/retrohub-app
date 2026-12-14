package ovh.verbois.retrohub.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.core.formatBytes
import ovh.verbois.retrohub.library.DownloadFailure
import ovh.verbois.retrohub.library.DownloadState
import ovh.verbois.retrohub.library.Game
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.icons.Lucide

/** Observe only this game's progress, so other downloads do not invalidate the home. */
@androidx.compose.runtime.Composable
internal fun downloadState(controller: UiController, game: Game): DownloadState? {
    val states = controller.container.downloads.states
    val progress = androidx.compose.runtime.remember(states, game.playGameId) {
        states.map { it[game.playGameId] }.distinctUntilChanged()
    }
    return progress.collectAsState(initial = states.value[game.playGameId]).value
}

/**
 * The main action of a game according to its state: play, resume, download, choose… The label is a string
 * resource with its arguments, worded in the current language by [label].
 */
class GameAction(
    private val labelRes: StringResource,
    val icon: ImageVector,
    val progress: Float? = null,
    private val labelArgs: List<Any> = emptyList(),
    val run: () -> Unit,
) {
    /** The label in the current language. */
    val label: String
        @Composable get() = stringResource(labelRes, *labelArgs.toTypedArray())
}

fun gameAction(controller: UiController, game: Game, download: DownloadState?): GameAction = when {
    !game.supported -> GameAction(Res.string.home_action_unsupported, Lucide.Info) {}

    download is DownloadState.Running ->
        GameAction(Res.string.home_action_downloading, Lucide.Download, download.fraction, listOf((download.fraction * 100).toInt())) {}

    game.remote.progressionChoiceRequired -> GameAction(Res.string.home_action_resume, Lucide.Play) { controller.play(game) }

    game.downloaded -> GameAction(
        if (game.lastPlayed != null || game.remote.saves.isNotEmpty()) Res.string.home_action_resume else Res.string.home_action_play,
        Lucide.Play,
    ) { controller.play(game) }

    game.remote.rom != null ->
        GameAction(Res.string.home_action_download, Lucide.Download, labelArgs = listOf(formatBytes(game.remote.rom.size))) {
            controller.requestDownload(game)
        }

    else -> GameAction(Res.string.home_action_not_on_server, Lucide.Info) {}
}

/** The reason a download failed, worded in the current language. */
@Composable
fun DownloadState.Failed.text(): String = when (val cause = failure) {
    DownloadFailure.ConnectionLost -> stringResource(Res.string.home_download_connection_lost)
    DownloadFailure.Generic -> stringResource(Res.string.home_download_failed)
    DownloadFailure.NotOnServer -> stringResource(Res.string.home_download_not_on_server)
    is DownloadFailure.NotEnoughSpace -> stringResource(Res.string.home_download_no_space, formatBytes(cause.needed))
    DownloadFailure.Corrupted -> stringResource(Res.string.home_download_corrupted)
    DownloadFailure.RomChanged -> stringResource(Res.string.home_download_rom_changed)
    null -> message
}
