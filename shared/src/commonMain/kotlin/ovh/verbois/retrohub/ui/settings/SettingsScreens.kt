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
import androidx.compose.runtime.LaunchedEffect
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
import ovh.verbois.retrohub.core.UpdateLevel
import ovh.verbois.retrohub.core.updateLevel
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.ui.Backdrop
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

/** Libellés des cœurs, pour le joueur. */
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
 * Les réglages, en arbre : ce qui est partagé avec le compte (et donc le web), ce qui ne vaut que
 * pour cet appareil, les consoles et les jeux, puis l’application.
 */
@Composable
fun SettingsScreen(controller: UiController, page: SettingsPage, console: String?) {
    val first = remember { FocusRequester() }
    LaunchedEffect(page) { if (controller.portrait) controller.backdrop = Backdrop(null, console?.takeIf { Consoles[it] != null }) }
    val title =
        when {
            page == SettingsPage.CONSOLE && console != null -> Consoles.name(console)
            page == SettingsPage.CONSOLE_ADVANCED && console != null -> "Avancé · ${Consoles[console]?.shortName ?: console}"
            page == SettingsPage.REMAP && console != null -> "Manette · ${Consoles[console]?.shortName ?: ""}"
            else -> page.title
        }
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
        SettingsPage.ABOUT -> AboutPage(controller)
        SettingsPage.CHANGELOG -> ChangelogPage()
    }
}

@Composable
private fun GameOptionsHeader(controller: UiController, id: String, backModifier: Modifier) {
    val games by controller.container.library.games.collectAsState()
    val game = games.firstOrNull { it.id == id }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 360.dp || fontScale > 1.3f
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundButton(Lucide.ArrowLeft, "Retour", { controller.nav.back() }, backModifier, size = 48.dp)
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
                        if (stacked) "Options du jeu" else game?.title ?: "Options du jeu",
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
    SectionLabel("Compte RetroHub")
    SettingsGroup {
        NavigationRow(
            "Compte et préférences de jeu",
            Lucide.UserRound,
            { go(SettingsPage.ACCOUNT) },
            subtitle = "Profil et préférences partagées avec le web.",
            value = account?.let { "${it.username} · ${it.serverName}" },
        )
        GroupDivider()
        NavigationRow("Sécurité et appareils", Lucide.Shield, { go(SettingsPage.SECURITY) }, "Mot de passe et appareils reliés.")
        GroupDivider()
        NavigationRow("Synchronisation", Lucide.RefreshCw, { go(SettingsPage.SYNC) }, "Échanges de sauvegardes avec le serveur.")
    }
    SectionLabel("Cet appareil")
    SettingsGroup {
        NavigationRow("Apparence", Lucide.Palette, { go(SettingsPage.APPEARANCE) }, "Thème, texte et organisation de l’accueil.")
        GroupDivider()
        NavigationRow("Affichage", Lucide.Monitor, { go(SettingsPage.DISPLAY) }, "Orientation et position de l’image.")
        GroupDivider()
        NavigationRow("Commandes", Lucide.Gamepad2, { go(SettingsPage.CONTROLS) }, "Manettes et boutons tactiles.")
        GroupDivider()
        NavigationRow("Audio", Lucide.Volume2, { go(SettingsPage.AUDIO) }, "Son et réactivité audio en jeu.")
        GroupDivider()
        NavigationRow("Performances", Lucide.Gauge, {
            go(SettingsPage.PERFORMANCE)
        }, "Qualité, autonomie et reprise de partie.", value = settings.performance.label)
        GroupDivider()
        NavigationRow("Téléchargements et stockage", Lucide.HardDrive, { go(SettingsPage.STORAGE) }, "Réseau, espace libre et jeux hors ligne.")
        GroupDivider()
        NavigationRow(
            "Contrôle parental",
            Lucide.Lock,
            { go(SettingsPage.PARENTAL) },
            subtitle = "Protège les jeux et les réglages par code.",
            value = if (settings.pinHash.isEmpty()) "Désactivé" else "Activé",
        )
    }
    SectionLabel("Consoles")
    SettingsGroup {
        NavigationRow("Langue et région", Lucide.Languages, { go(SettingsPage.GAME_LOCALE) }, "Choix communs aux consoles compatibles.")
        GroupDivider()
        NavigationRow("Réglages des consoles", Lucide.Layers, { go(SettingsPage.CONSOLES) }, "Rendu et commandes par console.")
    }
    SectionLabel("Application")
    SettingsGroup {
        val android = status?.apps?.android
        val update = updateLevel(container.platform.appVersion, android?.latestVersion, android?.minVersion)
        NavigationRow(
            "À propos",
            Lucide.BadgeInfo,
            { go(SettingsPage.ABOUT) },
            if (update != UpdateLevel.NONE) "Mise à jour disponible" else "Version, nouveautés et rapports.",
            value = container.platform.appVersion,
        )
    }
}
