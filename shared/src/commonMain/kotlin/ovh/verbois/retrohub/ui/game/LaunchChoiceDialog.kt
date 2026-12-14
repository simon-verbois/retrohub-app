package ovh.verbois.retrohub.ui.game

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.ConfirmDialog

/** One explicit choice prompt for launch checks and notification entry, in both orientations. */
@Composable
internal fun LaunchChoiceDialog(controller: UiController) {
    val issue = controller.launchIssue ?: return
    ConfirmDialog(
        stringResource(Res.string.game_launch_title),
        stringResource(Res.string.game_launch_message),
        stringResource(Res.string.game_launch_choose),
        onConfirm = {
            if (controller.launchIssue == issue) {
                controller.launchIssue = null
                controller.nav.go(issue)
            }
        },
        onDismiss = { controller.launchIssue = null },
        focusDismiss = true,
    )
}
