package ovh.verbois.retrohub.ui.settings

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.nav_settings_game_settings
import ovh.verbois.retrohub.resources.settings_page_about
import ovh.verbois.retrohub.resources.settings_page_account
import ovh.verbois.retrohub.resources.settings_page_appearance
import ovh.verbois.retrohub.resources.settings_page_audio
import ovh.verbois.retrohub.resources.settings_page_changelog
import ovh.verbois.retrohub.resources.settings_page_console
import ovh.verbois.retrohub.resources.settings_page_console_advanced
import ovh.verbois.retrohub.resources.settings_page_consoles
import ovh.verbois.retrohub.resources.settings_page_controls
import ovh.verbois.retrohub.resources.settings_page_display
import ovh.verbois.retrohub.resources.settings_page_game
import ovh.verbois.retrohub.resources.settings_page_game_locale
import ovh.verbois.retrohub.resources.settings_page_mods
import ovh.verbois.retrohub.resources.settings_page_parental
import ovh.verbois.retrohub.resources.settings_page_performance
import ovh.verbois.retrohub.resources.settings_page_remap
import ovh.verbois.retrohub.resources.settings_page_root
import ovh.verbois.retrohub.resources.settings_page_security
import ovh.verbois.retrohub.resources.settings_page_storage
import ovh.verbois.retrohub.resources.settings_page_sync
import ovh.verbois.retrohub.resources.settings_title_advanced
import ovh.verbois.retrohub.resources.settings_title_game_settings
import ovh.verbois.retrohub.resources.settings_title_mods
import ovh.verbois.retrohub.resources.settings_title_remap
import ovh.verbois.retrohub.ui.nav.SettingsPage

/**
 * Resolves the label of every option while composing. Rows such as `ChoiceRow` call their label lambda
 * outside composition, so the strings are read here once and the lambda only looks them up.
 */
@Composable
internal fun <T> rememberLabels(options: Iterable<T>, label: (T) -> StringResource): (T) -> String = labelsBy(options) { stringResource(label(it)) }

/** Like [rememberLabels] for labels that are built with arguments or come from several resources. */
@Composable
internal inline fun <T> labelsBy(options: Iterable<T>, label: @Composable (T) -> String): (T) -> String {
    val resolved = options.associateWith { label(it) }
    return { resolved.getValue(it) }
}

/** The title of a settings page. [console] is the console id, or the game id for the mods page. */
@Composable
fun settingsPageTitle(page: SettingsPage, console: String? = null, gameTitle: String? = null): String = when {
    page == SettingsPage.CONSOLE && console != null -> Consoles.name(console)

    page == SettingsPage.CONSOLE_ADVANCED && console != null ->
        stringResource(Res.string.settings_title_advanced, Consoles[console]?.shortName ?: console)

    page == SettingsPage.REMAP && console != null -> stringResource(Res.string.settings_title_remap, Consoles[console]?.shortName.orEmpty())

    page == SettingsPage.MODS && gameTitle != null -> stringResource(Res.string.settings_title_mods, gameTitle)

    page == SettingsPage.GAME_SETTINGS && gameTitle != null -> stringResource(Res.string.settings_title_game_settings, gameTitle)

    page == SettingsPage.GAME_ADVANCED && gameTitle != null -> stringResource(Res.string.settings_title_advanced, gameTitle)

    page == SettingsPage.GAME_REMAP && gameTitle != null -> stringResource(Res.string.settings_title_remap, gameTitle)

    else ->
        stringResource(
            when (page) {
                SettingsPage.ROOT -> Res.string.settings_page_root
                SettingsPage.ACCOUNT -> Res.string.settings_page_account
                SettingsPage.SECURITY -> Res.string.settings_page_security
                SettingsPage.SYNC -> Res.string.settings_page_sync
                SettingsPage.APPEARANCE -> Res.string.settings_page_appearance
                SettingsPage.DISPLAY -> Res.string.settings_page_display
                SettingsPage.CONTROLS -> Res.string.settings_page_controls
                SettingsPage.AUDIO -> Res.string.settings_page_audio
                SettingsPage.PERFORMANCE -> Res.string.settings_page_performance
                SettingsPage.GAME_LOCALE -> Res.string.settings_page_game_locale
                SettingsPage.STORAGE -> Res.string.settings_page_storage
                SettingsPage.PARENTAL -> Res.string.settings_page_parental
                SettingsPage.CONSOLES -> Res.string.settings_page_consoles
                SettingsPage.CONSOLE -> Res.string.settings_page_console
                SettingsPage.CONSOLE_ADVANCED -> Res.string.settings_page_console_advanced
                SettingsPage.REMAP -> Res.string.settings_page_remap
                SettingsPage.GAME -> Res.string.settings_page_game
                SettingsPage.MODS -> Res.string.settings_page_mods
                SettingsPage.GAME_SETTINGS -> Res.string.nav_settings_game_settings
                SettingsPage.GAME_ADVANCED -> Res.string.settings_page_console_advanced
                SettingsPage.GAME_REMAP -> Res.string.settings_page_remap
                SettingsPage.ABOUT -> Res.string.settings_page_about
                SettingsPage.CHANGELOG -> Res.string.settings_page_changelog
            },
        )
}
