package ovh.verbois.retrohub

import androidx.compose.ui.window.ComposeUIViewController
import ovh.verbois.retrohub.ui.RetroHubRoot

/**
 * iOS entry point: the shared console interface in a UIViewController.
 * The iOS platform (Keychain, libretro frontend, BGTaskScheduler) is described in docs/ios.md.
 */
@Suppress("FunctionName", "unused")
fun MainViewController(container: AppContainer) = ComposeUIViewController { RetroHubRoot(container) }
