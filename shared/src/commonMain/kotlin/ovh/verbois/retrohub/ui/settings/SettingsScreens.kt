package ovh.verbois.retrohub.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.core.UpdateLevel
import ovh.verbois.retrohub.core.updateLevel
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.action_back
import ovh.verbois.retrohub.resources.settings_off
import ovh.verbois.retrohub.resources.settings_on
import ovh.verbois.retrohub.resources.settings_page_about
import ovh.verbois.retrohub.resources.settings_page_appearance
import ovh.verbois.retrohub.resources.settings_page_audio
import ovh.verbois.retrohub.resources.settings_page_consoles
import ovh.verbois.retrohub.resources.settings_page_controls
import ovh.verbois.retrohub.resources.settings_page_display
import ovh.verbois.retrohub.resources.settings_page_game
import ovh.verbois.retrohub.resources.settings_page_game_locale
import ovh.verbois.retrohub.resources.settings_page_parental
import ovh.verbois.retrohub.resources.settings_page_performance
import ovh.verbois.retrohub.resources.settings_page_security
import ovh.verbois.retrohub.resources.settings_page_storage
import ovh.verbois.retrohub.resources.settings_page_sync
import ovh.verbois.retrohub.resources.settings_root_about_description
import ovh.verbois.retrohub.resources.settings_root_about_update
import ovh.verbois.retrohub.resources.settings_root_account
import ovh.verbois.retrohub.resources.settings_root_account_description
import ovh.verbois.retrohub.resources.settings_root_appearance_description
import ovh.verbois.retrohub.resources.settings_root_audio_description
import ovh.verbois.retrohub.resources.settings_root_consoles
import ovh.verbois.retrohub.resources.settings_root_consoles_description
import ovh.verbois.retrohub.resources.settings_root_controls_description
import ovh.verbois.retrohub.resources.settings_root_display_description
import ovh.verbois.retrohub.resources.settings_root_locale_description
import ovh.verbois.retrohub.resources.settings_root_parental_description
import ovh.verbois.retrohub.resources.settings_root_performance_description
import ovh.verbois.retrohub.resources.settings_root_security_description
import ovh.verbois.retrohub.resources.settings_root_storage_description
import ovh.verbois.retrohub.resources.settings_root_sync_description
import ovh.verbois.retrohub.resources.settings_section_account
import ovh.verbois.retrohub.resources.settings_section_application
import ovh.verbois.retrohub.resources.settings_section_device
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.AutoFocus
import ovh.verbois.retrohub.ui.components.GameArt
import ovh.verbois.retrohub.ui.components.GroupDivider
import ovh.verbois.retrohub.ui.components.NavigationRow
import ovh.verbois.retrohub.ui.components.PageHeader
import ovh.verbois.retrohub.ui.components.RoundButton
import ovh.verbois.retrohub.ui.components.SectionLabel
import ovh.verbois.retrohub.ui.components.SettingsGroup
import ovh.verbois.retrohub.ui.components.controllerVerticalScroll
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.nav.SettingsPage
import ovh.verbois.retrohub.ui.theme.Palette

/** Player-facing names of the cores. */
fun coreLabel(core: String): String = when (core) {
    "fceumm" -> "FCEUmm"
    "snes9x" -> "Snes9x"
    "gambatte" -> "Gambatte"
    "mgba" -> "mGBA"
    "genesis_plus_gx" -> "Genesis Plus GX"
    "pcsx_rearmed" -> "PCSX ReARMed"
    "swanstation" -> "SwanStation"
    "melonds" -> "melonDS"
    "stella2014" -> "Stella"
    "parallel_n64" -> "ParaLLEl N64"
    "dolphin" -> "Dolphin"
    "flycast" -> "Flycast"
    "ppsspp" -> "PPSSPP"
    else -> core
}

/**
 * The settings, as a tree: what is shared with the account (and so the web), what only applies to this
 * device, the consoles and games, then the application.
 */
