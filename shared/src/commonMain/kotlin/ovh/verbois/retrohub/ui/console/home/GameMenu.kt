package ovh.verbois.retrohub.ui.console.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.library.DownloadState
import ovh.verbois.retrohub.library.Game
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.ConfirmDialog
import ovh.verbois.retrohub.ui.console.kit.ConsoleSideSheet
import ovh.verbois.retrohub.ui.console.kit.OptionRow
import ovh.verbois.retrohub.ui.home.downloadState
import ovh.verbois.retrohub.ui.home.gameAction
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.nav.SettingsPage

/** Start on a home game: the PS5 options panel, sliding in from the right. */
@Composable
fun GameMenu(controller: UiController, game: Game) {
    val first = remember { FocusRequester() }
    val close = { controller.gameMenu = false }
    var removing by remember(game.id) { mutableStateOf(false) }
    val download = downloadState(controller, game)
    ConsoleSideSheet(controller.gameMenu, game.title, close, initialFocus = first, tag = "xmb-options-panel") {
        val action = gameAction(controller, game, download)
        OptionRow(action.label, {
            close()
            action.run()
        }, Modifier.focusRequester(first), icon = action.icon)
        OptionRow(stringResource(Res.string.home_menu_game_page), {
            close()
            controller.nav.go(Route.CatalogueGame(game.id))
        }, icon = Lucide.Info)
        if (game.downloaded && game.lastPlayed != null) {
            OptionRow(stringResource(Res.string.home_menu_new_game), {
                close()
                controller.play(game, fresh = true)
            }, icon = Lucide.RotateCcw)
        }
        OptionRow(stringResource(if (game.favorite) Res.string.home_menu_remove_favorite else Res.string.home_menu_add_favorite), {
            close()
            controller.toggleFavorite(game)
        }, icon = if (game.favorite) Lucide.HeartFilled else Lucide.Heart)
        if (game.console == "3ds") {
            OptionRow(stringResource(Res.string.home_menu_mods), {
                close()
                controller.nav.go(Route.Settings(SettingsPage.MODS, game.id))
            }, icon = Lucide.Layers)
        }
        if (download is DownloadState.Failed && download.retryable) {
            OptionRow(stringResource(Res.string.home_menu_retry_download), {
                close()
                controller.container.downloads.start(game)
            }, icon = Lucide.RefreshCw)
        }
        if (download is DownloadState.Running || download is DownloadState.Failed) {
            OptionRow(stringResource(Res.string.home_menu_cancel_download), {
                close()
                controller.container.downloads.cancel(game.playGameId)
            }, icon = Lucide.X)
        }
        if (game.downloaded && download !is DownloadState.Running) {
            OptionRow(stringResource(Res.string.home_menu_remove_from_phone), {
                close()
                removing = true
            }, icon = Lucide.Trash2, danger = true)
        }
    }
    if (removing) {
        ConfirmDialog(
            stringResource(Res.string.home_menu_remove_title),
            stringResource(Res.string.home_menu_remove_message, game.title),
            stringResource(Res.string.home_menu_remove_confirm),
            onConfirm = {
                removing = false
                controller.deleteDownload(game)
            },
            onDismiss = { removing = false },
            destructive = true,
            focusDismiss = true,
        )
    }
}
