package ovh.verbois.retrohub.api

import androidx.compose.ui.text.intl.Locale

/** Interface languages, English first: the one used when the phone speaks another language. */
val SUPPORTED_UI_LANGUAGES: List<String> = listOf("en", "fr", "de", "es", "it", "nl", "pt")

/**
 * The two-letter code of the language the interface is shown in: the platform locale (which already
 * reflects an in-app language choice) when the app is translated into it, English otherwise. It is
 * sent as `Accept-Language`, so the server's messages match the interface.
 */
fun uiLanguageCode(): String = Locale.current.language.lowercase().takeIf { it in SUPPORTED_UI_LANGUAGES } ?: "en"