@Composable
fun SettingsScreen(controller: UiController, page: SettingsPage, console: String?) {
    val first = remember { FocusRequester() }
    val title = settingsPageTitle(page, console)
    Column(Modifier.fillMaxSize()) {
        if (page == SettingsPage.GAME) {
            GameOptionsHeader(controller, console.orEmpty(), Modifier.focusRequester(first))
        } else {
            PageHeader(title, { controller.nav.back() }, backModifier = Modifier.focusRequester(first))
        }
        Column(
            Modifier.weight(
                1f,
            ).align(
                Alignment.CenterHorizontally,
            ).widthIn(
                max = if (page ==
                    SettingsPage.GAME
                ) {
                    1040.dp
                } else {
                    860.dp
                },
            ).fillMaxWidth().controllerVerticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsPageBody(controller, page, console)
        }
    }
    AutoFocus(first)
}

/** The content of a settings page, without its header or scrolling (each interface frames it). */
@Composable
fun SettingsPageBody(controller: UiController, page: SettingsPage, console: String?) {
    when (page) {
        SettingsPage.ROOT -> RootPage(controller)
        SettingsPage.ACCOUNT -> AccountPage(controller)
        SettingsPage.SECURITY -> SecurityPage(controller)
        SettingsPage.SYNC -> SyncPage(controller)
        SettingsPage.APPEARANCE -> AppearancePage(controller)
        SettingsPage.DISPLAY -> DisplayPage(controller)
        SettingsPage.CONTROLS -> ControlsPage(controller)
        SettingsPage.AUDIO -> AudioPage(controller)
        SettingsPage.PERFORMANCE -> PerformancePage(controller)
        SettingsPage.GAME_LOCALE -> GameLocalePage(controller)
        SettingsPage.STORAGE -> StoragePage(controller)
        SettingsPage.PARENTAL -> ParentalPage(controller)
        SettingsPage.CONSOLES -> ConsolesPage(controller)
        SettingsPage.CONSOLE -> ConsolePage(controller, console ?: "nes")
        SettingsPage.CONSOLE_ADVANCED -> ConsoleAdvancedPage(controller, console ?: "nes")
        SettingsPage.REMAP -> RemapPage(controller, console ?: "nes")
        SettingsPage.GAME -> GameOptionsPage(controller, console.orEmpty())
        SettingsPage.MODS -> ModsPage(controller, console.orEmpty())
        SettingsPage.GAME_SETTINGS -> WithGame(controller, console) { ConsolePage(controller, it.console, it.id) }
        SettingsPage.GAME_ADVANCED -> WithGame(controller, console) { ConsoleAdvancedPage(controller, it.console, it.id) }
        SettingsPage.GAME_REMAP -> WithGame(controller, console) { RemapPage(controller, it.console, it.id) }
        SettingsPage.ABOUT -> AboutPage(controller)
        SettingsPage.CHANGELOG -> ChangelogPage()
    }
}

/** A console settings page for one game, whose id the route carries. */
@Composable
private fun WithGame(controller: UiController, gameId: String?, content: @Composable (ovh.verbois.retrohub.library.Game) -> Unit) {
    val games by controller.container.library.games.collectAsState()
    games.firstOrNull { it.id == gameId }?.let { content(it) }
}

@Composable
private fun GameOptionsHeader(controller: UiController, id: String, backModifier: Modifier) {
    val games by controller.container.library.games.collectAsState()
    val game = games.firstOrNull { it.id == id }
    val fontScale = LocalDensity.current.fontScale
    val optionsTitle = stringResource(Res.string.settings_page_game)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 360.dp || fontScale > 1.3f
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundButton(Lucide.ArrowLeft, stringResource(Res.string.action_back), { controller.nav.back() }, backModifier, size = 48.dp)
                if (game !=
                    null
                ) {
                    GameArt(
                        game.remote.coverUrl,
                        game.console,
                        game.title,
                        Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)),
                        showTitleOnFallback = false,
                        muted = !game.downloaded,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (stacked) optionsTitle else game?.title ?: optionsTitle,
                        Modifier.semantics {
                            heading()
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    game?.let { Text(Consoles.name(it.console), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim) }
                }
            }
            if (stacked && game != null) Text(game.title, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun RootPage(controller: UiController) {
    val container = controller.container
    val settings by container.settings.settings.collectAsState()
    val status by container.serverStatus.collectAsState()
    val account = container.account.account
    val go = { page: SettingsPage -> controller.nav.go(Route.Settings(page)) }
    SectionLabel(stringResource(Res.string.settings_section_account))
    SettingsGroup {
        NavigationRow(
            stringResource(Res.string.settings_root_account),
            Lucide.UserRound,
            { go(SettingsPage.ACCOUNT) },
            subtitle = stringResource(Res.string.settings_root_account_description),
            value = account?.let { "${it.username} · ${it.serverName}" },
        )
        GroupDivider()
        NavigationRow(
            stringResource(Res.string.settings_page_security),
            Lucide.Shield,
            { go(SettingsPage.SECURITY) },
            stringResource(Res.string.settings_root_security_description),
        )
        GroupDivider()
        NavigationRow(
            stringResource(Res.string.settings_page_sync),
            Lucide.RefreshCw,
            { go(SettingsPage.SYNC) },
            stringResource(Res.string.settings_root_sync_description),
        )
    }
    SectionLabel(stringResource(Res.string.settings_section_device))
    SettingsGroup {
        NavigationRow(
            stringResource(Res.string.settings_page_appearance),
            Lucide.Palette,
            { go(SettingsPage.APPEARANCE) },
            stringResource(Res.string.settings_root_appearance_description),
        )
        GroupDivider()
        NavigationRow(
            stringResource(Res.string.settings_page_display),
            Lucide.Monitor,
            { go(SettingsPage.DISPLAY) },
            stringResource(Res.string.settings_root_display_description),
        )
        GroupDivider()
        NavigationRow(
            stringResource(Res.string.settings_page_controls),
            Lucide.Gamepad2,
            { go(SettingsPage.CONTROLS) },
            stringResource(Res.string.settings_root_controls_description),
        )
        GroupDivider()
        NavigationRow(
            stringResource(Res.string.settings_page_audio),
            Lucide.Volume2,
            { go(SettingsPage.AUDIO) },
            stringResource(Res.string.settings_root_audio_description),
        )
        GroupDivider()
        NavigationRow(stringResource(Res.string.settings_page_performance), Lucide.Gauge, {
            go(SettingsPage.PERFORMANCE)
        }, stringResource(Res.string.settings_root_performance_description), value = stringResource(settings.performance.label))
        GroupDivider()
        NavigationRow(
            stringResource(Res.string.settings_page_storage),
            Lucide.HardDrive,
            { go(SettingsPage.STORAGE) },
            stringResource(Res.string.settings_root_storage_description),
        )
        GroupDivider()
        NavigationRow(
            stringResource(Res.string.settings_page_parental),
            Lucide.Lock,
            { go(SettingsPage.PARENTAL) },
            subtitle = stringResource(Res.string.settings_root_parental_description),
            value = stringResource(if (settings.pinHash.isEmpty()) Res.string.settings_off else Res.string.settings_on),
        )
    }
    SectionLabel(stringResource(Res.string.settings_page_consoles))
    SettingsGroup {
        NavigationRow(
            stringResource(Res.string.settings_page_game_locale),
            Lucide.Languages,
            { go(SettingsPage.GAME_LOCALE) },
            stringResource(Res.string.settings_root_locale_description),
        )
        GroupDivider()
        NavigationRow(
            stringResource(Res.string.settings_root_consoles),
            Lucide.Layers,
            { go(SettingsPage.CONSOLES) },
            stringResource(Res.string.settings_root_consoles_description),
        )
    }
    SectionLabel(stringResource(Res.string.settings_section_application))
    SettingsGroup {
        val android = status?.apps?.android
        val update = updateLevel(container.platform.appVersion, android?.latestVersion, android?.minVersion)
        NavigationRow(
            stringResource(Res.string.settings_page_about),
            Lucide.BadgeInfo,
            { go(SettingsPage.ABOUT) },
            stringResource(
                if (update != UpdateLevel.NONE) Res.string.settings_root_about_update else Res.string.settings_root_about_description,
            ),
            value = container.platform.appVersion,
        )
    }
}
